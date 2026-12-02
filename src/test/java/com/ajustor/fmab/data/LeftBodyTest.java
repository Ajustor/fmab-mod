package com.ajustor.fmab.data;

import com.ajustor.fmab.TestBootstrap;
import com.ajustor.fmab.block.AlchemistTableBlock;
import com.ajustor.fmab.gate.BodyPart;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** L'âme passée dans une armure, son corps laissé sur place : comme Barry le Boucher. */
class LeftBodyTest {
	private static final GateState.LeftBody BODY = new GateState.LeftBody("minecraft:overworld", new BlockPos(3, 64, -2),
			UUID.fromString("00000000-0000-0000-0000-000000000042"));
	private static final GateState BARRY = GateState.NONE.withBody(BODY);

	@Test
	void aSoulOutOfItsBodyLivesLikeASoulInArmor() {
		assertTrue(BARRY.transferred());
		assertTrue(BARRY.soulBound(), "sans corps habité, l'âme vit comme une armure");
		assertTrue(BARRY.inArmor());
		assertFalse(BARRY.lost(BodyPart.BODY), "le corps n'est pas pris : il attend");
	}

	@Test
	void backInItsBodyItIsFleshAgain() {
		GateState back = BARRY.withBody(null);
		assertFalse(back.transferred());
		assertFalse(back.soulBound());
	}

	@Test
	void theLeftBodySurvivesEverythingElse() {
		GateState after = BARRY.pay(BodyPart.RIGHT_ARM).withOpenings(3).withAdrift(true).withVisit(null)
				.restore(Set.of(BodyPart.RIGHT_ARM));
		assertEquals(BARRY.body(), after.body());
		assertTrue(after.adrift(), "une âme sortie de son corps, sans armure, erre toujours");
	}

	@Test
	void theBodyIsSavedAndTheClientKnowsItIsGone() {
		GateState read = GateState.CODEC.parse(JsonOps.INSTANCE,
				GateState.CODEC.encodeStart(JsonOps.INSTANCE, BARRY).getOrThrow()).getOrThrow();
		assertEquals(BARRY, read);
		FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
		GateState.STREAM_CODEC.encode(buf, BARRY);
		assertTrue(GateState.STREAM_CODEC.decode(buf).soulBound(), "le client doit le voir en armure");
	}

	@Test
	void nothingToGiveBackToABodyThatWaits() {
		assertEquals(List.of(), SoulGift.restorable(BARRY));
	}

	@Test
	void anUnsealedChestplateIsPlainIronWornAlike() {
		TestBootstrap.init();
		ItemStack soul = new ItemStack(Items.DIAMOND_CHESTPLATE);
		soul.setDamageValue(soul.getMaxDamage() / 2);
		ItemStack plain = AlchemistTableBlock.unsealed(soul);
		assertTrue(plain.is(Items.IRON_CHESTPLATE));
		assertEquals(plain.getMaxDamage() / 2, plain.getDamageValue(), 1);
	}
}
