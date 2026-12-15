package com.ajustor.fmab.homunculus;

import com.ajustor.fmab.block.FatherSealBlock;
import com.ajustor.fmab.TestBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Un homonculus de Père tombé pour de bon ne revient plus, et ne ferme plus le chemin de Père. */
class FallenHomunculiTest {
	@BeforeAll
	static void bootstrap() {
		TestBootstrap.init();
	}

	@Test
	void aFallenSinIsRememberedOnce() {
		FallenHomunculi fallen = new FallenHomunculi();
		assertFalse(fallen.fallen("lust"));
		fallen.fall("lust");
		fallen.fall("lust");
		assertTrue(fallen.fallen("lust"));
		assertFalse(fallen.fallen("envy"), "les autres restent debout");
		assertEquals(Set.of("lust"), fallen.all());
	}

	@Test
	void aFallenSinNoLongerAppears() {
		assertTrue(FallenHomunculi.appears(Set.of(), "lust"));
		assertFalse(FallenHomunculi.appears(Set.of("lust"), "lust"));
		assertTrue(FallenHomunculi.appears(Set.of("lust"), "envy"));
	}

	@Test
	void aGuardianFallenElsewhereNoLongerHoldsTheSeal() {
		assertFalse(FatherSealBlock.opensFor("sloth", Set.of(), Set.of()), "ni vu tomber, ni tombé");
		assertTrue(FatherSealBlock.opensFor("sloth", Set.of("sloth"), Set.of()), "vu tomber");
		assertTrue(FatherSealBlock.opensFor("sloth", Set.of(), Set.of("sloth")),
				"tombé ailleurs : il ne reviendra plus, le sceau ne l'attend pas");
	}
}
