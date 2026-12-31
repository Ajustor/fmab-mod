package com.ajustor.fmab.registry;

import com.ajustor.fmab.Fmab;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/**
 * Ce que chaque glyphe d'élément vise. Les blocs et items concernés sont listés dans des tags, donc
 * modifiables par data pack : {@code data/fmab/tags/block/element/earth.json}, etc.
 */
public final class FmabTags {
	private FmabTags() {
	}

	/** Ce que le burin peut graver : la pierre et le métal. */
	public static final TagKey<Block> ENGRAVABLE = TagKey.create(Registries.BLOCK, Fmab.id("engravable"));

	/**
	 * Les minerais, de tous les mods : ceux du tag commun {@code c:ores}, et ceux que leur mod n'y range
	 * pas (MCU).
	 */
	public static final TagKey<Block> ORES = TagKey.create(Registries.BLOCK, Fmab.id("ores"));

	/** Vêtements sur lesquels on peut broder un cercle. */
	public static final TagKey<Item> EMBROIDERABLE = TagKey.create(Registries.ITEM, Fmab.id("embroiderable"));

	/**
	 * Objets qu'aucune transmutation ne défait ni ne recopie : la Pierre philosophale, et les objets
	 * uniques du mod MCU (les Pierres d'Infinité, Mjolnir…).
	 */
	public static final TagKey<Item> NOT_RECOMPOSABLE = TagKey.create(Registries.ITEM, Fmab.id("not_recomposable"));

	public static TagKey<Block> elementBlocks(String element) {
		return TagKey.create(Registries.BLOCK, Fmab.id("element/" + element));
	}

	public static TagKey<Item> elementItems(String element) {
		return TagKey.create(Registries.ITEM, Fmab.id("element/" + element));
	}
}
