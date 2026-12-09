package com.ajustor.fmab;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** /fmab souls : ajouter, ôter ou fixer les âmes d'une Pierre vivante, jamais sous zéro. */
class SoulsCommandTest {
	@Test
	void soulsAreAddedRemovedOrSetButNeverNegative() {
		assertEquals(150, FmabCommands.souls(100, FmabCommands.ADD, 50), "ajouter");
		assertEquals(40, FmabCommands.souls(100, FmabCommands.ADD, -60), "ôter");
		assertEquals(0, FmabCommands.souls(10, FmabCommands.ADD, -60), "pas sous zéro");
		assertEquals(7, FmabCommands.souls(100, FmabCommands.SET, 7), "fixer");
		assertEquals(100, FmabCommands.souls(100, FmabCommands.ADD, 0), "voir sans changer");
	}
}
