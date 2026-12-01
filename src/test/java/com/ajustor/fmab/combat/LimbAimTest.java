package com.ajustor.fmab.combat;

import com.ajustor.fmab.gate.BodyPart;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Le membre visé, selon l'endroit où le regard touche la silhouette. */
class LimbAimTest {
	@Test
	void theLegsAreBelowTheHips() {
		assertEquals(Optional.of(BodyPart.RIGHT_LEG), LimbAim.zone(0.2, 0.5));
		assertEquals(Optional.of(BodyPart.LEFT_LEG), LimbAim.zone(0.2, -0.5));
		assertEquals(Optional.empty(), LimbAim.zone(0.2, 0.0), "entre les jambes, aucune");
	}

	@Test
	void theArmsFlankTheTorso() {
		assertEquals(Optional.of(BodyPart.RIGHT_ARM), LimbAim.zone(0.6, 0.9));
		assertEquals(Optional.of(BodyPart.LEFT_ARM), LimbAim.zone(0.6, -0.9));
		assertEquals(Optional.empty(), LimbAim.zone(0.6, 0.2), "le torse ne se coupe pas");
	}

	@Test
	void theHeadIsNotALimb() {
		assertEquals(Optional.empty(), LimbAim.zone(0.9, 0.9));
		assertEquals(Optional.empty(), LimbAim.zone(-0.1, 0.5));
	}

	/** Face au sud, la main droite est à l'ouest ; face au nord, à l'est. */
	@Test
	void theRightSideFollowsTheBody() {
		assertEquals(1, LimbAim.side(-1, 0, 0), 1e-9);
		assertEquals(1, LimbAim.side(1, 0, 180), 1e-9);
		assertEquals(1, LimbAim.side(0, -1, 90), 1e-9);
	}
}
