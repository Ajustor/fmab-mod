package com.ajustor.fmab.alchemy;

import com.ajustor.fmab.data.GateState;
import com.ajustor.fmab.gate.BodyPart;
import com.ajustor.fmab.gate.Restoration;
import com.ajustor.fmab.gate.TollChooser;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le péage de la Vérité et ce que la Porte retient du joueur. */
class GateTest {
	@Test
	void aSevereFailureCostsTheWholeBody() {
		assertEquals(BodyPart.BODY, TollChooser.choose(Set.of(), 0, true, 0.5));
	}

	@Test
	void whenNothingIsLeftToTakeTheBodyGoes() {
		Set<BodyPart> all = EnumSet.of(BodyPart.ORGANS, BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG, BodyPart.LEFT_ARM,
				BodyPart.RIGHT_ARM, BodyPart.SIGHT);
		assertEquals(BodyPart.BODY, TollChooser.choose(all, 0, false, 0.1));
	}

	@Test
	void theTruthNeverTakesTwiceTheSameThing() {
		Set<BodyPart> lost = EnumSet.of(BodyPart.LEFT_LEG);
		for (double roll = 0; roll < 1; roll += 0.01) {
			BodyPart part = TollChooser.choose(lost, 3, false, roll);
			assertNotEquals(BodyPart.LEFT_LEG, part);
			assertNotEquals(BodyPart.BODY, part);
		}
	}

	@Test
	void ambitionMakesTheTollHeavier() {
		Map<BodyPart, Integer> modest = histogram(0);
		Map<BodyPart, Integer> greedy = histogram(10);
		assertTrue(modest.get(BodyPart.ORGANS) > modest.get(BodyPart.SIGHT), modest.toString());
		assertTrue(greedy.get(BodyPart.RIGHT_ARM) > greedy.get(BodyPart.ORGANS), greedy.toString());
		assertTrue(greedy.get(BodyPart.RIGHT_ARM) > modest.get(BodyPart.RIGHT_ARM));
	}

	/** La vue reste lourde, mais pas la règle : à ambition moyenne, un bras est plus probable qu'elle. */
	@Test
	void sightIsHeavyButNeverTheRule() {
		Map<BodyPart, Integer> middling = histogram(5);
		assertTrue(middling.get(BodyPart.RIGHT_ARM) > middling.get(BodyPart.SIGHT), middling.toString());
		assertTrue(middling.get(BodyPart.SIGHT) < 130, "à peine plus d'une chance sur dix : " + middling);
		assertTrue(histogram(20).get(BodyPart.SIGHT) < 130, "même très ambitieux");
	}

	/** Les chances qu'affiche la commande d'ambition : elles font cent pour cent, ce qui est perdu en moins. */
	@Test
	void theOddsAddUpWithoutWhatIsLost() {
		Map<BodyPart, Double> odds = TollChooser.odds(Set.of(BodyPart.SIGHT), 0);
		assertTrue(!odds.containsKey(BodyPart.SIGHT), "la vue déjà prise ne se reprend pas");
		assertTrue(Math.abs(odds.values().stream().mapToDouble(Double::doubleValue).sum() - 1) < 1e-9, odds.toString());
		assertTrue(TollChooser.odds(java.util.EnumSet.of(BodyPart.ORGANS, BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG,
				BodyPart.LEFT_ARM, BodyPart.RIGHT_ARM, BodyPart.SIGHT), 0).isEmpty(), "plus rien : le corps entier");
		assertTrue(com.ajustor.fmab.gate.HumanTransmutation.baseAmbition(
				com.ajustor.fmab.data.GateState.NONE.withOpenings(9)) == 3, "les Portes ouvertes comptent jusqu'à trois");
	}

	private static Map<BodyPart, Integer> histogram(int ambition) {
		Map<BodyPart, Integer> out = new EnumMap<>(BodyPart.class);
		for (BodyPart p : BodyPart.values()) {
			out.put(p, 0);
		}
		for (int i = 0; i < 1000; i++) {
			out.merge(TollChooser.choose(Set.of(), ambition, false, i / 1000.0), 1, Integer::sum);
		}
		return out;
	}

	@Test
	void aLivingStoneOpensItsGateWithoutTollButItCounts() {
		GateState gate = GateState.NONE.pay(BodyPart.LEFT_ARM);
		GateState opened = gate.openWithoutToll();
		assertEquals(2, opened.openings(), "une ouverture de plus");
		assertEquals(gate.lost(), opened.lost(), "la Vérité ne prend rien");
	}

	@Test
	void aSoulThatGivesItsSealComesBackInItsArmor() {
		GateState gate = GateState.NONE.pay(BodyPart.ORGANS).pay(BodyPart.BODY);
		assertEquals(2, gate.openings());
		assertTrue(gate.soulBound());
		assertTrue(gate.inArmor());
		// La Vérité arrache le sceau, mais l'âme le retrace en revenant : elle n'erre pas, et n'a pas
		// besoin d'une armure laissée en attente.
		GateState paid = gate.payWithSeal();
		assertEquals(3, paid.openings());
		assertFalse(paid.adrift());
		assertTrue(paid.inArmor());
		assertTrue(paid.lost(BodyPart.ORGANS));
	}

	@Test
	void aSoulWhoseSealWasErasedStillDrifts() {
		// Le plastron qui cède efface le sceau : là, l'âme erre jusqu'à ce qu'un cercle l'appelle.
		GateState adrift = GateState.NONE.pay(BodyPart.BODY).withAdrift(true);
		assertFalse(adrift.inArmor());
		assertTrue(adrift.payWithSeal().adrift(), "rouvrir la Porte ne rend pas une armure qu'on n'a plus");
		assertTrue(adrift.withAdrift(false).inArmor());
	}

	@Test
	void aFullStoneGivesBackABodyAndASight() {
		GateState soul = GateState.NONE.pay(BodyPart.SIGHT).pay(BodyPart.BODY).payWithSeal();
		Restoration.Plan plan = Restoration.plan(soul.lost(), Restoration.STONE_SOULS);
		assertEquals(Set.of(BodyPart.BODY, BodyPart.SIGHT), plan.restored());
		assertEquals(90, plan.souls());
		GateState healed = soul.restore(plan.restored());
		assertTrue(healed.lost().isEmpty());
		assertFalse(healed.adrift(), "le corps rendu, l'âme n'erre plus");
		assertEquals(soul.openings(), healed.openings(), "les ouvertures passées comptent toujours");
	}

	@Test
	void aWeakStoneGivesBackTheWorstFirst() {
		Set<BodyPart> lost = EnumSet.of(BodyPart.ORGANS, BodyPart.LEFT_ARM, BodyPart.SIGHT);
		Restoration.Plan plan = Restoration.plan(lost, 40);
		assertEquals(Set.of(BodyPart.SIGHT), plan.restored(), "la vue d'abord, et il ne reste pas de quoi rendre le bras");
		assertEquals(30, plan.souls());
		assertTrue(Restoration.plan(lost, 10).restored().isEmpty());
	}

	@Test
	void theGateStateSurvivesSaving() {
		GateState gate = GateState.NONE.pay(BodyPart.RIGHT_ARM).pay(BodyPart.BODY).withAdrift(true)
				.withVisit(new GateState.Visit("minecraft:overworld", new BlockPos(3, 64, -7), 2, false, 120));
		var json = GateState.CODEC.encodeStart(JsonOps.INSTANCE, gate).getOrThrow();
		GateState back = GateState.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
		assertEquals(gate, back);
		assertEquals(Optional.of(120), back.visit().map(GateState.Visit::ticks));
	}
}
