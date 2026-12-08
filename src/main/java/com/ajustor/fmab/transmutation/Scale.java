package com.ajustor.fmab.transmutation;

import com.ajustor.fmab.alchemy.glyph.Rank;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.stone.LivingStone;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * L'ampleur d'une transmutation : combien de copies une Recomposition fait d'un coup. Qui a vu la
 * Porte (ou est une Pierre vivante) la règle sur la roue des cercles ; les autres recomposent un
 * objet à la fois. Chaque copie en plus se paie de sa matière, prise sur le cercle ou dans le sac
 * (puis, pour une Pierre, en âmes, comme la première), et d'un peu de concentration (rien pour une Pierre).
 */
public final class Scale {
	/** Les ampleurs qu'on peut choisir, de la plus petite à la plus grande. */
	public static final int[] STEPS = {1, 8, 16, 64};
	/** Ce que coûte chaque copie en plus, en concentration (rien pour une Pierre). */
	public static final float CONCENTRATION_PER_COPY = 0.5f;

	private Scale() {
	}

	/** L'ampleur choisie, si ce joueur peut en choisir une ; 1 sinon. */
	public static int of(ServerPlayer player) {
		Integer chosen = FmabAttachments.SCALE.get(player);
		return chosen != null && allowed(player) ? valid(chosen) : 1;
	}

	/** Seuls ceux qui ont vu la Porte, et les Pierres vivantes, règlent l'ampleur. */
	public static boolean allowed(ServerPlayer player) {
		return FmabAttachments.ALCHEMIST.getOrCreate(player).rank().atLeast(Rank.GATE) || LivingStone.is(player);
	}

	/** L'ampleur permise la plus proche au-dessous de celle-ci (1 au moins). */
	public static int valid(int scale) {
		int best = STEPS[0];
		for (int step : STEPS) {
			if (step <= scale) {
				best = step;
			}
		}
		return best;
	}

	/** L'ampleur suivante (ou précédente), en restant dans les bornes. */
	public static int step(int scale, int direction) {
		int i = 0;
		while (i < STEPS.length - 1 && STEPS[i] < valid(scale)) {
			i++;
		}
		return STEPS[Math.clamp(i + Integer.signum(direction), 0, STEPS.length - 1)];
	}

	/** Le joueur choisit son ampleur (depuis la roue des cercles). */
	public static void choose(ServerPlayer player, int scale) {
		if (!allowed(player)) {
			return;
		}
		int chosen = valid(scale);
		FmabAttachments.SCALE.set(player, chosen);
		player.sendOverlayMessage(Component.translatable("wheel.fmab.scale.chosen", chosen));
	}

	/**
	 * Combien de copies viser en tout, la première payée : l'ampleur voulue, sans descendre sous ce
	 * que la matière de la première a déjà donné, et sans plus de copies que la concentration n'en
	 * paie (sauf pour une Pierre, qui ne se fatigue pas).
	 *
	 * @param first         les copies qu'a déjà données la matière de la première
	 * @param concentration la concentration qui reste à l'alchimiste
	 */
	public static int target(int wanted, int first, float concentration, boolean tireless) {
		int affordable = tireless ? wanted : first + (int) Math.floor(concentration / CONCENTRATION_PER_COPY + 1e-6);
		return Math.max(first, Math.min(wanted, affordable));
	}
}
