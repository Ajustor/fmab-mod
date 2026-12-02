package com.ajustor.fmab.gametest;

import com.ajustor.fmab.alchemy.drawing.Drawing;
import com.ajustor.fmab.alchemy.drawing.SimpleCircles;
import com.ajustor.fmab.alchemy.glyph.Glyph;
import com.ajustor.fmab.alchemy.glyph.Rank;
import com.ajustor.fmab.block.CircleMedium;
import com.ajustor.fmab.block.CircleSize;
import com.ajustor.fmab.block.TransmutationCircleBlock;
import com.ajustor.fmab.block.TransmutationCircleBlockEntity;
import com.ajustor.fmab.data.AlchemistData;
import com.ajustor.fmab.data.GateState;
import com.ajustor.fmab.gate.BodyPart;
import com.ajustor.fmab.gate.LeftBodies;
import com.ajustor.fmab.gate.Restoration;
import com.ajustor.fmab.gate.SoulArmor;
import com.ajustor.fmab.gate.SoulBinding;
import com.ajustor.fmab.item.PhilosopherStoneItem;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.registry.FmabBlocks;
import com.ajustor.fmab.transmutation.AlchemyRules;
import com.ajustor.fmab.transmutation.Concentration;
import com.ajustor.fmab.transmutation.Transmutation;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.Set;

import static com.ajustor.fmab.gametest.GametestAsserts.check;

/**
 * L'âme et son armure, quand on a un corps.
 * <ol>
 *   <li>Comme Barry le Boucher : son propre plastron scellé sur un cercle d'âme, l'alchimiste y passe
 *   son âme ; son corps reste debout là où il était.</li>
 *   <li>Il touche son corps : il le réintègre, l'armure reste debout et garde son sceau.</li>
 *   <li>La Vérité reprend le corps : l'âme retourne dans cette armure, sans cercle.</li>
 *   <li>La Pierre lui rend son corps : l'armure qu'il quitte reste un de ses sceaux.</li>
 *   <li>Passé de nouveau dans une armure, il perd son sceau : il rentre dans son corps au lieu d'errer.</li>
 * </ol>
 * Lancer avec {@code ./gradlew :fabric:26.2:runClientGameTest -PfmabGametest=soul_transfer}.
 */
public class SoulTransferScenes implements FabricClientGameTest {
	private static final int Y = -60;
	private static final BlockPos CIRCLE = new BlockPos(0, Y, 4);
	private static final BlockPos STANDING = new BlockPos(0, Y, 0);

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!RenderShowcase.selected("soul_transfer")) {
			return;
		}
		try (TestSingleplayerContext sp = context.worldBuilder()
				.adjustSettings(c -> c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL)).create()) {
			sp.getServer().runCommand("time set 6000");
			sp.getServer().runCommand("difficulty peaceful");
			sp.getServer().runCommand("tp @p 0.5 %d 0.5 0 20".formatted(Y));
			sp.getConnection().waitForChunksRender();
			context.runOnClient(mc -> RenderShowcase.hideGui(mc, true));
			server(sp, (level, p) -> {
				AlchemistData data = FmabAttachments.ALCHEMIST.getOrCreate(p).withRank(Rank.GATE);
				for (Glyph g : AlchemyRules.of(level.registryAccess()).glyphs()) {
					data = data.learn(g.id());
				}
				FmabAttachments.ALCHEMIST.set(p, data);
				return null;
			});

			// 1. Barry : son plastron scellé sur le cercle, l'âme y passe, le corps reste.
			standSealed(sp);
			cast(sp);
			context.waitTicks(5);
			check(server(sp, (level, p) -> FmabAttachments.GATE.getOrCreate(p).transferred()),
					"l'âme devrait avoir quitté son corps");
			check(server(sp, (level, p) -> FmabAttachments.GATE.getOrCreate(p).inArmor()), "l'âme devrait habiter l'armure");
			check(server(sp, (level, p) -> !FmabAttachments.GATE.getOrCreate(p).lost(BodyPart.BODY)),
					"le corps n'est pas perdu, juste laissé");
			check(bodies(sp).size() == 1, "le corps devrait rester debout là où il était");
			check(server(sp, (level, p) -> bodies(level).getFirst().blockPosition().distManhattan(STANDING) <= 1),
					"le corps devrait rester là où se tenait l'alchimiste");
			context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			context.waitTicks(10);
			context.takeScreenshot("soul_transfer_1_body_left");

			// 2. Il touche son corps : il le réintègre ; l'armure reste debout, sceau compris.
			check(server(sp, (level, p) -> LeftBodies.touch(p, bodies(level).getFirst())), "toucher son corps devrait le réintégrer");
			context.waitTicks(5);
			check(server(sp, (level, p) -> !FmabAttachments.GATE.getOrCreate(p).soulBound()), "il devrait avoir retrouvé son corps");
			check(bodies(sp).isEmpty(), "le corps réintégré ne devrait plus être là");
			check(server(sp, (level, p) -> SoulBinding.hasShell(p)), "l'armure quittée devrait rester un de ses sceaux");
			check(server(sp, (level, p) -> stands(level).stream().anyMatch(s ->
					SoulArmor.sealOf(s.getItemBySlot(EquipmentSlot.CHEST)).filter(p.getUUID()::equals).isPresent())),
					"l'armure devrait rester debout, sceau compris");
			context.takeScreenshot("soul_transfer_2_back_in_body");

			// 3. La Vérité reprend le corps : l'âme retourne dans cette armure, où qu'elle soit.
			server(sp, (level, p) -> {
				// Plus de cercle sous l'armure : ce n'est pas un rappel ordinaire.
				level.removeBlock(CIRCLE, false);
				p.teleportTo(20.5, Y, 20.5);
				FmabAttachments.GATE.set(p, FmabAttachments.GATE.getOrCreate(p).pay(BodyPart.BODY).withAdrift(true));
				SoulBinding.recallShell(p, level.dimension().identifier().toString(), new BlockPos(20, Y, 20));
				return null;
			});
			for (int i = 0; i < 200 && !server(sp, (level, p) -> FmabAttachments.GATE.getOrCreate(p).inArmor()); i++) {
				context.waitTick();
			}
			check(server(sp, (level, p) -> FmabAttachments.GATE.getOrCreate(p).inArmor()),
					"l'âme devrait être retournée dans son ancienne armure");
			check(server(sp, (level, p) -> p.blockPosition().distManhattan(CIRCLE) <= 2),
					"l'âme devrait se réveiller là où son armure l'attendait");
			check(server(sp, (level, p) -> p.getItemBySlot(EquipmentSlot.CHEST).getItem() != Items.IRON_CHESTPLATE
					&& SoulArmor.sealOf(p.getItemBySlot(EquipmentSlot.CHEST)).isPresent()),
					"elle devrait porter son ancien plastron scellé, pas une armure neuve");
			context.takeScreenshot("soul_transfer_3_old_armor");

			// 4. La Pierre lui rend son corps : l'armure qu'il quitte reste un de ses sceaux.
			server(sp, (level, p) -> {
				PhilosopherStoneItem.restore(p, FmabAttachments.GATE.getOrCreate(p),
						new Restoration.Plan(Set.of(BodyPart.BODY), 0));
				return null;
			});
			check(server(sp, (level, p) -> !FmabAttachments.GATE.getOrCreate(p).soulBound()), "la Pierre devrait rendre le corps");
			check(server(sp, (level, p) -> SoulBinding.hasShell(p)), "l'armure quittée devrait rester un sceau");

			// 5. De nouveau dans une armure, son sceau s'efface : il rentre dans son corps au lieu d'errer.
			server(sp, (level, p) -> {
				stands(level).forEach(s -> s.discard());
				p.teleportTo(0.5, Y, 0.5);
				return null;
			});
			context.waitTicks(2);
			standSealed(sp);
			cast(sp);
			context.waitTicks(5);
			check(server(sp, (level, p) -> FmabAttachments.GATE.getOrCreate(p).transferred()), "l'âme devrait repasser dans l'armure");
			server(sp, (level, p) -> {
				p.teleportTo(10.5, Y, 10.5);
				p.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
				return null;
			});
			context.waitTicks(10);
			GateState after = server(sp, (level, p) -> FmabAttachments.GATE.getOrCreate(p));
			check(!after.soulBound() && !after.adrift(), "le sceau effacé, l'âme devrait rentrer dans son corps : " + after);
			check(server(sp, (level, p) -> p.blockPosition().distManhattan(STANDING) <= 2),
					"il devrait se retrouver là où était son corps");
			context.waitTicks(30);
			check(bodies(sp).isEmpty(), "le corps regagné ne devrait plus être là");
			context.takeScreenshot("soul_transfer_4_seal_erased");
		}
	}

	/** Un porte-armure sur le cercle, avec un plastron scellé au nom du joueur. */
	private static void standSealed(TestSingleplayerContext sp) {
		server(sp, (level, p) -> {
			ArmorStand stand = EntityTypes.ARMOR_STAND.create(level, EntitySpawnReason.TRIGGERED);
			stand.snapTo(CIRCLE.getX() + 0.5, CIRCLE.getY(), CIRCLE.getZ() + 0.5, 180, 0);
			stand.setItemSlot(EquipmentSlot.CHEST, SoulArmor.sealed(level.registryAccess(), p.getUUID(), ItemStack.EMPTY));
			stand.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
			level.addFreshEntity(stand);
			return null;
		});
	}

	/** Le cercle d'âme (Humain, Fixer), tracé sous le porte-armure et activé. */
	private static void cast(TestSingleplayerContext sp) {
		Transmutation.Result result = server(sp, (level, p) -> {
			AlchemyRules rules = AlchemyRules.of(level.registryAccess());
			Glyph human = rules.glyph("fmab:humain").orElseThrow();
			Glyph fix = rules.glyph("fmab:fixer").orElseThrow();
			Drawing drawing = SimpleCircles.of(human, fix, SimpleCircles.sidesFor(human, fix));
			BlockState state = ((TransmutationCircleBlock) FmabBlocks.TRANSMUTATION_CIRCLE)
					.stateFor(Direction.UP, Direction.SOUTH, CircleMedium.CHALK);
			level.setBlockAndUpdate(CIRCLE, state);
			if (level.getBlockEntity(CIRCLE) instanceof TransmutationCircleBlockEntity be) {
				be.setDrawing(drawing);
			}
			Concentration.set(p, Concentration.max(p));
			return Transmutation.activate(level, CIRCLE, state, drawing, p, CircleSize.NORMAL);
		});
		check(result == Transmutation.Result.DONE, "le cercle d'âme devrait agir : " + result);
	}

	private static List<Mannequin> bodies(ServerLevel level) {
		return level.getEntitiesOfClass(Mannequin.class, new AABB(STANDING).inflate(30), b -> b.entityTags().contains(LeftBodies.TAG));
	}

	private static List<Mannequin> bodies(TestSingleplayerContext sp) {
		return server(sp, (level, p) -> bodies(level));
	}

	private static List<ArmorStand> stands(ServerLevel level) {
		return level.getEntitiesOfClass(ArmorStand.class, new AABB(STANDING).inflate(30), s -> true);
	}

	@FunctionalInterface
	private interface OnServer<T> {
		T run(ServerLevel level, ServerPlayer player);
	}

	private static <T> T server(TestSingleplayerContext sp, OnServer<T> action) {
		return sp.getServer().computeOnServer(server -> {
			ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
			return action.run(player.level(), player);
		});
	}
}
