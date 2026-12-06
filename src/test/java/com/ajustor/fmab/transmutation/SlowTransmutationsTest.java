package com.ajustor.fmab.transmutation;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ce qu'une transmutation trop longue laisse dans les logs du serveur. */
class SlowTransmutationsTest {
	@Test
	void aTransmutationIsSlowOnceItTakesAWholeTick() {
		assertFalse(SlowTransmutations.slow(49));
		assertTrue(SlowTransmutations.slow(50));
		assertTrue(SlowTransmutations.slow(11_335));
	}

	@Test
	void theLineSaysWhatWhoAndWhere() {
		assertEquals("Transmutation lente : fmab:tunnel a pris 812 ms (Ajustor, minecraft:overworld 9104 63 -16452)",
				SlowTransmutations.describe("fmab:tunnel", 812, "Ajustor", "minecraft:overworld",
						new BlockPos(9104, 63, -16452)));
	}
}
