package com.ajustor.fmab.block;

import com.ajustor.fmab.gate.HumanTransmutation;
import com.ajustor.fmab.registry.FmabBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.ArrayList;
import java.util.List;

/**
 * La bassine de la transmutation humaine : on y verse les ingrédients d'un corps, comme Edward et
 * Alphonse. Elle en tient jusqu'à {@link #MAX_BODIES} corps ; le cercle y puise.
 */
public class BasinBlockEntity extends BlockEntity {
	/** Ce qu'une bassine contient au plus, en corps complets. */
	public static final int MAX_BODIES = 3;

	private final List<ItemStack> contents = new ArrayList<>();

	public BasinBlockEntity(BlockPos pos, BlockState state) {
		super(FmabBlockEntities.BASIN, pos, state);
	}

	/** Les piles qu'elle contient : le cercle les entame sur place, puis appelle {@link #settle()}. */
	public List<ItemStack> contents() {
		return contents;
	}

	/**
	 * Verse dans la bassine ce que la pile apporte à un corps, sans dépasser {@link #MAX_BODIES}
	 * corps de cet ingrédient.
	 *
	 * @return le nombre d'objets versés
	 */
	public int pour(ItemStack stack) {
		for (HumanTransmutation.Ingredient ingredient : HumanTransmutation.INGREDIENTS) {
			if (!ingredient.matches().test(stack)) {
				continue;
			}
			int room = ingredient.count() * MAX_BODIES - HumanTransmutation.count(contents, ingredient);
			int poured = Math.min(room, stack.getCount());
			if (poured <= 0) {
				return 0;
			}
			contents.add(stack.copyWithCount(poured));
			settle();
			return poured;
		}
		return 0;
	}

	/** Tout ce qu'elle contient, rendu ; elle est vide ensuite. */
	public List<ItemStack> empty() {
		List<ItemStack> out = new ArrayList<>(contents);
		contents.clear();
		settle();
		return out;
	}

	/** Les piles vidées s'en vont, le niveau suit le contenu, et le client le voit. */
	public void settle() {
		contents.removeIf(ItemStack::isEmpty);
		setChanged();
		if (level != null && !level.isClientSide()) {
			BlockState state = getBlockState();
			int fill = fill();
			if (state.hasProperty(BasinBlock.LEVEL) && state.getValue(BasinBlock.LEVEL) != fill) {
				level.setBlock(worldPosition, state.setValue(BasinBlock.LEVEL, fill), 3);
			} else {
				level.sendBlockUpdated(worldPosition, state, state, 3);
			}
		}
	}

	/** De 0 (vide) à 3 (de quoi faire un corps), selon la part d'un corps qu'elle contient. */
	public int fill() {
		if (contents.isEmpty()) {
			return 0;
		}
		int needed = 0;
		int present = 0;
		for (HumanTransmutation.Ingredient ingredient : HumanTransmutation.INGREDIENTS) {
			needed += ingredient.count();
			present += Math.min(ingredient.count(), HumanTransmutation.count(contents, ingredient));
		}
		return fillLevel(present, needed);
	}

	/** Le niveau dessiné : 1 dès qu'il y a quelque chose, 3 quand un corps est complet. */
	public static int fillLevel(int present, int needed) {
		if (present <= 0) {
			return 0;
		}
		return Math.clamp((int) Math.floor(3.0 * present / needed), 1, 3);
	}

	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		if (level != null) {
			Containers.dropContents(level, pos, NonNullList.of(ItemStack.EMPTY, contents.toArray(ItemStack[]::new)));
		}
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.store("contents", ItemStack.CODEC.listOf(), List.copyOf(contents));
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		contents.clear();
		input.read("contents", ItemStack.CODEC.listOf()).ifPresent(list -> list.forEach(s -> contents.add(s.copy())));
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		return saveCustomOnly(registries);
	}
}
