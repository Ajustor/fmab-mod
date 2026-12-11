package com.ajustor.fmab.gametest;

import com.ajustor.fmab.alchemy.drawing.Drawing;
import com.ajustor.fmab.alchemy.drawing.SimpleCircles;
import com.ajustor.fmab.alchemy.glyph.Glyph;
import com.ajustor.fmab.alchemy.glyph.Rank;
import com.ajustor.fmab.data.AlchemistData;
import com.ajustor.fmab.data.Automail;
import com.ajustor.fmab.data.GateState;
import com.ajustor.fmab.gate.Automails;
import com.ajustor.fmab.gate.BodyPart;
import com.ajustor.fmab.data.Gloves;
import com.ajustor.fmab.data.Notebooks;
import com.ajustor.fmab.data.TransmutationPose;
import com.ajustor.fmab.entity.DischargeEntity;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.registry.FmabComponents;
import com.ajustor.fmab.registry.FmabItems;
import com.ajustor.fmab.transmutation.AlchemyRules;
import com.ajustor.fmab.transmutation.Concentration;
import com.ajustor.fmab.transmutation.GloveCasting;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

import static com.ajustor.fmab.gametest.GametestAsserts.check;

/**
 * Une Pierre vivante transmute sans geste, les mains dans les poches comme Hohenheim : ni claquement,
 * ni mains libres, ni bras en état.
 *
 * <p>Face au ciel : mains jointes, le cercle du carnet agit au sol, sous les pieds, comme les paumes
 * d'Edward : une bourrasque, un cercle de terre aussi. En l'air, un cercle de terre, qui puise dans
 * la matière, n'a plus de sol où agir. Un cercle tracé aux pieds passe avant celui du carnet : les
 * mains jointes l'activent sans le toucher. Les gants de Mustang
 * claquent et lancent leur cercle d'air dans le vide. Lancer avec
 * {@code ./gradlew :fabric:26.2:runClientGameTest -PfmabGametest=clap_air}.
 */
public class ClapAirScenes implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!RenderShowcase.selected("clap_air")) {
			return;
		}
		try (TestSingleplayerContext sp = context.worldBuilder()
				.adjustSettings(c -> c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL)).create()) {
			sp.getServer().runCommand("weather clear");
			// Le regard droit vers le ciel : aucune surface à portée.
			sp.getServer().runCommand("tp @p 0.5 -60 0.5 0 -90");
			sp.getConnection().waitForChunksRender();
			context.waitTicks(5);

			String air = sp.getServer().computeOnServer(server -> clap(server.getPlayerList().getPlayers().getFirst(),
					"fmab:air", "fmab:projeter"));
			check(air.equals("STILL"), "un cercle d'air devrait agir sans geste, face au ciel : " + air);
			context.waitTicks(20);

			String earth = sp.getServer().computeOnServer(server -> clap(server.getPlayerList().getPlayers().getFirst(),
					"fmab:terre", "fmab:fixer"));
			check(earth.equals("STILL"), "debout, un cercle de terre devrait agir au sol, sous les pieds : " + earth);
			context.waitTicks(20);

			// Les mains prises et les deux bras perdus : une Pierre vivante n'en a pas besoin.
			String pockets = sp.getServer().computeOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
				FmabAttachments.GATE.set(p, GateState.NONE.pay(BodyPart.LEFT_ARM).pay(BodyPart.RIGHT_ARM));
				String done = clap(p, "fmab:terre", "fmab:fixer", new ItemStack(Items.DIRT), new ItemStack(Items.TORCH));
				FmabAttachments.GATE.set(p, GateState.NONE);
				return done;
			});
			check(pockets.equals("STILL"), "les mains prises et sans bras, la Pierre vivante devrait transmuter : " + pockets);
			context.waitTicks(20);

			// En l'air, loin du sol : la terre n'a plus où puiser.
			String aloft = sp.getServer().computeOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
				p.teleportTo(0.5, -40, 0.5);
				return clap(p, "fmab:terre", "fmab:fixer");
			});
			check(aloft.equals("NONE"), "en l'air, un cercle de terre devrait réclamer un sol : " + aloft);
			sp.getServer().runCommand("tp @p 0.5 -60 0.5 0 -90");
			context.waitTicks(20);

			// Un cercle tracé à côté des pieds : les mains jointes l'activent, lui et pas celui du carnet.
			net.minecraft.core.BlockPos drawn = new net.minecraft.core.BlockPos(1, -60, 0);
			boolean struck = sp.getServer().computeOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
				net.minecraft.server.level.ServerLevel level = p.level();
				level.setBlockAndUpdate(drawn, ((com.ajustor.fmab.block.TransmutationCircleBlock) com.ajustor.fmab.registry.FmabBlocks.TRANSMUTATION_CIRCLE)
						.stateFor(net.minecraft.core.Direction.UP, net.minecraft.core.Direction.SOUTH,
								com.ajustor.fmab.block.CircleMedium.CHALK));
				if (level.getBlockEntity(drawn) instanceof com.ajustor.fmab.block.TransmutationCircleBlockEntity be) {
					be.setDrawing(circle(p, "fmab:air", "fmab:projeter"));
				}
				clap(p, "fmab:terre", "fmab:fixer");
				return !level.getEntitiesOfClass(com.ajustor.fmab.entity.DischargeEntity.class,
						new net.minecraft.world.phys.AABB(drawn).inflate(0.1)).isEmpty();
			});
			check(struck, "les mains jointes devraient activer le cercle tracé aux pieds");
			sp.getServer().runCommand("setblock 1 -60 0 air");

			// Les gants de Mustang, face au ciel : le claquement enflamme l'air même, et un cercle de vent
			// brodé part dans le vide.
			context.waitTicks(20);
			float snapped = sp.getServer().computeOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
				FmabAttachments.GLOVES.set(p, Gloves.NONE.with(false, new ItemStack(FmabItems.SPARK_GLOVES)));
				Concentration.set(p, Concentration.max(p));
				GloveCasting.cast(p, false);
				return Concentration.max(p) - Concentration.of(p);
			});
			check(snapped > 0, "le claquement de Mustang devrait partir face au ciel");
			context.waitTicks(20);
			int worn = sp.getServer().computeOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
				ItemStack glove = new ItemStack(FmabItems.SPARK_GLOVES);
				glove.set(FmabComponents.GLOVE_CIRCLE, circle(p, "fmab:air", "fmab:projeter"));
				FmabAttachments.GLOVES.set(p, Gloves.NONE.with(false, glove));
				Concentration.set(p, Concentration.max(p));
				GloveCasting.cast(p, false);
				return FmabAttachments.GLOVES.getOrCreate(p).get(false).getDamageValue();
			});
			check(worn > 0, "un cercle d'air brodé sur les gants de Mustang devrait partir face au ciel");

			// Un bras d'automail, face au ciel : Fer et Recomposer, mains jointes, en sort une lame sans
			// surface, comme Ed ; le même claquement la fait rentrer.
			context.waitTicks(20);
			boolean out = sp.getServer().computeOnServer(server -> bladeClap(server.getPlayerList().getPlayers().getFirst()));
			check(out, "la lame-bras devrait sortir de l'automail mains jointes, face au ciel");
			context.waitTicks(20);
			boolean stillOut = sp.getServer().computeOnServer(server -> bladeClap(server.getPlayerList().getPlayers().getFirst()));
			check(!stillOut, "le même claquement devrait faire rentrer la lame");
		}
	}

	/** Joint les mains sur Fer et Recomposer, un bras d'automail à droite ; rend vrai si la lame est sortie. */
	private static boolean bladeClap(ServerPlayer p) {
		p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		FmabAttachments.GLOVES.set(p, Gloves.NONE);
		if (FmabAttachments.AUTOMAIL.getOrCreate(p).get(BodyPart.RIGHT_ARM).isEmpty()) {
			FmabAttachments.GATE.set(p, GateState.NONE.pay(BodyPart.RIGHT_ARM));
			FmabAttachments.AUTOMAIL.set(p, Automail.NONE.with(BodyPart.RIGHT_ARM,
					new ItemStack(FmabItems.IRON_AUTOMAIL_ARM)));
		}
		FmabAttachments.ALCHEMIST.set(p, AlchemistData.NEW.withRank(Rank.ALCHEMIST)
				.learn("fmab:fer").learn("fmab:recomposer").grant("fmab:metal/arm_blade"));
		FmabAttachments.LIVING_STONE.set(p, 50);
		FmabAttachments.POSE.set(p, TransmutationPose.NONE);
		Concentration.set(p, Concentration.max(p));
		Drawing drawing = circle(p, "fmab:fer", "fmab:recomposer");
		Notebooks.add(p, "fmab:fer", drawing);
		GloveCasting.cast(p, true);
		return Automails.bladed(FmabAttachments.AUTOMAIL.getOrCreate(p).get(BodyPart.RIGHT_ARM));
	}

	private static Drawing circle(ServerPlayer p, String element, String action) {
		AlchemyRules rules = AlchemyRules.of(p.level().registryAccess());
		Glyph e = rules.glyph(element).orElseThrow();
		Glyph a = rules.glyph(action).orElseThrow();
		return SimpleCircles.of(e, a, SimpleCircles.sidesFor(e, a));
	}

	/**
	 * Une Pierre vivante transmute ce cercle sans le toucher. Rend NONE si rien n'a agi ; sinon le geste
	 * joué, ou STILL si elle n'a pas bougé.
	 */
	private static String clap(ServerPlayer p, String element, String action) {
		return clap(p, element, action, ItemStack.EMPTY, ItemStack.EMPTY);
	}

	private static String clap(ServerPlayer p, String element, String action, ItemStack main, ItemStack off) {
		p.setItemInHand(InteractionHand.MAIN_HAND, main);
		p.setItemInHand(InteractionHand.OFF_HAND, off);
		// Une Pierre vivante joint les mains sans avoir vu la Porte : le rang d'Initié déclencherait des
		// progrès qui mettent la partie en pause.
		FmabAttachments.ALCHEMIST.set(p, AlchemistData.NEW.withRank(Rank.ALCHEMIST));
		FmabAttachments.LIVING_STONE.set(p, 50);
		FmabAttachments.POSE.set(p, TransmutationPose.NONE);
		Concentration.set(p, Concentration.max(p));
		Drawing drawing = circle(p, element, action);
		Notebooks.add(p, element, drawing);
		check(Notebooks.selected(p).equals(drawing), "le cercle devrait être sélectionné dans le carnet");
		GloveCasting.cast(p, true);
		// Une décharge toute neuve à ses pieds : le cercle a agi.
		boolean acted = !p.level().getEntitiesOfClass(DischargeEntity.class, new AABB(p.blockPosition()).inflate(2),
				d -> d.tickCount == 0).isEmpty();
		if (!acted) {
			return "NONE";
		}
		TransmutationPose pose = FmabAttachments.POSE.get(p);
		return pose == null || !pose.active(p.level().getGameTime()) ? "STILL" : pose.kind().name();
	}
}
