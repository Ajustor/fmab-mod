package com.ajustor.fmab.stone;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;

/**
 * Ce que vaut l'âme d'un être, qu'on l'absorbe ou qu'on le sacrifie. Un humain (un joueur, un
 * villageois) vaut {@link #HUMAN} âmes. Le reste vaut selon sa force de vie : {@link #BEAST} âmes
 * pour vingt points de vie (un zombie), une au moins (un poulet), soixante-quinze pour le Warden et
 * ses cinq cents points.
 */
public final class Souls {
	public static final int HUMAN = 12;
	/** Les âmes d'une bête de vingt points de vie. */
	public static final int BEAST = 3;
	private static final double BEAST_HEALTH = 20;

	private Souls() {
	}

	public static int of(LivingEntity being) {
		return human(being) ? HUMAN : forHealth(being.getMaxHealth());
	}

	public static boolean human(LivingEntity being) {
		return being instanceof Player || being instanceof AbstractVillager;
	}

	/** Les âmes d'une bête de tant de points de vie : trois pour vingt, une au moins. */
	public static int forHealth(double maxHealth) {
		return Math.max(1, (int) Math.round(maxHealth * BEAST / BEAST_HEALTH));
	}
}
