package com.ajustor.fmab.alchemy;

import com.ajustor.fmab.alchemy.circle.CircleParser;
import com.ajustor.fmab.alchemy.drawing.Drawing;
import com.ajustor.fmab.alchemy.drawing.SimpleCircles;
import com.ajustor.fmab.alchemy.glyph.GlyphRecognizer;
import com.ajustor.fmab.alchemy.glyph.Rank;
import com.ajustor.fmab.alchemy.rules.Analysis;
import com.ajustor.fmab.alchemy.rules.CircleAnalyzer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Le cercle simple de deux éléments fondus : un hexagramme dans un hexagone, à la portée d'un Alchimiste. */
class FusedCircleTest {
	private final CircleParser parser = new CircleParser(new GlyphRecognizer(TestGlyphs.all().values()));
	private final CircleAnalyzer analyzer = new CircleAnalyzer(TestGlyphs.combinations(), TestGlyphs.all().values());

	@Test
	void humanAndFleshFusedMakeAChimera() {
		Drawing circle = SimpleCircles.fused(TestGlyphs.all().get("fmab:chair"), TestGlyphs.all().get("fmab:humain"),
				TestGlyphs.all().get("fmab:decomposer"));
		Analysis a = analyzer.analyze(parser.parse(circle), Rank.ALCHEMIST, null);
		assertEquals(Analysis.Outcome.WORKS, a.outcome(), () -> a.issues().toString());
		assertEquals("fmab:chimera", a.effects().getFirst().combination().effect());
		assertEquals(Rank.ALCHEMIST, a.requiredRank(), "la fusion demande un Alchimiste");
	}
}
