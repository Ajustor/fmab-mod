package com.ajustor.fmab.transmutation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Un cercle qu'on active s'illumine, même dans le noir, puis s'éteint après ses éclairs. */
class CircleGlowTest {
	private static final int DARK = 0;
	private static final int FULL_BRIGHT = 0xF000F0;

	@Test
	void theCircleLightsUpWithItsDischarge() {
		assertEquals(1, CircleGlow.intensity(0));
		assertEquals(1, CircleGlow.intensity(CircleGlow.HOLD));
		assertEquals(0, CircleGlow.intensity(-1), "pas de lueur avant la décharge");
	}

	@Test
	void itOutlastsTheLightningThenGoesOut() {
		assertTrue(CircleGlow.intensity(TransmutationLightning.DURATION) > 0, "la lueur survit aux éclairs");
		float previous = 1;
		for (int t = CircleGlow.HOLD; t < CircleGlow.DURATION; t++) {
			float now = CircleGlow.intensity(t);
			assertTrue(now <= previous, "la lueur ne se rallume pas : " + t);
			previous = now;
		}
		assertEquals(0, CircleGlow.intensity(CircleGlow.DURATION));
	}

	@Test
	void aGlowingCircleIsLitEvenInTheDark() {
		assertEquals(FULL_BRIGHT, CircleGlow.light(FULL_BRIGHT, 0), "le plein jour reste le plein jour");
		assertEquals(15 << 4, CircleGlow.light(DARK, 1), "dans le noir, le tracé brille de lui-même");
		assertEquals(DARK, CircleGlow.light(DARK, 0), "éteint, le tracé prend la lumière du lieu");
	}

	@Test
	void theGlowNeverDimsTheSkyNorABrighterTorch() {
		int skyOnly = 15 << 20;
		assertEquals(skyOnly | 15 << 4, CircleGlow.light(skyOnly, 1));
		int torch = 14 << 4;
		assertEquals(torch, CircleGlow.light(torch, 0.2f), "une torche plus vive que la lueur l'emporte");
	}
}
