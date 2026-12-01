package com.ajustor.fmab.data;

import com.ajustor.fmab.gate.BodyPart;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Ce que la Porte a coûté au joueur, et la visite en cours s'il est dans l'Espace blanc.
 *
 * @param openings nombre de fois où il a ouvert sa Porte
 * @param lost     ce que la Vérité a pris (et qu'elle porte désormais)
 * @param adrift   l'âme a perdu son armure : elle erre devant la Porte jusqu'à ce qu'un cercle d'âme
 *                 l'appelle dans une autre
 * @param visit    la visite en cours, jusqu'au retour
 */
public record GateState(int openings, Set<BodyPart> lost, boolean adrift, Optional<Visit> visit) {
	public static final GateState NONE = new GateState(0, Set.of(), false, Optional.empty());

	private static final Codec<BodyPart> PART = Codec.STRING.xmap(BodyPart::fromSerializedName,
			BodyPart::serializedName);

	/**
	 * Une visite de l'Espace blanc.
	 *
	 * @param dimension où revenir (identifiant de la dimension)
	 * @param origin    le cercle d'où l'on est parti
	 * @param ambition  ce qui a été tenté
	 * @param severe    échec grave : le corps entier sera pris
	 * @param ticks     temps écoulé depuis l'arrivée ; négatif tant qu'on n'y est pas
	 * @param choice    ce qu'a répondu l'alchimiste qui revient devant une Porte déjà ouverte :
	 *                  {@link #UNDECIDED}, {@link #REOPEN} ou {@link #STAYING}
	 */
	public record Visit(String dimension, BlockPos origin, int ambition, boolean severe, int ticks, int choice) {
		/** Rien de décidé : à la première visite, la Porte s'ouvre sans rien demander. */
		public static final int UNDECIDED = 0;
		/** Il a choisi de rouvrir sa Porte : la visite suit son cours. */
		public static final int REOPEN = 1;
		/** Il reste dans l'Espace blanc, sans rouvrir : il demandera à la Vérité de le renvoyer. */
		public static final int STAYING = 2;

		public static final Codec<Visit> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("dimension").forGetter(Visit::dimension),
				BlockPos.CODEC.fieldOf("origin").forGetter(Visit::origin),
				Codec.INT.fieldOf("ambition").forGetter(Visit::ambition),
				Codec.BOOL.fieldOf("severe").forGetter(Visit::severe),
				Codec.INT.fieldOf("ticks").forGetter(Visit::ticks),
				Codec.INT.optionalFieldOf("choice", UNDECIDED).forGetter(Visit::choice)
		).apply(i, Visit::new));

		public Visit(String dimension, BlockPos origin, int ambition, boolean severe, int ticks) {
			this(dimension, origin, ambition, severe, ticks, UNDECIDED);
		}

		public Visit tick() {
			return new Visit(dimension, origin, ambition, severe, ticks + 1, choice);
		}

		public Visit withChoice(int value) {
			return new Visit(dimension, origin, ambition, severe, ticks, value);
		}

		public Visit withTicks(int value) {
			return new Visit(dimension, origin, ambition, severe, value, choice);
		}

		public boolean staying() {
			return choice == STAYING;
		}
	}

	public static final Codec<GateState> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("openings", 0).forGetter(GateState::openings),
			PART.listOf().xmap(Set::copyOf, List::copyOf).optionalFieldOf("lost", Set.of())
					.forGetter(GateState::lost),
			Codec.BOOL.optionalFieldOf("adrift", false).forGetter(GateState::adrift),
			Visit.CODEC.optionalFieldOf("visit").forGetter(GateState::visit)
	).apply(i, GateState::new));

	/** Le client n'a besoin que de ce qui a été pris (vue, mains) : la visite reste au serveur. */
	public static final StreamCodec<ByteBuf, GateState> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, GateState::openings,
			ByteBufCodecs.STRING_UTF8.map(BodyPart::fromSerializedName, BodyPart::serializedName)
					.apply(ByteBufCodecs.list()).map(Set::copyOf, List::copyOf), GateState::lost,
			ByteBufCodecs.BOOL, GateState::adrift,
			GateState::clientView);

	public GateState {
		lost = lost.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(lost));
	}

	private static GateState clientView(int openings, Set<BodyPart> lost, boolean adrift) {
		return new GateState(openings, lost, adrift, Optional.empty());
	}

	public boolean lost(BodyPart part) {
		return lost.contains(part);
	}

	/** Le corps est perdu : l'âme vit dans une armure, ou erre devant la Porte. */
	public boolean soulBound() {
		return lost.contains(BodyPart.BODY);
	}

	/** L'âme habite une armure. */
	public boolean inArmor() {
		return soulBound() && !adrift;
	}

	public GateState withVisit(Visit value) {
		return new GateState(openings, lost, adrift, Optional.ofNullable(value));
	}

	/** Le nombre de Portes ouvertes, fixé (par la commande d'un opérateur). */
	public GateState withOpenings(int value) {
		return new GateState(Math.max(0, value), lost, adrift, visit);
	}

	public GateState withAdrift(boolean value) {
		return new GateState(openings, lost, value, visit);
	}

	/** La Vérité a pris son péage : une ouverture de plus, et ce qu'elle a pris. */
	public GateState pay(BodyPart part) {
		Set<BodyPart> more = EnumSet.noneOf(BodyPart.class);
		more.addAll(lost);
		more.add(part);
		return new GateState(openings + 1, more, adrift, visit);
	}

	/**
	 * Ce que la Vérité avait pris revient : la Pierre philosophale a payé. Le corps rendu, l'âme
	 * n'erre plus.
	 */
	/**
	 * Un membre tranché par une lame : perdu comme devant la Porte (un automail le remplace, la
	 * Vérité le rend contre des âmes), sans que la Porte ait été ouverte.
	 */
	public GateState sever(BodyPart part) {
		Set<BodyPart> more = EnumSet.noneOf(BodyPart.class);
		more.addAll(lost);
		more.add(part);
		return new GateState(openings, more, adrift, visit);
	}

	public GateState restore(Set<BodyPart> parts) {
		Set<BodyPart> rest = EnumSet.noneOf(BodyPart.class);
		rest.addAll(lost);
		rest.removeAll(parts);
		return new GateState(openings, rest, adrift && rest.contains(BodyPart.BODY), visit);
	}

	/**
	 * Une ouverture de plus, sans rien à prendre que le sceau : la Vérité l'arrache, mais l'âme le
	 * retrace en revenant, dans sa propre armure (qui en sort cabossée, voir
	 * {@link com.ajustor.fmab.gate.SoulArmor#batter}). Elle n'erre pas : nul besoin d'une armure
	 * laissée en attente pour revenir.
	 */
	public GateState payWithSeal() {
		return new GateState(openings + 1, lost, adrift, visit);
	}
}
