package com.ajustor.fmab.transmutation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Un ouvrage qu'on garde sous la main grandit d'un cran par geste ; celui d'une Pierre vivante, d'emblée. */
class ChannelGrowthTest {
	@Test
	void anAlchemistsWorkGrowsOneNotchPerProlongation() {
		assertEquals(1, Transmutation.growth(1, false));
		assertEquals(7, Transmutation.growth(7, false));
		assertEquals(Transmutation.MAX_GROWTH, Transmutation.growth(Transmutation.MAX_GROWTH, false));
	}

	@Test
	void aLivingStonesWorkIsFullGrownFromTheFirstProlongation() {
		assertEquals(Transmutation.MAX_GROWTH, Transmutation.growth(1, true));
		assertEquals(Transmutation.MAX_GROWTH, Transmutation.growth(5, true), "puis il ne grandit plus");
	}

	@Test
	void holdingTheCircleWithAStoneCostsASoulNowAndThen() {
		assertTrue(Transmutation.channelPaysASoul(1), "la première prolongation paie");
		int paid = 0;
		for (int prolonged = 1; prolonged <= Transmutation.MAX_GROWTH; prolonged++) {
			if (Transmutation.channelPaysASoul(prolonged)) {
				paid++;
			}
		}
		assertEquals(3, paid, "un ouvrage tenu jusqu'au bout : trois âmes");
	}

	/** La maîtrise fait l'Alchimiste, d'où qu'elle vienne (transmutation ou récompense d'Izumi). */
	@Test
	void anApprenticeIsPromotedAsSoonAsMasteryAllows() {
		int needed = com.ajustor.fmab.alchemy.knowledge.Knowledge.ALCHEMIST_MASTERY;
		assertEquals(com.ajustor.fmab.alchemy.glyph.Rank.ALCHEMIST,
				Transmutation.promotes(com.ajustor.fmab.alchemy.glyph.Rank.APPRENTICE, needed));
		assertEquals(null, Transmutation.promotes(com.ajustor.fmab.alchemy.glyph.Rank.APPRENTICE, needed - 1));
		assertEquals(null, Transmutation.promotes(com.ajustor.fmab.alchemy.glyph.Rank.STATE, needed * 10),
				"on ne redescend pas");
		assertEquals(null, Transmutation.promotes(com.ajustor.fmab.alchemy.glyph.Rank.GATE, 0), "la Porte reste");
	}

	/** L'examen d'État n'est plus le seul chemin vers les grands cercles : la pratique y mène aussi. */
	@Test
	void practiceMakesTheMaster() {
		int master = com.ajustor.fmab.alchemy.knowledge.Knowledge.MASTER_MASTERY;
		assertEquals(null, Transmutation.promotes(com.ajustor.fmab.alchemy.glyph.Rank.ALCHEMIST, master - 1));
		assertEquals(com.ajustor.fmab.alchemy.glyph.Rank.STATE,
				Transmutation.promotes(com.ajustor.fmab.alchemy.glyph.Rank.ALCHEMIST, master));
		assertEquals(com.ajustor.fmab.alchemy.glyph.Rank.STATE,
				Transmutation.promotes(com.ajustor.fmab.alchemy.glyph.Rank.APPRENTICE, master), "d'un coup s'il le faut");
	}
}
