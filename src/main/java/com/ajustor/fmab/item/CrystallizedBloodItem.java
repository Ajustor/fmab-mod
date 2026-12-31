package com.ajustor.fmab.item;

import com.ajustor.fmab.stone.LivingStone;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/**
 * Le sang cristallisé : un bloc qu'on pose, et la matière d'une Pierre. Dans la main d'une Pierre
 * vivante, accroupie, clic droit dans le vide : elle y condense ses âmes en une Pierre philosophale qu'elle
 * peut donner (voir {@link LivingStone#condense}).
 */
public class CrystallizedBloodItem extends BlockItem {
	public CrystallizedBloodItem(Block block, Properties properties) {
		super(block, properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (player instanceof ServerPlayer server) {
			InteractionResult condensed = LivingStone.condense(server, player.getItemInHand(hand));
			if (condensed != InteractionResult.PASS) {
				return condensed;
			}
		}
		return super.use(level, player, hand);
	}
}
