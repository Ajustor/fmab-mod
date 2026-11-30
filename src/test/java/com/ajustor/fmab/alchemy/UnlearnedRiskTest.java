package com.ajustor.fmab.alchemy;

import com.ajustor.fmab.alchemy.rules.CircleAnalyzer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Plus on a tracé un glyphe qu'on ne comprend pas encore, moins il fait rebondir le cercle. */
class UnlearnedRiskTest {
	@Test
	void practiceLowersTheRiskOfAGlyph() {
		assertEquals(0.25, CircleAnalyzer.unlearnedRisk(List.of("fmab:terre"), id -> 0), 1e-9, "jamais tracé");
		assertEquals(0.10, CircleAnalyzer.unlearnedRisk(List.of("fmab:terre"), id -> 3 / 5.0), 1e-9,
				"tracé trois fois sur cinq");
		assertEquals(0.05, CircleAnalyzer.unlearnedRisk(List.of("fmab:terre"), id -> 4 / 5.0), 1e-9,
				"tracé quatre fois");
	}

	@Test
	void eachGlyphWeighsByItsOwnPractice() {
		Map<String, Double> practice = Map.of("fmab:terre", 3 / 5.0, "fmab:fixer", 0.0);
		assertEquals(0.35, CircleAnalyzer.unlearnedRisk(List.of("fmab:terre", "fmab:fixer"), practice::get), 1e-9);
	}

	@Test
	void theRiskStaysCapped() {
		assertEquals(CircleAnalyzer.MAX_UNLEARNED_RISK,
				CircleAnalyzer.unlearnedRisk(List.of("a", "b", "c", "d", "e"), id -> 0), 1e-9);
	}
}
