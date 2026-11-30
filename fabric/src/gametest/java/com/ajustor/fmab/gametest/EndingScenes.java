package com.ajustor.fmab.gametest;

import com.ajustor.fmab.Fmab;
import com.ajustor.fmab.FmabConfig;
import com.ajustor.fmab.client.Cinematics;
import com.ajustor.fmab.entity.ImmortalSoldierEntity;
import com.ajustor.fmab.promised.NationalCircle;
import com.ajustor.fmab.promised.PromisedDay;
import com.ajustor.fmab.registry.FmabEntities;
import com.ajustor.fmab.registry.FmabItems;
import com.ajustor.fmab.stone.Eclipse;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.AABB;

import java.util.UUID;

import static com.ajustor.fmab.gametest.GametestAsserts.check;

/**
 * La fin du mod. Le Jour promis attend que des joueurs aient ouvert leur Porte ; puis il se ressent
 * (l'alchimie faiblit, des soldats immortels sortent de terre) ; puis, Père tombé, Hohenheim se repose : l'épilogue passe, le progrès « Fin » tombe et sa
 * montre gravée reste au joueur. Lancer avec
 * {@code ./gradlew :fabric:26.2:runClientGameTest -PfmabGametest=ending}.
 */
public class EndingScenes implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!RenderShowcase.selected("ending")) {
			return;
		}
		try (TestSingleplayerContext sp = context.worldBuilder()
				.adjustSettings(c -> c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL)).create()) {
			sp.getConnection().waitForChunksRender();
			sp.getServer().runCommand("difficulty normal");
			// Le jour de l'éclipse, en plein milieu.
			sp.getServer().runCommand("time set " + (7 * 24000 + 6000));
			context.waitTicks(5);
			// Seul, personne n'a encore ouvert sa Porte : l'éclipse n'éveille pas le cercle.
			double asleep = sp.getServer().computeOnServer(server -> {
				var p = server.getPlayerList().getPlayers().getFirst();
				p.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 20 * 600, 4, false, false));
				return PromisedDay.alchemy(p.level(), p.blockPosition());
			});
			check(asleep == 1, "sans sacrifices, l'éclipse ne devrait pas éveiller le cercle : " + asleep);
			// Cinq alchimistes ont vu leur Porte : Père a ses sacrifices.
			double alchemy = sp.getServer().computeOnServer(server -> {
				var p = server.getPlayerList().getPlayers().getFirst();
				NationalCircle circle = NationalCircle.get(server);
				for (int i = 0; i < FmabConfig.get().promisedDaySacrifices(); i++) {
					circle.sacrifice(UUID.nameUUIDFromBytes(("sacrifice" + i).getBytes()));
				}
				return PromisedDay.alchemy(p.level(), p.blockPosition());
			});
			check(alchemy == PromisedDay.WEAKENED, "le Jour promis devrait affaiblir l'alchimie : " + alchemy);
			context.waitTicks(220);
			int soldiers = sp.getServer().computeOnServer(server -> {
				var p = server.getPlayerList().getPlayers().getFirst();
				return p.level().getEntitiesOfClass(ImmortalSoldierEntity.class, new AABB(p.blockPosition()).inflate(32))
						.size();
			});
			check(soldiers > 0, "des soldats immortels devraient sortir de terre pendant le Jour promis");

			// Le Jour promis commence, le joueur est dans le Nether : le cercle national s'éveille quand même
			// pour lui (en multijoueur, seuls ceux de l'Overworld l'apprenaient).
			String home = sp.getServer().computeOnServer(server -> {
				var p = server.getPlayerList().getPlayers().getFirst();
				return p.getX() + " " + p.getY() + " " + p.getZ();
			});
			sp.getServer().runCommand("gamemode spectator @p");
			sp.getServer().runCommand("execute in minecraft:the_nether run tp @p 0.5 100 0.5");
			context.waitTicks(20);
			sp.getServer().runOnServer(server -> Eclipse.announce(server, Eclipse.Announcement.BEGINS));
			context.waitTicks(10);
			boolean warned = context.computeOnClient(mc -> Cinematics.active());
			check(warned, "un joueur dans le Nether devrait vivre l'éveil du cercle national");
			context.runOnClient(mc -> Cinematics.stop());
			sp.getServer().runCommand("execute in minecraft:overworld run tp @p " + home);
			sp.getServer().runCommand("gamemode survival @p");
			// Le joueur vient de mourir et n'est pas encore réapparu : il l'apprend aussi.
			sp.getServer().runCommand("kill @p");
			context.waitTicks(40);
			sp.getServer().runOnServer(server -> Eclipse.announce(server, Eclipse.Announcement.BEGINS));
			context.waitTicks(10);
			boolean warnedDead = context.computeOnClient(mc -> Cinematics.active());
			check(warnedDead, "un joueur mort, pas encore réapparu, devrait vivre l'éveil du cercle national");
			context.runOnClient(mc -> {
				Cinematics.stop();
				mc.player.respawn();
			});
			context.setScreen(() -> null);
			context.waitTicks(20);
			sp.getServer().runCommand("tp @p " + home);
			sp.getServer().runCommand("effect give @p minecraft:resistance 600 4 true");
			context.waitTicks(20);

			// Père tombe ; Hohenheim attendait ce jour.
			String ending = sp.getServer().computeOnServer(server -> {
				var p = server.getPlayerList().getPlayers().getFirst();
				var level = p.level();
				level.getEntitiesOfClass(ImmortalSoldierEntity.class, new AABB(p.blockPosition()).inflate(64))
						.forEach(s -> s.discard());
				NationalCircle.get(server).fatherFalls();
				var hohenheim = FmabEntities.HOHENHEIM.create(level, EntitySpawnReason.COMMAND);
				hohenheim.snapTo(p.getX() + 2, p.getY(), p.getZ(), 90, 0);
				level.addFreshEntity(hohenheim);
				hohenheim.interact(p, InteractionHand.MAIN_HAND, hohenheim.position());
				var end = server.getAdvancements().get(Fmab.id("alchemist/epilogue"));
				boolean done = end != null && p.getAdvancements().getOrStartProgress(end).isDone();
				boolean watch = p.getInventory().contains(stack -> stack.is(FmabItems.ENGRAVED_WATCH));
				return "parti=" + hohenheim.isRemoved() + " fin=" + done + " montre=" + watch
						+ " jour=" + PromisedDay.active(level);
			});
			check(ending.equals("parti=true fin=true montre=true jour=false"),
					"Hohenheim devrait se reposer et laisser la fin au joueur : " + ending);
			context.waitTicks(150);
			context.takeScreenshot("ending_epilogue");
		}
	}
}
