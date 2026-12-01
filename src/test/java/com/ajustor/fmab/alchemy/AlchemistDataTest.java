package com.ajustor.fmab.alchemy;

import com.ajustor.fmab.alchemy.glyph.Rank;
import com.ajustor.fmab.data.AlchemistData;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Les données d'alchimiste : la concentration n'en fait plus partie, les anciennes sauvegardes se lisent encore. */
class AlchemistDataTest {
	@Test
	void anOldSaveWithItsConcentrationStillLoads() {
		String old = """
				{"rank": "state", "known": ["earth", "circle"], "concentration": 12.5,
				 "mastery": {"earth": 7}, "granted": [], "familiarity": {"fire": 2}}""";
		AlchemistData data = AlchemistData.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(old)).getOrThrow();
		assertEquals(Rank.STATE, data.rank());
		assertEquals(Set.of("earth", "circle"), data.known());
		assertEquals(Map.of("earth", 7), data.mastery());
		assertEquals(2, data.uses("fire"));
		assertTrue(data.commissioned(), "un ancien Alchimiste d'État garde son titre");
	}

	@Test
	void theTitleIsSavedApartFromTheRank() {
		AlchemistData master = AlchemistData.NEW.withRank(Rank.ALCHEMIST).withRank(Rank.STATE);
		AlchemistData titled = AlchemistData.NEW.withRank(Rank.ALCHEMIST).commission();
		for (AlchemistData data : new AlchemistData[]{master.withRank(Rank.STATE), titled}) {
			var json = AlchemistData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow();
			assertEquals(data, AlchemistData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
		}
		assertTrue(titled.commissioned());
		assertEquals(Rank.ALCHEMIST, titled.rank(), "le titre ne donne pas les cercles du Maître");
		assertTrue(titled.withRank(Rank.STATE).commissioned(), "on garde son grade en gagnant en savoir");
	}

	@Test
	void concentrationGrowsWithPracticeWithoutJumps() {
		assertEquals(20, AlchemistData.practisedConcentration(0), 1e-4);
		assertEquals(30, AlchemistData.practisedConcentration(30), 1e-4);
		assertEquals(40, AlchemistData.practisedConcentration(60), 1e-4);
		assertEquals(70, AlchemistData.practisedConcentration(300), 1e-4);
		assertEquals(100, AlchemistData.practisedConcentration(600), 1e-4);
		assertEquals(100, AlchemistData.practisedConcentration(5000), 1e-4, "plafonnée");
		for (int m = 1; m < 700; m++) {
			float step = AlchemistData.practisedConcentration(m) - AlchemistData.practisedConcentration(m - 1);
			assertTrue(step >= 0 && step < 0.5f, "pas d'à-coup à " + m + " : " + step);
		}
	}

	@Test
	void theReserveNeverFallsBelowTheRankAndTheGateAddsItsOwn() {
		assertEquals(Rank.STATE.maxConcentration(), AlchemistData.NEW.withRank(Rank.STATE).maxConcentration(), 1e-4);
		AlchemistData practised = AlchemistData.NEW.addMastery("earth", 450);
		assertEquals(85, practised.maxConcentration(), 1e-4);
		assertEquals(135, practised.withRank(Rank.GATE).maxConcentration(), 1e-4);
		assertFalse(AlchemistData.NEW.commissioned());
	}

	@Test
	void theSaveNoLongerCarriesTheConcentration() {
		var json = AlchemistData.CODEC.encodeStart(JsonOps.INSTANCE, AlchemistData.NEW.learn("earth")).getOrThrow();
		assertEquals(false, json.getAsJsonObject().has("concentration"));
	}
}
