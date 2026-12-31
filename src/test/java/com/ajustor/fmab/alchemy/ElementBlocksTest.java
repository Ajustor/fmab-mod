package com.ajustor.fmab.alchemy;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Les blocs du monde que chaque élément reconnaît (tags {@code fmab:element/<élément>} côté blocs) :
 * la Terre du Nether et de l'End comme celle de l'Overworld, et un tag pour chaque matière qu'on peut
 * dresser en mur ou en pique.
 */
class ElementBlocksTest {
	private static List<String> values(String element) throws IOException {
		Path tag = TestGlyphs.resources().resolve("data/fmab/tags/block/element/" + element + ".json");
		assertTrue(Files.exists(tag), "pas de tag de blocs pour " + element);
		return JsonParser.parseString(Files.readString(tag)).getAsJsonObject().getAsJsonArray("values").asList()
				.stream().map(ElementBlocksTest::id).toList();
	}

	private static String id(JsonElement v) {
		return v.isJsonObject() ? v.getAsJsonObject().get("id").getAsString() : v.getAsString();
	}

	@Test
	void earthCoversTheNetherAndTheEnd() throws IOException {
		List<String> earth = values("earth");
		for (String wanted : List.of("#minecraft:base_stone_nether", "#minecraft:terracotta", "minecraft:end_stone",
				"minecraft:soul_sand", "minecraft:cobbled_deepslate", "minecraft:smooth_sandstone")) {
			assertTrue(earth.contains(wanted), "la Terre devrait reconnaître " + wanted);
		}
	}

	@Test
	void earthLeavesOresAndPortalsAlone() throws IOException {
		for (String id : values("earth")) {
			assertFalse(id.contains("ore"), "les minerais ne sont pas de la Terre : " + id);
			assertFalse(id.contains("obsidian"), "l'obsidienne garde les portails : " + id);
		}
	}

	@Test
	void everyMatterElementHasItsBlocks() throws IOException {
		for (String element : Set.of("earth", "water", "wood", "plant", "fiber", "flesh", "calcium", "crystal",
				"carbon", "sulfur", "mercury", "iron", "gold", "copper", "netherite", "aluminum", "lead", "nickel",
				"silver", "tin", "zinc", "titanium", "palladium", "vibranium", "uru")) {
			assertFalse(values(element).isEmpty(), element);
		}
	}
}
