package com.ajustor.fmab.entity;

import com.ajustor.fmab.TestBootstrap;
import net.minecraft.world.entity.EntityTypes;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** La forme d'une chimère selon ce qu'on a fondu, dans n'importe quel ordre. */
class ChimeraKindTest {
	@BeforeAll
	static void boot() {
		TestBootstrap.init();
	}

	@Test
	void aFelineAndAWolfMakeTheLionWolf() {
		assertEquals(ChimeraKind.LION, ChimeraKind.of(EntityTypes.OCELOT, EntityTypes.WOLF));
		assertEquals(ChimeraKind.LION, ChimeraKind.of(EntityTypes.WOLF, EntityTypes.CAT));
	}

	@Test
	void eachPairHasItsForm() {
		assertEquals(ChimeraKind.GRIFFON, ChimeraKind.of(EntityTypes.CHICKEN, EntityTypes.PIG));
		assertEquals(ChimeraKind.GRIFFON, ChimeraKind.of(EntityTypes.HORSE, EntityTypes.PARROT));
		assertEquals(ChimeraKind.HORNED, ChimeraKind.of(EntityTypes.GOAT, EntityTypes.COW));
		assertEquals(ChimeraKind.HORNED, ChimeraKind.of(EntityTypes.SHEEP, EntityTypes.GOAT));
		assertEquals(ChimeraKind.SALAMANDER, ChimeraKind.of(EntityTypes.FROG, EntityTypes.RABBIT));
		assertEquals(ChimeraKind.SALAMANDER, ChimeraKind.of(EntityTypes.PIG, EntityTypes.AXOLOTL));
	}

	@Test
	void aVillagerAndADogMakeTuckersChimera() {
		assertEquals(ChimeraKind.HUMAN, ChimeraKind.of(EntityTypes.VILLAGER, EntityTypes.WOLF));
		assertEquals(ChimeraKind.HUMAN, ChimeraKind.of(EntityTypes.WOLF, EntityTypes.VILLAGER));
	}

	@Test
	void anythingElseIsStitched() {
		assertEquals(ChimeraKind.STITCHED, ChimeraKind.of(EntityTypes.PIG, EntityTypes.RABBIT));
		assertEquals(ChimeraKind.STITCHED, ChimeraKind.of(EntityTypes.CHICKEN, EntityTypes.PARROT), "deux oiseaux");
		assertEquals(ChimeraKind.STITCHED, ChimeraKind.of(EntityTypes.FROG, EntityTypes.TURTLE), "deux amphibiens");
	}

	@Test
	void anOldSaveIsALionWolf() {
		assertEquals(ChimeraKind.LION, ChimeraKind.byName("inconnue"));
		assertEquals(ChimeraKind.HORNED, ChimeraKind.byName("horned"));
	}
}
