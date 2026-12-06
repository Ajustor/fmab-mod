package com.ajustor.fmab.transmutation;

import com.ajustor.fmab.TestBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le tunnel taille la pierre et la terre ; un minerai, seulement si le cercle porte le symbole de son élément. */
class TunnelOresTest {
	@BeforeAll
	static void bootstrap() {
		TestBootstrap.init();
	}

	@Test
	void aTunnelAlwaysCutsStoneAndEarth() {
		assertTrue(Works.bores(true, false, Optional.empty(), Set.of("earth")));
		assertFalse(Works.bores(false, false, Optional.empty(), Set.of("earth")), "ni l'un ni l'autre : rien");
	}

	@Test
	void anOreStaysUnlessTheCircleBearsItsElement() {
		assertFalse(Works.bores(false, true, Optional.of("iron"), Set.of("earth")),
				"sans le symbole du Fer, le minerai de fer reste en place");
		assertTrue(Works.bores(false, true, Optional.of("iron"), Set.of("earth", "iron")),
				"avec un satellite Fer, le tunnel le prend");
		assertFalse(Works.bores(false, true, Optional.empty(), Set.of("earth", "iron")),
				"un minerai sans élément connu reste en place");
	}
}
