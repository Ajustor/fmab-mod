package com.ajustor.fmab;

import com.ajustor.fmab.gate.BodyPart;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** La commande ne rend que ce qui a été perdu. */
class RestoreCommandTest {
	@Test
	void onlyWhatWasLostComesBack() {
		Set<BodyPart> lost = EnumSet.of(BodyPart.LEFT_ARM, BodyPart.SIGHT);
		assertEquals(lost, FmabCommands.restorable(lost, EnumSet.allOf(BodyPart.class)), "tout : ce qui manque");
		assertEquals(EnumSet.of(BodyPart.LEFT_ARM), FmabCommands.restorable(lost, EnumSet.of(BodyPart.LEFT_ARM)));
		assertEquals(Set.of(), FmabCommands.restorable(lost, EnumSet.of(BodyPart.RIGHT_LEG)), "rien à rendre");
	}
}
