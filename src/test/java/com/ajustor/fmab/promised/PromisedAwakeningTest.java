package com.ajustor.fmab.promised;

import com.ajustor.fmab.TestBootstrap;
import com.ajustor.fmab.util.ScreenProjection;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le premier éveil du cercle national : son minutage, ses bras, l'œil posé sur l'éclipse. */
class PromisedAwakeningTest {
	@BeforeAll
	static void bootstrap() {
		TestBootstrap.init();
	}

	@Test
	void theStepsFollowEachOther() {
		assertTrue(PromisedAwakening.LOOK_UP < PromisedAwakening.EYE_OPEN, "le regard monte, puis l'œil s'ouvre");
		assertTrue(PromisedAwakening.EYE_OPEN < PromisedAwakening.DESCEND, "l'œil regarde avant qu'on redescende");
		assertTrue(PromisedAwakening.DESCEND < PromisedAwakening.HANDS, "les bras sortent une fois le regard en route");
		int lastWave = PromisedAwakening.HANDS + (PromisedAwakening.WAVES - 1) * PromisedAwakening.WAVE_GAP;
		assertTrue(lastWave < PromisedAwakening.RELEASE, "toutes les vagues sortent avant qu'on rende le regard");
		assertTrue(PromisedAwakening.RELEASE < PromisedAwakening.FLASH, "le regard est rendu avant l'éclair");
		assertTrue(PromisedAwakening.FLASH + 40 < PromisedAwakening.LENGTH, "le titre a le temps d'être lu");
	}

	@Test
	void theHandsComeOutInWaves() {
		List<Integer> waves = new ArrayList<>();
		for (int age = 0; age <= PromisedAwakening.LENGTH; age++) {
			int wave = PromisedAwakening.wave(age);
			if (wave >= 0) {
				waves.add(wave);
			}
		}
		assertEquals(List.of(0, 1, 2, 3), waves, "quatre vagues, chacune une fois");
		assertEquals(0, PromisedAwakening.wave(PromisedAwakening.HANDS));
		assertEquals(-1, PromisedAwakening.wave(PromisedAwakening.HANDS + 1));
	}

	@Test
	void theHandsSurroundThePlayerAndSpreadOut() {
		RandomSource random = RandomSource.create(5);
		double closest = Double.MAX_VALUE, farthest = 0;
		double[] firstWave = new double[PromisedAwakening.HANDS_PER_WAVE];
		for (int wave = 0; wave < PromisedAwakening.WAVES; wave++) {
			for (int i = 0; i < PromisedAwakening.HANDS_PER_WAVE; i++) {
				Vec3 spot = PromisedAwakening.spot(wave, i, random);
				double d = Math.hypot(spot.x, spot.z);
				assertEquals(0, spot.y, "au sol");
				assertTrue(d >= PromisedAwakening.NEAR - 1e-9 && d <= PromisedAwakening.FAR + 1e-9, "à distance : " + d);
				closest = Math.min(closest, d);
				farthest = Math.max(farthest, d);
				if (wave == 0) {
					firstWave[i] = Math.atan2(spot.z, spot.x);
				}
			}
		}
		assertTrue(farthest - closest > 6, "les vagues s'élargissent");
		// Une seule vague fait déjà le tour : aucune moitié du cercle n'est vide.
		boolean east = false, west = false;
		for (double angle : firstWave) {
			east |= Math.cos(angle) > 0.3;
			west |= Math.cos(angle) < -0.3;
		}
		assertTrue(east && west, "les bras de la première vague l'entourent");
	}

	@Test
	void theEyeHesitatesThenOpensWide() {
		assertEquals(0, PromisedAwakening.eyeOpening(0), 1e-6, "fermé avant que le regard soit monté");
		assertEquals(0, PromisedAwakening.eyeOpening(PromisedAwakening.LOOK_UP), 1e-6);
		float half = PromisedAwakening.LOOK_UP + 0.4f * (PromisedAwakening.EYE_OPEN - PromisedAwakening.LOOK_UP);
		assertEquals(0.25f, PromisedAwakening.eyeOpening(half), 1e-6, "il s'entrouvre et hésite");
		assertEquals(1, PromisedAwakening.eyeOpening(PromisedAwakening.EYE_OPEN), 1e-6, "puis grand ouvert");
		float last = 0;
		for (float t = 0; t <= PromisedAwakening.EYE_OPEN + 5; t += 0.5f) {
			float open = PromisedAwakening.eyeOpening(t);
			assertTrue(open >= last - 1e-6, "il ne se referme pas en route");
			last = open;
		}
	}

	@Test
	void theEyeSitsOnTheEclipse() {
		double elevation = Math.toRadians(75);
		double x = Math.cos(elevation), y = Math.sin(elevation);
		// Le regard sur l'éclipse : elle est au centre de l'écran.
		float[] center = ScreenProjection.project(x, y, 0, -90, -75, 70, 480, 270);
		assertNotNull(center);
		assertEquals(240, center[0], 0.01);
		assertEquals(135, center[1], 0.01);
		// Le regard un peu plus bas : elle est plus haut à l'écran, toujours au milieu.
		float[] below = ScreenProjection.project(x, y, 0, -90, -60, 70, 480, 270);
		assertNotNull(below);
		assertTrue(below[1] < 135, "plus haut à l'écran : " + below[1]);
		assertEquals(240, below[0], 0.01);
		// Le regard tourné vers le nord-est : l'est file à droite.
		float[] turned = ScreenProjection.project(1, 0, 0, -120, 0, 70, 480, 270);
		assertNotNull(turned);
		assertTrue(turned[0] > 240, "elle est à droite : " + turned[0]);
		// Dans le dos, on ne la voit pas.
		assertNull(ScreenProjection.project(x, y, 0, 90, 30, 70, 480, 270), "derrière le regard");
	}

	@Test
	void theEyeFollowsTheMoonAcrossTheEclipse() {
		long day = 7 * 24000L;
		assertEquals(75, PromisedAwakening.eclipseAngle(day + 5000), 0.01, "au début, à 75° à l'est");
		assertEquals(90, PromisedAwakening.eclipseAngle(day + 6000), 0.01, "à midi, au zénith");
		assertEquals(120, PromisedAwakening.eclipseAngle(day + 8000), 0.01, "à la fin, passée à l'ouest");
		float last = 0;
		for (long hour = 5000; hour < 8000; hour += 100) {
			float angle = PromisedAwakening.eclipseAngle(day + hour);
			assertTrue(angle > last, "elle avance d'est en ouest");
			last = angle;
		}
		assertEquals(PromisedAwakening.ECLIPSE_ELEVATION, PromisedAwakening.eclipseAngle(day - 24000 + 6000), 0.01,
				"hors du jour de l'éclipse, là où elle commence");
	}

	@Test
	void theLookTurnsTowardTheMoon() {
		float[] east = PromisedAwakening.lookAt(75);
		assertEquals(-90, east[0], 1e-6, "à l'est");
		assertEquals(-75, east[1], 1e-6);
		float[] west = PromisedAwakening.lookAt(120);
		assertEquals(90, west[0], 1e-6, "à l'ouest");
		assertEquals(-60, west[1], 1e-6);
		// Le regard ainsi tourné la met au centre de l'écran.
		for (float angle : new float[] {75, 90, 120}) {
			float[] look = PromisedAwakening.lookAt(angle);
			double a = Math.toRadians(angle);
			float[] at = ScreenProjection.project(Math.cos(a), Math.sin(a), 0, look[0], look[1], 70, 480, 270);
			assertNotNull(at);
			assertEquals(240, at[0], 0.5, "au milieu à " + angle + "°");
			assertEquals(135, at[1], 0.5, "au milieu à " + angle + "°");
		}
	}

	@Test
	void onlyTheFirstAwakeningIsShownInFull() {
		NationalCircle circle = new NationalCircle();
		assertTrue(circle.firstAwakening(), "la première fois, la grande cinématique");
		assertFalse(circle.firstAwakening(), "ensuite, le titre seul");
		assertFalse(circle.firstAwakening());
	}
}
