package com.ajustor.fmab.util;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** La recherche de la page de conception suit les règles de JEI. */
class ItemSearchTest {
	private static final ItemSearch.Entry OAK = new ItemSearch.Entry("Oak Log", "minecraft:oak_log", "minecraft",
			"Minecraft", List.of("minecraft:logs", "minecraft:oak_logs", "c:logs"));
	private static final ItemSearch.Entry IRON = new ItemSearch.Entry("Iron Ingot", "minecraft:iron_ingot", "minecraft",
			"Minecraft", List.of("c:ingots", "c:ingots/iron"));
	private static final ItemSearch.Entry GLOVE = new ItemSearch.Entry("Transmutation Glove", "fmab:glove", "fmab",
			"Fullmetal Alchemy", List.of());
	private static final List<ItemSearch.Entry> ALL = List.of(OAK, IRON, GLOVE);

	private static List<ItemSearch.Entry> search(String query) {
		Predicate<ItemSearch.Entry> p = ItemSearch.parse(query);
		return ALL.stream().filter(p).toList();
	}

	@Test
	void plainWordsMatchTheNameWhateverTheCase() {
		assertEquals(List.of(IRON), search("iNGot"));
		assertEquals(ALL, search(""));
	}

	@Test
	void atSearchesTheModByIdOrName() {
		assertEquals(List.of(GLOVE), search("@fmab"));
		assertEquals(List.of(GLOVE), search("@fullmetal"));
		assertEquals(List.of(OAK, IRON), search("@minecraft"));
	}

	@Test
	void dollarSearchesTags() {
		assertEquals(List.of(OAK), search("$logs"));
		assertEquals(List.of(IRON), search("$c:ingots"));
	}

	@Test
	void wordsCombineExcludeAndAlternate() {
		assertEquals(List.of(OAK), search("@minecraft log"));
		assertEquals(List.of(IRON), search("@minecraft -$logs"));
		assertEquals(List.of(OAK, GLOVE), search("oak | @fmab"));
		assertEquals(List.of(GLOVE), search("\"transmutation glove\""));
		assertEquals(List.of(IRON), search("&iron_ingot"));
	}
}
