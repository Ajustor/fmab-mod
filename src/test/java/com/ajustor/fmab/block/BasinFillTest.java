package com.ajustor.fmab.block;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Le niveau dessiné de la bassine suit la part d'un corps qu'elle contient. */
class BasinFillTest {
	@Test
	void emptyThenFullerThenAWholeBody() {
		assertEquals(0, BasinBlockEntity.fillLevel(0, 19));
		assertEquals(1, BasinBlockEntity.fillLevel(1, 19), "la moindre poignée se voit");
		assertEquals(2, BasinBlockEntity.fillLevel(13, 19));
		assertEquals(3, BasinBlockEntity.fillLevel(19, 19), "un corps complet");
		assertEquals(3, BasinBlockEntity.fillLevel(57, 19), "jamais plus haut que le bord");
	}
}
