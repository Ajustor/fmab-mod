package com.ajustor.fmab.gametest;

import com.ajustor.fmab.alchemy.drawing.SimpleCircles;
import com.ajustor.fmab.alchemy.glyph.Glyph;
import com.ajustor.fmab.block.CircleMedium;
import com.ajustor.fmab.block.TransmutationCircleBlock;
import com.ajustor.fmab.block.TransmutationCircleBlockEntity;
import com.ajustor.fmab.client.render.TransmutationCircleRenderer;
import com.ajustor.fmab.entity.DischargeEntity;
import com.ajustor.fmab.registry.FmabBlocks;
import com.ajustor.fmab.transmutation.AlchemyRules;
import com.ajustor.fmab.transmutation.CircleGlow;
import com.ajustor.fmab.transmutation.TransmutationLightning;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;

import static com.ajustor.fmab.gametest.GametestAsserts.check;

/**
 * Les éclairs d'une transmutation sont de vrais éclairs : le serveur pose une décharge, le client la
 * reçoit et la dessine (bleue, ou rouge quand une Pierre la nourrit), puis elle s'éteint d'elle-même.
 * Le cercle sous la décharge s'illumine avec elle, de nuit, puis s'éteint un peu après ses éclairs.
 * Lancer avec {@code ./gradlew :fabric:26.2:runClientGameTest -PfmabGametest=lightning}.
 */
public class LightningScenes implements FabricClientGameTest {
	private static final BlockPos BLUE = new BlockPos(-2, -60, 5);
	private static final BlockPos RED = new BlockPos(2, -60, 5);

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!RenderShowcase.selected("lightning")) {
			return;
		}
		try (TestSingleplayerContext sp = context.worldBuilder().create()) {
			sp.getServer().runCommand("time set night");
			sp.getServer().runCommand("tp @p 0.5 -60 0.5 0 10");
			sp.getConnection().waitForChunksRender();
			context.waitTicks(20);

			sp.getServer().runOnServer(server -> {
				var level = server.overworld();
				drawCircle(level, BLUE);
				drawCircle(level, RED);
			});
			sp.getConnection().waitForClientboundPackets();
			context.waitTicks(2);
			float before = context.computeOnClient(client -> TransmutationCircleRenderer.glow(client.level, BLUE, 0).intensity());
			check(before == 0, "un cercle au repos ne luit pas : " + before);

			sp.getServer().runOnServer(server -> {
				var level = server.overworld();
				TransmutationLightning.discharge(level, BLUE, 1.5, 1);
				TransmutationLightning.discharge(level, RED, 1.5, 1, true);
			});
			sp.getConnection().waitForClientboundPackets();
			context.waitTicks(2);
			int seen = context.computeOnClient(client -> client.level.getEntitiesOfClass(DischargeEntity.class,
					new AABB(BLUE).minmax(new AABB(RED)).inflate(2), d -> d.bolts() > 0).size());
			check(seen == 2, "le client devrait recevoir les deux décharges à dessiner : " + seen);
			boolean colours = context.computeOnClient(client -> client.level.getEntitiesOfClass(DischargeEntity.class,
					new AABB(RED).inflate(1), DischargeEntity::red).size() == 1);
			check(colours, "la décharge nourrie d'une Pierre devrait être rouge");
			TransmutationCircleRenderer.Glow blue = context.computeOnClient(client ->
					TransmutationCircleRenderer.glow(client.level, BLUE, 0));
			check(blue.intensity() > 0.9f && !blue.red(), "le cercle activé devrait s'illuminer en bleu : " + blue);
			TransmutationCircleRenderer.Glow red = context.computeOnClient(client ->
					TransmutationCircleRenderer.glow(client.level, RED, 0));
			check(red.intensity() > 0.9f && red.red(), "le cercle nourri d'une Pierre devrait luire en rouge : " + red);
			context.takeScreenshot("lightning_discharges");

			// La lueur survit aux éclairs, puis s'éteint.
			context.waitTicks(16);
			float after = context.computeOnClient(client -> TransmutationCircleRenderer.glow(client.level, BLUE, 0).intensity());
			check(after > 0.5f, "le cercle devrait luire encore bien après ses éclairs : " + after);
			context.takeScreenshot("lightning_afterglow");
			context.waitTicks(CircleGlow.DURATION);
			float out = context.computeOnClient(client -> TransmutationCircleRenderer.glow(client.level, BLUE, 0).intensity());
			check(out == 0, "le cercle devrait s'éteindre : " + out);

			// Une décharge ne s'attarde pas : le monde ne garde pas d'éclairs.
			boolean gone = sp.getServer().computeOnServer(server -> server.overworld().getEntitiesOfClass(
					DischargeEntity.class, new AABB(BLUE).minmax(new AABB(RED)).inflate(2)).isEmpty());
			check(gone, "les décharges devraient s'éteindre d'elles-mêmes");
		}
	}

	/** Un cercle de craie tracé au sol en {@code pos}. */
	private static void drawCircle(ServerLevel level, BlockPos pos) {
		AlchemyRules rules = AlchemyRules.of(level.registryAccess());
		Glyph element = rules.glyph("fmab:terre").orElseThrow();
		Glyph action = rules.glyph("fmab:recomposer").orElseThrow();
		level.setBlockAndUpdate(pos, ((TransmutationCircleBlock) FmabBlocks.TRANSMUTATION_CIRCLE)
				.stateFor(Direction.UP, Direction.SOUTH, CircleMedium.CHALK));
		if (level.getBlockEntity(pos) instanceof TransmutationCircleBlockEntity circle) {
			circle.setDrawing(SimpleCircles.of(element, action, SimpleCircles.sidesFor(element, action)));
		}
	}
}
