package com.ajustor.fmab;

import com.ajustor.fmab.alchemy.glyph.Glyph;
import com.ajustor.fmab.alchemy.glyph.Rank;
import com.ajustor.fmab.data.AlchemistData;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.stone.Karma;
import com.ajustor.fmab.stone.LivingStone;
import com.ajustor.fmab.transmutation.AlchemyRules;
import com.ajustor.fmab.transmutation.Concentration;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import com.ajustor.fmab.data.GateState;
import com.ajustor.fmab.gate.BodyPart;
import com.ajustor.fmab.gate.HumanTransmutation;
import com.ajustor.fmab.gate.TollChooser;
import net.minecraft.network.chat.MutableComponent;
import java.util.Collection;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Arrays;
import com.ajustor.fmab.platform.event.ContentEvents;

/**
 * {@code /fmab} : réglages de test réservés aux opérateurs (rang, glyphes, maîtrise, nœuds de savoir,
 * concentration, karma, offre de Père). Le jeu normal passe par le Traité, la pratique et le repos.
 */
public final class FmabCommands {
	private FmabCommands() {
	}

	public static void register() {
		ContentEvents.COMMANDS.register((dispatcher, registryAccess, environment) -> dispatcher.register(
				Commands.literal("fmab")
						.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.then(Commands.literal("rank")
								.then(Commands.argument("rank", StringArgumentType.word())
										.suggests((c, b) -> {
											Arrays.stream(Rank.values()).forEach(r -> b.suggest(r.serializedName()));
											return b.buildFuture();
										})
										.executes(c -> {
											ServerPlayer p = c.getSource().getPlayerOrException();
											Rank rank = Rank.fromSerializedName(StringArgumentType.getString(c, "rank"));
											update(p, data(p).withRank(rank));
											c.getSource().sendSuccess(() -> Component.translatable(rank.translationKey()), false);
											return 1;
										})))
						.then(Commands.literal("learn_all").executes(c -> {
							ServerPlayer p = c.getSource().getPlayerOrException();
							AlchemistData data = data(p);
							for (Glyph g : AlchemyRules.of(p.level().registryAccess()).glyphs()) {
								data = data.learn(g.id());
							}
							update(p, data);
							return 1;
						}))
						.then(Commands.literal("forget_all").executes(c -> {
							ServerPlayer p = c.getSource().getPlayerOrException();
							update(p, data(p).forgetAll());
							return 1;
						}))
						.then(Commands.literal("mastery")
								.then(Commands.argument("school", StringArgumentType.word())
										.then(Commands.argument("amount", IntegerArgumentType.integer(0))
												.executes(c -> {
													ServerPlayer p = c.getSource().getPlayerOrException();
													update(p, com.ajustor.fmab.transmutation.Transmutation.promote(p,
															data(p).addMastery(StringArgumentType.getString(c, "school"),
																	IntegerArgumentType.getInteger(c, "amount"))));
													return 1;
												}))))
						.then(Commands.literal("grant")
								.then(Commands.argument("node", StringArgumentType.greedyString())
										.executes(c -> {
											ServerPlayer p = c.getSource().getPlayerOrException();
											update(p, data(p).grant(StringArgumentType.getString(c, "node")));
											return 1;
										})))
						.then(Commands.literal("rest").executes(c -> {
							ServerPlayer p = c.getSource().getPlayerOrException();
							Concentration.set(p, Concentration.max(p));
							return 1;
						}))
						.then(Commands.literal("karma")
								.executes(c -> {
									ServerPlayer p = c.getSource().getPlayerOrException();
									int karma = Karma.of(p);
									c.getSource().sendSuccess(() -> Component.translatable("command.fmab.karma", karma), false);
									return karma;
								})
								.then(Commands.argument("value", IntegerArgumentType.integer(Karma.MIN, Karma.MAX))
										.executes(c -> {
											ServerPlayer p = c.getSource().getPlayerOrException();
											Karma.set(p, IntegerArgumentType.getInteger(c, "value"));
											int karma = Karma.of(p);
											c.getSource().sendSuccess(() -> Component.translatable("command.fmab.karma", karma), false);
											return 1;
										})))
						// Oublie la réponse à l'offre de Père et fait venir les homonculus tout de suite.
						// L'ambition qu'on porte devant la Porte : la voir, ou fixer le nombre de Portes ouvertes.
						.then(Commands.literal("ambition")
								.then(Commands.argument("targets", EntityArgument.players())
										.executes(c -> ambition(c.getSource(), EntityArgument.getPlayers(c, "targets")))
										.then(Commands.literal("set")
												.then(Commands.argument("openings", IntegerArgumentType.integer(0, 100))
														.executes(c -> {
															int openings = IntegerArgumentType.getInteger(c, "openings");
															for (ServerPlayer target : EntityArgument.getPlayers(c, "targets")) {
																FmabAttachments.GATE.set(target,
																		FmabAttachments.GATE.getOrCreate(target).withOpenings(openings));
															}
															return ambition(c.getSource(), EntityArgument.getPlayers(c, "targets"));
														})))))
						.then(Commands.literal("offer").executes(c -> {
							ServerPlayer p = c.getSource().getPlayerOrException();
							FmabAttachments.RECRUITMENT.remove(p);
							LivingStone.visit(p);
							c.getSource().sendSuccess(() -> Component.translatable("command.fmab.offer"), false);
							return 1;
						}))));
	}

	/**
	 * L'ambition de chaque joueur : ses Portes ouvertes, l'ambition de base qui en découle, et ses
	 * chances au prochain péage (sans corps en trop ni humain dans le cercle, qui l'alourdissent).
	 */
	private static int ambition(CommandSourceStack source, Collection<ServerPlayer> targets) {
		for (ServerPlayer target : targets) {
			GateState gate = FmabAttachments.GATE.getOrCreate(target);
			int base = HumanTransmutation.baseAmbition(gate);
			Map<BodyPart, Double> odds = TollChooser.odds(gate.lost(), base);
			MutableComponent line = Component.empty();
			if (odds.isEmpty()) {
				line.append(Component.translatable("command.fmab.ambition.body"));
			}
			boolean first = true;
			for (Map.Entry<BodyPart, Double> e : odds.entrySet()) {
				if (!first) {
					line.append(", ");
				}
				first = false;
				line.append(Component.translatable("command.fmab.ambition.part",
						Component.translatable("command.fmab.ambition.part." + e.getKey().serializedName()),
						Math.round(e.getValue() * 100)));
			}
			source.sendSuccess(() -> Component.translatable("command.fmab.ambition", target.getDisplayName(),
					gate.openings(), base, HumanTransmutation.MAX_OPENINGS_WEIGHT, line), false);
		}
		return targets.size();
	}

	private static AlchemistData data(ServerPlayer player) {
		return FmabAttachments.ALCHEMIST.getOrCreate(player);
	}

	private static void update(ServerPlayer player, AlchemistData data) {
		FmabAttachments.ALCHEMIST.set(player, data);
	}
}
