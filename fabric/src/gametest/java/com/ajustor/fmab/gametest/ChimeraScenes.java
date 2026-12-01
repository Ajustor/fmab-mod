package com.ajustor.fmab.gametest;

import com.ajustor.fmab.alchemy.drawing.Drawing;
import com.ajustor.fmab.alchemy.glyph.Glyph;
import com.ajustor.fmab.alchemy.glyph.Rank;
import com.ajustor.fmab.block.CircleMedium;
import com.ajustor.fmab.block.CircleSize;
import com.ajustor.fmab.block.TransmutationCircleBlock;
import com.ajustor.fmab.block.TransmutationCircleBlockEntity;
import com.ajustor.fmab.data.AlchemistData;
import com.ajustor.fmab.entity.ChimeraBeastEntity;
import com.ajustor.fmab.entity.ChimeraKind;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.registry.FmabBlocks;
import com.ajustor.fmab.registry.FmabEntities;
import com.ajustor.fmab.transmutation.AlchemyRules;
import com.ajustor.fmab.transmutation.ChimeraTransmutation;
import com.ajustor.fmab.transmutation.Concentration;
import com.ajustor.fmab.transmutation.Transmutation;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.List;

import static com.ajustor.fmab.gametest.GametestAsserts.check;

/**
 * Les chimères et leurs formes : un ocelot et un loup se fondent, après leur danse au-dessus du
 * cercle, en un lion-loup ; une chèvre et une vache en une bête cornue ; un villageois et un loup en
 * la chimère humaine. Chacune obéit à son créateur. Lancer avec
 * {@code ./gradlew :fabric:26.2:runClientGameTest -PfmabGametest=chimeras}.
 */
public class ChimeraScenes implements FabricClientGameTest {
	private static final BlockPos CIRCLE = new BlockPos(0, -60, 4);

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!RenderShowcase.selected("chimeras")) {
			return;
		}
		try (TestSingleplayerContext sp = context.worldBuilder()
				.adjustSettings(c -> c.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
			sp.getServer().runCommand("time set 6000");
			// Une chimère est un monstre : la paix la ferait disparaître.
			sp.getServer().runCommand("difficulty easy");
			sp.getServer().runCommand("tp @p 0.5 -60 -1.5 0 25");
			sp.getConnection().waitForChunksRender();
			Drawing circle = sp.getServer().computeOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
				AlchemyRules rules = AlchemyRules.of(p.level().registryAccess());
				AlchemistData data = AlchemistData.NEW.withRank(Rank.ALCHEMIST).grant("fmab:life/steady_hand");
				for (Glyph g : rules.glyphs()) {
					data = data.learn(g.id());
				}
				FmabAttachments.ALCHEMIST.set(p, data);
				return rules.combinations().stream().filter(c -> c.effect().equals("fmab:chimera")).findFirst()
						.flatMap(rules::simpleCircle).orElseThrow(() -> new AssertionError("pas de cercle de chimère"));
			});

			fuse(context, sp, circle, EntityTypes.OCELOT, EntityTypes.WOLF, ChimeraKind.LION, "chimera_lion");
			fuse(context, sp, circle, EntityTypes.GOAT, EntityTypes.COW, ChimeraKind.HORNED, "chimera_horned");
			fuse(context, sp, circle, EntityTypes.CHICKEN, EntityTypes.PIG, ChimeraKind.GRIFFON, "chimera_griffon");
			fuse(context, sp, circle, EntityTypes.VILLAGER, EntityTypes.WOLF, ChimeraKind.HUMAN, "chimera_human");
		}
	}

	/** Pose deux êtres dans le cercle, l'active, regarde la fusion, et vérifie ce qui en sort. */
	private static void fuse(ClientGameTestContext context, TestSingleplayerContext sp, Drawing circle,
			EntityType<? extends Mob> a, EntityType<? extends Mob> b, ChimeraKind expected, String shot) {
		String started = sp.getServer().computeOnServer(server -> {
			ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
			var level = p.level();
			level.getEntitiesOfClass(ChimeraBeastEntity.class, new AABB(CIRCLE).inflate(30)).forEach(c -> c.discard());
			for (EntityType<? extends Mob> type : List.of(a, b)) {
				Mob mob = type.create(level, EntitySpawnReason.COMMAND);
				mob.snapTo(CIRCLE.getX() + (type == a ? 0.2 : 0.8), CIRCLE.getY(), CIRCLE.getZ() + 0.5, 0, 0);
				level.addFreshEntity(mob);
			}
			BlockState state = ((TransmutationCircleBlock) FmabBlocks.TRANSMUTATION_CIRCLE)
					.stateFor(Direction.UP, Direction.SOUTH, CircleMedium.CHALK);
			level.setBlockAndUpdate(CIRCLE, state);
			if (level.getBlockEntity(CIRCLE) instanceof TransmutationCircleBlockEntity be) {
				be.setDrawing(circle);
			}
			Concentration.set(p, Concentration.max(p));
			return Transmutation.activate(level, CIRCLE, state, circle, p, CircleSize.NORMAL) + " "
					+ ChimeraTransmutation.fusing();
		});
		check(started.equals("DONE true"), "la fusion devrait commencer : " + started);
		// Au milieu de la danse, les deux êtres tournent au-dessus du cercle.
		context.waitTicks(ChimeraTransmutation.FUSION_TICKS / 2);
		context.takeScreenshot(shot + "_fusion");
		context.waitTicks(ChimeraTransmutation.FUSION_TICKS / 2 + 10);
		String made = sp.getServer().computeOnServer(server -> {
			ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
			List<ChimeraBeastEntity> chimeras = p.level().getEntities(FmabEntities.CHIMERA_BEAST,
					c -> c.isAlive() && c.distanceToSqr(CIRCLE.getCenter()) < 100);
			long left = p.level().getEntitiesOfClass(Mob.class, new AABB(CIRCLE).inflate(3),
					m -> m.getType() == a || m.getType() == b).size();
			return chimeras.size() + " " + chimeras.stream().map(c -> c.kind().name()).findFirst().orElse("aucune")
					+ " " + chimeras.stream().allMatch(c -> c.master().map(p.getUUID()::equals).orElse(false)) + " " + left;
		});
		System.out.println("[fmab-gametest] " + shot + " : " + made);
		check(made.equals("1 " + expected.name() + " true 0"),
				"les deux êtres devraient devenir une chimère " + expected + " liée au joueur : " + made);
		context.waitTicks(10);
		context.takeScreenshot(shot);
	}
}
