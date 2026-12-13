package com.ajustor.fmab.util;

/**
 * Où tombe une direction du monde sur l'écran, pour un regard donné : de quoi poser une image dessinée
 * à plat (l'œil du Jour promis) sur ce que montre le ciel.
 */
public final class ScreenProjection {
	private ScreenProjection() {
	}

	/**
	 * La projection d'une direction du monde sur l'écran, en coordonnées de l'écran (0, 0 en haut à gauche),
	 * ou null si elle est derrière le regard.
	 *
	 * @param yawDeg   le cap, en degrés, à la façon de Minecraft : 0 regarde vers +Z, -90 vers +X
	 * @param pitchDeg l'inclinaison, en degrés : négative vers le haut
	 * @param fovDeg   le champ de vision vertical, en degrés
	 */
	public static float[] project(double x, double y, double z, float yawDeg, float pitchDeg, double fovDeg,
			int w, int h) {
		double yaw = Math.toRadians(yawDeg), pitch = Math.toRadians(pitchDeg);
		double fx = -Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch);
		double rx = -Math.cos(yaw), rz = -Math.sin(yaw);
		// Le haut : la droite vectoriellement multipliée par l'avant.
		double ux = -rz * fy, uy = rz * fx - rx * fz, uz = rx * fy;
		double depth = x * fx + y * fy + z * fz;
		if (depth < 0.05) {
			return null;
		}
		double tan = Math.tan(Math.toRadians(fovDeg) / 2);
		double nx = (x * rx + z * rz) / depth / (tan * w / h);
		double ny = (x * ux + y * uy + z * uz) / depth / tan;
		return new float[] {(float) (w / 2.0 * (1 + nx)), (float) (h / 2.0 * (1 - ny))};
	}
}
