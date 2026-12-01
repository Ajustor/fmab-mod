package com.ajustor.fmab.gametest;

import com.ajustor.fmab.data.GateState;
import com.ajustor.fmab.gate.BodyPart;
import com.ajustor.fmab.registry.FmabAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;

import java.util.Set;

import static com.ajustor.fmab.gametest.GametestAsserts.check;

/**
 * La commande {@code /fmab restore} : elle rend un membre précis, puis tout ce qui reste. Lancer avec
 * {@code ./gradlew :fabric:26.2:runClientGameTest -PfmabGametest=restore_command}.
 */
public class RestoreCommandScenes implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!RenderShowcase.selected("restore_command")) {
			return;
		}
		try (TestSingleplayerContext sp = context.worldBuilder()
				.adjustSettings(c -> c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL)).create()) {
			sp.getConnection().waitForChunksRender();
			sp.getServer().runOnServer(server -> {
				var p = server.getPlayerList().getPlayers().getFirst();
				FmabAttachments.GATE.set(p, GateState.NONE.pay(BodyPart.LEFT_ARM).pay(BodyPart.SIGHT));
			});
			sp.getServer().runCommand("fmab restore @a left_arm");
			Set<BodyPart> afterArm = lost(sp);
			check(afterArm.equals(Set.of(BodyPart.SIGHT)), "le bras gauche devrait revenir, pas la vue : " + afterArm);
			sp.getServer().runCommand("fmab restore @a");
			Set<BodyPart> afterAll = lost(sp);
			check(afterAll.isEmpty(), "tout devrait revenir : " + afterAll);
		}
	}

	private static Set<BodyPart> lost(TestSingleplayerContext sp) {
		return sp.getServer().computeOnServer(server ->
				FmabAttachments.GATE.getOrCreate(server.getPlayerList().getPlayers().getFirst()).lost());
	}
}
