package com.ajustor.fmab.transmutation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** La Pierre paie en âmes la matière qui manque. */
class StoneMatterTest {
	@Test
	void aSoulReplacesADiamondsMass() {
		assertEquals(1, MaterialPool.soulsFor(1), "le moindre manque coûte une âme");
		assertEquals(1, MaterialPool.soulsFor(MaterialPool.MASS_PER_SOUL));
		assertEquals(2, MaterialPool.soulsFor(MaterialPool.MASS_PER_SOUL + 1));
		assertEquals(5, MaterialPool.soulsFor(5 * MaterialPool.MASS_PER_SOUL));
	}
}
