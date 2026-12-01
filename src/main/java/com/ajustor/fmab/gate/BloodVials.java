package com.ajustor.fmab.gate;

import com.ajustor.fmab.platform.event.InteractionEvents;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.registry.FmabItems;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Accroupi, une fiole vide en main, l'alchimiste la remplit de son sang : le fer d'un corps, pour la
 * bassine de la transmutation humaine. Une âme en armure n'a pas de sang à donner.
 */
public final class BloodVials {
	/** Le sang qu'on donne pour une fiole. */
	public static final float BLOOD = 3;

	private BloodVials() {
	}

	public static void register() {
		InteractionEvents.USE_ITEM.register((player, level, hand) -> {
			ItemStack stack = player.getItemInHand(hand);
			if (!player.isShiftKeyDown() || !stack.is(Items.GLASS_BOTTLE)) {
				return InteractionResult.PASS;
			}
			if (!(player instanceof ServerPlayer server)) {
				return InteractionResult.SUCCESS;
			}
			return fill(server, stack) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
		});
	}

	/** Remplit une fiole de son sang, si on en a, et assez pour ne pas en mourir. */
	public static boolean fill(ServerPlayer player, ItemStack bottle) {
		if (FmabAttachments.GATE.getOrCreate(player).soulBound()) {
			player.sendOverlayMessage(Component.translatable("item.fmab.blood_vial.no_blood"));
			return false;
		}
		if (player.getHealth() <= BLOOD + 1 && !player.isCreative()) {
			player.sendOverlayMessage(Component.translatable("item.fmab.blood_vial.too_weak"));
			return false;
		}
		ServerLevel level = player.level();
		if (!player.isCreative()) {
			// Son propre sang, pas un coup : ni l'armure ni l'invulnérabilité de l'arrivée n'y changent rien.
			player.setHealth(player.getHealth() - BLOOD);
			bottle.shrink(1);
		}
		ItemStack vial = new ItemStack(FmabItems.BLOOD_VIAL);
		if (!give(player, vial)) {
			com.ajustor.fmab.compat.EntityCompat.drop(player, vial);
		}
		level.playSound(null, player.blockPosition(), SoundEvents.BOTTLE_FILL, SoundSource.PLAYERS, 1, 0.6f);
		player.sendOverlayMessage(Component.translatable("item.fmab.blood_vial.filled"));
		return true;
	}

	private static boolean give(Player player, ItemStack stack) {
		return player.getInventory().add(stack);
	}
}
