package com.ajustor.fmab.gametest;

import com.ajustor.fmab.FmabConfig;
import com.ajustor.fmab.client.Cinematics;
import com.ajustor.fmab.client.render.PromisedSky;
import com.ajustor.fmab.entity.GateHandEntity;
import com.ajustor.fmab.entity.ImmortalSoldierEntity;
import com.ajustor.fmab.network.CinematicPayload;
import com.ajustor.fmab.promised.NationalCircle;
import com.ajustor.fmab.promised.PromisedAwakening;
import com.ajustor.fmab.stone.Eclipse;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;

import java.util.UUID;

import static com.ajustor.fmab.gametest.GametestAsserts.check;

/**
 * Le premier éveil du cercle national : à l'éclipse, quand Père a ses sacrifices, la grande cinématique
 * (le regard monte vers l'éclipse, l'œil s'y ouvre, des bras noirs sortent de terre tout autour), puis,
 * aux éclipses suivantes, le titre seul. Les soldats immortels attendent la fin. Tant que dure l'éclipse,
 * l'œil reste ouvert dans le ciel devant la lune et des bras sortent de terre. Quatre captures : l'œil,
 * les bras, le titre, le ciel du Jour promis. Lancer avec {@code ./gradlew :fabric:26.2:runClientGameTest -PfmabGametest=promised_awakening}.
 */
public class PromisedAwakeningScenes implements FabricClientGameTest {
	private static final long ECLIPSE = 7 * 24000L + 5000;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!RenderShowcase.selected("promised_awakening")) {
			return;
		}
		// Sans le son : la scène tourne aussi sur la machine de l'auteur (options.txt est réécrit à chaque sortie).
		context.runOnClient(mc -> mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(0.0));
		try (TestSingleplayerContext sp = context.worldBuilder()
				.adjustSettings(c -> c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL)).create()) {
			sp.getServer().runCommand("gamerule doDaylightCycle false");
			sp.getServer().runCommand("gamerule doMobSpawning false");
			sp.getServer().runCommand("weather clear");
			sp.getServer().runCommand("time set " + ECLIPSE);
			sp.getConnection().waitForChunksRender();
			context.runOnClient(mc -> {
				RenderShowcase.hideGui(mc, true);
				// Il regarde ailleurs : la cinématique doit tourner son regard vers l'éclipse.
				mc.player.setYRot(90);
				mc.player.setXRot(20);
			});

			// Père a ses sacrifices, l'éclipse commence : le cercle s'éveille pour la première fois.
			boolean started = sp.getServer().computeOnServer(server -> {
				NationalCircle circle = NationalCircle.get(server);
				for (int i = 0; i < FmabConfig.get().promisedDaySacrifices(); i++) {
					circle.sacrifice(UUID.randomUUID());
				}
				Eclipse.announce(server, Eclipse.Announcement.BEGINS);
				return PromisedAwakening.playing();
			});
			check(started, "le premier éveil du cercle devrait lancer la grande cinématique");
			context.waitTicks(2);
			String kind = context.computeOnClient(mc -> Cinematics.kind());
			check(CinematicPayload.PROMISED_AWAKENING.equals(kind), "le client devrait jouer le premier éveil : " + kind);

			context.waitTicks(PromisedAwakening.EYE_OPEN + 15);
			float pitch = context.computeOnClient(mc -> mc.player.getXRot());
			float yaw = context.computeOnClient(mc -> net.minecraft.util.Mth.wrapDegrees(mc.player.getYRot()));
			check(pitch < -65, "le regard devrait être monté vers l'éclipse : " + pitch);
			check(Math.abs(yaw + 90) < 5, "le regard devrait être tourné vers l'est : " + yaw);
			context.takeScreenshot("promised_awakening_1_eye");

			context.waitTicks(PromisedAwakening.HANDS + 45 - (PromisedAwakening.EYE_OPEN + 17));
			int hands = sp.getServer().computeOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
				return p.level().getEntitiesOfClass(GateHandEntity.class, new AABB(p.blockPosition()).inflate(20)).size();
			});
			check(hands >= 3 * 7, "des bras noirs devraient sortir de terre tout autour : " + hands);
			float lowered = context.computeOnClient(mc -> mc.player.getXRot());
			check(lowered > -20, "le regard devrait être redescendu vers les bras : " + lowered);
			context.takeScreenshot("promised_awakening_2_hands");

			context.waitTicks(PromisedAwakening.FLASH + 35 - (PromisedAwakening.HANDS + 47));
			context.takeScreenshot("promised_awakening_3_title");
			int soldiers = soldiers(sp);
			check(soldiers == 0, "les soldats immortels devraient attendre la fin de la cinématique : " + soldiers);
			int left = sp.getServer().computeOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
				return p.level().getEntitiesOfClass(GateHandEntity.class, new AABB(p.blockPosition()).inflate(20)).size();
			});
			check(left == 0, "les bras devraient être repartis sous terre à l'éclair : " + left);

			context.waitTicks(PromisedAwakening.LENGTH - (PromisedAwakening.FLASH + 35) + 20);
			check(!sp.getServer().computeOnServer(server -> PromisedAwakening.playing()), "la cinématique devrait être finie");

			// Le reste de l'éclipse : l'œil reste ouvert devant la lune, les bras sortent toujours de terre.
			context.waitTicks(45);
			check(context.computeOnClient(mc -> PromisedSky.active()), "le client devrait savoir que le Jour promis a lieu");
			check(context.computeOnClient(mc -> PromisedSky.openness(0)) == 1, "l'œil devrait rester grand ouvert");
			int haunting = hands(sp);
			check(haunting > 0, "des bras devraient sortir de terre tant que dure l'éclipse : " + haunting);
			context.runOnClient(mc -> {
				mc.player.setYRot(-90);
				mc.player.setXRot(-45);
			});
			context.waitTicks(5);
			context.takeScreenshot("promised_awakening_4_sky");

			// Plus tard dans l'éclipse, la lune a passé le zénith : l'œil l'a suivie, à l'ouest.
			long late = ECLIPSE + 2500;
			sp.getServer().runCommand("time set " + late);
			float angle = PromisedAwakening.eclipseAngle(late);
			check(angle > 100, "à la fin de l'éclipse, la lune devrait avoir passé le zénith : " + angle);
			float[] look = PromisedAwakening.lookAt(angle);
			context.runOnClient(mc -> {
				mc.player.setYRot(look[0]);
				mc.player.yRotO = look[0];
				mc.player.setXRot(look[1]);
				mc.player.xRotO = look[1];
			});
			context.waitTicks(20);
			check(context.computeOnClient(mc -> PromisedSky.active()), "le Jour promis dure toute l'éclipse");
			context.takeScreenshot("promised_awakening_5_late");

			// L'éclipse suivante : le titre seul.
			boolean again = sp.getServer().computeOnServer(server -> {
				Eclipse.announce(server, Eclipse.Announcement.BEGINS);
				return PromisedAwakening.playing();
			});
			check(!again, "aux éveils suivants, plus de grande cinématique");
			context.waitTicks(2);
			String next = context.computeOnClient(mc -> Cinematics.kind());
			check(CinematicPayload.PROMISED_DAY.equals(next), "aux éveils suivants, le titre seul : " + next);

			// L'éclipse finie, l'œil se ferme et les bras ne reviennent plus.
			sp.getServer().runCommand("time set " + (ECLIPSE + 3500));
			context.waitTicks(45);
			check(!context.computeOnClient(mc -> PromisedSky.active()), "l'éclipse finie, plus de Jour promis");
			check(context.computeOnClient(mc -> PromisedSky.openness(0)) == 0, "l'éclipse finie, l'œil se ferme");

			// La commande la rejoue quand on veut.
			sp.getServer().runCommand("fmab cinematic promised_day");
			check(sp.getServer().computeOnServer(server -> PromisedAwakening.playing()), "la commande devrait la rejouer");
			context.runOnClient(mc -> {
				Cinematics.stop();
				RenderShowcase.hideGui(mc, false);
			});
		}
	}

	private static int hands(TestSingleplayerContext sp) {
		return sp.getServer().computeOnServer(server -> {
			ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
			return p.level().getEntitiesOfClass(GateHandEntity.class, new AABB(p.blockPosition()).inflate(30)).size();
		});
	}

	private static int soldiers(TestSingleplayerContext sp) {
		return sp.getServer().computeOnServer(server -> {
			ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
			return p.level().getEntitiesOfClass(ImmortalSoldierEntity.class, new AABB(p.blockPosition()).inflate(40))
					.size();
		});
	}
}
