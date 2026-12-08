package com.ajustor.fmab.transmutation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** L'ampleur des recompositions : les valeurs permises, la molette, et ce que paie la concentration. */
class ScaleTest {
	@Test
	void onlyTheOfferedScalesAreKept() {
		assertEquals(1, Scale.valid(0));
		assertEquals(1, Scale.valid(-5));
		assertEquals(8, Scale.valid(9));
		assertEquals(16, Scale.valid(16));
		assertEquals(64, Scale.valid(1000));
	}

	@Test
	void theWheelStepsThroughTheScalesWithoutWrapping() {
		assertEquals(8, Scale.step(1, 1));
		assertEquals(64, Scale.step(16, 1));
		assertEquals(64, Scale.step(64, 1));
		assertEquals(16, Scale.step(64, -1));
		assertEquals(1, Scale.step(1, -1));
	}

	@Test
	void extraCopiesArePaidInConcentrationUnlessByAStone() {
		// Un par un, comme avant : la matière de la première fixe le compte (une bûche, huit dalles).
		assertEquals(1, Scale.target(1, 1, 100, false));
		assertEquals(8, Scale.target(1, 8, 100, false));
		// ×64 : assez de concentration pour tout.
		assertEquals(64, Scale.target(64, 1, 100, false));
		// Trois de concentration : six copies en plus seulement.
		assertEquals(7, Scale.target(64, 1, 3, false));
		// À sec, la première seule.
		assertEquals(1, Scale.target(64, 1, 0, false));
		// Une Pierre ne se fatigue pas.
		assertEquals(64, Scale.target(64, 1, 0, true));
	}
}
