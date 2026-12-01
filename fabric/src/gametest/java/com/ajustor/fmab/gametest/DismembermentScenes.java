package com.ajustor.fmab.gametest;

import com.ajustor.fmab.FmabConfig;
import com.ajustor.fmab.combat.Dismemberment;
import com.ajustor.fmab.combat.LimbAim;
import com.ajustor.fmab.gate.BodyPart;
import com.ajustor.fmab.registry.FmabAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

import static com.ajustor.fmab.gametest.GametestAsserts.check;

/**
 * L'enchantement de démembrement : le coup qui vise le bras droit d'un husk le tranche (il lâche son
 * épée, et ne le dessine plus) ; un squelette n'a pas de chair à trancher ; un joueur perd son membre
 * comme devant la Porte, sauf si le serveur l'interdit. Lancer avec
 * {@code ./gradlew :fabric:26.2:runClientGameTest -PfmabGametest=dismemberment}.
 */
public class DismembermentScenes implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!RenderShowcase.selected("dismemberment")) {
			return;
		}
		try (TestSingleplayerContext sp = context.worldBuilder()
				.adjustSettings(c -> c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL)).create()) {
			sp.getServer().runCommand("difficulty easy");
			sp.getConnection().waitForChunksRender();
			sp.getServer().runCommand("tp @p 0.5 -60 0.5 0 10");
			context.waitTicks(5);

			// L'épée enchantée : l'enchantement est bien chargé.
			int level = sp.getServer().computeOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
				ItemStack sword = new ItemStack(Items.IRON_SWORD);
				sword.enchant(server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
						.getOrThrow(Dismemberment.ENCHANTMENT), 3);
				p.setItemInHand(InteractionHand.MAIN_HAND, sword);
				return Dismemberment.level(p, sword);
			});
			check(level == 3, "l'épée devrait porter le démembrement III : " + level);

			// Un husk face au joueur, épée en main ; on vise son bras droit, à l'est pour qui regarde au nord.
			String husk = sp.getServer().computeOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
				var world = p.level();
				Mob mob = EntityTypes.HUSK.create(world, EntitySpawnReason.COMMAND);
				mob.snapTo(0.5, -60, 3.5, 180, 0);
				mob.setYBodyRot(180);
				mob.setYHeadRot(180);
				mob.setNoAi(true);
				mob.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
				world.addFreshEntity(mob);
				Vec3 eye = p.getEyePosition();
				Vec3 arm = new Vec3(mob.getX() + 0.25, mob.getY() + mob.getBbHeight() * 0.6, mob.getZ());
				var aimed = LimbAim.aimed(mob, eye, arm.subtract(eye).normalize(), 8);
				Vec3 legAim = new Vec3(mob.getX() - 0.15, mob.getY() + 0.3, mob.getZ());
				var leg = LimbAim.aimed(mob, eye, legAim.subtract(eye).normalize(), 8);
				Vec3 chest = new Vec3(mob.getX(), mob.getY() + mob.getBbHeight() * 0.6, mob.getZ());
				var torso = LimbAim.aimed(mob, eye, chest.subtract(eye).normalize(), 8);
				boolean cut = aimed.isPresent() && Dismemberment.strike(p, mob, aimed.get(), 3, 0.0);
				boolean again = aimed.isPresent() && Dismemberment.strike(p, mob, aimed.get(), 3, 0.0);
				boolean dropped = !world.getEntitiesOfClass(ItemEntity.class, mob.getBoundingBox().inflate(2),
						e -> e.getItem().is(Items.IRON_SWORD)).isEmpty();
				return aimed.map(Enum::name).orElse("rien") + " " + leg.map(Enum::name).orElse("rien") + " "
						+ torso.map(Enum::name).orElse("rien") + " " + cut + " " + again + " "
						+ Dismemberment.severed(mob) + " " + mob.getMainHandItem().isEmpty() + " " + dropped;
			});
			System.out.println("[fmab-gametest] husk : " + husk);
			check(husk.equals("RIGHT_ARM LEFT_LEG rien true false [RIGHT_ARM] true true"),
					"le bras droit visé devrait tomber une fois, l'épée avec : " + husk);

			// Le client le sait : il ne dessine plus le bras.
			context.waitTicks(5);
			Set<BodyPart> seen = context.computeOnClient(mc -> mc.level.getEntitiesOfClass(Mob.class,
							mc.player.getBoundingBox().inflate(6), m -> m.getType() == EntityTypes.HUSK).stream()
					.findFirst().map(m -> FmabAttachments.SEVERED.get(m)).orElse(null));
			check(seen != null && seen.contains(BodyPart.RIGHT_ARM), "le client devrait voir le bras tranché : " + seen);
			context.takeScreenshot("dismemberment_husk");

			// Un squelette n'a pas de chair : rien ne tombe.
			boolean bone = sp.getServer().computeOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
				Mob skeleton = EntityTypes.SKELETON.create(p.level(), EntitySpawnReason.COMMAND);
				skeleton.snapTo(2.5, -60, 3.5, 180, 0);
				skeleton.setNoAi(true);
				p.level().addFreshEntity(skeleton);
				return Dismemberment.strike(p, skeleton, BodyPart.LEFT_ARM, 3, 0.0);
			});
			check(!bone, "un squelette n'a pas de chair à trancher");

			// Un joueur perd son membre comme devant la Porte ; le serveur peut l'interdire.
			String player = sp.getServer().computeOnServer(server -> {
				ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
				FmabConfig before = FmabConfig.get();
				FmabConfig.save(before.withDismemberPlayers(false));
				boolean forbidden = Dismemberment.strike(p, p, BodyPart.LEFT_LEG, 3, 0.0);
				FmabConfig.save(before.withDismemberPlayers(true));
				boolean cut = Dismemberment.strike(p, p, BodyPart.LEFT_LEG, 3, 0.0);
				FmabConfig.save(before);
				var gate = FmabAttachments.GATE.getOrCreate(p);
				return forbidden + " " + cut + " " + gate.lost(BodyPart.LEFT_LEG) + " " + gate.openings();
			});
			check(player.equals("false true true 0"),
					"un joueur devrait perdre sa jambe sans ouvrir sa Porte, sauf réglage contraire : " + player);
		}
	}
}
