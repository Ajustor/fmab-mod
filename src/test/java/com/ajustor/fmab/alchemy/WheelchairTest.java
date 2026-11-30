package com.ajustor.fmab.alchemy;

import com.ajustor.fmab.TestBootstrap;
import com.ajustor.fmab.entity.WheelchairEntity;
import com.ajustor.fmab.gate.Wheelchairs;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Les règles du fauteuil roulant : deux bras pour rouler, ramper sans jambes, des rampes. */
class WheelchairTest {
	/** {@link WheelchairEntity#handles} charge la classe du fauteuil, un Mob : il faut le jeu amorcé. */
	@BeforeAll
	static void bootstrap() {
		TestBootstrap.init();
	}

	@Test
	void turningTheWheelsTakesBothArms() {
		assertTrue(Wheelchairs.canPropel(true, true));
		assertFalse(Wheelchairs.canPropel(true, false));
		assertFalse(Wheelchairs.canPropel(false, true));
		assertFalse(Wheelchairs.canPropel(false, false));
	}

	@Test
	void withoutLegsOneCrawlsUnlessSomethingCarriesYou() {
		assertTrue(Wheelchairs.mustCrawl(true, false, false, false));
		// Un fauteuil, un cheval : on est porté.
		assertFalse(Wheelchairs.mustCrawl(true, true, false, false));
		// En vol (créatif, élytres, spectateur) ou au lit, on ne rampe pas.
		assertFalse(Wheelchairs.mustCrawl(true, false, true, false));
		assertFalse(Wheelchairs.mustCrawl(true, false, false, true));
		// Avec au moins une jambe, on marche.
		assertFalse(Wheelchairs.mustCrawl(false, false, false, false));
	}

	@Test
	void aPushedWheelchairIsSentEveryTickRightInFrontOfThePusher() {
		// Une position sur trois, et l'occupant le voyait avancer par à-coups.
		assertEquals(1, WheelchairEntity.UPDATE_INTERVAL);
		// Vers le sud (yRot 0), le fauteuil est au sud de celui qui pousse, aux poignées.
		Vec3 ahead = WheelchairEntity.handles(new Vec3(10, 64, 10), 0);
		assertEquals(10, ahead.x, 1e-6);
		assertEquals(64, ahead.y, 1e-6);
		assertEquals(10.95, ahead.z, 1e-6);
	}

	@Test
	void aWheelchairClimbsSlabsButNotFullBlocks() {
		assertEquals(0.5f, WheelchairEntity.STEP);
	}
}
