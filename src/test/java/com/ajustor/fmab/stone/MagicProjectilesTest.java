package com.ajustor.fmab.stone;

import com.ajustor.fmab.alchemy.TestGlyphs;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** La magie d'un autre monde passe à travers une Pierre vivante : les sorts de Mushoku ne se défont pas. */
class MagicProjectilesTest {
	@Test
	void mushokuSpellsAreMagicAndTheModStaysOptional() throws Exception {
		Path tag = TestGlyphs.resources().resolve("data/fmab/tags/entity_type/magic_projectiles.json");
		JsonObject spell = null;
		for (JsonElement value : JsonParser.parseString(Files.readString(tag)).getAsJsonObject().getAsJsonArray("values")) {
			if (value.isJsonObject() && "mushoku:spell_projectile".equals(value.getAsJsonObject().get("id").getAsString())) {
				spell = value.getAsJsonObject();
			}
		}
		assertTrue(spell != null, "les sorts de Mushoku sont de la magie");
		assertFalse(spell.get("required").getAsBoolean(), "sans Mushoku installé, le tag doit quand même se charger");
	}
}
