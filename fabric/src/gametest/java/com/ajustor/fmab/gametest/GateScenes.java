package com.ajustor.fmab.gametest;

import com.ajustor.fmab.alchemy.ForbiddenCircles;
import com.ajustor.fmab.alchemy.glyph.Glyph;
import com.ajustor.fmab.alchemy.glyph.Rank;
import com.ajustor.fmab.block.CircleMedium;
import com.ajustor.fmab.block.CircleSize;
import com.ajustor.fmab.block.TransmutationCircleBlock;
import com.ajustor.fmab.block.TransmutationCircleBlockEntity;
import com.ajustor.fmab.data.AlchemistData;
import com.ajustor.fmab.data.GateState;
import com.ajustor.fmab.gate.BodyPart;
import com.ajustor.fmab.gate.GateOfTruth;
import com.ajustor.fmab.gate.SoulArmor;
import com.ajustor.fmab.client.screen.TruthScreen;
import com.ajustor.fmab.network.TruthChoicePayload;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.registry.FmabBlocks;
import com.ajustor.fmab.transmutation.AlchemyRules;
import com.ajustor.fmab.transmutation.Concentration;
import com.ajustor.fmab.transmutation.Transmutation;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;

import static com.ajustor.fmab.gametest.GametestAsserts.check;

/**
 * Une visite de la Porte, du début à la fin, sans Pierre : les bras jaillissent du cercle et
 * l'aspirent, la Vérité l'accueille, la Porte s'ouvre et ses bras viennent le chercher, le savoir
 * déferle (et l'alchimiste comprend alors tous les glyphes), la Vérité prend son péage, le réveil.
 * Chaque moment est capturé.
 */
public class GateScenes implements FabricClientGameTest {
	private static final BlockPos CIRCLE = new BlockPos(0, -60, 3);
	private static final Map<Item, Integer> BODY = Map.of(Items.WATER_BUCKET, 1, Items.COAL, 8, Items.BONE_MEAL, 4,
			Items.GLOWSTONE_DUST, 2, Items.GUNPOWDER, 2, Items.IRON_NUGGET, 1, Items.QUARTZ, 1);
	/** Les instants de la visite (en ticks depuis l'arrivée) qu'on capture, et leur nom. */
	private static final Object[][] MOMENTS = {
			{20, "01_arrival"}, {120, "02_presentation"}, {194, "03_gate_opens"}, {207, "04_arms_reach"},
			{226, "05_arms_hold"}, {262, "06_knowledge_eye"}, {277, "06b_knowledge_dive"}, {290, "07_knowledge_torrent"},
			{310, "08_knowledge_flood"}, {336, "09_toll"}, {358, "09b_gate_closed"}};

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!RenderShowcase.selected("gate")) {
			return;
		}
		try (TestSingleplayerContext sp = context.worldBuilder()
				.adjustSettings(c -> c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL)).create()) {
			sp.getServer().runCommand("time set 6000");
			sp.getServer().runCommand("weather clear");
			sp.getServer().runCommand("difficulty peaceful");
			sp.getServer().runCommand("tp @p 0.5 -60 -0.5 0 35");
			sp.getConnection().waitForChunksRender();
			// Le cercle doit être compris pour réagir : on connaît tout, le temps de l'activer.
			server(sp, (level, p) -> {
				AlchemistData data = FmabAttachments.ALCHEMIST.getOrCreate(p).withRank(Rank.GATE);
				for (Glyph g : AlchemyRules.of(level.registryAccess()).glyphs()) {
					data = data.learn(g.id());
				}
				FmabAttachments.ALCHEMIST.set(p, data);
				Concentration.set(p, Concentration.max(p));
				p.getInventory().clearContent();
				return null;
			});
			context.runOnClient(mc -> {
				RenderShowcase.hideGui(mc, true);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
			});

			// 0. Un Alchimiste qui comprend tout n'a pas le rang de ce cercle : il rebondirait, mais il a
			// ses chances, minces. Un Alchimiste d'État le tient.
			double[] chances = server(sp, (level, p) -> {
				AlchemyRules rules = AlchemyRules.of(level.registryAccess());
				AlchemistData me = FmabAttachments.ALCHEMIST.getOrCreate(p);
				double[] out = new double[2];
				for (Rank rank : new Rank[]{Rank.ALCHEMIST, Rank.STATE}) {
					AlchemistData at = me.withRank(rank);
					var a = rules.analyze(ForbiddenCircles.HUMAN_TRANSMUTATION, at);
					out[rank == Rank.ALCHEMIST ? 0 : 1] = a.outcome() == com.ajustor.fmab.alchemy.rules.Analysis.Outcome.WORKS
							? 1 : rules.overRankChance(ForbiddenCircles.HUMAN_TRANSMUTATION, at, a);
				}
				return out;
			});
			System.out.println("[fmab-gametest] transmutation humaine : Alchimiste " + Math.round(chances[0] * 100)
					+ " %, Alchimiste d'État " + Math.round(chances[1] * 100) + " %");
			check(chances[0] > 0 && chances[0] < 0.5,
					"un Alchimiste devrait avoir une mince chance de tenir le cercle : " + chances[0]);
			check(chances[1] == 1, "un Alchimiste d'État devrait le tenir : " + chances[1]);

			// 1. Le cercle s'active : les bras jaillissent du sol et l'aspirent. Les ingrédients sont dans
			// le sac, comme chez qui les a jetés puis ramassés en marchant sur son cercle.
			server(sp, (level, p) -> {
				BODY.forEach((item, count) -> p.getInventory().add(new ItemStack(item, count)));
				return null;
			});
			cast(context, sp);
			for (int i = 0; i < 100 && !server(sp, (level, p) ->
					FmabAttachments.GATE.getOrCreate(p).visit().isPresent()); i++) {
				context.waitTick();
			}
			check(server(sp, (level, p) -> FmabAttachments.GATE.getOrCreate(p).visit().isPresent()),
					"le cercle devrait happer l'alchimiste");
			check(server(sp, (level, p) -> !FmabAttachments.GATE.getOrCreate(p).visit().get().severe()),
					"un corps complet dans le sac ne devrait pas coûter le corps entier");
			check(server(sp, (level, p) -> !p.getInventory().contains(new ItemStack(Items.COAL))),
					"les ingrédients du sac devraient être consommés");
			// Pendant l'aspiration, il oublie tout : c'est la Porte qui doit tout lui apprendre.
			server(sp, (level, p) -> {
				FmabAttachments.ALCHEMIST.set(p, FmabAttachments.ALCHEMIST.getOrCreate(p).forgetAll());
				return null;
			});
			context.waitTicks(15);
			context.takeScreenshot("gate_00a_pull_hands");
			context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			context.waitTicks(10);
			context.takeScreenshot("gate_00b_pull_hands_behind");
			context.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			context.waitTicks(18);
			context.takeScreenshot("gate_00c_pull_dark");

			// 2. La visite, instant par instant.
			context.waitFor(mc -> mc.player != null && mc.player.level().dimension() == GateOfTruth.WHITE_SPACE,
					20 * 10);
			for (Object[] moment : MOMENTS) {
				int at = (Integer) moment[0];
				while (visitTicks(sp) < at) {
					context.waitTick();
				}
				String name = (String) moment[1];
				context.takeScreenshot("gate_" + name);
				if (name.equals("05_arms_hold")) {
					// De dos, pour voir les bras le tenir.
					context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
					context.waitTicks(2);
					context.takeScreenshot("gate_05b_arms_hold_behind");
					context.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
				}
				if (name.equals("09b_gate_closed")) {
					// De haut et de côté : la Porte refermée, et plus rien derrière elle.
					context.runOnClient(mc -> {
						mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
						mc.player.setXRot(35);
						mc.player.setYRot(mc.player.getYRot() + 60);
					});
					context.waitTicks(2);
					context.takeScreenshot("gate_09c_gate_closed_side");
					context.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
				}
				if (name.equals("08_knowledge_flood")) {
					int total = server(sp, (level, p) -> AlchemyRules.of(level.registryAccess()).glyphs().size());
					int known = server(sp, (level, p) -> FmabAttachments.ALCHEMIST.getOrCreate(p).known().size());
					check(known == total, "le savoir de la Porte devrait apprendre tous les glyphes : " + known + "/" + total);
				}
			}

			// 3. Le réveil sur le cercle.
			context.waitFor(mc -> mc.player != null && mc.player.level().dimension() != GateOfTruth.WHITE_SPACE,
					20 * 30);
			context.waitTicks(20);
			check(server(sp, (level, p) -> FmabAttachments.GATE.getOrCreate(p).visit().isEmpty()),
					"la visite devrait être terminée");
			context.takeScreenshot("gate_10_back_home");

			// 3b. Il revient : la Porte déjà ouverte, la Vérité demande s'il faut la rouvrir. Il reste
			// chez lui, y pose un bloc, puis demande à rentrer : rien n'est pris.
			stays(context, sp);

			// 4. Une âme en armure, qui n'a plus que son sceau à donner, rouvre la Porte : la Vérité
			// l'arrache, mais l'âme revient dans sa propre armure, cabossée, sans avoir rien laissé
			// derrière elle.
			soulReturns(context, sp);
		}
	}

	private static void soulReturns(ClientGameTestContext context, TestSingleplayerContext sp) {
		server(sp, (level, p) -> {
			GateState everything = GateState.NONE;
			for (BodyPart part : BodyPart.values()) {
				everything = everything.pay(part);
			}
			FmabAttachments.GATE.set(p, everything);
			SoulArmor.bindFirstTime(p);
			Concentration.set(p, Concentration.max(p));
			return null;
		});
		check(server(sp, (level, p) -> FmabAttachments.GATE.getOrCreate(p).inArmor()),
				"l'alchimiste devrait être une âme dans son armure");
		body(context, sp);
		cast(context, sp);
		context.waitFor(mc -> mc.player != null && mc.player.level().dimension() == GateOfTruth.WHITE_SPACE, 20 * 15);
		// La Porte déjà ouverte : la Vérité demande, il la rouvre.
		waitForQuestion(context, sp);
		answer(sp, TruthChoicePayload.REOPEN);
		context.waitFor(mc -> mc.player != null && mc.player.level().dimension() != GateOfTruth.WHITE_SPACE, 20 * 40);
		context.waitTicks(20);
		check(server(sp, (level, p) -> FmabAttachments.GATE.getOrCreate(p).visit().isEmpty()),
				"la seconde visite devrait être terminée");
		check(server(sp, (level, p) -> FmabAttachments.GATE.getOrCreate(p).openings() == BodyPart.values().length + 1),
				"la Vérité devrait avoir pris le sceau (une ouverture de plus)");
		check(server(sp, (level, p) -> FmabAttachments.GATE.getOrCreate(p).inArmor()),
				"l'âme devrait revenir dans son armure, sans errer devant la Porte");
		check(server(sp, (level, p) -> SoulArmor.sealIntact(p)), "le sceau devrait être retracé dans le plastron");
		check(server(sp, (level, p) -> {
			ItemStack chest = p.getItemBySlot(EquipmentSlot.CHEST);
			return chest.getDamageValue() >= chest.getMaxDamage() / 2;
		}), "le plastron devrait revenir cabossé");
		context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		context.waitTicks(5);
		context.takeScreenshot("gate_11_soul_back_in_armor");
	}

	/**
	 * Une seconde visite : la Vérité pose la question et la visite l'attend. Il reste dans l'Espace
	 * blanc, qui ne le rejette plus, y construit, puis rentre sur son cercle sans rien payer.
	 */
	private static void stays(ClientGameTestContext context, TestSingleplayerContext sp) {
		int openings = server(sp, (level, p) -> FmabAttachments.GATE.getOrCreate(p).openings());
		check(openings == 1, "la Porte devrait avoir été ouverte une fois : " + openings);
		server(sp, (level, p) -> {
			Concentration.set(p, Concentration.max(p));
			return null;
		});
		body(context, sp);
		cast(context, sp);
		context.waitFor(mc -> mc.player != null && mc.player.level().dimension() == GateOfTruth.WHITE_SPACE, 20 * 15);
		waitForQuestion(context, sp);
		context.waitFor(mc -> mc.gui.screen() instanceof TruthScreen, 20 * 5);
		context.takeScreenshot("gate_10b_reopen_question");
		context.setScreen(() -> null);
		context.waitTicks(40);
		check(visitTicks(sp) == GateOfTruth.QUESTION, "la visite devrait attendre la réponse : " + visitTicks(sp));

		answer(sp, TruthChoicePayload.STAY);
		check(server(sp, (level, p) -> FmabAttachments.GATE.getOrCreate(p).visit().map(GateState.Visit::staying)
				.orElse(false)), "il devrait rester dans l'Espace blanc");
		BlockPos chest = server(sp, (level, p) -> {
			BlockPos at = p.blockPosition().east(2);
			level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
			return at;
		});
		context.waitTicks(100);
		check(server(sp, (level, p) -> level.dimension() == GateOfTruth.WHITE_SPACE),
				"l'Espace blanc ne devrait plus le renvoyer");
		check(server(sp, (level, p) -> level.getBlockState(chest).is(Blocks.CHEST)),
				"ce qu'il pose chez lui devrait rester");
		context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.waitTicks(5);
		context.takeScreenshot("gate_10c_staying");
		context.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));

		answer(sp, TruthChoicePayload.LEAVE);
		context.waitFor(mc -> mc.player != null && mc.player.level().dimension() != GateOfTruth.WHITE_SPACE, 20 * 10);
		context.waitTicks(10);
		check(server(sp, (level, p) -> FmabAttachments.GATE.getOrCreate(p).visit().isEmpty()),
				"la visite devrait être terminée");
		check(server(sp, (level, p) -> FmabAttachments.GATE.getOrCreate(p).openings()) == 1,
				"rentrer sans rouvrir ne devrait pas compter d'ouverture");
		context.takeScreenshot("gate_10d_back_without_toll");
	}

	private static void waitForQuestion(ClientGameTestContext context, TestSingleplayerContext sp) {
		for (int i = 0; i < 20 * 20 && visitTicks(sp) < GateOfTruth.QUESTION; i++) {
			context.waitTick();
		}
		check(visitTicks(sp) == GateOfTruth.QUESTION, "la Vérité devrait poser sa question : " + visitTicks(sp));
	}

	private static void answer(TestSingleplayerContext sp, String choice) {
		server(sp, (level, p) -> {
			GateOfTruth.answer(p, choice);
			return null;
		});
	}

	/** Où en est la visite : -1 tant qu'il n'est pas devant sa Porte. */
	private static int visitTicks(TestSingleplayerContext sp) {
		return server(sp, (level, p) -> FmabAttachments.GATE.getOrCreate(p).visit()
				.map(GateState.Visit::ticks).orElse(Integer.MAX_VALUE));
	}

	@FunctionalInterface
	private interface OnServer<T> {
		T run(ServerLevel level, ServerPlayer player);
	}

	private static <T> T server(TestSingleplayerContext sp, OnServer<T> action) {
		return sp.getServer().computeOnServer(server -> {
			ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
			return action.run(player.level(), player);
		});
	}

	/** Les ingrédients d'un corps, posés sur le cercle. */
	private static void body(ClientGameTestContext context, TestSingleplayerContext sp) {
		server(sp, (level, p) -> {
			BODY.forEach((item, count) -> {
				ItemEntity e = new ItemEntity(level, CIRCLE.getX() + 0.5, CIRCLE.getY() + 0.1, CIRCLE.getZ() + 0.5,
						new ItemStack(item, count));
				e.setDeltaMovement(0, 0, 0);
				e.setNeverPickUp();
				level.addFreshEntity(e);
			});
			return null;
		});
		context.waitTicks(5);
	}

	/** Le cercle de la transmutation humaine, tracé et activé paume posée. */
	private static void cast(ClientGameTestContext context, TestSingleplayerContext sp) {
		server(sp, (level, p) -> {
			BlockState state = ((TransmutationCircleBlock) FmabBlocks.TRANSMUTATION_CIRCLE)
					.stateFor(Direction.UP, Direction.SOUTH, CircleMedium.CHALK);
			level.setBlockAndUpdate(CIRCLE, state);
			if (level.getBlockEntity(CIRCLE) instanceof TransmutationCircleBlockEntity be) {
				be.setDrawing(ForbiddenCircles.HUMAN_TRANSMUTATION);
			}
			return Transmutation.activate(level, CIRCLE, state, ForbiddenCircles.HUMAN_TRANSMUTATION, p,
					CircleSize.NORMAL);
		});
		sp.getConnection().waitForClientboundPackets();
	}
}
