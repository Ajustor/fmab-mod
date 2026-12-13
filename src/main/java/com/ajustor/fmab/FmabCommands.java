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
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import com.ajustor.fmab.promised.PromisedAwakening;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import com.ajustor.fmab.transmutation.Recomposition;
import java.util.HashSet;
import java.util.List;
import java.util.function.Predicate;
import com.ajustor.fmab.data.GateState;
import com.ajustor.fmab.gate.BodyPart;
import com.ajustor.fmab.gate.HumanTransmutation;
import com.ajustor.fmab.gate.TollChooser;
import net.minecraft.network.chat.MutableComponent;
import java.util.Collection;
import java.util.Map;
import com.ajustor.fmab.gate.Restoration;
import com.ajustor.fmab.item.PhilosopherStoneItem;
import java.util.EnumSet;
import java.util.Set;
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
						// Les âmes d'une Pierre vivante : les voir, en ajouter ou en ôter, ou les fixer (0 : plus une Pierre).
						.then(Commands.literal("souls")
								.then(Commands.argument("targets", EntityArgument.players())
										.executes(c -> souls(c.getSource(), EntityArgument.getPlayers(c, "targets"), ADD, 0))
										.then(Commands.literal(ADD)
												.then(Commands.argument("amount", IntegerArgumentType.integer())
														.executes(c -> souls(c.getSource(), EntityArgument.getPlayers(c, "targets"),
																ADD, IntegerArgumentType.getInteger(c, "amount")))))
										.then(Commands.literal(SET)
												.then(Commands.argument("amount", IntegerArgumentType.integer(0))
														.executes(c -> souls(c.getSource(), EntityArgument.getPlayers(c, "targets"),
																SET, IntegerArgumentType.getInteger(c, "amount")))))))
						// Oublie la réponse à l'offre de Père et fait venir les homonculus tout de suite.
						// L'ambition qu'on porte devant la Porte : la voir, ou fixer le nombre de Portes ouvertes.
						// Fait comprendre des objets, comme si on les avait défaits : tous ceux qui ont une
						// matière, ceux d'un mod, ou un seul.
						.then(Commands.literal("understand")
								.then(Commands.argument("targets", EntityArgument.players())
										.then(Commands.literal(ALL)
												.executes(c -> understand(c.getSource(), EntityArgument.getPlayers(c, "targets"),
														item -> true)))
										.then(Commands.literal("mod")
												.then(Commands.argument("namespace", StringArgumentType.word())
														.suggests((c, b) -> {
															BuiltInRegistries.ITEM.keySet().stream().map(id -> id.getNamespace())
																	.distinct().sorted().forEach(b::suggest);
															return b.buildFuture();
														})
														.executes(c -> {
															String namespace = StringArgumentType.getString(c, "namespace");
															return understand(c.getSource(), EntityArgument.getPlayers(c, "targets"),
																	item -> BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(namespace));
														})))
										.then(Commands.argument("item", ItemArgument.item(registryAccess))
												.executes(c -> {
													Item one = ItemArgument.getItem(c, "item").item().value();
													return understand(c.getSource(), EntityArgument.getPlayers(c, "targets"),
															item -> item == one);
												}))))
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
						// Rejoue la cinématique du premier éveil du cercle national, pour tous les joueurs.
						.then(Commands.literal("cinematic")
								.then(Commands.literal("promised_day").executes(c -> {
									PromisedAwakening.start(c.getSource().getServer());
									c.getSource().sendSuccess(() -> Component.translatable("command.fmab.cinematic"), true);
									return 1;
								})))
						.then(Commands.literal("offer").executes(c -> {
							ServerPlayer p = c.getSource().getPlayerOrException();
							FmabAttachments.RECRUITMENT.remove(p);
							LivingStone.visit(p);
							c.getSource().sendSuccess(() -> Component.translatable("command.fmab.offer"), false);
							return 1;
						}))
						// Prend à des joueurs un membre, la vue ou les organes, comme la Porte, sans l'ouvrir.
						.then(Commands.literal("amputate")
								.then(Commands.argument("targets", EntityArgument.players())
										.then(Commands.argument("part", StringArgumentType.word())
												.suggests((c, b) -> {
													Arrays.stream(BodyPart.values()).filter(p -> p != BodyPart.BODY)
															.forEach(p -> b.suggest(p.serializedName()));
													return b.buildFuture();
												})
												.executes(c -> amputate(c.getSource(), EntityArgument.getPlayers(c, "targets"),
														StringArgumentType.getString(c, "part"))))))
						// Rend à des joueurs ce que la Vérité (ou une lame) leur a pris : un membre, ou tout.
						.then(Commands.literal("restore")
								.then(Commands.argument("targets", EntityArgument.players())
										.executes(c -> restore(c.getSource(), EntityArgument.getPlayers(c, "targets"), ALL))
										.then(Commands.argument("part", StringArgumentType.word())
												.suggests((c, b) -> {
													b.suggest(ALL);
													Arrays.stream(BodyPart.values()).forEach(p -> b.suggest(p.serializedName()));
													return b.buildFuture();
												})
												.executes(c -> restore(c.getSource(), EntityArgument.getPlayers(c, "targets"),
														StringArgumentType.getString(c, "part"))))))));
	}

	/** Tout ce que la Porte a pris. */
	static final String ALL = "all";
	static final String ADD = "add";
	static final String SET = "set";

	/** Les âmes qu'aura une Pierre vivante : jamais moins de zéro. */
	static int souls(int current, String mode, int amount) {
		return Math.max(0, mode.equals(SET) ? amount : current + amount);
	}

	/** Ce que l'alchimiste comprend, ces objets en plus. */
	static Set<String> understood(Set<String> known, Collection<String> more) {
		Set<String> all = new HashSet<>(known);
		all.addAll(more);
		return Set.copyOf(all);
	}

	/**
	 * Fait comprendre aux joueurs les objets choisis qu'un cercle sait défaire ou recomposer (ceux qui ont
	 * une matière, hors objets du mod), sans un message par objet.
	 *
	 * @return le nombre de joueurs touchés
	 */
	private static int understand(CommandSourceStack source, Collection<ServerPlayer> targets, Predicate<Item> which) {
		ServerLevel level = source.getLevel();
		List<String> ids = BuiltInRegistries.ITEM.stream().filter(which)
				.filter(item -> Recomposition.composition(level, item).isPresent())
				.map(item -> BuiltInRegistries.ITEM.getKey(item).toString()).toList();
		if (ids.isEmpty()) {
			source.sendFailure(Component.translatable("command.fmab.understand.none"));
			return 0;
		}
		for (ServerPlayer target : targets) {
			Set<String> known = FmabAttachments.UNDERSTOOD.getOrCreate(target);
			Set<String> now = understood(known, ids);
			FmabAttachments.UNDERSTOOD.set(target, now);
			int added = now.size() - known.size();
			source.sendSuccess(() -> Component.translatable("command.fmab.understand", target.getDisplayName(),
					added, ids.size()), true);
		}
		return targets.size();
	}

	/**
	 * Donne ou fixe les âmes de Pierres vivantes (sans rien d'autre : ni corps rendu, ni rituel). À zéro,
	 * le joueur n'est plus une Pierre.
	 *
	 * @return le nombre de joueurs touchés
	 */
	private static int souls(CommandSourceStack source, Collection<ServerPlayer> targets, String mode, int amount) {
		for (ServerPlayer target : targets) {
			int souls = souls(LivingStone.souls(target), mode, amount);
			if (souls == 0) {
				FmabAttachments.LIVING_STONE.remove(target);
			} else {
				FmabAttachments.LIVING_STONE.set(target, souls);
			}
			source.sendSuccess(() -> Component.translatable("command.fmab.souls", target.getDisplayName(), souls),
					amount != 0);
		}
		return targets.size();
	}

	/**
	 * Rend une partie du corps, ou tout ({@link #ALL}), comme la Pierre le ferait, sans rien payer :
	 * l'âme quitte son armure, les automails des membres rendus retournent au sac.
	 *
	 * @return le nombre de joueurs à qui quelque chose a été rendu
	 */
	private static int restore(CommandSourceStack source, Collection<ServerPlayer> targets, String part) {
		Set<BodyPart> asked;
		if (part.equals(ALL)) {
			asked = EnumSet.allOf(BodyPart.class);
		} else {
			try {
				asked = EnumSet.of(BodyPart.fromSerializedName(part));
			} catch (IllegalArgumentException e) {
				source.sendFailure(Component.translatable("command.fmab.restore.unknown", part));
				return 0;
			}
		}
		int restored = 0;
		for (ServerPlayer target : targets) {
			GateState gate = FmabAttachments.GATE.getOrCreate(target);
			Set<BodyPart> parts = restorable(gate.lost(), asked);
			if (parts.isEmpty()) {
				source.sendFailure(Component.translatable("command.fmab.restore.nothing", target.getDisplayName()));
				continue;
			}
			PhilosopherStoneItem.restore(target, gate, new Restoration.Plan(parts, 0), false);
			target.sendSystemMessage(Component.translatable("command.fmab.restore.given"));
			source.sendSuccess(() -> Component.translatable("command.fmab.restore.done", target.getDisplayName(),
					parts.size()), true);
			restored++;
		}
		return restored;
	}

	/**
	 * Prend une partie du corps (pas le corps entier : c'est l'affaire de la Porte), comme si la
	 * Vérité l'avait prise, sans compter d'ouverture. Ce que tenait une main prise tombe dans le sac.
	 *
	 * @return le nombre de joueurs amputés
	 */
	private static int amputate(CommandSourceStack source, Collection<ServerPlayer> targets, String part) {
		BodyPart taken;
		try {
			taken = BodyPart.fromSerializedName(part);
		} catch (IllegalArgumentException e) {
			source.sendFailure(Component.translatable("command.fmab.restore.unknown", part));
			return 0;
		}
		if (taken == BodyPart.BODY) {
			source.sendFailure(Component.translatable("command.fmab.amputate.body"));
			return 0;
		}
		int done = 0;
		for (ServerPlayer target : targets) {
			GateState gate = FmabAttachments.GATE.getOrCreate(target);
			if (!amputable(gate, taken)) {
				source.sendFailure(Component.translatable("command.fmab.amputate.cannot", target.getDisplayName()));
				continue;
			}
			FmabAttachments.GATE.set(target, gate.sever(taken));
			com.ajustor.fmab.gate.Tolls.dropFromLostHands(target, FmabAttachments.GATE.getOrCreate(target));
			target.sendSystemMessage(Component.translatable("command.fmab.amputate.taken",
					Component.translatable(taken.translationKey())));
			source.sendSuccess(() -> Component.translatable("command.fmab.amputate.done", target.getDisplayName(),
					Component.translatable(taken.translationKey())), true);
			done++;
		}
		return done;
	}

	/** Une âme en armure n'a plus de chair à prendre ; ce qui est déjà perdu ne se reperd pas. */
	static boolean amputable(GateState gate, BodyPart part) {
		return part != BodyPart.BODY && !gate.soulBound() && !gate.lost(part);
	}

	/** Ce qu'on peut rendre de ce qui est demandé : seulement ce qui a été perdu. */
	static Set<BodyPart> restorable(Set<BodyPart> lost, Set<BodyPart> asked) {
		Set<BodyPart> out = EnumSet.noneOf(BodyPart.class);
		for (BodyPart p : asked) {
			if (lost.contains(p)) {
				out.add(p);
			}
		}
		return out;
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
