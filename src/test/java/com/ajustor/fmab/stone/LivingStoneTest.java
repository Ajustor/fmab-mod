package com.ajustor.fmab.stone;

import com.ajustor.fmab.TestBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Une Pierre vivante se nourrit de ses âmes : sa barre de faim reste pleine, celle des autres ne bouge pas,
 * et ses plaies se referment tant qu'il lui reste des âmes.
 */
class LivingStoneTest {
	@BeforeAll
	static void bootstrap() {
		TestBootstrap.init();
	}

	@Test
	void aLivingStoneIsNeverHungry() {
		assertEquals(20, LivingStone.fed(36, 2));
		assertEquals(20, LivingStone.fed(1, 0));
	}

	@Test
	void aLivingStoneHealsAHeartASecondWhileItHasSouls() {
		assertEquals(2, LivingStone.regeneration(1));
		assertEquals(2, LivingStone.regeneration(500));
		assertEquals(0, LivingStone.regeneration(0), "sans âmes, plus de régénération");
	}

	@Test
	void othersKeepTheirHunger() {
		assertEquals(2, LivingStone.fed(0, 2));
		assertEquals(17, LivingStone.fed(0, 17));
	}

	@Test
	void aHeldHandDoesNotAbsorb() {
		assertTrue(LivingStone.absorbs(50, false), "une Pierre vivante absorbe");
		assertFalse(LivingStone.absorbs(50, true), "main retenue : plus d'accident");
		assertFalse(LivingStone.absorbs(0, false), "pas une Pierre vivante");
	}

	@Test
	void aCondensedStoneTakesThePlaceOfTheLastBlood() {
		assertTrue(LivingStone.takesBloodPlace(1, false), "le dernier sang : la Pierre prend sa place dans la main");
		assertFalse(LivingStone.takesBloodPlace(2, false), "il reste du sang en main : la Pierre va au sac");
		assertFalse(LivingStone.takesBloodPlace(1, true), "en créatif, le sang reste en main");
	}

	@Test
	void aLivingStoneDoesNotLureMonstersWithTheStonesItCarries() {
		assertTrue(PhilosopherStones.lures(true, 0), "une Pierre portée attire les monstres");
		assertFalse(PhilosopherStones.lures(true, 120), "pas sur une Pierre vivante");
		assertFalse(PhilosopherStones.lures(false, 0));
	}
}
