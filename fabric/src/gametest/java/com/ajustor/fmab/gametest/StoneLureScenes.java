package com.ajustor.fmab.gametest;

import com.ajustor.fmab.registry.FmabItems;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

import static com.ajustor.fmab.gametest.GametestAsserts.check;

/**
 * Qui porte une Pierre philosophale ne luit pas, mais les monstres alentour la sentent et accourent.
 * Lancer avec {@code ./gradlew :fabric:26.2:runClientGameTest -PfmabGametest=stone_lure}.
 */
public class StoneLureScenes implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!RenderShowcase.selected("stone_lure")) {
			return;
		}
		try (TestSingleplayerContext sp = context.worldBuilder()
				.adjustSettings(c -> c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL)).create()) {
			sp.getServer().runCommand("difficulty easy");
			sp.getServer().runCommand("time set 18000");
			sp.getConnection().waitForChunksRender();
			sp.getServer().runOnServer(server -> {
				var p = server.getPlayerList().getPlayers().getFirst();
				p.getInventory().add(new ItemStack(FmabItems.PHILOSOPHER_STONE));
				Mob zombie = EntityTypes.ZOMBIE.create(p.level(), EntitySpawnReason.COMMAND);
				zombie.snapTo(p.getX() + 8, p.getY(), p.getZ(), 0, 0);
				zombie.setNoAi(true);
				p.level().addFreshEntity(zombie);
			});
			context.waitTicks(45);
			String seen = sp.getServer().computeOnServer(server -> {
				var p = server.getPlayerList().getPlayers().getFirst();
				boolean hunted = !p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(16),
						m -> m.getType() == EntityTypes.ZOMBIE && m.getTarget() == p).isEmpty();
				return p.hasEffect(MobEffects.GLOWING) + " " + hunted;
			});
			check(seen.equals("false true"), "la Pierre ne fait plus luire, mais attire toujours les monstres : " + seen);
		}
	}
}
