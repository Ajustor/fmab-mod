package com.ajustor.fmab.alchemy;

import com.ajustor.fmab.alchemy.exchange.ContentCost;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Recopier un enchantement ou un effet se paie : un livre de Raccommodage ne vaut pas un livre vide. */
class ContentCostTest {
	@Test
	void anEnchantmentCostsByLevelAndRarity() {
		assertEquals(80, ContentCost.enchantment(5, 1, false)); // Tranchant V
		assertEquals(48, ContentCost.enchantment(1, 4, true)); // Raccommodage, trésor
		assertEquals(32, ContentCost.enchantment(1, 8, false)); // Toucher de soie, très rare
		assertTrue(ContentCost.enchantment(1, 1, false) > 0);
	}

	@Test
	void anEffectCostsByStrengthAndLength() {
		assertEquals(4, ContentCost.effect(0, 3600, false)); // Force, 3 min
		assertEquals(8, ContentCost.effect(1, 1800, false)); // Force II
		assertEquals(8, ContentCost.effect(0, 9600, false)); // Force prolongée
		assertEquals(4, ContentCost.effect(0, 1, false)); // Soin instantané
	}
}
