package com.ajustor.fmab.gametest;

import com.ajustor.fmab.entity.EnvyEntity;
import com.ajustor.fmab.entity.HomunculusEntity;
import com.ajustor.fmab.entity.LustEntity;
import com.ajustor.fmab.homunculus.FallenHomunculi;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.registry.FmabEntities;
import com.ajustor.fmab.stone.LivingStone;
import com.ajustor.fmab.stone.Recruitment;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.AABB;

import java.util.function.Function;

import static com.ajustor.fmab.gametest.GametestAsserts.check;

/**
 * Un homonculus de Père tué pour de bon ne revient plus, pour personne : celui d'une structure déjà
 * générée s'efface quand il se charge, et les visites ne l'envoient plus. Lancer avec
 * {@code ./gradlew :fabric:26.2:runClientGameTest -PfmabGametest=fallen_homunculi}.
 */
public class FallenHomunculiScenes implements FabricClientGameTest {
	private static final int Y = -60;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!RenderShowcase.selected("fallen_homunculi")) {
			return;
		}
		try (TestSingleplayerContext sp = context.worldBuilder()
				.adjustSettings(c -> c.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
			sp.getServer().runCommand("gamerule doMobSpawning false");
			sp.getServer().runCommand("tp @p 0.5 %d 0.5 0 0".formatted(Y));
			sp.getConnection().waitForChunksRender();

			// Lust tombe pour de bon : sa Pierre vidée, puis le coup de grâce.
			boolean fallen = server(sp, p -> {
				HomunculusEntity lust = spawn(p, FmabEntities.LUST, 6);
				lust.takeSouls(Integer.MAX_VALUE);
				lust.kill(p.level());
				return FallenHomunculi.get(p.level().getServer()).fallen("lust");
			});
			check(fallen, "Lust tuée pour de bon devrait être retenue par le monde");

			// Une autre Lust (celle d'un laboratoire généré avant) se charge : elle s'efface. Gluttony, debout, reste.
			HomunculusEntity again = server(sp, p -> spawn(p, FmabEntities.LUST, 6));
			HomunculusEntity gluttony = server(sp, p -> spawn(p, FmabEntities.GLUTTONY, -6));
			context.waitTicks(25);
			check(server(sp, p -> again.isRemoved()), "une Lust tombée ne devrait pas revenir");
			check(server(sp, p -> !gluttony.isRemoved()), "Gluttony, toujours debout, devrait rester");

			// Une Pierre vivante qui a refusé l'offre est traquée : plus par Lust, seulement par Envy.
			String hunters = server(sp, p -> {
				gluttony.discard();
				FmabAttachments.LIVING_STONE.set(p, 50);
				FmabAttachments.RECRUITMENT.set(p, Recruitment.REFUSED);
				LivingStone.visit(p);
				return count(p, LustEntity.class) + " " + count(p, EnvyEntity.class);
			});
			check(hunters.equals("0 1"), "Lust tombée, seul Envy devrait venir (Lust Envy) : " + hunters);

			// Envy tombe aussi : plus personne ne vient.
			int none = server(sp, p -> {
				for (EnvyEntity envy : p.level().getEntitiesOfClass(EnvyEntity.class, new AABB(p.blockPosition()).inflate(80))) {
					envy.takeSouls(Integer.MAX_VALUE);
					envy.kill(p.level());
				}
				LivingStone.visit(p);
				return count(p, HomunculusEntity.class);
			});
			check(none == 0, "Lust et Envy tombées, plus aucune visite : " + none);
		}
	}

	private static HomunculusEntity spawn(ServerPlayer p, EntityType<? extends HomunculusEntity> type, int dx) {
		HomunculusEntity mob = type.create(p.level(), EntitySpawnReason.COMMAND);
		mob.snapTo(p.getX() + dx, p.getY(), p.getZ(), 90, 0);
		p.level().addFreshEntity(mob);
		return mob;
	}

	private static int count(ServerPlayer p, Class<? extends HomunculusEntity> type) {
		return p.level().getEntitiesOfClass(type, new AABB(p.blockPosition()).inflate(80), e -> e.isAlive()).size();
	}

	private static <T> T server(TestSingleplayerContext sp, Function<ServerPlayer, T> action) {
		return sp.getServer().computeOnServer(server -> action.apply(server.getPlayerList().getPlayers().getFirst()));
	}
}
