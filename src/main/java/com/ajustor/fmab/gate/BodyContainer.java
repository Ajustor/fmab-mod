package com.ajustor.fmab.gate;

import com.ajustor.fmab.data.Automail;
import com.ajustor.fmab.data.Gloves;
import com.ajustor.fmab.registry.FmabAttachments;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Les emplacements de la page du corps, côté serveur : ils lisent et écrivent directement les
 * automails et les gants du joueur. Un automail se branche en le posant, mais ne se retire que chez
 * Winry ; un gant s'enfile et s'ôte librement.
 */
public final class BodyContainer implements Container {
	private final ServerPlayer player;

	public BodyContainer(ServerPlayer player) {
		this.player = player;
	}

	@Override
	public int getContainerSize() {
		return BodyMenu.SLOTS;
	}

	@Override
	public boolean isEmpty() {
		for (int i = 0; i < BodyMenu.SLOTS; i++) {
			if (!getItem(i).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	@Override
	public ItemStack getItem(int index) {
		if (index == BodyMenu.HIDDEN_STONE) {
			return FmabAttachments.HIDDEN_STONE.getOrCreate(player);
		}
		BodyPart limb = BodyMenu.limb(index);
		if (limb != null) {
			return FmabAttachments.AUTOMAIL.getOrCreate(player).get(limb);
		}
		return FmabAttachments.GLOVES.getOrCreate(player).get(BodyMenu.leftGlove(index));
	}

	@Override
	public ItemStack removeItem(int index, int count) {
		return count > 0 ? removeItemNoUpdate(index) : ItemStack.EMPTY;
	}

	@Override
	public ItemStack removeItemNoUpdate(int index) {
		if (BodyMenu.limb(index) != null) {
			// L'automail reste branché : seule Winry le retire.
			return ItemStack.EMPTY;
		}
		if (index == BodyMenu.HIDDEN_STONE) {
			ItemStack stone = getItem(index);
			FmabAttachments.HIDDEN_STONE.set(player, ItemStack.EMPTY);
			return stone;
		}
		ItemStack glove = getItem(index);
		if (!glove.isEmpty()) {
			setGlove(index, ItemStack.EMPTY);
		}
		return glove;
	}

	@Override
	public void setItem(int index, ItemStack stack) {
		if (index == BodyMenu.HIDDEN_STONE) {
			FmabAttachments.HIDDEN_STONE.set(player, stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1));
			return;
		}
		BodyPart limb = BodyMenu.limb(index);
		if (limb == null) {
			setGlove(index, stack);
			return;
		}
		Automail automail = FmabAttachments.AUTOMAIL.getOrCreate(player);
		if (!stack.isEmpty() && automail.get(limb).isEmpty()) {
			Automails.fitTo(player, limb, stack.copyWithCount(1));
		}
	}

	private void setGlove(int index, ItemStack stack) {
		Gloves gloves = FmabAttachments.GLOVES.getOrCreate(player);
		boolean left = BodyMenu.leftGlove(index);
		FmabAttachments.GLOVES.set(player, gloves.with(left, stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1)));
		if (!stack.isEmpty()) {
			player.level().playSound(null, player.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(),
					SoundSource.PLAYERS, 1, 1);
		}
	}

	@Override
	public void setChanged() {
	}

	@Override
	public boolean stillValid(Player player) {
		return player == this.player && player.isAlive();
	}

	@Override
	public void clearContent() {
	}
}
