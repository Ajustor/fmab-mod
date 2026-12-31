package com.ajustor.fmab.gametest;

import com.ajustor.fmab.alchemy.ForbiddenCircles;
import com.ajustor.fmab.alchemy.glyph.Glyph;
import com.ajustor.fmab.alchemy.glyph.Rank;
import com.ajustor.fmab.block.CircleMedium;
import com.ajustor.fmab.block.CircleSize;
import com.ajustor.fmab.block.TransmutationCircleBlock;
import com.ajustor.fmab.block.TransmutationCircleBlockEntity;
import com.ajustor.fmab.data.AlchemistData;
import com.ajustor.fmab.entity.AmestrianSoldierEntity;
import com.ajustor.fmab.gate.BeingKind;
import com.ajustor.fmab.gate.HumanTransmutation;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.registry.FmabBlocks;
import com.ajustor.fmab.registry.FmabEntities;
import com.ajustor.fmab.stone.Karma;
import com.ajustor.fmab.transmutation.AlchemyRules;
import com.ajustor.fmab.transmutation.Concentration;
import com.ajustor.fmab.transmutation.Transmutation;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import static com.ajustor.fmab.gametest.GametestAsserts.check;

/**
 * Le seul tabou de la loi : la transmutation humaine, et seulement si on la voit. Seul, ou derrière un
 * mur, l'alchimiste reste en règle ; sous les yeux d'un villageois, l'armée le recherche et les soldats
 * proches accourent, que l'être vive (avec une Pierre) ou que la Porte s'ouvre. Lancer avec
 * {@code ./gradlew :fabric:26.2:runClientGameTest -PfmabGametest=taboo}.
 */
public class HumanTabooScenes implements FabricClientGameTest {
	private static final BlockPos CIRCLE = new BlockPos(0, -60, 3);
	/** Là où se tient le villageois, et le mur qui le sépare de l'alchimiste. */
	private static final BlockPos VILLAGER = new BlockPos(8, -60, 0);
	private static final BlockPos WALL = new BlockPos(5, -60, 0);
	/** Un soldat plus loin, de l'autre côté, derrière son propre mur : il ne voit rien, il accourt. */
	private static final BlockPos SOLDIER = new BlockPos(-8, -60, 0);
	private static final BlockPos SOLDIER_WALL = new BlockPos(-5, -60, 0);

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!RenderShowcase.selected("taboo")) {
			return;
		}
		try (TestSingleplayerContext sp = context.worldBuilder()
				.adjustSettings(c -> c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL)).create()) {
			sp.getServer().runCommand("time set 6000");
			// Pas en paisible : aucun soldat n'y prend un joueur pour cible.
			sp.getServer().runCommand("difficulty easy");
			sp.getServer().runCommand("tp @p 0.5 -60 0.5 0 0");
			sp.getConnection().waitForChunksRender();
			server(sp, (level, p) -> {
				AlchemistData data = FmabAttachments.ALCHEMIST.getOrCreate(p).withRank(Rank.GATE);
				for (Glyph g : AlchemyRules.of(level.registryAccess()).glyphs()) {
					data = data.learn(g.id());
				}
				FmabAttachments.ALCHEMIST.set(p, data);
				p.getInventory().clearContent();
				// Personne d'autre dans les environs que ceux que la scène y met.
				level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(48),
						e -> e instanceof AbstractVillager || e instanceof AmestrianSoldierEntity)
						.forEach(LivingEntity::discard);
				return null;
			});

			// 1. Seul : un être naît du cercle, et la loi n'en sait rien.
			String alone = server(sp, HumanTabooScenes::being);
			check(alone.equals("êtres=1 recherché=false karma=0"), "sans témoin, l'alchimiste reste en règle : " + alone);

			// 2. Un villageois et un soldat, chacun derrière un mur : ils n'ont rien vu.
			String hidden = server(sp, (level, p) -> {
				wall(level, WALL, true);
				wall(level, SOLDIER_WALL, true);
				spawn(level, EntityTypes.VILLAGER, VILLAGER);
				spawn(level, FmabEntities.AMESTRIAN_SOLDIER, SOLDIER);
				return being(level, p) + " visé=" + hunted(level, p);
			});
			check(hidden.equals("êtres=1 recherché=false karma=0 visé=false"),
					"derrière un mur, personne ne voit : " + hidden);

			// 3. Le mur du villageois tombe : il voit, l'armée recherche l'alchimiste, le soldat accourt.
			String seen = server(sp, (level, p) -> {
				wall(level, WALL, false);
				return being(level, p) + " visé=" + hunted(level, p);
			});
			check(seen.equals("êtres=1 recherché=true karma=-10 visé=true"),
					"sous les yeux d'un villageois, l'alchimiste devrait être recherché : " + seen);
			sp.getConnection().waitForClientboundPackets();
			context.waitTicks(5);
			context.takeScreenshot("taboo_00_seen");

			// 4. Sans Pierre, la Porte s'ouvre : le mur relevé, personne n'en sait rien ; tombé, si.
			String gateHidden = server(sp, (level, p) -> {
				wall(level, WALL, true);
				return gate(level, p);
			});
			check(gateHidden.equals("DONE visite=true recherché=false karma=0"),
					"la Porte ouverte derrière un mur ne devrait pas rendre recherché : " + gateHidden);
			String gateSeen = server(sp, (level, p) -> {
				wall(level, WALL, false);
				return gate(level, p);
			});
			check(gateSeen.equals("DONE visite=true recherché=true karma=-10"),
					"la Porte ouverte devant un villageois devrait rendre recherché : " + gateSeen);
		}
	}

	@FunctionalInterface
	private interface OnServer<T> {
		T run(ServerLevel level, ServerPlayer player);
	}

	private static <T> T server(TestSingleplayerContext sp, OnServer<T> action) {
		return sp.getServer().computeOnServer(server -> {
			ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
			return action.run(player.level(), player);
		});
	}

	/** L'alchimiste, Pierre vivante le temps du rituel, donne une âme à un chien. */
	private static String being(ServerLevel level, ServerPlayer p) {
		innocent(p);
		FmabAttachments.LIVING_STONE.set(p, 50);
		HumanTransmutation.createBeing(p, level, CIRCLE, BeingKind.DOG);
		FmabAttachments.LIVING_STONE.remove(p);
		var wolves = level.getEntitiesOfClass(Wolf.class, new AABB(CIRCLE).inflate(2));
		wolves.forEach(Wolf::discard);
		return "êtres=" + wolves.size() + " " + verdict(p);
	}

	/** Le cercle de la transmutation humaine, sans Pierre : la Porte appelle l'alchimiste, qu'on retient. */
	private static String gate(ServerLevel level, ServerPlayer p) {
		innocent(p);
		BlockState state = ((TransmutationCircleBlock) FmabBlocks.TRANSMUTATION_CIRCLE)
				.stateFor(Direction.UP, Direction.SOUTH, CircleMedium.CHALK);
		level.setBlockAndUpdate(CIRCLE, state);
		if (level.getBlockEntity(CIRCLE) instanceof TransmutationCircleBlockEntity be) {
			be.setDrawing(ForbiddenCircles.HUMAN_TRANSMUTATION);
		}
		Concentration.set(p, Concentration.max(p));
		Transmutation.Result r = Transmutation.activate(level, CIRCLE, state, ForbiddenCircles.HUMAN_TRANSMUTATION, p,
				CircleSize.NORMAL);
		boolean visit = FmabAttachments.GATE.getOrCreate(p).visit().isPresent();
		FmabAttachments.GATE.set(p, com.ajustor.fmab.data.GateState.NONE);
		return r + " visite=" + visit + " " + verdict(p);
	}

	private static void innocent(ServerPlayer p) {
		p.setHealth(p.getMaxHealth());
		Karma.set(p, 0);
		FmabAttachments.WANTED.remove(p);
	}

	private static String verdict(ServerPlayer p) {
		return "recherché=" + AmestrianSoldierEntity.outlaw(p) + " karma=" + Karma.of(p);
	}

	/** Un soldat des environs vise-t-il l'alchimiste ? */
	private static boolean hunted(ServerLevel level, ServerPlayer p) {
		return level.getEntitiesOfClass(AmestrianSoldierEntity.class, p.getBoundingBox().inflate(32)).stream()
				.anyMatch(s -> s.getTarget() == p);
	}

	/** Un mur de pierre, assez haut et large pour couper tout regard, dressé ou abattu. */
	private static void wall(ServerLevel level, BlockPos center, boolean up) {
		for (BlockPos pos : BlockPos.betweenClosed(center.offset(0, 0, -3), center.offset(0, 4, 3))) {
			level.setBlockAndUpdate(pos, (up ? Blocks.STONE : Blocks.AIR).defaultBlockState());
		}
	}

	/** Quelqu'un qui reste là où on le pose. */
	private static void spawn(ServerLevel level, EntityType<? extends Mob> type, BlockPos at) {
		Mob mob = type.create(level, EntitySpawnReason.COMMAND);
		mob.setNoAi(true);
		mob.setPersistenceRequired();
		mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
		level.addFreshEntity(mob);
	}
}
