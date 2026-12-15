package com.ajustor.fmab.gametest;

import com.ajustor.fmab.platform.event.InteractionEvents;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.stone.LivingStone;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.item.ItemStack;

import java.util.function.Function;

import static com.ajustor.fmab.gametest.GametestAsserts.check;

/**
 * La touche de l'absorption : une Pierre vivante qui a retenu sa main n'absorbe plus l'âme d'un cochon,
 * même accroupie, main nue ; la touche de nouveau, et sa main absorbe. Un joueur qui n'est pas Pierre
 * vivante n'y change rien. Lancer avec {@code ./gradlew :fabric:26.2:runClientGameTest -PfmabGametest=absorb_toggle}.
 */
public class AbsorbToggleScenes implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!RenderShowcase.selected("absorb_toggle")) {
			return;
		}
		try (TestSingleplayerContext sp = context.worldBuilder()
				.adjustSettings(c -> c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL)).create()) {
			sp.getServer().runCommand("gamerule doMobSpawning false");
			sp.getConnection().waitForChunksRender();

			String notStone = server(sp, p -> LivingStone.toggleAbsorb(p) + " " + FmabAttachments.ABSORB_OFF.get(p));
			check(notStone.equals("false null"), "sans Pierre, la touche ne change rien (absorbe réglage) : " + notStone);

			String held = server(sp, p -> {
				FmabAttachments.LIVING_STONE.set(p, 50);
				boolean absorbs = LivingStone.toggleAbsorb(p);
				return absorbs + " " + touch(p);
			});
			check(held.equals("false 50 PASS"),
					"main retenue, elle n'absorbe pas le cochon (absorbe âmes geste) : " + held);

			String freed = server(sp, p -> LivingStone.toggleAbsorb(p) + " " + touch(p).endsWith("USED"));
			check(freed.equals("true true"), "main rendue, elle absorbe de nouveau (absorbe geste) : " + freed);

			context.waitTicks(5);
			boolean kept = server(sp, p -> {
				LivingStone.toggleAbsorb(p);
				return Boolean.TRUE.equals(FmabAttachments.ABSORB_OFF.get(p));
			});
			check(kept, "le réglage reste retenu après la touche");
		}
	}

	/** Accroupie, main nue, elle pose la main sur un cochon : ses âmes, et ce que répond le geste. */
	private static String touch(ServerPlayer p) {
		p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		p.setShiftKeyDown(true);
		Pig pig = EntityTypes.PIG.create(p.level(), EntitySpawnReason.COMMAND);
		pig.snapTo(p.getX() + 1, p.getY(), p.getZ(), 0, 0);
		p.level().addFreshEntity(pig);
		InteractionResult result = InteractionEvents.USE_ENTITY.invoker().use(p, p.level(), InteractionHand.MAIN_HAND, pig, null);
		pig.discard();
		p.setShiftKeyDown(false);
		return LivingStone.souls(p) + " " + (result == InteractionResult.PASS ? "PASS" : "USED");
	}

	private static <T> T server(TestSingleplayerContext sp, Function<ServerPlayer, T> action) {
		return sp.getServer().computeOnServer(server -> action.apply(server.getPlayerList().getPlayers().getFirst()));
	}
}
