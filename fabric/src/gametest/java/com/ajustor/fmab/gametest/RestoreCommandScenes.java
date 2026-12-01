package com.ajustor.fmab.gametest;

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
			// Amputé par la commande : le bras gauche et la vue, sans ouvrir sa Porte.
			sp.getServer().runCommand("fmab amputate @a left_arm");
			sp.getServer().runCommand("fmab amputate @a sight");
			Set<BodyPart> taken = lost(sp);
			int openings = sp.getServer().computeOnServer(server ->
					FmabAttachments.GATE.getOrCreate(server.getPlayerList().getPlayers().getFirst()).openings());
			check(taken.equals(Set.of(BodyPart.LEFT_ARM, BodyPart.SIGHT)) && openings == 0,
					"la commande devrait prendre le bras gauche et la vue, sans ouvrir la Porte : " + taken + " " + openings);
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
