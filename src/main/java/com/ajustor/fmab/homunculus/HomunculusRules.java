package com.ajustor.fmab.homunculus;

import com.ajustor.fmab.stone.Recruitment;
import org.jspecify.annotations.Nullable;

import java.util.Set;
import java.util.UUID;

/**
 * Les règles des homonculus : ils ne s'en prennent qu'à qui menace les plans de Père, un Envy vaincu
 * ne revient plus hanter son vainqueur, un homonculus errant que personne n'approche finit par partir,
 * et le noyau de Pierre ne tombe que du premier homonculus de chaque sorte qu'on abat. Fonctions
 * pures, appliquées par {@link EnvySpawner} et les homonculus eux-mêmes.
 */
public final class HomunculusRules {
	/** Un homonculus errant laissé seul ce nombre de ticks s'en va (cinq minutes). */
	public static final int VANISH_AFTER = 20 * 60 * 5;
	/** En deçà, un joueur compte comme « proche ». */
	public static final double NEAR = 64;

	private HomunculusRules() {
	}

	/**
	 * Ce joueur menace-t-il les plans de Père ? Les homonculus ne perdent pas leur temps avec les
	 * humains ordinaires : ils ne s'en prennent qu'à qui les a frappés, porte une Pierre vivante, a
	 * refusé l'offre de Père, a vu tomber l'un des leurs ou a scellé un point de sang du cercle
	 * national. Une recrue de Père n'est menacée que si elle frappe.
	 *
	 * @param answer   sa réponse à l'offre de Père ({@link Recruitment#ACCEPTED}, {@link Recruitment#REFUSED} ou rien)
	 * @param souls    les âmes de sa Pierre vivante
	 * @param slain    les homonculus qu'il a vus tomber
	 * @param saboteur il a scellé un point de sang
	 * @param struckUs il a frappé cet homonculus
	 */
	public static boolean threatens(@Nullable String answer, int souls, Set<String> slain, boolean saboteur,
			boolean struckUs) {
		if (struckUs) {
			return true;
		}
		if (Recruitment.ACCEPTED.equals(answer)) {
			return false;
		}
		return souls > 0 || Recruitment.REFUSED.equals(answer) || !slain.isEmpty() || saboteur;
	}

	/** Une mission de ralliement ou de traque ne dure pas plus de cinq minutes. */
	public static final int MISSION_TICKS = 20 * 60 * 5;
	/** Le joueur à rallier a ce temps pour répondre, une fois l'homonculus près de lui. */
	public static final int RALLY_PATIENCE = 20 * 60;
	/** S'éloigner au-delà, c'est répondre non. */
	public static final double RALLY_WALK_AWAY = 48;

	/**
	 * Un homonculus d'une Pierre vivante s'en prend-il à ce joueur ? Jamais à son maître ; à celui qu'il
	 * traque (son maître l'a voulu, fût-ce un rallié) ; jamais à qui a rallié sa cause ; à ses ennemis
	 * (qui l'a frappé, qui a frappé son maître).
	 *
	 * @param cause  la cause qu'a ralliée le joueur, s'il en a une
	 * @param hunted c'est le joueur qu'il traque
	 * @param foe    il l'a frappé, ou a frappé son maître
	 */
	public static boolean servantAttacks(UUID master, UUID player, @Nullable UUID cause, boolean hunted, boolean foe) {
		if (master.equals(player)) {
			return false;
		}
		if (hunted) {
			return true;
		}
		return !master.equals(cause) && foe;
	}

	/** Où en est une mission : elle continue, le joueur a refusé (ralliement), ou elle est finie. */
	public enum MissionState { GO_ON, REFUSED, OVER }

	/**
	 * L'état d'une mission. La traque finit quand sa proie n'est plus là (morte, partie, ailleurs) ou au
	 * bout de {@link #MISSION_TICKS} ; le ralliement, quand le joueur s'en va, s'éloigne (un non) ou ne
	 * répond pas à temps.
	 *
	 * @param present  le joueur visé est là, vivant, dans le même monde
	 * @param distance sa distance à l'homonculus
	 * @param ticks    le temps écoulé depuis le départ
	 */
	public static MissionState mission(boolean hunt, boolean present, double distance, int ticks) {
		if (!present) {
			return MissionState.OVER;
		}
		if (hunt) {
			return ticks >= MISSION_TICKS ? MissionState.OVER : MissionState.GO_ON;
		}
		return ticks >= RALLY_PATIENCE || distance > RALLY_WALK_AWAY ? MissionState.REFUSED : MissionState.GO_ON;
	}

	/** Envy vient-il encore rôder autour d'un joueur ? Plus une fois qu'il l'a vu tomber. */
	public static boolean envyHaunts(Set<String> slain) {
		return !slain.contains("envy");
	}

	/** Le noyau de Pierre : seulement pour le premier homonculus de cette sorte que le joueur abat. */
	public static boolean dropsCore(Set<String> slainByKiller, String kind) {
		return !slainByKiller.contains(kind);
	}

	/** Le temps passé seul, après une seconde de plus avec ou sans joueur proche. */
	public static int alone(int ticks, boolean playerNear, int step) {
		return playerNear ? 0 : ticks + step;
	}

	/** Seul depuis assez longtemps pour s'en aller. */
	public static boolean vanishes(int aloneTicks) {
		return aloneTicks >= VANISH_AFTER;
	}
}
