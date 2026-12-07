package com.ajustor.fmab.transmutation;

import com.ajustor.fmab.TestBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Bâtir d'après un schéma de Create : lire le fichier sans sortir de son dossier, placer, payer. */
class SchematicsTest {
	private static final Path GAME = Path.of("build", "test-game");

	@BeforeAll
	static void boot() {
		TestBootstrap.init();
	}

	@Test
	void aSchematicFileStaysInItsOwnersUploadFolder() {
		Path base = GAME.resolve("schematics").resolve("uploaded").toAbsolutePath().normalize();
		assertEquals(base.resolve("Ed").resolve("maison.nbt"), Schematics.file(GAME, "Ed", "maison.nbt").orElseThrow());
		assertTrue(Schematics.file(GAME, "Ed", "../Al/maison.nbt").isEmpty(), "pas le schéma d'un autre");
		assertTrue(Schematics.file(GAME, "..", "level.dat.nbt").isEmpty(), "pas hors du dossier des envois");
		assertTrue(Schematics.file(GAME, "Ed", "../../../world/level.nbt").isEmpty(), "pas le monde");
		assertTrue(Schematics.file(GAME, "Ed", "maison.txt").isEmpty(), "un schéma est un .nbt");
		assertTrue(Schematics.file(GAME, "", "maison.nbt").isEmpty(), "un schéma a un propriétaire");
	}

	/**
	 * Un pilier de pierre surmonté d'une torche, une porte à côté, de l'air : tourné d'un quart de tour
	 * comme Create le pose, il garde sa forme, sans l'air, du bas vers le haut.
	 */
	@Test
	void theStructureIsPlacedTurnedAndBuiltFromTheBottomUp() {
		BlockState doorLow = Blocks.OAK_DOOR.defaultBlockState();
		BlockState doorHigh = doorLow.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER);
		CompoundTag structure = structure(List.of(Blocks.STONE.defaultBlockState(), Blocks.AIR.defaultBlockState(),
				Blocks.TORCH.defaultBlockState(), doorLow, doorHigh, Blocks.STRUCTURE_VOID.defaultBlockState()),
				// x, y, z, état : le pilier (pierre, pierre, torche), la porte, de l'air, du vide de structure.
				new int[][]{{0, 2, 0, 2}, {0, 1, 0, 0}, {0, 0, 0, 0}, {1, 1, 0, 4}, {1, 0, 0, 3}, {2, 0, 0, 1},
						{2, 1, 0, 5}});
		BlockPos anchor = new BlockPos(10, 64, 10);
		List<Schematics.Piece> pieces = Schematics.pieces(structure, BuiltInRegistries.BLOCK, anchor,
				Rotation.CLOCKWISE_90, Mirror.NONE).orElseThrow();
		assertEquals(5, pieces.size(), "ni l'air ni le vide de structure : " + pieces);
		// Un quart de tour horaire autour de l'ancre : x devient -z, z devient x.
		assertEquals(new Schematics.Piece(anchor, Blocks.STONE.defaultBlockState()), pieces.get(0));
		assertEquals(anchor.offset(0, 0, 1), pieces.get(1).pos(), "la porte à côté, tournée");
		assertEquals(doorLow.rotate(Rotation.CLOCKWISE_90), pieces.get(1).state(), "la porte tourne avec le schéma");
		for (int i = 1; i < pieces.size(); i++) {
			assertTrue(pieces.get(i - 1).pos().getY() <= pieces.get(i).pos().getY(), "du bas vers le haut : " + pieces);
		}
		assertEquals(Blocks.TORCH, pieces.getLast().state().getBlock(), "la torche en dernier, sur son pilier");
		assertEquals(anchor.above(2), pieces.getLast().pos());
	}

	@Test
	void aSchematicTooLargeForACircleIsRefused() {
		int n = Schematics.MAX_BLOCKS + 1;
		int[][] blocks = new int[n][];
		for (int i = 0; i < n; i++) {
			blocks[i] = new int[]{i % 200, i / 40_000, (i / 200) % 200, 0};
		}
		assertTrue(Schematics.pieces(structure(List.of(Blocks.STONE.defaultBlockState()), blocks),
				BuiltInRegistries.BLOCK, BlockPos.ZERO, Rotation.NONE, Mirror.NONE).isEmpty());
	}

	@Test
	void theUpperHalfOfADoorIsFreeAndADoubleSlabCostsTwo() {
		assertEquals(1, Schematics.units(Blocks.OAK_DOOR.defaultBlockState()));
		assertEquals(0, Schematics.units(Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER)));
		assertEquals(2, Schematics.units(Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE)));
		assertEquals(1, Schematics.units(Blocks.STONE.defaultBlockState()));
		assertEquals(3, Schematics.units(Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 3)),
				"trois bougies, trois objets");
		assertEquals(1, Schematics.units(Blocks.BED.asList().getFirst().defaultBlockState().setValue(BedBlock.PART, BedPart.HEAD)),
				"la tête du lit, celle qui rend le lit, paie");
		assertEquals(0, Schematics.units(Blocks.BED.asList().getFirst().defaultBlockState().setValue(BedBlock.PART, BedPart.FOOT)));
	}

	@Test
	void onlyAirAndLiquidsGiveWay() {
		assertTrue(Schematics.free(Blocks.AIR.defaultBlockState()));
		assertTrue(Schematics.free(Blocks.WATER.defaultBlockState()));
		assertTrue(Schematics.free(Blocks.LAVA.defaultBlockState()));
		assertFalse(Schematics.free(Blocks.STONE.defaultBlockState()));
		assertFalse(Schematics.free(Blocks.SHORT_GRASS.defaultBlockState()), "l'herbe reste : on ne détruit rien");
		assertFalse(Schematics.buildable(Blocks.WATER.defaultBlockState()), "l'eau n'a pas d'objet : elle ne se bâtit pas");
		assertFalse(Schematics.buildable(Blocks.JIGSAW.defaultBlockState()));
	}

	/** Une structure au format des fichiers de structure : palette, puis blocs {x, y, z, état}. */
	static CompoundTag structure(List<BlockState> palette, int[][] blocks) {
		CompoundTag tag = new CompoundTag();
		ListTag states = new ListTag();
		palette.forEach(s -> states.add(NbtUtils.writeBlockState(s)));
		tag.put("palette", states);
		ListTag entries = new ListTag();
		for (int[] b : blocks) {
			CompoundTag entry = new CompoundTag();
			ListTag pos = new ListTag();
			pos.add(IntTag.valueOf(b[0]));
			pos.add(IntTag.valueOf(b[1]));
			pos.add(IntTag.valueOf(b[2]));
			entry.put("pos", pos);
			entry.putInt("state", b[3]);
			entries.add(entry);
		}
		tag.put("blocks", entries);
		return tag;
	}
}
