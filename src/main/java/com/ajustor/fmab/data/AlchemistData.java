package com.ajustor.fmab.data;

import com.ajustor.fmab.alchemy.glyph.Rank;
import com.ajustor.fmab.alchemy.knowledge.Knowledge;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Ce que le joueur sait et peut en alchimie. Immuable : chaque changement remplace l'attachement,
 * ce qui déclenche la synchronisation vers le client. La concentration, qui change sans cesse, vit à
 * part ({@link com.ajustor.fmab.transmutation.Concentration}) : la recharger n'envoie pas tout ceci.
 *
 * @param known         identifiants des glyphes compris
 * @param mastery       maîtrise par école ({@code earth}, {@code metal}...)
 * @param granted       nœuds de savoir accordés par un livre ou un maître, sans attendre la maîtrise
 * @param familiarity   usages de chaque glyphe tracé sans être compris ; à {@link #USES_TO_LEARN},
 *                      il est compris
 * @param commissioned  Alchimiste d'État : un titre militaire, gagné à l'examen. Il donne la montre et
 *                      fait de vous une cible, pas des cercles plus grands : ceux-là viennent du rang,
 *                      donc de la pratique
 */
public record AlchemistData(Rank rank, Set<String> known, Map<String, Integer> mastery,
		Set<String> granted, Map<String, Integer> familiarity, boolean commissioned) {
	/** La réserve d'un Apprenti, au départ. */
	public static final float MAX_CONCENTRATION = 20;
	/** À force de tracer un glyphe qu'on ne comprend pas, on finit par le comprendre. */
	public static final int USES_TO_LEARN = 5;
	/** Les paliers de la réserve : à telle maîtrise totale, telle concentration ; droite entre deux. */
	private static final int[] MASTERY_STEPS = {0, Knowledge.ALCHEMIST_MASTERY, Knowledge.MASTER_MASTERY,
			Knowledge.MASTER_MASTERY * 2};
	private static final int[] CONCENTRATION_STEPS = {20, 40, 70, 100};
	/** Ce que la Porte ajoute à la réserve, au-delà de la pratique. */
	public static final int GATE_CONCENTRATION = 50;
	/** Le nom du titre d'Alchimiste d'État ({@link #commissioned()}). */
	public static final String STATE_TITLE = "title.fmab.state_alchemist";
	public static final AlchemistData NEW =
			new AlchemistData(Rank.APPRENTICE, Set.of(), Map.of(), Set.of(), Map.of(), false);

	private static final Codec<Rank> RANK = Codec.STRING.xmap(Rank::fromSerializedName, Rank::serializedName);
	private static final StreamCodec<ByteBuf, Rank> RANK_STREAM =
			ByteBufCodecs.STRING_UTF8.map(Rank::fromSerializedName, Rank::serializedName);
	private static final Codec<Set<String>> STRING_SET =
			Codec.STRING.listOf().xmap(Set::copyOf, List::copyOf);
	private static final StreamCodec<ByteBuf, Set<String>> STRING_SET_STREAM =
			ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()).map(Set::copyOf, List::copyOf);

	public static final Codec<AlchemistData> CODEC = RecordCodecBuilder.create(i -> i.group(
			RANK.optionalFieldOf("rank", Rank.APPRENTICE).forGetter(AlchemistData::rank),
			STRING_SET.optionalFieldOf("known", Set.of()).forGetter(AlchemistData::known),
			Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("mastery", Map.of())
					.forGetter(AlchemistData::mastery),
			STRING_SET.optionalFieldOf("granted", Set.of()).forGetter(AlchemistData::granted),
			Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("familiarity", Map.of())
					.forGetter(AlchemistData::familiarity),
			// Une ancienne sauvegarde n'a pas le titre : il allait avec le rang d'État.
			Codec.BOOL.optionalFieldOf("commissioned").forGetter(a -> java.util.Optional.of(a.commissioned()))
	).apply(i, (rank, known, mastery, granted, familiarity, commissioned) -> new AlchemistData(rank, known,
			mastery, granted, familiarity, commissioned.orElse(rank.atLeast(Rank.STATE)))));

	public static final StreamCodec<ByteBuf, AlchemistData> STREAM_CODEC = StreamCodec.composite(
			RANK_STREAM, AlchemistData::rank,
			STRING_SET_STREAM, AlchemistData::known,
			ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT), AlchemistData::mastery,
			STRING_SET_STREAM, AlchemistData::granted,
			ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT),
			AlchemistData::familiarity,
			ByteBufCodecs.BOOL, AlchemistData::commissioned,
			AlchemistData::new);

	public AlchemistData {
		known = Set.copyOf(known);
		mastery = Map.copyOf(mastery);
		granted = Set.copyOf(granted);
		familiarity = Map.copyOf(familiarity);
	}

	/** Sans titre précisé : celui qu'avait déjà le rang d'État, comme dans les anciennes sauvegardes. */
	public AlchemistData(Rank rank, Set<String> known, Map<String, Integer> mastery, Set<String> granted,
			Map<String, Integer> familiarity) {
		this(rank, known, mastery, granted, familiarity, rank.atLeast(Rank.STATE));
	}

	public AlchemistData learn(String glyph) {
		Set<String> more = new HashSet<>(known);
		more.add(glyph);
		Map<String, Integer> rest = new HashMap<>(familiarity);
		rest.remove(glyph);
		return new AlchemistData(rank, more, mastery, granted, rest, commissioned);
	}

	public AlchemistData forgetAll() {
		return new AlchemistData(rank, Set.of(), mastery, granted, Map.of(), commissioned);
	}

	/**
	 * La réserve de concentration : elle grandit avec la maîtrise, sans à-coup d'un rang à l'autre, et
	 * jamais sous la réserve du rang. La Porte y ajoute la sienne.
	 */
	public float maxConcentration() {
		float practised = practisedConcentration(totalMastery());
		if (rank.atLeast(Rank.GATE)) {
			practised += GATE_CONCENTRATION;
		}
		return Math.max(rank.maxConcentration(), practised);
	}

	/** La réserve que donne la maîtrise totale seule : par paliers droits, plafonnée au dernier. */
	public static float practisedConcentration(int totalMastery) {
		int last = MASTERY_STEPS.length - 1;
		if (totalMastery >= MASTERY_STEPS[last]) {
			return CONCENTRATION_STEPS[last];
		}
		int i = 0;
		while (totalMastery >= MASTERY_STEPS[i + 1]) {
			i++;
		}
		float t = (Math.max(0, totalMastery) - MASTERY_STEPS[i]) / (float) (MASTERY_STEPS[i + 1] - MASTERY_STEPS[i]);
		return CONCENTRATION_STEPS[i] + t * (CONCENTRATION_STEPS[i + 1] - CONCENTRATION_STEPS[i]);
	}

	/** La maîtrise de toutes les écoles réunies. */
	public int totalMastery() {
		return mastery.values().stream().mapToInt(Integer::intValue).sum();
	}

	/** Le rang change, le titre reste : on ne perd pas son grade en gagnant en savoir. */
	public AlchemistData withRank(Rank value) {
		return new AlchemistData(value, known, mastery, granted, familiarity, commissioned);
	}

	/** Reçu Alchimiste d'État. */
	public AlchemistData commission() {
		return new AlchemistData(rank, known, mastery, granted, familiarity, true);
	}

	public AlchemistData addMastery(String school, int amount) {
		Map<String, Integer> more = new HashMap<>(mastery);
		more.merge(school, amount, Integer::sum);
		return new AlchemistData(rank, known, more, granted, familiarity, commissioned);
	}

	public AlchemistData grant(String node) {
		Set<String> more = new HashSet<>(granted);
		more.add(node);
		return new AlchemistData(rank, known, mastery, more, familiarity, commissioned);
	}

	/** Usages d'un glyphe pas encore compris. */
	public int uses(String glyph) {
		return familiarity.getOrDefault(glyph, 0);
	}

	/** Un usage de plus d'un glyphe pas encore compris ; au dernier, il est compris. */
	public AlchemistData practiceGlyph(String glyph) {
		if (known.contains(glyph)) {
			return this;
		}
		int uses = uses(glyph) + 1;
		if (uses >= USES_TO_LEARN) {
			return learn(glyph);
		}
		Map<String, Integer> more = new HashMap<>(familiarity);
		more.put(glyph, uses);
		return new AlchemistData(rank, known, mastery, granted, more, commissioned);
	}
}
