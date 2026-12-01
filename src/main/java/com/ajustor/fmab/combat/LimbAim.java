package com.ajustor.fmab.combat;

import com.ajustor.fmab.gate.BodyPart;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * Le membre visé : là où le regard de l'attaquant touche le corps, rapporté à la silhouette d'un
 * humanoïde (jambes jusqu'aux hanches, bras de part et d'autre du torse). Le torse et la tête ne se
 * coupent pas.
 */
public final class LimbAim {
	/** Les hanches, en part de la hauteur : douze pixels sur trente-deux. */
	static final double HIPS = 12 / 32.0;
	/** Les épaules, en part de la hauteur : vingt-quatre pixels sur trente-deux. */
	static final double SHOULDERS = 24 / 32.0;
	/** En deçà, en part de la demi-largeur, on frappe le torse ; au-delà, un bras. */
	static final double ARM_SIDE = 0.6;
	/** Au milieu exact, entre les deux jambes, on ne sait laquelle : on n'en coupe aucune. */
	static final double LEG_GAP = 0.05;

	private LimbAim() {
	}

	/** Le membre que vise ce regard, s'il touche un bras ou une jambe. */
	public static Optional<BodyPart> aimed(LivingEntity target, Vec3 eye, Vec3 look, double reach) {
		AABB box = target.getBoundingBox().inflate(target.getPickRadius());
		Optional<Vec3> hit = box.clip(eye, eye.add(look.scale(reach)));
		if (hit.isEmpty()) {
			return Optional.empty();
		}
		Vec3 at = hit.get();
		double height = (at.y - target.getY()) / Math.max(0.1, target.getBbHeight());
		return zone(height, side(at.x - target.getX(), at.z - target.getZ(), target.yBodyRot)
				/ (target.getBbWidth() / 2));
	}

	/**
	 * L'écart vers la droite d'un être tourné de {@code yaw} degrés : face au sud (yaw 0), sa main
	 * droite est à l'ouest.
	 */
	static double side(double dx, double dz, float yaw) {
		double r = Math.toRadians(yaw);
		return -dx * Math.cos(r) - dz * Math.sin(r);
	}

	/**
	 * @param height part de la hauteur (0 aux pieds, 1 au sommet du crâne)
	 * @param side   écart sur le côté, en part de la demi-largeur, positif vers la droite de l'être
	 */
	static Optional<BodyPart> zone(double height, double side) {
		if (height < 0 || height >= SHOULDERS) {
			return Optional.empty();
		}
		if (height < HIPS) {
			if (Math.abs(side) < LEG_GAP) {
				return Optional.empty();
			}
			return Optional.of(side > 0 ? BodyPart.RIGHT_LEG : BodyPart.LEFT_LEG);
		}
		if (Math.abs(side) < ARM_SIDE) {
			return Optional.empty();
		}
		return Optional.of(side > 0 ? BodyPart.RIGHT_ARM : BodyPart.LEFT_ARM);
	}
}
