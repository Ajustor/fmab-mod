package com.ajustor.fmab;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** /fmab understand : les objets demandés s'ajoutent à ce que l'alchimiste comprend déjà. */
class UnderstandCommandTest {
	@Test
	void itemsAreAddedToWhatIsAlreadyUnderstood() {
		Set<String> known = Set.of("minecraft:iron_pickaxe");
		assertEquals(Set.of("minecraft:iron_pickaxe", "minecraft:grass_block", "create:andesite_alloy"),
				FmabCommands.understood(known, List.of("minecraft:grass_block", "create:andesite_alloy",
						"minecraft:iron_pickaxe")));
		assertEquals(known, FmabCommands.understood(known, List.of()), "rien de plus");
	}
}
