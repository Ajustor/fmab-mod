package com.ajustor.fmab.transmutation;

import com.ajustor.fmab.TestBootstrap;
import com.ajustor.fmab.alchemy.TestGlyphs;
import com.ajustor.fmab.alchemy.drawing.Vec2;
import com.ajustor.fmab.alchemy.glyph.GlyphRecognizer;
import com.ajustor.fmab.item.Tomes;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Les métaux du mod MCU (titane, palladium, vibranium, uru) sont des éléments comme les autres quand ce
 * mod est là, et rien n'en paraît quand il n'y est pas : tout ce qui le cite reste facultatif.
 */
class McuMetalsTest {
	/** Chaque élément et son glyphe. */
	private static final Map<String, String> GLYPHS = Map.of("titanium", "titane", "palladium", "palladium",
			"vibranium", "vibranium", "uru", "uru");
	/** Les minerais de MCU, que ce mod ne range dans aucun tag commun. */
	private static final Map<String, List<String>> MINED = Map.of(
			"titanium", List.of("mcu:titanium_ore", "mcu:deepslate_titanium_ore"),
			"palladium", List.of("mcu:palladium_ore", "mcu:deepslate_palladium_ore", "mcu:asteroid_palladium_ore"),
			"vibranium", List.of("mcu:vibranium_ore", "mcu:asteroid_vibranium_ore"),
			"uru", List.of("mcu:uru_ore"));

	@BeforeAll
	static void bootstrap() {
		TestBootstrap.init();
	}

	@Test
	void everyReferenceToMcuIsOptional() throws IOException {
		int cited = 0;
		try (Stream<Path> files = Files.walk(TestGlyphs.resources().resolve("data"))) {
			for (Path f : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
				String text = Files.readString(f);
				if (!text.contains("\"mcu:") && !text.contains("\"#mcu:")) {
					continue;
				}
				cited++;
				JsonObject json = JsonParser.parseString(text).getAsJsonObject();
				if (!json.has("values") || !json.get("values").isJsonArray()) {
					assertTrue(needsMcu(json), f + " cite MCU : il ne doit se charger qu'avec lui");
					continue;
				}
				for (JsonElement value : json.getAsJsonArray("values")) {
					if (id(value).startsWith("mcu:") || id(value).startsWith("#mcu:")) {
						assertTrue(optional(value), f + " : sans MCU, " + id(value) + " empêcherait le tag de se charger");
					}
				}
			}
		}
		assertTrue(cited > 0, "aucune donnée ne cite MCU");
	}

	@Test
	void eachMetalIsACompleteElement() throws IOException {
		for (var metal : GLYPHS.entrySet()) {
			String element = metal.getKey();
			JsonObject glyph = read("fmab/fmab/glyph/" + metal.getValue() + ".json");
			assertEquals(element, glyph.get("element").getAsString());
			assertTrue(needsMcu(glyph), element + " : le glyphe ne se montre qu'avec MCU");
			assertTrue(ItemCompositions.ELEMENTS.contains(element), element + " entre dans les compositions");
			for (String[] circle : new String[][]{{"dismantling", "decompose", "fmab:dismantle"},
					{"recomposition", "recompose", "fmab:recompose"}}) {
				JsonObject combination = read("fmab/fmab/combination/" + element + "_" + circle[0] + ".json");
				assertTrue(needsMcu(combination), element + " : " + circle[0]);
				var found = TestGlyphs.combinations().find(Set.of(element), circle[1]).orElseThrow();
				assertEquals(circle[2], found.effect(), element);
			}
			JsonObject exchange = read("fmab/fmab/exchange/" + element + ".json");
			// Sans MCU, le titane d'un autre mod n'a pas de cercle : il ne doit pas entrer dans les compositions.
			assertTrue(needsMcu(exchange), element + " : la table d'échange");
			JsonObject values = exchange.getAsJsonObject("values");
			assertEquals(9, values.get("#c:ingots/" + element).getAsInt());
			Map<String, JsonElement> tag = tag("fmab/tags/item/element/" + element + ".json");
			assertEquals(values.keySet(), tag.keySet(), element + " : le tag et la table d'échange disent la même matière");
		}
	}

	@Test
	void mcuOresBreakUnderACircle() throws IOException {
		Map<String, JsonElement> ores = tag("fmab/tags/block/ores.json");
		assertTrue(ores.containsKey("#c:ores"), "les minerais des autres mods restent des minerais");
		for (var mined : MINED.entrySet()) {
			JsonObject values = read("fmab/fmab/exchange/" + mined.getKey() + ".json").getAsJsonObject("values");
			for (String ore : mined.getValue()) {
				assertTrue(ores.containsKey(ore), ore + " doit se briser sous un cercle");
				assertEquals(9, values.get(ore).getAsInt(), ore + " donne un métal brut, qui fait un lingot");
			}
		}
		assertEquals(1 + MINED.values().stream().mapToInt(List::size).sum(), ores.size(), ores.keySet().toString());
	}

	@Test
	void mcusUniqueObjectsCannotBeCopied() throws IOException {
		Map<String, JsonElement> excluded = tag("fmab/tags/item/not_recomposable.json");
		for (String unique : List.of("power_stone", "power_orb", "reality_stone", "aether_vessel", "space_stone",
				"space_vessel", "time_stone", "soul_stone", "soul_vessel", "mind_stone", "eye_of_agamotto",
				"eye_of_agamotto_empty", "loki_scepter", "loki_scepter_empty", "infinity_gauntlet", "mjolnir",
				"stormbreaker", "new_element")) {
			assertTrue(excluded.containsKey("mcu:" + unique), unique + " est unique");
		}
		for (String ordinary : List.of("containment_orb", "vibranium_shield", "mark3_chestplate")) {
			assertFalse(excluded.containsKey("mcu:" + ordinary), ordinary + " se fabrique : il se recompose");
		}
	}

	@Test
	void theTomeIsOnlyFoundWithMcu() throws IOException {
		assertTrue(Tomes.ALL.contains(Tomes.OTHER_WORLD_METALS));
		assertFalse(Tomes.available().contains(Tomes.OTHER_WORLD_METALS), "sans MCU, pas de tome");
		assertEquals(Tomes.ALL.size() - 1, Tomes.available().size(), "les autres tomes ne dépendent de rien");
		assertEquals(Set.copyOf(GLYPHS.values().stream().map(g -> "fmab:" + g).toList()),
				Set.copyOf(Tomes.OTHER_WORLD_METALS.glyphs()));
		assertTrue(needsMcu(read("fmab/villager_trade/librarian/tome_other_world_metals.json")));
		JsonElement sold = tag("minecraft/tags/villager_trade/librarian/level_4.json")
				.get("fmab:librarian/tome_other_world_metals");
		assertTrue(sold != null && optional(sold), "sans MCU, le bibliothécaire garde ses autres échanges");
	}

	/** À toutes les tailles et de travers, le palladium n'est pas la nethérite, son plus proche voisin. */
	@Test
	void eachGlyphIsReadAtEverySizeAndTilt() {
		var all = new GlyphRecognizer(TestGlyphs.all().values());
		for (String name : GLYPHS.values()) {
			for (double size = 2.5; size <= 6; size += 0.5) {
				for (double tilt : new double[]{-15, -10, 0, 10, 15}) {
					assertEquals("fmab:" + name, all.recognize(TestGlyphs.drawn(name, new Vec2(16, 16), size, tilt))
							.map(m -> m.glyph().id()).orElse(""), name + " taille " + size + " rotation " + tilt);
				}
			}
		}
	}

	/** Aucun de ces glyphes ne passe pour un autre, de loin, ni aucun autre pour l'un d'eux. */
	@Test
	void noGlyphIsMistakenForAnother() {
		var all = new GlyphRecognizer(TestGlyphs.all().values());
		for (String name : GLYPHS.values()) {
			String id = "fmab:" + name;
			var alone = new GlyphRecognizer(List.of(TestGlyphs.get(name)));
			for (double size : new double[]{3, 4, 5, 6}) {
				double own = 0;
				double nearest = Double.MAX_VALUE;
				for (var distance : all.distances(TestGlyphs.drawn(name, new Vec2(16, 16), size, 0)).entrySet()) {
					if (distance.getKey().id().equals(id)) {
						own = distance.getValue();
					} else {
						nearest = Math.min(nearest, distance.getValue());
					}
				}
				assertTrue(own * 2 < nearest, id + " ressemble trop à un autre : " + own + " contre " + nearest);
				for (var other : TestGlyphs.all().values()) {
					if (!other.id().equals(id)) {
						assertTrue(alone.recognize(TestGlyphs.drawn(other.id().substring("fmab:".length()),
								new Vec2(16, 16), size, 0)).isEmpty(), other.id() + " passe pour " + id);
					}
				}
			}
		}
	}

	private static JsonObject read(String file) throws IOException {
		return JsonParser.parseString(Files.readString(TestGlyphs.resources().resolve("data").resolve(file))).getAsJsonObject();
	}

	/** Les entrées d'un tag, par identifiant. */
	private static Map<String, JsonElement> tag(String file) throws IOException {
		Map<String, JsonElement> out = new LinkedHashMap<>();
		read(file).getAsJsonArray("values").forEach(v -> out.put(id(v), v));
		return out;
	}

	private static String id(JsonElement value) {
		return value.isJsonObject() ? value.getAsJsonObject().get("id").getAsString() : value.getAsString();
	}

	private static boolean optional(JsonElement value) {
		return value.isJsonObject() && value.getAsJsonObject().has("required")
				&& !value.getAsJsonObject().get("required").getAsBoolean();
	}

	/** Ce fichier ne se charge qu'avec MCU (la condition de chargement de Fabric). */
	private static boolean needsMcu(JsonObject json) {
		return json.has("fabric:load_conditions") && json.getAsJsonArray("fabric:load_conditions").asList().stream()
				.map(JsonElement::getAsJsonObject)
				.anyMatch(c -> c.get("condition").getAsString().equals("fabric:any_mods_loaded")
						&& c.getAsJsonArray("values").size() == 1
						&& c.getAsJsonArray("values").get(0).getAsString().equals("mcu"));
	}
}
