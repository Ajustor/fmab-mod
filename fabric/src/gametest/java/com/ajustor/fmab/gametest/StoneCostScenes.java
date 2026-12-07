package com.ajustor.fmab.gametest;

import com.ajustor.fmab.alchemy.drawing.Drawing;
import com.ajustor.fmab.alchemy.drawing.SimpleCircles;
import com.ajustor.fmab.alchemy.glyph.Glyph;
import com.ajustor.fmab.block.CircleMedium;
import com.ajustor.fmab.block.CircleSize;
import com.ajustor.fmab.block.TransmutationCircleBlock;
import com.ajustor.fmab.block.TransmutationCircleBlockEntity;
import com.ajustor.fmab.item.PhilosopherStoneItem;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.registry.FmabBlocks;
import com.ajustor.fmab.registry.FmabItems;
import com.ajustor.fmab.entity.LustEntity;
import com.ajustor.fmab.stone.Karma;
import com.ajustor.fmab.stone.LivingStone;
import com.ajustor.fmab.transmutation.AlchemyRules;
import com.ajustor.fmab.transmutation.Concentration;
import com.ajustor.fmab.transmutation.Transmutation;
import com.ajustor.fmab.transmutation.TransmutationLightning;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import com.ajustor.fmab.data.Automail;
import com.ajustor.fmab.data.GateState;
import com.ajustor.fmab.entity.WheelchairEntity;
import com.ajustor.fmab.gate.BodyPart;
import com.ajustor.fmab.platform.event.InteractionEvents;
import com.ajustor.fmab.registry.FmabEntities;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

import static com.ajustor.fmab.gametest.GametestAsserts.check;

/**
 * La Pierre paie à chaque usage qui fait quelque chose : une transmutation réussie, chaque
 * prolongation (une âme sur quatre) ; un essai à vide ne coûte ni âme ni concentration. La Pierre
 * vivante ne paie que la matière qui manque, au prorata : un mur ne lui coûte rien, cuire sans
 * charbon entame une âme qui sert aux cuissons suivantes, et avec du charbon, aucune. Lancer avec
 * {@code ./gradlew :fabric:26.2:runClientGameTest -PfmabGametest=stone_cost}.
 */
public class StoneCostScenes implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!RenderShowcase.selected("stone_cost")) {
			return;
		}
		try (TestSingleplayerContext sp = context.worldBuilder()
				.adjustSettings(c -> c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL)).create()) {
			sp.getServer().runCommand("tp @p 0.5 -60 0.5 0 0");
			sp.getConnection().waitForChunksRender();

			// Un mur, la Pierre en main gauche : une âme, plus une par étage.
			String wall = server(sp, p -> {
				ItemStack stone = holdStone(p);
				Transmutation.Result result = cast(p, new BlockPos(0, -60, 4), "fmab:terre", "fmab:fixer");
				return result + " " + PhilosopherStoneItem.souls(stone);
			});
			check(wall.equals("DONE 98"), "un mur avec la Pierre devrait coûter deux âmes : " + wall);
			check(server(sp, p -> TransmutationLightning.crackles(p.level(), new BlockPos(0, -60, 4), true)
					&& !TransmutationLightning.crackles(p.level(), new BlockPos(0, -60, 4), false)),
					"une Pierre en main : les éclairs de la transmutation sont rouges");

			// Le garder sous la main : la première prolongation paie déjà une âme, si elle fait grandir le
			// mur ; une prolongation qui ne fait rien ne coûte rien.
			String held = server(sp, p -> {
				ItemStack stone = holdStone(p);
				BlockPos circle = new BlockPos(10, -60, 4);
				cast(p, circle, "fmab:terre", "fmab:fixer");
				int before = PhilosopherStoneItem.souls(stone);
				int blocks = solid(p, circle);
				BlockState state = p.level().getBlockState(circle);
				Drawing drawing = ((TransmutationCircleBlockEntity) p.level().getBlockEntity(circle)).drawing();
				boolean prolonged = Transmutation.channel(p.level(), circle, state, drawing, p, CircleSize.NORMAL);
				boolean grew = solid(p, circle) != blocks;
				return prolonged + " " + (before - PhilosopherStoneItem.souls(stone)) + " " + (grew ? 1 : 0);
			});
			check(held.startsWith("true ") && held.charAt(5) == held.charAt(7),
					"prolonger avec la Pierre ne devrait coûter une âme que s'il fait grandir le mur (prolongé, âmes, a grandi) : " + held);

			// Décomposer du fer quand il n'y en a pas : rien ne se fait, rien ne se paie.
			String empty = server(sp, p -> {
				ItemStack stone = holdStone(p);
				Transmutation.Result result = cast(p, new BlockPos(20, -60, 4), "fmab:fer", "fmab:decomposer");
				return result + " " + PhilosopherStoneItem.souls(stone);
			});
			check(empty.equals("NOTHING 100"), "un essai à vide ne devrait coûter aucune âme : " + empty);
			String tired = server(sp, p -> {
				p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
				// Des glyphes compris : sans Pierre, un glyphe mal compris peut faire rebondir le cercle.
				FmabAttachments.ALCHEMIST.set(p, FmabAttachments.ALCHEMIST.getOrCreate(p).learn("fmab:fer").learn("fmab:decomposer"));
				Concentration.set(p, Concentration.max(p));
				Transmutation.Result result = cast(p, new BlockPos(25, -60, 4), "fmab:fer", "fmab:decomposer");
				return result + " " + (Concentration.of(p) == Concentration.max(p));
			});
			check(tired.equals("NOTHING true"), "un essai à vide ne devrait coûter aucune concentration : " + tired);

			// La Pierre vivante ne paie pas l'énergie : un mur, fait de la terre du sol, ne lui coûte rien.
			String living = server(sp, p -> {
				p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
				FmabAttachments.LIVING_STONE.set(p, 50);
				Transmutation.Result result = cast(p, new BlockPos(30, -60, 4), "fmab:terre", "fmab:fixer");
				return result + " " + LivingStone.souls(p);
			});
			check(living.equals("DONE 50"), "un mur ne devrait rien coûter à la Pierre vivante : " + living);

			// Cuire sans charbon : la Pierre vivante paie le combustible en âmes, une âme entamée sert
			// encore à la cuisson suivante ; avec du charbon dans le sac, aucune âme ne part.
			String smelted = server(sp, p -> {
				p.getInventory().clearContent();
				BlockPos circle = new BlockPos(30, -60, 14);
				String first = smelt(p, circle) + " " + LivingStone.souls(p);
				String second = smelt(p, circle.east(3)) + " " + LivingStone.souls(p);
				p.getInventory().add(new ItemStack(Items.COAL, 4));
				// La matière passe avant les âmes, même avant le reste de l'âme entamée.
				String third = smelt(p, circle.east(6)) + " " + LivingStone.souls(p) + " "
						+ p.getInventory().countItem(Items.COAL);
				return first + " | " + second + " | " + third;
			});
			check(smelted.equals("DONE true 49 | DONE true 49 | DONE true 49 3"),
					"cuire avec la Pierre vivante devrait entamer une seule âme, et rien avec du charbon : " + smelted);
			check(server(sp, p -> TransmutationLightning.crackles(p.level(), new BlockPos(30, -60, 4), true)),
					"une Pierre vivante : ses éclairs sont rouges");

			// Sans Pierre, l'alchimie reste bleue.
			String plain = server(sp, p -> {
				FmabAttachments.LIVING_STONE.remove(p);
				Concentration.set(p, Concentration.max(p));
				BlockPos circle = new BlockPos(40, -60, 4);
				Transmutation.Result result = cast(p, circle, "fmab:terre", "fmab:fixer");
				return result + " " + TransmutationLightning.crackles(p.level(), circle, false)
						+ " " + TransmutationLightning.crackles(p.level(), circle, true);
			});
			check(plain.equals("DONE true false"), "sans Pierre, des éclairs bleus : " + plain);

			// Devenir une Pierre vivante rend le bras pris par la Porte : son automail retourne au sac.
			String arm = server(sp, p -> {
				FmabAttachments.LIVING_STONE.remove(p);
				p.getInventory().clearContent();
				FmabAttachments.GATE.set(p, GateState.NONE.pay(BodyPart.RIGHT_ARM));
				FmabAttachments.AUTOMAIL.set(p, Automail.NONE.with(BodyPart.RIGHT_ARM,
						new ItemStack(FmabItems.IRON_AUTOMAIL_ARM)));
				LivingStone.become(p, 50, p.blockPosition());
				boolean back = !FmabAttachments.GATE.getOrCreate(p).lost().contains(BodyPart.RIGHT_ARM);
				boolean worn = !FmabAttachments.AUTOMAIL.getOrCreate(p).get(BodyPart.RIGHT_ARM).isEmpty();
				boolean bagged = p.getInventory().countItem(FmabItems.IRON_AUTOMAIL_ARM) == 1;
				FmabAttachments.LIVING_STONE.remove(p);
				return back + " " + worn + " " + bagged;
			});
			check(arm.equals("true false true"),
					"devenue Pierre vivante, le bras revient et l'automail retourne au sac (bras rendu, porté, au sac) : " + arm);

			// Devenir une Pierre vivante ne touche pas au karma ; ses âmes referment ses plaies.
			int karma = server(sp, p -> {
				Karma.set(p, 30);
				LivingStone.become(p, 50, p.blockPosition());
				p.setHealth(4);
				return Karma.of(p);
			});
			check(karma == 30, "devenir une Pierre vivante ne devrait pas changer le karma : " + karma);
			context.waitTicks(60);
			float health = server(sp, ServerPlayer::getHealth);
			check(health >= 8, "une Pierre vivante devrait regagner un cœur par seconde : " + health);
			// Même au karma propre, la première visite à une Pierre vivante est l'offre de Père.
			boolean offered = server(sp, p -> {
				LivingStone.visit(p);
				List<LustEntity> came = p.level().getEntitiesOfClass(LustEntity.class, p.getBoundingBox().inflate(64));
				came.forEach(LustEntity::discard);
				return came.size() == 1 && came.getFirst().envoy();
			});
			check(offered, "une Pierre vivante qui n'a pas répondu devrait d'abord recevoir l'offre de Lust");

			// Accroupie, main vide, une Pierre vivante replie son fauteuil roulant au lieu d'en absorber
			// l'âme ; un cochon, lui, se fait absorber.
			String chair = server(sp, p -> {
				p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				p.setShiftKeyDown(true);
				var level = p.level();
				WheelchairEntity wheelchair = FmabEntities.WHEELCHAIR.create(level, EntitySpawnReason.COMMAND);
				wheelchair.snapTo(p.getX() + 1, p.getY(), p.getZ(), 0, 0);
				level.addFreshEntity(wheelchair);
				InteractionResult onChair = InteractionEvents.USE_ENTITY.invoker()
						.use(p, level, InteractionHand.MAIN_HAND, wheelchair, null);
				if (onChair == InteractionResult.PASS) {
					wheelchair.interact(p, InteractionHand.MAIN_HAND, wheelchair.position());
				}
				// Le fauteuil replié est revenu en main : la main se vide avant le cochon.
				p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				Pig pig = EntityTypes.PIG.create(level, EntitySpawnReason.COMMAND);
				pig.snapTo(p.getX() - 1, p.getY(), p.getZ(), 0, 0);
				level.addFreshEntity(pig);
				InteractionResult onPig = InteractionEvents.USE_ENTITY.invoker()
						.use(p, level, InteractionHand.MAIN_HAND, pig, null);
				pig.discard();
				p.setShiftKeyDown(false);
				return (onChair == InteractionResult.PASS) + " " + wheelchair.isRemoved() + " "
						+ (onPig != InteractionResult.PASS);
			});
			check(chair.equals("true true true"),
					"une Pierre vivante devrait replier le fauteuil, pas l'absorber (laissé passer, replié, cochon absorbé) : " + chair);
			server(sp, p -> {
				FmabAttachments.LIVING_STONE.remove(p);
				return null;
			});
		}
	}

	/** Un fer brut posé sur un cercle de Feu et Décomposer : le résultat, et s'il en sort un lingot. */
	private static String smelt(ServerPlayer p, BlockPos circle) {
		ItemEntity raw = new ItemEntity(p.level(), circle.getX() + 0.5, circle.getY() + 0.1, circle.getZ() + 0.5,
				new ItemStack(Items.RAW_IRON));
		raw.setPickUpDelay(200);
		p.level().addFreshEntity(raw);
		Transmutation.Result result = cast(p, circle, "fmab:feu", "fmab:decomposer");
		boolean ingot = !p.level().getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(circle).inflate(1),
				e -> e.getItem().is(Items.IRON_INGOT)).isEmpty();
		return result + " " + ingot;
	}

	/** Les blocs pleins autour du cercle : de quoi voir si un mur a grandi. */
	private static int solid(ServerPlayer p, BlockPos circle) {
		int n = 0;
		for (BlockPos at : BlockPos.betweenClosed(circle.offset(-6, 0, -6), circle.offset(6, 8, 6))) {
			if (!p.level().getBlockState(at).isAir()) {
				n++;
			}
		}
		return n;
	}

	private static ItemStack holdStone(ServerPlayer p) {
		ItemStack stone = new ItemStack(FmabItems.PHILOSOPHER_STONE);
		p.setItemInHand(InteractionHand.OFF_HAND, stone);
		return p.getItemInHand(InteractionHand.OFF_HAND);
	}

	/** Trace le cercle à la craie et pose la paume dessus. */
	private static Transmutation.Result cast(ServerPlayer p, BlockPos circle, String element, String action) {
		var level = p.level();
		AlchemyRules rules = AlchemyRules.of(level.registryAccess());
		Glyph e = rules.glyph(element).orElseThrow();
		Glyph a = rules.glyph(action).orElseThrow();
		Drawing drawing = SimpleCircles.of(e, a, SimpleCircles.sidesFor(e, a));
		BlockState state = ((TransmutationCircleBlock) FmabBlocks.TRANSMUTATION_CIRCLE)
				.stateFor(Direction.UP, Direction.SOUTH, CircleMedium.CHALK);
		level.setBlockAndUpdate(circle, state);
		if (level.getBlockEntity(circle) instanceof TransmutationCircleBlockEntity be) {
			be.setDrawing(drawing);
		}
		return Transmutation.activate(level, circle, state, drawing, p, CircleSize.NORMAL);
	}

	private static <T> T server(TestSingleplayerContext sp, java.util.function.Function<ServerPlayer, T> action) {
		return sp.getServer().computeOnServer(server -> action.apply(server.getPlayerList().getPlayers().getFirst()));
	}
}
