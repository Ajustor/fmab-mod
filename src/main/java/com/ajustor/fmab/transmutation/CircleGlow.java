package com.ajustor.fmab.transmutation;

/**
 * La lueur d'un cercle qu'on active : le tracé s'illumine d'un coup avec les éclairs, éclaire même
 * dans le noir, puis s'éteint doucement, plus longtemps que les éclairs ne crépitent.
 */
public final class CircleGlow {
	/** Durée de la lueur, en ticks (un peu plus d'une seconde et demie). */
	public static final int DURATION = 32;
	/** Le tracé reste à pleine lueur tant que ses éclairs crépitent. */
	static final int HOLD = TransmutationLightning.DURATION;
	private static final int MAX_LIGHT = 15;

	private CircleGlow() {
	}

	/** De 1 (le cercle s'allume) à 0 (il s'est éteint), {@code ticks} après le début de la décharge. */
	public static float intensity(float ticks) {
		if (ticks < 0 || ticks >= DURATION) {
			return 0;
		}
		if (ticks <= HOLD) {
			return 1;
		}
		// Lente au début, plus rapide à la fin : le cercle reste bien lumineux après ses éclairs.
		float t = (ticks - HOLD) / (DURATION - HOLD);
		return 1 - t * t;
	}

	/**
	 * La lumière d'un tracé qui luit : sa lumière de bloc montée jusqu'à la lueur, celle du ciel
	 * inchangée ({@code packed} au format des sommets de Minecraft, bloc × 16 + ciel × 2²⁰).
	 */
	public static int light(int packed, float intensity) {
		int block = (packed >> 4) & 0xF;
		int sky = (packed >> 20) & 0xF;
		int glow = Math.max(block, Math.round(MAX_LIGHT * Math.clamp(intensity, 0f, 1f)));
		return glow << 4 | sky << 20;
	}
}
