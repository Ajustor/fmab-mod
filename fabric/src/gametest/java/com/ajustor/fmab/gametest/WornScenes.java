package com.ajustor.fmab.gametest;

import com.ajustor.fmab.alchemy.ForbiddenCircles;
import com.ajustor.fmab.client.render.BodyHolder;
import com.ajustor.fmab.client.render.HandsLayer;
import com.ajustor.fmab.data.Gloves;
import com.ajustor.fmab.data.Tattoos;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.registry.FmabComponents;
import com.ajustor.fmab.registry.FmabItems;
import com.ajustor.fmab.tattoo.TattooSlot;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

import static com.ajustor.fmab.gametest.GametestAsserts.check;

/**
 * FMAB-62 : les gants et les tatouages se dessinent sur le joueur, et tous les clients les reçoivent.
 * Capture en vue extérieure, puis à la première personne : la main gantée et le cercle inscrit au dos. Lancer avec
 * {@code ./gradlew :fabric:26.2:runClientGameTest -PfmabGametest=worn}. Un gant échangé depuis la main
 * rend l'ancien, son cercle intact.
 */
public class WornScenes implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!RenderShowcase.selected("worn")) {
			return;
		}
		try (TestSingleplayerContext sp = context.worldBuilder().create()) {
			sp.getServer().runCommand("time set noon");
			sp.getConnection().waitForChunksRender();
			sp.getServer().runOnServer(server -> {
				var p = server.getPlayerList().getPlayers().getFirst();
				ItemStack spark = new ItemStack(FmabItems.SPARK_GLOVES);
				spark.set(FmabComponents.GLOVE_CIRCLE, ForbiddenCircles.HUMAN_TRANSMUTATION);
				FmabAttachments.GLOVES.set(p, Gloves.NONE.with(false, spark)
						.with(true, new ItemStack(FmabItems.IRON_GAUNTLETS)));
				FmabAttachments.TATTOOS.set(p, Tattoos.NONE.with(TattooSlot.CHEST, ForbiddenCircles.HUMAN_TRANSMUTATION)
						.with(TattooSlot.ARM_LEFT, ForbiddenCircles.HUMAN_TRANSMUTATION));
			});
			sp.getConnection().waitForClientboundPackets();
			context.waitTicks(5);
			String seen = context.computeOnClient(client -> {
				Gloves gloves = FmabAttachments.GLOVES.get(client.player);
				Tattoos tattoos = FmabAttachments.TATTOOS.get(client.player);
				return "gants=" + (gloves != null && !gloves.get(false).isEmpty() && !gloves.get(true).isEmpty())
						+ " tatouages=" + (tattoos == null ? 0 : tattoos.slots().size());
			});
			check(seen.equals("gants=true tatouages=2"), "le client devrait voir gants et tatouages : " + seen);
			context.runOnClient(client -> {
				client.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
				client.gui.hud.getChat().clearMessages(false);
			});
			context.waitTicks(10);
			context.takeScreenshot("worn_gloves_and_tattoos");
			// Le cercle inscrit dans le gant droit voyage jusqu'au calque, qui le pose au dos de la main.
			String circle = context.computeOnClient(client -> {
				BodyHolder.Worn right = HandsLayer.glove(FmabAttachments.GLOVES.get(client.player).get(false), false);
				return right == null ? "pas de gant" : right.circle() == null ? "gant sans cercle" : "cercle";
			});
			check(circle.equals("cercle"), "le gant droit devrait montrer son cercle : " + circle);
			// À la première personne, la main vide est gantée, son cercle au dos.
			context.runOnClient(client -> {
				client.options.setCameraType(CameraType.FIRST_PERSON);
				// Le joueur commence carnet en main : une case vide, pour voir la main.
				client.player.getInventory().setSelectedSlot(8);
				client.player.setXRot(20);
				client.gui.hud.getChat().clearMessages(false);
			});
			context.waitTicks(10);
			context.takeScreenshot("worn_gloves_first_person");
			for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) {
				String swapped = sp.getServer().computeOnServer(server ->
						swapGlove(server.getPlayerList().getPlayers().getFirst(), mode));
				check(swapped.equals("en main=true cercle=true au sac=1 porté=true gauche=true"),
						"l'ancien gant droit devrait revenir en main avec son cercle (" + mode + ") : " + swapped);
			}
		}
	}

	/**
	 * Les deux mains gantées, un troisième gant enfilé par le vrai clic droit, le sac vide : il prend la
	 * place du droit, qui revient dans la main au lieu de disparaître avec la pile épuisée.
	 */
	private static String swapGlove(ServerPlayer p, GameType mode) {
		p.setGameMode(mode);
		p.getInventory().clearContent();
		p.getInventory().setSelectedSlot(0);
		ItemStack old = new ItemStack(FmabItems.CLOTH_GLOVES);
		old.set(FmabComponents.GLOVE_CIRCLE, ForbiddenCircles.HUMAN_TRANSMUTATION);
		FmabAttachments.GLOVES.set(p, Gloves.NONE.with(false, old).with(true, new ItemStack(FmabItems.IRON_GAUNTLETS)));
		p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FmabItems.LEATHER_GLOVES));
		p.gameMode.useItem(p, p.level(), p.getMainHandItem(), InteractionHand.MAIN_HAND);
		ItemStack held = p.getMainHandItem();
		Gloves worn = FmabAttachments.GLOVES.getOrCreate(p);
		int kept = 0;
		for (ItemStack s : p.getInventory()) {
			kept += s.getCount();
		}
		return "en main=" + held.is(FmabItems.CLOTH_GLOVES)
				+ " cercle=" + ForbiddenCircles.HUMAN_TRANSMUTATION.equals(held.get(FmabComponents.GLOVE_CIRCLE))
				+ " au sac=" + kept + " porté=" + worn.right().is(FmabItems.LEATHER_GLOVES)
				+ " gauche=" + worn.left().is(FmabItems.IRON_GAUNTLETS);
	}
}
