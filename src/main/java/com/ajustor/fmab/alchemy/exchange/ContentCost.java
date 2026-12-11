package com.ajustor.fmab.alchemy.exchange;

/**
 * Ce que coûte, en plus de l'objet, ce qu'on recopie dedans : les enchantements d'un livre ou d'une
 * épée, les effets d'une potion. Le prix se paie en cristal, la matière de ce qui est enchanté.
 * Sans ce surcoût, un livre de Raccommodage coûterait autant qu'un livre vide.
 */
public final class ContentCost {
	/** Ce que vaut un niveau d'enchantement ordinaire. */
	public static final int PER_LEVEL = 16;
	/** Ce que vaut un niveau d'effet de potion, pour sa durée ordinaire. */
	public static final int PER_EFFECT = 4;
	/** Au-delà (en ticks), une potion est prolongée : elle vaut le double. */
	public static final int LONG = 3600;

	private ContentCost() {
	}

	/**
	 * Un enchantement : seize de cristal par niveau, le double s'il est rare (coût d'enclume d'au moins
	 * 4), le triple si c'est un trésor (Raccommodage, Glisse sur glace…).
	 */
	public static int enchantment(int level, int anvilCost, boolean treasure) {
		int factor = treasure ? 3 : anvilCost >= 4 ? 2 : 1;
		return PER_LEVEL * Math.max(1, level) * factor;
	}

	/** Un effet : quatre de cristal par niveau, le double s'il dure plus de trois minutes ou sans fin. */
	public static int effect(int amplifier, int duration, boolean infinite) {
		int factor = infinite || duration > LONG ? 2 : 1;
		return PER_EFFECT * (Math.max(0, amplifier) + 1) * factor;
	}
}
