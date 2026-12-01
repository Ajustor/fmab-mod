package com.ajustor.fmab.entity;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;

import java.util.Locale;
import java.util.Set;

/**
 * Ce que deviennent deux êtres fondus en une chimère : la forme dépend de ce qu'on a mis dans le
 * cercle. Un félin et un loup donnent le lion-loup des laboratoires ; un oiseau et une bête, un
 * griffon ; deux bêtes à cornes, une bête cornue ; un amphibien, une salamandre ; un villageois et un
 * chien, la chimère de Tucker qui parle. Le reste est cousu tant bien que mal.
 */
public enum ChimeraKind {
	/** Ocelot ou chat, et loup : avant-train de lion, arrière-train de loup, queue de serpent. */
	LION,
	/** Poule ou perroquet, et une bête : corps de fauve, tête et ailes d'oiseau. Il plane en tombant. */
	GRIFFON,
	/** Deux parmi chèvre, mouton, vache : massive, cornue, elle charge et projette. */
	HORNED,
	/** Grenouille, axolotl ou tortue, et une bête : amphibie, elle nage vite et attrape de la langue. */
	SALAMANDER,
	/** Un villageois et un chien : douce, faible, et elle parle. Le pire des tabous. */
	HUMAN,
	/** Tout le reste : des membres dépareillés, cousus. */
	STITCHED;

	private static final Set<EntityType<?>> FELINES = Set.of(EntityTypes.OCELOT, EntityTypes.CAT);
	private static final Set<EntityType<?>> BIRDS = Set.of(EntityTypes.CHICKEN, EntityTypes.PARROT);
	private static final Set<EntityType<?>> HORNS = Set.of(EntityTypes.GOAT, EntityTypes.SHEEP, EntityTypes.COW,
			EntityTypes.MOOSHROOM);
	private static final Set<EntityType<?>> AMPHIBIANS = Set.of(EntityTypes.FROG, EntityTypes.AXOLOTL, EntityTypes.TURTLE);

	/** La chimère que donnent ces deux êtres, dans n'importe quel ordre. */
	public static ChimeraKind of(EntityType<?> a, EntityType<?> b) {
		if (pair(a, b, Set.of(EntityTypes.VILLAGER), Set.of(EntityTypes.WOLF))) {
			return HUMAN;
		}
		if (pair(a, b, FELINES, Set.of(EntityTypes.WOLF))) {
			return LION;
		}
		if (BIRDS.contains(a) != BIRDS.contains(b)) {
			return GRIFFON;
		}
		if (HORNS.contains(a) && HORNS.contains(b)) {
			return HORNED;
		}
		if (AMPHIBIANS.contains(a) != AMPHIBIANS.contains(b)) {
			return SALAMANDER;
		}
		return STITCHED;
	}

	private static boolean pair(EntityType<?> a, EntityType<?> b, Set<EntityType<?>> one, Set<EntityType<?>> other) {
		return one.contains(a) && other.contains(b) || one.contains(b) && other.contains(a);
	}

	public String serializedName() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static ChimeraKind byOrdinal(int ordinal) {
		ChimeraKind[] all = values();
		return ordinal >= 0 && ordinal < all.length ? all[ordinal] : STITCHED;
	}

	public static ChimeraKind byName(String name) {
		for (ChimeraKind kind : values()) {
			if (kind.serializedName().equals(name)) {
				return kind;
			}
		}
		return LION;
	}
}
