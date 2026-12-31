package com.ajustor.fmab.gate;

import com.ajustor.fmab.gate.HumanTaboo.Onlooker;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le seul tabou de la loi : la transmutation humaine, et seulement devant un témoin. */
class HumanTabooTest {
	private static final Onlooker WITNESS = new Onlooker(10, true, true);
	private static final Onlooker BEHIND_A_WALL = new Onlooker(3, true, false);
	private static final Onlooker ASLEEP = new Onlooker(3, false, true);
	private static final Onlooker TOO_FAR = new Onlooker(HumanTaboo.SIGHT + 0.1, true, true);

	@Test
	void unseenTheLawKnowsNothing() {
		assertFalse(HumanTaboo.condemned(false, List.of()), "personne");
		assertFalse(HumanTaboo.condemned(false, List.of(BEHIND_A_WALL)), "derrière un mur");
		assertFalse(HumanTaboo.condemned(false, List.of(ASLEEP)), "endormi");
		assertFalse(HumanTaboo.condemned(false, List.of(TOO_FAR)), "trop loin");
		assertFalse(HumanTaboo.condemned(false, List.of(BEHIND_A_WALL, ASLEEP, TOO_FAR)),
				"trois qui ne voient pas ne font pas un témoin");
	}

	@Test
	void oneWitnessIsEnough() {
		assertTrue(HumanTaboo.condemned(false, List.of(WITNESS)));
		assertTrue(HumanTaboo.condemned(false, List.of(BEHIND_A_WALL, ASLEEP, WITNESS)));
		assertTrue(HumanTaboo.condemned(false, List.of(new Onlooker(HumanTaboo.SIGHT, true, true))), "à la limite");
	}

	@Test
	void creativeIsNeverPunished() {
		assertFalse(HumanTaboo.condemned(true, List.of(WITNESS)));
	}
}
