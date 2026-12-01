package com.ajustor.fmab.gametest;

import com.ajustor.fmab.alchemy.ForbiddenCircles;
import com.ajustor.fmab.alchemy.glyph.Glyph;
import com.ajustor.fmab.alchemy.glyph.Rank;
import com.ajustor.fmab.block.BasinBlock;
import com.ajustor.fmab.block.BasinBlockEntity;
import com.ajustor.fmab.block.CircleMedium;
import com.ajustor.fmab.block.CircleSize;
import com.ajustor.fmab.block.TransmutationCircleBlock;
import com.ajustor.fmab.block.TransmutationCircleBlockEntity;
import com.ajustor.fmab.data.AlchemistData;
import com.ajustor.fmab.data.GateState;
import com.ajustor.fmab.gate.BloodVials;
import com.ajustor.fmab.gate.HumanTransmutation;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.registry.FmabBlocks;
import com.ajustor.fmab.registry.FmabItems;
import com.ajustor.fmab.stone.Karma;
import com.ajustor.fmab.transmutation.AlchemyRules;
import com.ajustor.fmab.transmutation.Concentration;
import com.ajustor.fmab.transmutation.Transmutation;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.function.BiFunction;

import static com.ajustor.fmab.gametest.GametestAsserts.check;

/**
 * La bassine de la transmutation humaine : on y verse un corps fait de chair, d'os et de sang (une
 * fiole remplie de son propre sang), elle se remplit, et le cercle y puise sans que la Vérité prenne
 * tout. Faute d'ingrédients, une bête du cercle donne son corps. Lancer avec
 * {@code ./gradlew :fabric:26.2:runClientGameTest -PfmabGametest=basin}.
 */
public class BasinScenes implements FabricClientGameTest {
	private static final BlockPos CIRCLE = new BlockPos(0, -60, 3);
	private static final BlockPos BASIN = CIRCLE.east(2);

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!RenderShowcase.selected("basin")) {
			return;
		}
		try (TestSingleplayerContext sp = context.worldBuilder()
				.adjustSettings(c -> c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL)).create()) {
			sp.getServer().runCommand("time set 6000");
			sp.getServer().runCommand("difficulty peaceful");
			sp.getServer().runCommand("tp @p 0.5 -60 -0.5 0 35");
			sp.getConnection().waitForChunksRender();
			server(sp, (level, p) -> {
				AlchemistData data = FmabAttachments.ALCHEMIST.getOrCreate(p).withRank(Rank.GATE);
				for (Glyph g : AlchemyRules.of(level.registryAccess()).glyphs()) {
					data = data.learn(g.id());
				}
				FmabAttachments.ALCHEMIST.set(p, data);
				p.getInventory().clearContent();
				return null;
			});

			// 1. Une fiole de son sang : il en coûte un peu de vie.
			String vial = server(sp, (level, p) -> {
				float before = p.getHealth();
				ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
				boolean filled = BloodVials.fill(p, bottle);
				return filled + " " + p.getInventory().contains(new ItemStack(FmabItems.BLOOD_VIAL)) + " "
						+ (p.getHealth() < before);
			});
			check(vial.equals("true true true"), "une fiole devrait se remplir de sang, au prix de la vie : " + vial);

			// 2. Un corps de chair, d'os et de sang, versé dans la bassine.
			String poured = server(sp, (level, p) -> {
				level.setBlockAndUpdate(BASIN, FmabBlocks.BASIN.defaultBlockState());
				BasinBlockEntity basin = (BasinBlockEntity) level.getBlockEntity(BASIN);
				int halfway = 0;
				// Le seau d'eau se verse à la main, comme un joueur : la bassine garde le seau avec l'eau.
				p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
				level.getBlockState(BASIN).useItemOn(p.getMainHandItem(), level, p, net.minecraft.world.InteractionHand.MAIN_HAND,
						new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(BASIN), Direction.UP, BASIN, false));
				for (ItemStack stack : List.of(new ItemStack(Items.BEEF, 5),
						new ItemStack(Items.ROTTEN_FLESH, 3), new ItemStack(Items.BONE, 4), new ItemStack(Items.COD, 2),
						new ItemStack(Items.SPIDER_EYE, 2), new ItemStack(FmabItems.BLOOD_VIAL),
						new ItemStack(Items.STRING))) {
					basin.pour(stack);
					if (stack.is(Items.BONE)) {
						halfway = level.getBlockState(BASIN).getValue(BasinBlock.LEVEL);
					}
				}
				int refused = basin.pour(new ItemStack(Items.DIRT));
				return halfway + " " + level.getBlockState(BASIN).getValue(BasinBlock.LEVEL) + " "
						+ HumanTransmutation.setsOf(basin.contents()) + " " + refused;
			});
			check(poured.equals("2 3 1 0"), "la bassine devrait se remplir jusqu'à un corps, sans terre : " + poured);
			context.waitTicks(5);
			context.takeScreenshot("basin_full");

			// 3. Le cercle y puise : un corps complet, la Porte s'ouvre sans prendre tout le corps.
			String drawn = server(sp, (level, p) -> {
				cast(level, p);
				GateState gate = FmabAttachments.GATE.getOrCreate(p);
				int buckets = 0;
				for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
					if (p.getInventory().getItem(i).is(Items.BUCKET)) {
						buckets += p.getInventory().getItem(i).getCount();
					}
				}
				String out = gate.visit().map(v -> "visite " + v.severe()).orElse("rien") + " "
						+ level.getBlockState(BASIN).getValue(BasinBlock.LEVEL) + " seaux " + buckets;
				FmabAttachments.GATE.set(p, GateState.NONE);
				return out;
			});
			check(drawn.equals("visite false 0 seaux 1"),
					"le cercle devrait puiser un corps dans la bassine, et rendre un seul seau vide : " + drawn);

			// 4. Rien dans la bassine ni le sac : la vache du cercle donne son corps, et le karma le retient.
			String beast = server(sp, (level, p) -> {
				var cow = EntityTypes.COW.create(level, EntitySpawnReason.COMMAND);
				cow.snapTo(CIRCLE.getX() + 0.5, CIRCLE.getY(), CIRCLE.getZ() - 1.5, 0, 0);
				level.addFreshEntity(cow);
				int karma = Karma.of(p);
				cast(level, p);
				GateState gate = FmabAttachments.GATE.getOrCreate(p);
				String out = gate.visit().map(v -> "visite " + v.severe()).orElse("rien") + " " + cow.isRemoved()
						+ " " + (Karma.of(p) < karma);
				FmabAttachments.GATE.set(p, GateState.NONE);
				return out;
			});
			check(beast.equals("visite false true true"), "la bête du cercle devrait donner son corps : " + beast);

			// La commande d'ambition fixe le nombre de Portes ouvertes.
			sp.getServer().runCommand("fmab ambition @a set 5");
			int openings = server(sp, (level, p) -> FmabAttachments.GATE.getOrCreate(p).openings());
			check(openings == 5, "la commande devrait fixer les Portes ouvertes à cinq : " + openings);

			// 5. Ce qu'apporte chaque objet à un corps, dans son infobulle.
			boolean told = context.computeOnClient(mc -> {
				java.util.List<net.minecraft.network.chat.Component> lines = new java.util.ArrayList<>();
				com.ajustor.fmab.client.ItemHints.append(new ItemStack(Items.BEEF), lines);
				return lines.stream().anyMatch(l -> l.getContents()
						instanceof net.minecraft.network.chat.contents.TranslatableContents t
						&& t.getKey().equals("item.fmab.body_element"));
			});
			check(told, "la viande devrait dire qu'elle apporte du carbone à un corps");

			// 6. Le livre de la composition du corps humain : un livre, un os et de la chair.
			int pages = server(sp, (level, p) -> {
				var input = net.minecraft.world.item.crafting.CraftingInput.of(3, 1, List.of(new ItemStack(Items.BOOK),
						new ItemStack(Items.BONE), new ItemStack(Items.ROTTEN_FLESH)));
				return level.getServer().getRecipeManager()
						.getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, input, level)
						.map(r -> r.value().assemble(input))
						.map(book -> book.get(net.minecraft.core.component.DataComponents.WRITTEN_BOOK_CONTENT))
						.map(content -> content.pages().size()).orElse(0);
			});
			check(pages == 4, "le livre du corps humain devrait avoir ses quatre pages : " + pages);
		}
	}

	/** Le cercle de la transmutation humaine, tracé et activé. */
	private static void cast(ServerLevel level, ServerPlayer p) {
		BlockState state = ((TransmutationCircleBlock) FmabBlocks.TRANSMUTATION_CIRCLE)
				.stateFor(Direction.UP, Direction.SOUTH, CircleMedium.CHALK);
		level.setBlockAndUpdate(CIRCLE, state);
		if (level.getBlockEntity(CIRCLE) instanceof TransmutationCircleBlockEntity be) {
			be.setDrawing(ForbiddenCircles.HUMAN_TRANSMUTATION);
		}
		Concentration.set(p, Concentration.max(p));
		Transmutation.activate(level, CIRCLE, state, ForbiddenCircles.HUMAN_TRANSMUTATION, p, CircleSize.NORMAL);
	}

	private static <T> T server(TestSingleplayerContext sp, BiFunction<ServerLevel, ServerPlayer, T> action) {
		return sp.getServer().computeOnServer(server -> {
			ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
			return action.apply(player.level(), player);
		});
	}
}
