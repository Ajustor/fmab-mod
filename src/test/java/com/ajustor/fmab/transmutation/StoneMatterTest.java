package com.ajustor.fmab.transmutation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** La Pierre paie en âmes la matière qui manque, au prorata : une âme entamée sert aux échanges suivants. */
class StoneMatterTest {
	@Test
	void aSoulReplacesADiamondsMass() {
		assertEquals(1, MaterialPool.soulsFor(1), "le moindre manque coûte une âme");
		assertEquals(1, MaterialPool.soulsFor(MaterialPool.MASS_PER_SOUL));
		assertEquals(2, MaterialPool.soulsFor(MaterialPool.MASS_PER_SOUL + 1));
		assertEquals(5, MaterialPool.soulsFor(5 * MaterialPool.MASS_PER_SOUL));
	}

	@Test
	void aSoulStartedPaysTheNextExchanges() {
		int soul = MaterialPool.MASS_PER_SOUL;
		assertEquals(new MaterialPool.Payment(1, soul - 1), MaterialPool.payment(1, 0),
				"cuire un morceau entame une âme");
		assertEquals(new MaterialPool.Payment(0, soul - 2), MaterialPool.payment(1, soul - 1),
				"le morceau suivant se paie sur l'âme entamée");
		assertEquals(new MaterialPool.Payment(1, soul - 3), MaterialPool.payment(4, 1),
				"le reste d'abord, puis une âme");
		assertEquals(new MaterialPool.Payment(2, 0), MaterialPool.payment(2 * soul, 0));
		assertEquals(new MaterialPool.Payment(0, 0), MaterialPool.payment(5, 5));
	}
}
