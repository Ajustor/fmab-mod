package com.ajustor.fmab.homunculus;

import com.ajustor.fmab.Fmab;
import com.mojang.serialization.Codec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Les homonculus de Père morts pour de bon, pour tout le monde : chacun est unique, comme dans le manga.
 * Une fois tombé, son péché ne revient plus, ni en visite, ni en rôdeur, ni dans une structure, même
 * déjà générée (il s'y efface dès qu'il est chargé). La sorte est l'identifiant du type d'entité
 * ({@code lust}, {@code envy}...).
 *
 * <p>Lu aussi par la génération du monde, d'un autre fil : l'ensemble est sûr entre fils.
 */
public final class FallenHomunculi extends SavedData {
	private static final Codec<FallenHomunculi> CODEC = Codec.STRING.listOf()
			.xmap(FallenHomunculi::new, f -> List.copyOf(f.fallen));
	private static final SavedDataType<FallenHomunculi> TYPE = new SavedDataType<>(Fmab.id("fallen_homunculi"),
			FallenHomunculi::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

	private final Set<String> fallen = ConcurrentHashMap.newKeySet();

	public FallenHomunculi() {
	}

	private FallenHomunculi(List<String> fallen) {
		this.fallen.addAll(fallen);
	}

	public static FallenHomunculi get(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(TYPE);
	}

	/** Cette sorte d'homonculus est-elle tombée ? */
	public boolean fallen(String kind) {
		return fallen.contains(kind);
	}

	/** Les sortes tombées. */
	public Set<String> all() {
		return Set.copyOf(fallen);
	}

	/** Cette sorte vient de tomber pour de bon. */
	public void fall(String kind) {
		if (fallen.add(kind)) {
			setDirty();
		}
	}

	/** Une sorte peut-elle encore paraître, parmi celles tombées ? */
	public static boolean appears(Set<String> fallen, String kind) {
		return !fallen.contains(kind);
	}
}
