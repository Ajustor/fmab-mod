package com.ajustor.fmab.registry;

import com.ajustor.fmab.Fmab;
import com.ajustor.fmab.block.AlchemistTableBlock;
import com.ajustor.fmab.block.AutomailBenchBlock;
import com.ajustor.fmab.block.BloodCrestBlock;
import com.ajustor.fmab.block.FatherSealBlock;
import com.ajustor.fmab.block.TransmutationCircleBlock;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

import java.util.function.Function;

public final class FmabBlocks {
	public static final Block TRANSMUTATION_CIRCLE = register("transmutation_circle", TransmutationCircleBlock::new,
			BlockBehaviour.Properties.of()
					.mapColor(MapColor.SNOW)
					.noCollision()
					.instabreak()
					.sound(SoundType.SAND)
					.pushReaction(PushReaction.DESTROY)
					.replaceable());

	public static final Block ALCHEMIST_TABLE = register("alchemist_table", AlchemistTableBlock::new,
			BlockBehaviour.Properties.of()
					.mapColor(MapColor.WOOD)
					.strength(2.5f)
					.noOcclusion()
					.sound(SoundType.WOOD));

	/** Le sol de l'Espace blanc : blanc à perte de vue, incassable. */
	public static final Block WHITE_FLOOR = register("white_floor", Block::new,
			BlockBehaviour.Properties.of()
					.mapColor(MapColor.SNOW)
					.strength(-1.0f, 3600000.0f)
					.noLootTable()
					.sound(SoundType.STONE));

	/** La pierre sculptée de la Porte de la Vérité. */
	public static final Block GATE_STONE = register("gate_stone", Block::new,
			BlockBehaviour.Properties.of()
					.mapColor(MapColor.STONE)
					.strength(-1.0f, 3600000.0f)
					.noLootTable()
					.sound(SoundType.STONE));

	/** Ce qu'il y a derrière la Porte : du noir, et des yeux. */
	public static final Block GATE_DARKNESS = register("gate_darkness", Block::new,
			BlockBehaviour.Properties.of()
					.mapColor(MapColor.COLOR_BLACK)
					.strength(-1.0f, 3600000.0f)
					.noLootTable()
					.sound(SoundType.SCULK));

	/** Établi d'automail : on y pose un bras ou une jambe sur un membre perdu. */
	public static final Block AUTOMAIL_BENCH = register("automail_bench", AutomailBenchBlock::new,
			BlockBehaviour.Properties.of()
					.mapColor(MapColor.METAL)
					.strength(3.5f)
					.noOcclusion()
					.requiresCorrectToolForDrops()
					.sound(SoundType.ANVIL));

	/** La bassine de la transmutation humaine : on y verse les ingrédients d'un corps. */
	public static final Block BASIN = register("basin", com.ajustor.fmab.block.BasinBlock::new,
			BlockBehaviour.Properties.of()
					.mapColor(MapColor.METAL)
					.strength(2f)
					.noOcclusion()
					.sound(SoundType.COPPER));

	/** Le sol du Ventre de Gluttony : une chair sombre, incassable. */
	public static final Block BELLY_FLESH = register("belly_flesh", Block::new,
			BlockBehaviour.Properties.of()
					.mapColor(MapColor.COLOR_RED)
					.strength(-1.0f, 3600000.0f)
					.noLootTable()
					.sound(SoundType.SLIME_BLOCK));

	/** Du sang figé en cristal : les mares du Ventre, et les restes d'une Pierre mal faite. */
	public static final Block CRYSTALLIZED_BLOOD = register("crystallized_blood", Block::new,
			BlockBehaviour.Properties.of()
					.mapColor(MapColor.CRIMSON_NYLIUM)
					.strength(1.5f)
					.sound(SoundType.AMETHYST));

	/** Le sceau d'Ouroboros qui ferme le chemin de Père : indestructible, il s'ouvre ou résiste. */
	public static final Block FATHER_SEAL = register("father_seal", FatherSealBlock::new,
			BlockBehaviour.Properties.of()
					.mapColor(MapColor.COLOR_RED)
					.strength(-1.0f, 3600000.0f)
					.noLootTable()
					.lightLevel(state -> 4)
					.sound(SoundType.DEEPSLATE_TILES));

	/** Les tuyaux de la salle du trône de Père, qui courent sous tout le pays. */
	public static final Block FATHER_PIPE = register("father_pipe", RotatedPillarBlock::new,
			BlockBehaviour.Properties.of()
					.mapColor(MapColor.METAL)
					.strength(3.0f, 6.0f)
					.noOcclusion()
					.requiresCorrectToolForDrops()
					.sound(SoundType.COPPER));

	/** Un point de sang du cercle national : indestructible, on le scelle par un contre-cercle. */
	public static final Block BLOOD_CREST = register("blood_crest", BloodCrestBlock::new,
			BlockBehaviour.Properties.of()
					.mapColor(MapColor.COLOR_RED)
					.strength(-1.0f, 3600000.0f)
					.noLootTable()
					.lightLevel(state -> state.getValue(BloodCrestBlock.SEALED) ? 0 : 6)
					.sound(SoundType.DEEPSLATE_TILES));

	/** Le minerai de pierre rouge, sous le temple de Liore : des éclats de Pierre impure. */
	public static final Block RED_STONE_ORE = register("red_stone_ore", Block::new,
			BlockBehaviour.Properties.of()
					.mapColor(MapColor.SAND)
					.strength(3.0f, 3.0f)
					.requiresCorrectToolForDrops()
					.lightLevel(state -> 3)
					.sound(SoundType.AMETHYST));

	/** Les briques claires des villes d'Amestris, de Central à Dublith. */
	public static final Block AMESTRIAN_BRICKS = register("amestrian_bricks", Block::new,
			BlockBehaviour.Properties.of()
					.mapColor(MapColor.SAND)
					.strength(2.0f, 6.0f)
					.requiresCorrectToolForDrops()
					.sound(SoundType.STONE));

	/** Les briques rouges des pavillons de Xing. */
	public static final Block XING_BRICKS = register("xing_bricks", Block::new,
			BlockBehaviour.Properties.of()
					.mapColor(MapColor.COLOR_RED)
					.strength(2.0f, 6.0f)
					.requiresCorrectToolForDrops()
					.sound(SoundType.MUD_BRICKS));

	/** La neige tassée en blocs des remparts de Briggs. */
	public static final Block BRIGGS_PACKED_SNOW = register("briggs_packed_snow", Block::new,
			BlockBehaviour.Properties.of()
					.mapColor(MapColor.SNOW)
					.strength(0.8f)
					.sound(SoundType.SNOW));

	private FmabBlocks() {
	}

	private static Block register(String name, Function<BlockBehaviour.Properties, Block> factory,
			BlockBehaviour.Properties properties) {
		return Blocks.register(ResourceKey.create(Registries.BLOCK, Fmab.id(name)), factory, properties);
	}

	public static void register() {
		// Le chargement de la classe suffit.
	}
}
