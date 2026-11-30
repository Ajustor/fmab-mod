package com.ajustor.fmab.alchemy.rules;

import com.ajustor.fmab.alchemy.circle.CircleIssue;
import com.ajustor.fmab.alchemy.circle.CircleIssue.Kind;
import com.ajustor.fmab.alchemy.circle.LinkKind;
import com.ajustor.fmab.alchemy.circle.ParsedCircle;
import com.ajustor.fmab.alchemy.circle.PlacedGlyph;
import com.ajustor.fmab.alchemy.circle.Satellite;
import com.ajustor.fmab.alchemy.circle.Stage;
import com.ajustor.fmab.alchemy.drawing.Vec2;
import com.ajustor.fmab.alchemy.glyph.Glyph;
import com.ajustor.fmab.alchemy.glyph.GlyphLayer;
import com.ajustor.fmab.alchemy.glyph.Rank;
import com.ajustor.fmab.alchemy.knowledge.Knowledge;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.ToDoubleFunction;
import java.util.function.ToIntFunction;
import java.util.function.UnaryOperator;

/**
 * Règles de calcul d'un cercle.
 *
 * <ul>
 *   <li>Complexité : somme des glyphes, modificateurs et satellites compris.</li>
 *   <li>Rang : il ne bloque rien. Chaque limite qu'un cercle dépasse (complexité, étages, côtés,
 *   polygones, satellites, glyphe d'un rang supérieur) multiplie sa stabilité par moins de 1.</li>
 *   <li>Stabilité : un étage supporte autant de complexité que ses polygones ont de côtés en tout
 *   (2 pour un anneau nu), un quart de plus si les glyphes sont disposés symétriquement.</li>
 *   <li>Concentration : somme des glyphes, multipliée par le nombre d'étages.</li>
 *   <li>Portée : celle de la combinaison, +50 % par point d'intensité.</li>
 *   <li>Deux éléments dans un étage ne fusionnent que dans un hexagramme.</li>
 *   <li>Un satellite qui ne porte que des éléments infuse l'effet de son étage ; un satellite
 *   complet (élément et action) lance son propre effet depuis son sommet.</li>
 *   <li>Une combinaison à formule (la transmutation humaine) exige que ses satellites infusent
 *   chacun des éléments de la formule.</li>
 * </ul>
 */
public final class CircleAnalyzer {
	private static final int BARE_RING_CAPACITY = 2;
	private static final double SYMMETRY_BONUS = 1.25;
	private static final double INTENSITY_STEP = 0.5;
	/** Le surcoût par bloc de portée au-delà du premier. */
	public static final double RANGE_COST = 0.25;
	/** Distance (cases) sous laquelle deux glyphes sont l'image l'un de l'autre. */
	private static final double MIRROR_TOLERANCE = 1.5;
	private static final double UNKNOWN_COMBINATION_SEVERITY = 0.5;
	private static final double UNKNOWN_GLYPH_SEVERITY = 0.3;

	/** Problèmes qui empêchent toute réaction. */
	private static final Set<Kind> INERT = EnumSet.of(Kind.NO_RING, Kind.NO_ACTION, Kind.NO_ELEMENT,
			Kind.TOO_MANY_ACTIONS, Kind.KNOWLEDGE_MISSING);
	/**
	 * Chaque glyphe tracé sans être compris ajoute ce risque de rebond : on peut recopier un cercle
	 * qu'on ne comprend pas, à ses risques. La pratique le réduit, jusqu'à zéro une fois compris.
	 */
	public static final double UNLEARNED_RISK = 0.25;
	public static final double MAX_UNLEARNED_RISK = 0.75;
	/** Problèmes qui font rebondir le cercle, avec la gravité d'une combinaison inconnue. */
	private static final Set<Kind> MISCOMPOSED = EnumSet.of(Kind.UNKNOWN_COMBINATION, Kind.CONFLICTING_LINKS,
			Kind.FUSION_NEEDS_HEXAGRAM, Kind.SATELLITE_INCOMPLETE, Kind.INCOMPLETE_FORMULA);

	private final CombinationTable combinations;
	private final Optional<Glyph> intensityGlyph;
	private final Optional<Glyph> directionGlyph;

	public CircleAnalyzer(CombinationTable combinations, Collection<Glyph> glyphs) {
		this.combinations = combinations;
		this.intensityGlyph = glyphs.stream().filter(g -> g.is(GlyphLayer.MODIFIER, "intensity")).findFirst();
		this.directionGlyph = glyphs.stream().filter(g -> g.is(GlyphLayer.MODIFIER, "direction")).findFirst();
	}

	/** Analyse sans savoir : ni bonus, ni vérification des nœuds demandés (éditeur web, tests). */
	public Analysis analyze(ParsedCircle parsed, Rank rank, Set<String> known) {
		return analyze(parsed, rank, known, null);
	}

	/**
	 * @param rank      rang de l'alchimiste
	 * @param known     glyphes qu'il a compris ; {@code null} pour ne pas vérifier
	 * @param knowledge son savoir ; {@code null} pour ignorer bonus et nœuds demandés
	 */
	public Analysis analyze(ParsedCircle parsed, Rank rank, Set<String> known, Knowledge knowledge) {
		return analyze(parsed, rank, known, knowledge, id -> 0);
	}

	/**
	 * @param familiarity où en est l'alchimiste d'un glyphe qu'il ne comprend pas encore, de 0 (jamais
	 *                 tracé) à 1 (compris)
	 */
	public Analysis analyze(ParsedCircle parsed, Rank rank, Set<String> known, Knowledge knowledge,
			ToDoubleFunction<String> familiarity) {
		List<CircleIssue> issues = new ArrayList<>(parsed.issues());
		List<Analysis.StageEffect> effects = new ArrayList<>();
		int complexity = 0;
		int concentration = 0;
		int satelliteCount = 0;
		Rank required = Rank.APPRENTICE;
		Rank glyphRank = Rank.APPRENTICE;
		double stability = Double.POSITIVE_INFINITY;
		// Ce que le cercle demande au-delà du rang : chaque dépassement le rend moins stable.
		double strain = 1;
		double severity = 0;
		Set<String> unlearned = new LinkedHashSet<>();

		for (Stage stage : parsed.stages()) {
			List<Glyph> written = new ArrayList<>();
			stage.glyphs().forEach(g -> written.add(g.glyph()));
			stage.satellites().forEach(s -> s.glyphs().forEach(g -> written.add(g.glyph())));
			for (int i = 0; i < stage.intensity(); i++) {
				intensityGlyph.ifPresent(written::add);
			}
			if (stage.direction().isPresent()) {
				directionGlyph.ifPresent(written::add);
			}
			written.addAll(stage.modifiers());
			satelliteCount += stage.satellites().size();

			int load = 0;
			for (Glyph g : written) {
				load += g.complexity();
				concentration += g.concentration();
				glyphRank = max(glyphRank, g.rank());
			}
			if (known != null) {
				written.stream().map(Glyph::id).filter(id -> !known.contains(id)).forEach(unlearned::add);
			}
			complexity += load;

			if (load > 0) {
				double capacity = stage.capacity() == 0 ? BARE_RING_CAPACITY : stage.capacity();
				if (symmetric(stage.glyphs())) {
					capacity *= SYMMETRY_BONUS;
				}
				stability = Math.min(stability, capacity / load);
			}
			required = max(required, rankFor(stage.sides(), Rank::maxPolygonSides));
			required = max(required, rankFor(stage.polygons(), Rank::maxPolygonsPerStage));
			strain *= within(stage.sides(), rank.maxPolygonSides()) * within(stage.polygons(), rank.maxPolygonsPerStage());
			if (stage.index() > 0 && stage.link() == LinkKind.NONE && load > 0) {
				issues.add(new CircleIssue(Kind.UNLINKED_STAGE, null, Integer.toString(stage.index())));
			}

			effects.addAll(effects(stage, issues, knowledge));
		}
		concentration *= Math.max(1, parsed.stages().size());
		// La portée coûte : complexité × portée × étages, comme le dit le BRIEF.
		concentration = (int) Math.round(concentration * reach(effects));
		if (knowledge != null) {
			double discount = 0;
			double practice = 0;
			for (Analysis.StageEffect e : effects) {
				discount += knowledge.perk(e.combination().school(), "concentration_discount");
				practice += knowledge.practice(e.combination().school());
			}
			// La pratique des écoles du cercle allège tout le cercle (en moyenne sur ses effets).
			if (!effects.isEmpty()) {
				concentration = (int) Math.round(concentration * practice / effects.size());
			}
			concentration = Math.max(1, concentration - (int) discount);
		}
		unlearned.forEach(id -> issues.add(new CircleIssue(Kind.GLYPH_NOT_LEARNED, null, id)));
		double risk = unlearnedRisk(unlearned, familiarity);
		required = max(required, glyphRank);
		required = max(required, rankFor(parsed.stages().size(), Rank::maxStages));
		required = max(required, rankFor(complexity, Rank::complexityCap));
		required = max(required, rankFor(satelliteCount, Rank::maxSatellites));
		strain *= within(parsed.stages().size(), rank.maxStages()) * within(complexity, rank.complexityCap())
				* within(satelliteCount, rank.maxSatellites()) * reach(glyphRank, rank);
		if (!rank.atLeast(required)) {
			// Le rang ne bloque pas : il dit ce que l'alchimiste tient. Au-delà, le cercle vacille.
			issues.add(new CircleIssue(Kind.RANK_TOO_LOW, null, required.serializedName()));
		}
		if (stability == Double.POSITIVE_INFINITY) {
			stability = 0;
		} else if ((stability *= strain) < 1) {
			issues.add(CircleIssue.of(Kind.UNSTABLE));
			severity = Math.max(severity, 1 - stability);
		}

		for (CircleIssue issue : issues) {
			if (MISCOMPOSED.contains(issue.kind())) {
				severity = Math.max(severity, UNKNOWN_COMBINATION_SEVERITY);
			} else if (issue.kind() == Kind.UNKNOWN_GLYPH) {
				severity = Math.min(1, severity + UNKNOWN_GLYPH_SEVERITY);
			}
		}

		Analysis.Outcome outcome;
		if (parsed.stages().isEmpty() || issues.stream().anyMatch(i -> INERT.contains(i.kind()))) {
			outcome = Analysis.Outcome.INERT;
			severity = 0;
		} else if (severity > 0) {
			outcome = Analysis.Outcome.REBOUND;
		} else if (effects.isEmpty()) {
			outcome = Analysis.Outcome.INERT;
		} else {
			outcome = Analysis.Outcome.WORKS;
		}
		return new Analysis(parsed, complexity, required, stability, concentration, effects, issues, outcome,
				severity, outcome == Analysis.Outcome.WORKS ? risk : 0);
	}

	/** L'effet de l'étage, puis ceux de ses satellites complets. */
	private List<Analysis.StageEffect> effects(Stage stage, List<CircleIssue> issues, Knowledge knowledge) {
		List<Analysis.StageEffect> out = new ArrayList<>();
		double direction = stage.direction().orElse(Double.NaN);

		Set<String> infusions = new LinkedHashSet<>();
		List<Satellite> complete = new ArrayList<>();
		for (Satellite s : stage.satellites()) {
			boolean hasElement = !s.layer(GlyphLayer.ELEMENT).isEmpty();
			int actions = s.layer(GlyphLayer.ACTION).size();
			if (hasElement && actions == 0) {
				s.layer(GlyphLayer.ELEMENT).forEach(g -> infusions.add(g.glyph().role()));
			} else if (hasElement && actions == 1) {
				complete.add(s);
			} else {
				issues.add(CircleIssue.at(Kind.SATELLITE_INCOMPLETE, s.center()));
			}
		}

		combination(stage.layer(GlyphLayer.ELEMENT), stage.layer(GlyphLayer.ACTION), stage.hexagram(), issues, knowledge)
				.filter(c -> formulaComplete(c, infusions, issues))
				.ifPresent(c -> out.add(new Analysis.StageEffect(stage.index(), -1, c, range(c, stage.intensity(), knowledge),
						stage.intensity(), Vec2.ZERO, direction, infusions, stage.link(), stage.shape(),
						stage.duration(), stage.targets(), stage.aims())));

		for (int i = 0; i < stage.satellites().size(); i++) {
			Satellite s = stage.satellites().get(i);
			if (!complete.contains(s)) {
				continue;
			}
			int index = i;
			// Un satellite n'a pas de polygone à lui : il ne fusionne pas deux éléments.
			combination(s.layer(GlyphLayer.ELEMENT), s.layer(GlyphLayer.ACTION), false, issues, knowledge)
					.ifPresent(c -> out.add(new Analysis.StageEffect(stage.index(), index, c, range(c, 0, knowledge), 0,
							s.center(), Double.isNaN(direction) ? s.center().angle() : direction, Set.of(),
							stage.link(), "line", 0, 0, Set.of())));
		}
		return out;
	}

	private Optional<Combination> combination(List<PlacedGlyph> elements, List<PlacedGlyph> actions, boolean hexagram,
			List<CircleIssue> issues, Knowledge knowledge) {
		if (actions.isEmpty() && elements.isEmpty()) {
			// Un étage vide sert de relais ou de décor : il ne fait rien et ne gêne pas.
			return Optional.empty();
		}
		if (actions.isEmpty()) {
			issues.add(CircleIssue.of(Kind.NO_ACTION));
			return Optional.empty();
		}
		if (actions.size() > 1) {
			issues.add(CircleIssue.at(Kind.TOO_MANY_ACTIONS, actions.get(1).position()));
			return Optional.empty();
		}
		if (elements.isEmpty()) {
			issues.add(CircleIssue.of(Kind.NO_ELEMENT));
			return Optional.empty();
		}
		Set<String> roles = new LinkedHashSet<>();
		elements.forEach(e -> roles.add(e.glyph().role()));
		if (roles.size() > 1 && !hexagram) {
			issues.add(CircleIssue.at(Kind.FUSION_NEEDS_HEXAGRAM, elements.get(1).position()));
			return Optional.empty();
		}
		String action = actions.getFirst().glyph().role();
		Optional<Combination> combination = combinations.find(roles, action);
		if (combination.isEmpty()) {
			issues.add(new CircleIssue(Kind.UNKNOWN_COMBINATION, null, String.join("+", roles) + "+" + action));
			return combination;
		}
		Optional<String> missing = combination.get().requires().filter(n -> knowledge != null && !knowledge.has(n));
		if (missing.isPresent()) {
			issues.add(new CircleIssue(Kind.KNOWLEDGE_MISSING, null, missing.get()));
			return Optional.empty();
		}
		return combination;
	}

	/** Les satellites infusent-ils tout ce que la formule demande ? Sinon, le cercle rebondit. */
	private static boolean formulaComplete(Combination c, Set<String> infusions, List<CircleIssue> issues) {
		List<String> missing = c.formula().stream().filter(e -> !infusions.contains(e)).sorted().toList();
		if (missing.isEmpty()) {
			return true;
		}
		issues.add(new CircleIssue(Kind.INCOMPLETE_FORMULA, null, String.join("+", missing)));
		return false;
	}

	/**
	 * Ce que la portée ajoute au coût : un quart de plus par bloc au-delà du premier, pour l'effet qui
	 * porte le plus loin. La portée de base (combinaison et intensité), sans les bonus du savoir : la
	 * pratique n'a pas à coûter plus cher.
	 */
	public static double reach(List<Analysis.StageEffect> effects) {
		double far = effects.stream()
				.mapToDouble(e -> e.combination().range() * (1 + INTENSITY_STEP * e.intensity()))
				.max().orElse(1);
		return 1 + RANGE_COST * Math.max(0, far - 1);
	}

	private static double range(Combination c, int intensity, Knowledge knowledge) {
		double bonus = knowledge == null ? 0 : knowledge.perk(c.school(), "range_bonus");
		return (c.range() + bonus) * (1 + INTENSITY_STEP * intensity);
	}

	/** Symétrie miroir (axe vertical ou horizontal) ou demi-tour : chaque glyphe a son image. */
	static boolean symmetric(List<PlacedGlyph> glyphs) {
		return mirrored(glyphs, v -> new Vec2(-v.x(), v.y()))
				|| mirrored(glyphs, v -> new Vec2(v.x(), -v.y()))
				|| mirrored(glyphs, v -> new Vec2(-v.x(), -v.y()));
	}

	private static boolean mirrored(List<PlacedGlyph> glyphs, UnaryOperator<Vec2> image) {
		for (PlacedGlyph g : glyphs) {
			Vec2 target = image.apply(g.position());
			boolean found = glyphs.stream().anyMatch(o -> o.glyph().id().equals(g.glyph().id())
					&& o.position().distance(target) <= MIRROR_TOLERANCE);
			if (!found) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Ce qu'il reste de stabilité quand on dépasse une limite du rang : 1 en deçà, puis
	 * {@code ((limite + 1) / (valeur + 1))²}. Au carré, pour qu'un dépassement ne rapporte jamais :
	 * l'hexagone d'un Apprenti (4 côtés permis) tient moins qu'un carré. Six satellites pour un
	 * Alchimiste qui en tient deux : (3/7)², soit 0,18.
	 */
	/**
	 * Le risque de rebond des glyphes tracés sans être compris : un quart chacun, moins ce que la
	 * pratique en a appris (un glyphe tracé trois fois sur cinq ne pèse plus qu'un dixième).
	 */
	public static double unlearnedRisk(Collection<String> unlearned, ToDoubleFunction<String> practice) {
		double risk = 0;
		for (String id : unlearned) {
			risk += UNLEARNED_RISK * (1 - Math.clamp(practice.applyAsDouble(id), 0, 1));
		}
		return Math.min(MAX_UNLEARNED_RISK, risk);
	}

	static double within(int value, int limit) {
		return value <= limit ? 1 : Math.pow((limit + 1.0) / (value + 1.0), 2);
	}

	/**
	 * Les chances qu'un cercle au-delà du rang tienne quand même : sa stabilité, de 0 à 1, s'il tiendrait
	 * au rang qu'il demande ({@code atRequiredRank}, analysé seulement s'il le faut). Un cercle mal bâti,
	 * qui rebondirait même à son rang, n'en a aucune ; un cercle qui ne dépasse pas le rang non plus.
	 */
	public static double overRankChance(Analysis analysis, java.util.function.Supplier<Analysis> atRequiredRank) {
		if (analysis.outcome() != Analysis.Outcome.REBOUND
				|| analysis.issues().stream().noneMatch(i -> i.kind() == Kind.RANK_TOO_LOW)) {
			return 0;
		}
		return atRequiredRank.get().outcome() == Analysis.Outcome.WORKS ? Math.clamp(analysis.stability(), 0, 1) : 0;
	}

	/** Un glyphe d'un rang au-dessus du sien : la stabilité divisée par (1 + écart)². */
	static double reach(Rank glyph, Rank rank) {
		return 1 / Math.pow(1 + Math.max(0, glyph.ordinal() - rank.ordinal()), 2);
	}

	/** Plus petit rang dont la limite admet {@code value}. */
	private static Rank rankFor(int value, ToIntFunction<Rank> limit) {
		for (Rank r : Rank.values()) {
			if (value <= limit.applyAsInt(r)) {
				return r;
			}
		}
		return Rank.GATE;
	}

	private static Rank max(Rank a, Rank b) {
		return a.atLeast(b) ? a : b;
	}
}
