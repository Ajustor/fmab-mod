package com.ajustor.fmab.block;

import com.ajustor.fmab.gate.HumanTransmutation;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;

/**
 * La bassine : posée dans le cercle de transmutation humaine, elle reçoit les ingrédients d'un corps
 * (clic droit, une pile à la fois) et dit ce qui manque. Accroupi, la main vide, on la vide.
 */
public class BasinBlock extends Block implements EntityBlock {
	/** La part d'un corps qu'elle contient : 0 vide, 3 de quoi faire un corps. */
	public static final IntegerProperty LEVEL = IntegerProperty.create("level", 0, 3);
	private static final VoxelShape SHAPE = Shapes.or(
			Block.box(1, 0, 1, 15, 2, 15),
			Block.box(1, 2, 1, 2, 8, 15), Block.box(14, 2, 1, 15, 8, 15),
			Block.box(2, 2, 1, 14, 8, 2), Block.box(2, 2, 14, 14, 8, 15));

	public BasinBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(LEVEL, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(LEVEL);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new BasinBlockEntity(pos, state);
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hitResult) {
		if (!(level.getBlockEntity(pos) instanceof BasinBlockEntity basin)
				|| HumanTransmutation.INGREDIENTS.stream().noneMatch(i -> i.matches().test(stack))) {
			return InteractionResult.TRY_WITH_EMPTY_HAND;
		}
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		int poured = basin.pour(stack);
		if (poured <= 0) {
			player.sendOverlayMessage(Component.translatable("block.fmab.basin.full"));
			return InteractionResult.FAIL;
		}
		if (!player.isCreative()) {
			boolean bucket = stack.is(Items.WATER_BUCKET) || stack.is(Items.MILK_BUCKET);
			stack.shrink(poured);
			if (bucket) {
				ItemStack empty = new ItemStack(Items.BUCKET, poured);
				if (!player.getInventory().add(empty)) {
					com.ajustor.fmab.compat.EntityCompat.drop(player, empty);
				}
			}
		}
		level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.6f, 0.8f);
		tell(player, basin);
		return InteractionResult.SUCCESS;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
			BlockHitResult hitResult) {
		if (!(level.getBlockEntity(pos) instanceof BasinBlockEntity basin)) {
			return InteractionResult.PASS;
		}
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		if (player.isShiftKeyDown()) {
			for (ItemStack stack : basin.empty()) {
				if (!player.getInventory().add(stack)) {
					com.ajustor.fmab.compat.EntityCompat.drop(player, stack);
				}
			}
			level.playSound(null, pos, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 0.6f, 0.8f);
			return InteractionResult.SUCCESS;
		}
		tell(player, basin);
		return InteractionResult.SUCCESS;
	}

	/** Ce qui manque encore pour un corps, ou qu'il est prêt. */
	private static void tell(Player player, BasinBlockEntity basin) {
		int bodies = HumanTransmutation.setsOf(basin.contents());
		player.sendOverlayMessage(bodies > 0
				? Component.translatable("block.fmab.basin.ready", bodies)
				: Component.translatable("block.fmab.basin.missing", HumanTransmutation.missing(basin.contents())));
	}
}
