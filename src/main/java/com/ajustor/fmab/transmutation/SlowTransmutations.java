package com.ajustor.fmab.transmutation;

import com.ajustor.fmab.Fmab;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.Supplier;

/**
 * Une transmutation qui retient le tick du serveur plus de {@link #THRESHOLD_MS} ms laisse une ligne
 * dans ses logs : ce qui a été lancé, par qui, où, et combien de temps ça a pris. C'est ce qui
 * permet de retrouver la cause d'un gel ou d'un retour en arrière sur un serveur.
 */
public final class SlowTransmutations {
	/** Un tick dure 50 ms : une transmutation qui le prend tout entier mérite d'être notée. */
	public static final long THRESHOLD_MS = 50;

	private SlowTransmutations() {
	}

	/** Mesure {@code work} et note dans les logs s'il a pris trop de temps. */
	public static <T> T timed(String what, ServerLevel level, BlockPos at, ServerPlayer caster, Supplier<T> work) {
		long start = System.nanoTime();
		try {
			return work.get();
		} finally {
			long ms = (System.nanoTime() - start) / 1_000_000L;
			if (slow(ms)) {
				Fmab.LOGGER.warn(describe(what, ms, caster.getName().getString(),
						level.dimension().identifier().toString(), at));
			}
		}
	}

	public static boolean slow(long ms) {
		return ms >= THRESHOLD_MS;
	}

	public static String describe(String what, long ms, String caster, String dimension, BlockPos at) {
		return "Transmutation lente : " + what + " a pris " + ms + " ms (" + caster + ", " + dimension + " "
				+ at.getX() + " " + at.getY() + " " + at.getZ() + ")";
	}
}
