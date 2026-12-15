package com.ajustor.fmab.homunculus;

import com.ajustor.fmab.TestBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Les homonculus d'une Pierre vivante : leur création, ceux qu'ils épargnent, leurs missions. */
class StoneHomunculiTest {
	private static final UUID MASTER = UUID.randomUUID();
	private static final UUID OTHER = UUID.randomUUID();

	@BeforeAll
	static void bootstrap() {
		TestBootstrap.init();
	}

	@Test
	void onlyARichEnoughLivingStoneCreates() {
		assertEquals("homunculus.fmab.create.not_stone", HomunculusCreation.refusal(0, 0), "pas une Pierre vivante");
		assertEquals("homunculus.fmab.create.too_few", HomunculusCreation.refusal(HomunculusCreation.SOULS - 1, 0));
		assertEquals("homunculus.fmab.create.too_many",
				HomunculusCreation.refusal(1000, HomunculusCreation.MAX_SERVANTS), "déjà tous ses homonculus");
		assertNull(HomunculusCreation.refusal(HomunculusCreation.SOULS, HomunculusCreation.MAX_SERVANTS - 1));
	}

	@Test
	void theSevenSinsCanBeCreated() {
		assertEquals(java.util.List.of("lust", "gluttony", "envy", "greed", "sloth", "wrath", "pride"),
				java.util.List.copyOf(HomunculusCreation.SINS.keySet()));
	}

	@Test
	void aServantSparesItsMasterAndTheCause() {
		assertFalse(HomunculusRules.servantAttacks(MASTER, MASTER, null, true, true), "jamais son maître");
		assertFalse(HomunculusRules.servantAttacks(MASTER, OTHER, MASTER, false, true), "jamais un rallié");
		assertFalse(HomunculusRules.servantAttacks(MASTER, OTHER, null, false, false),
				"un passant qui ne fait rien : il l'ignore");
		assertTrue(HomunculusRules.servantAttacks(MASTER, OTHER, null, true, false), "celui qu'il traque");
		assertTrue(HomunculusRules.servantAttacks(MASTER, OTHER, MASTER, true, false),
				"un rallié que son maître lui ordonne de traquer");
		assertTrue(HomunculusRules.servantAttacks(MASTER, OTHER, null, false, true), "un ennemi de son maître");
		assertTrue(HomunculusRules.servantAttacks(MASTER, OTHER, UUID.randomUUID(), false, true),
				"rallié à une autre cause, il n'est pas épargné s'il frappe");
	}

	@Test
	void aHuntEndsWithItsPreyOrItsTime() {
		assertEquals(HomunculusRules.MissionState.GO_ON, HomunculusRules.mission(true, true, 20, 100));
		assertEquals(HomunculusRules.MissionState.OVER, HomunculusRules.mission(true, false, 0, 100), "la proie partie");
		assertEquals(HomunculusRules.MissionState.OVER,
				HomunculusRules.mission(true, true, 2, HomunculusRules.MISSION_TICKS), "cinq minutes passées");
	}

	@Test
	void aRallyWaitsForAnAnswerThenGoesHome() {
		assertEquals(HomunculusRules.MissionState.GO_ON, HomunculusRules.mission(false, true, 3, 100));
		assertEquals(HomunculusRules.MissionState.REFUSED,
				HomunculusRules.mission(false, true, HomunculusRules.RALLY_WALK_AWAY + 1, 100), "il s'est éloigné");
		assertEquals(HomunculusRules.MissionState.REFUSED,
				HomunculusRules.mission(false, true, 3, HomunculusRules.RALLY_PATIENCE), "pas de réponse à temps");
		assertEquals(HomunculusRules.MissionState.OVER, HomunculusRules.mission(false, false, 3, 100), "il est parti");
	}
}
