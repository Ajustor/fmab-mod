package com.ajustor.fmab.alchemy.exchange;

import com.ajustor.fmab.alchemy.TestGlyphs;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Les tables d'échange suivent les recettes du jeu : une matière qu'on fabrique à partir d'une autre
 * vaut ce qu'elle a coûté. Sinon, la recomposer coûte moins que la fabriquer, ou la défaire rend plus
 * qu'on n'y a mis (un lingot de netherite défait en huit débris, quatre de plus qu'au départ).
 */
class ExchangeTablesTest {
	private static final Map<String, Integer> VALUES = new HashMap<>();

	@BeforeAll
	static void load() throws IOException {
		Path dir = TestGlyphs.resources().resolve("data/fmab/fmab/exchange");
		try (Stream<Path> files = Files.list(dir)) {
			for (Path file : files.toList()) {
				JsonObject values = JsonParser.parseString(Files.readString(file)).getAsJsonObject()
						.getAsJsonObject("values");
				values.entrySet().forEach(e -> VALUES.putIfAbsent(e.getKey(), e.getValue().getAsInt()));
			}
		}
	}

	private static int value(String id) {
		Integer v = VALUES.get(id);
		if (v == null) {
			throw new AssertionError(id + " n'a pas de valeur d'échange");
		}
		return v;
	}

	@Test
	void aNetheriteIngotIsWorthItsFourScraps() {
		// Quatre débris et quatre lingots d'or : l'or n'entre pas dans le netherite.
		assertEquals(4 * value("minecraft:netherite_scrap"), value("minecraft:netherite_ingot"));
		assertEquals(9 * value("minecraft:netherite_ingot"), value("minecraft:netherite_block"));
		assertEquals(value("#c:ingots/netherite"), value("minecraft:netherite_ingot"));
		assertEquals(value("#c:storage_blocks/netherite"), value("minecraft:netherite_block"));
	}

	@Test
	void craftedMattersAreWorthTheirIngredients() {
		assertEquals(9 * value("minecraft:sulfur"), value("minecraft:potent_sulfur"), "neuf soufres");
		assertEquals(value("minecraft:sulfur"), 4 * value("minecraft:sulfur_spike"), "quatre pics de soufre");
		assertEquals(3 * value("minecraft:sugar"), value("minecraft:honey_bottle"), "trois sucres");
		assertEquals(9 * value("minecraft:melon_slice"), value("minecraft:melon"), "neuf tranches");
		assertEquals(4 * value("minecraft:pointed_dripstone"), value("minecraft:dripstone_block"), "quatre pointes");
		assertEquals(4 * value("minecraft:amethyst_shard"), value("minecraft:amethyst_block"), "quatre éclats");
		assertEquals(9 * value("minecraft:emerald"), value("minecraft:emerald_block"));
		assertEquals(9 * value("minecraft:lapis_lazuli"), value("minecraft:lapis_block"));
	}

	@Test
	void netherGoldOreIsWorthAllTheNuggetsItCanDrop() {
		// Il donne de deux à six pépites : moins cher, le recomposer puis le miner ferait de l'or de rien.
		assertEquals(6 * value("#c:nuggets/gold"), value("minecraft:nether_gold_ore"));
	}

	@Test
	void everyCrystalHasAValue() throws IOException {
		Path tag = TestGlyphs.resources().resolve("data/fmab/tags/item/element/crystal.json");
		for (JsonElement v : JsonParser.parseString(Files.readString(tag)).getAsJsonObject().getAsJsonArray("values")) {
			String id = v.isJsonObject() ? v.getAsJsonObject().get("id").getAsString() : v.getAsString();
			if (id.startsWith("minecraft:")) {
				assertTrue(VALUES.containsKey(id), id + " est un cristal sans valeur : le cercle l'ignore");
			}
		}
	}

	@Test
	void grassBlocksAreEarth() throws IOException {
		// Depuis la 26.2, #minecraft:dirt ne compte plus l'herbe, le podzol ni le mycélium : sans leur
		// propre tag, ils n'ont plus d'élément et le cercle ne les défait pas.
		Path tag = TestGlyphs.resources().resolve("data/fmab/tags/item/element/earth.json");
		String values = JsonParser.parseString(Files.readString(tag)).getAsJsonObject().getAsJsonArray("values").toString();
		assertTrue(values.contains("\"#minecraft:grass_blocks\""), "l'herbe devrait être de la terre");
		assertEquals(value("#minecraft:dirt"), value("#minecraft:grass_blocks"), "l'herbe vaut la terre");
	}

	@Test
	void sculkIsCalcium() throws IOException {
		// Sans recette ni table, la sculk n'avait aucun élément : le cercle l'ignorait.
		for (String id : List.of("minecraft:sculk", "minecraft:sculk_vein", "minecraft:sculk_sensor",
				"minecraft:sculk_shrieker", "minecraft:sculk_catalyst")) {
			assertTrue(tagged("item", "calcium", id), id + " devrait être de la chaux");
			assertTrue(tagged("block", "calcium", id), id + " posé devrait être de la chaux");
			assertTrue(value(id) > 0);
		}
	}

	@Test
	void aDriedGhastIsFleshWorthItsRecipe() throws IOException {
		// Organique : de la chair, pas le cristal de ses larmes. Il vaut tout de même ce qu'il coûte.
		assertTrue(tagged("item", "flesh", "minecraft:dried_ghast"));
		assertTrue(tagged("block", "flesh", "minecraft:dried_ghast"), "posé, il se défait aussi");
		assertEquals(8 * value("minecraft:ghast_tear") + value("minecraft:soul_sand"), value("minecraft:dried_ghast"),
				"huit larmes et un sable des âmes");
	}

	@Test
	void aTridentIsARareCrystal() throws IOException {
		// Sans recette, le trident n'avait aucune composition : le cercle l'ignorait. Arme des Noyés,
		// on ne l'a qu'en les battant : il vaut cher, pour qu'on ne le recopie pas pour rien.
		assertTrue(tagged("item", "crystal", "minecraft:trident"));
		assertEquals(64, value("minecraft:trident"));
	}

	private static boolean tagged(String registry, String element, String id) throws IOException {
		Path tag = TestGlyphs.resources().resolve("data/fmab/tags/" + registry + "/element/" + element + ".json");
		return JsonParser.parseString(Files.readString(tag)).getAsJsonObject().getAsJsonArray("values")
				.toString().contains("\"" + id + "\"");
	}

	@Test
	void goldenFoodsTakeTheirGoldFromTheirRecipes() throws IOException {
		// Rangées parmi les fruits et légumes, elles vaudraient une plante : un blé ferait une pomme dorée.
		Path tag = TestGlyphs.resources().resolve("data/fmab/tags/item/composed.json");
		List<String> composed = JsonParser.parseString(Files.readString(tag)).getAsJsonObject()
				.getAsJsonArray("values").asList().stream().map(JsonElement::getAsString).toList();
		assertTrue(composed.containsAll(List.of("minecraft:golden_apple", "minecraft:golden_carrot")), composed.toString());
	}
}
