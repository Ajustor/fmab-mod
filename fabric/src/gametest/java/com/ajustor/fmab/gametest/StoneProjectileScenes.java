package com.ajustor.fmab.gametest;

import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.stone.ProjectileTransmutation;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static com.ajustor.fmab.gametest.GametestAsserts.check;

/**
 * Un trident lancé sur une Pierre vivante se défait. Celui d'un Noyé, qui n'en manque jamais et
 * qu'on ne peut pas ramasser, ne lui rend rien ; un trident qu'on aurait pu ramasser lui rend sa
 * matière, du cristal. Lancer avec
 * {@code ./gradlew :fabric:26.2:runClientGameTest -PfmabGametest=stone_projectiles}.
 */
public class StoneProjectileScenes implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!RenderShowcase.selected("stone_projectiles")) {
			return;
		}
		try (TestSingleplayerContext sp = context.worldBuilder()
				.adjustSettings(c -> c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL)).create()) {
			sp.getServer().runCommand("tp @p 0.5 -60 0.5 0 0");
			sp.getConnection().waitForChunksRender();

			String fromDrowned = server(sp, p -> {
				FmabAttachments.LIVING_STONE.set(p, 50);
				p.getInventory().clearContent();
				Drowned drowned = EntityTypes.DROWNED.create(p.level(), EntitySpawnReason.COMMAND);
				drowned.setPos(p.getX(), p.getY(), p.getZ() + 6);
				ThrownTrident trident = new ThrownTrident(p.level(), drowned, new ItemStack(Items.TRIDENT));
				boolean undone = ProjectileTransmutation.intercept(p, trident);
				return undone + " " + p.getInventory().countItem(Items.AMETHYST_SHARD) + " "
						+ p.getInventory().countItem(Items.TRIDENT);
			});
			check(fromDrowned.equals("true 0 0"),
					"le trident d'un Noyé devrait se défaire sans rien rendre (défait, éclats, tridents) : " + fromDrowned);

			String pickable = server(sp, p -> {
				p.getInventory().clearContent();
				ThrownTrident trident = new ThrownTrident(p.level(), p.getX(), p.getY() + 1, p.getZ() + 6,
						new ItemStack(Items.TRIDENT));
				trident.pickup = AbstractArrow.Pickup.ALLOWED;
				boolean undone = ProjectileTransmutation.intercept(p, trident);
				return undone + " " + p.getInventory().countItem(Items.AMETHYST_SHARD);
			});
			check(pickable.equals("true 64"),
					"un trident qu'on aurait pu ramasser devrait rendre ses 64 de cristal (défait, éclats) : " + pickable);
		}
	}

	private static <T> T server(TestSingleplayerContext sp, java.util.function.Function<ServerPlayer, T> action) {
		return sp.getServer().computeOnServer(server -> action.apply(server.getPlayerList().getPlayers().getFirst()));
	}
}
