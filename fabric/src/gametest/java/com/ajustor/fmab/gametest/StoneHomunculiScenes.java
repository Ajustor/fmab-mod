package com.ajustor.fmab.gametest;

import com.ajustor.fmab.entity.HomunculusEntity;
import com.ajustor.fmab.homunculus.FallenHomunculi;
import com.ajustor.fmab.homunculus.HomunculusCreation;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.registry.FmabEntities;
import com.ajustor.fmab.stone.LivingStone;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Zombie;

import java.util.UUID;
import java.util.function.Function;

import static com.ajustor.fmab.gametest.GametestAsserts.check;

/**
 * Une Pierre vivante crée un homonculus : il lui coûte cent âmes, la sert, ne s'en prend pas à elle et la
 * défend. Un homonculus envoyé rallier un joueur le gagne à la cause de son maître d'un clic ; envoyé le
 * traquer, il fond sur lui, même rallié. Un homonculus créé qui meurt ne ferme pas son péché au monde.
 * Lancer avec {@code ./gradlew :fabric:26.2:runClientGameTest -PfmabGametest=stone_homunculi}.
 */
public class StoneHomunculiScenes implements FabricClientGameTest {
	private static final int Y = -60;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!RenderShowcase.selected("stone_homunculi")) {
			return;
		}
		try (TestSingleplayerContext sp = context.worldBuilder()
				.adjustSettings(c -> c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL)).create()) {
			sp.getServer().runCommand("difficulty normal");
			sp.getServer().runCommand("gamerule doMobSpawning false");
			sp.getServer().runCommand("tp @p 0.5 %d 0.5 0 0".formatted(Y));
			sp.getConnection().waitForChunksRender();

			// Le rituel : cent âmes, et Wrath naît au service de la Pierre vivante.
			HomunculusEntity[] born = new HomunculusEntity[1];
			String paid = server(sp, p -> {
				p.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 20 * 600, 4, false, false));
				FmabAttachments.LIVING_STONE.set(p, 300);
				born[0] = HomunculusCreation.create(p, p.blockPosition().offset(3, 0, 0), "wrath");
				return born[0] == null ? "rien" : LivingStone.souls(p) + " " + born[0].master().map(p.getUUID()::equals).orElse(false);
			});
			check(paid.equals("200 true"), "cent âmes payées, et il la sert (âmes maître) : " + paid);
			HomunculusEntity wrath = born[0];

			context.waitTicks(40);
			check(server(sp, p -> wrath.getTarget() != p), "il ne s'en prend pas à son maître");

			// Un zombie frappe son maître : il le défend.
			Zombie zombie = server(sp, p -> {
				Zombie z = EntityTypes.ZOMBIE.create(p.level(), EntitySpawnReason.COMMAND);
				z.snapTo(p.getX() - 4, p.getY(), p.getZ(), 0, 0);
				p.level().addFreshEntity(z);
				p.hurtServer(p.level(), p.damageSources().mobAttack(z), 1);
				return z;
			});
			check(waitFor(context, sp, p -> wrath.getTarget() == zombie || !zombie.isAlive()),
					"il devrait défendre son maître contre le zombie");

			// Un homonculus d'une autre Pierre vivante (absente) vient rallier le joueur : un clic, c'est oui.
			UUID other = UUID.randomUUID();
			HomunculusEntity lust = server(sp, p -> {
				zombie.discard();
				HomunculusEntity h = FmabEntities.LUST.create(p.level(), EntitySpawnReason.COMMAND);
				h.snapTo(p.getX() + 20, p.getY(), p.getZ(), 0, 0);
				h.serve(other);
				p.level().addFreshEntity(h);
				h.send(HomunculusEntity.Mission.RALLY, p);
				return h;
			});
			check(server(sp, p -> lust.distanceTo(p) < 6), "il paraît près du joueur à rallier");
			String rallied = server(sp, p -> {
				p.interactOn(lust, InteractionHand.MAIN_HAND, lust.position());
				return other.equals(FmabAttachments.CAUSE.get(p)) + " " + lust.mission();
			});
			check(rallied.equals("true NONE"), "un clic, et il a rallié la cause (cause mission) : " + rallied);
			context.waitTicks(40);
			check(server(sp, p -> lust.getTarget() != p), "rallié, il est épargné");

			// Envoyé le traquer, il fond sur lui, même rallié.
			server(sp, p -> {
				lust.send(HomunculusEntity.Mission.HUNT, p);
				return null;
			});
			check(waitFor(context, sp, p -> lust.getTarget() == p), "envoyé le traquer, il devrait fondre sur lui");

			// Un homonculus créé meurt : son péché reste ouvert au monde.
			boolean open = server(sp, p -> {
				wrath.takeSouls(Integer.MAX_VALUE);
				wrath.kill(p.level());
				lust.takeSouls(Integer.MAX_VALUE);
				lust.kill(p.level());
				FallenHomunculi fallen = FallenHomunculi.get(p.level().getServer());
				return !fallen.fallen("wrath") && !fallen.fallen("lust");
			});
			check(open, "la mort d'un homonculus créé ne ferme pas son péché aux enfants de Père");
		}
	}

	/** La condition devient-elle vraie dans les trois secondes ? */
	private static boolean waitFor(ClientGameTestContext context, TestSingleplayerContext sp,
			Function<ServerPlayer, Boolean> condition) {
		for (int tick = 0; tick < 60; tick++) {
			if (server(sp, condition)) {
				return true;
			}
			context.waitTick();
		}
		return false;
	}

	private static <T> T server(TestSingleplayerContext sp, Function<ServerPlayer, T> action) {
		return sp.getServer().computeOnServer(server -> action.apply(server.getPlayerList().getPlayers().getFirst()));
	}
}
