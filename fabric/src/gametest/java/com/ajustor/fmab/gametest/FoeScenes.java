package com.ajustor.fmab.gametest;

import com.ajustor.fmab.entity.BarryEntity;
import com.ajustor.fmab.entity.Butcher;
import com.ajustor.fmab.entity.GreedEntity;
import com.ajustor.fmab.entity.HomunculusEntity;
import com.ajustor.fmab.entity.LustEntity;
import com.ajustor.fmab.entity.SoulEyeEntity;
import com.ajustor.fmab.item.PhilosopherStoneItem;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.registry.FmabEntities;
import com.ajustor.fmab.registry.FmabItems;
import com.ajustor.fmab.stone.Karma;
import com.ajustor.fmab.stone.LivingStone;
import com.ajustor.fmab.stone.Paralysis;
import com.ajustor.fmab.stone.Recruitment;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.Consumer;

import static com.ajustor.fmab.gametest.GametestAsserts.check;

/**
 * Les adversaires qui ont leurs règles à eux, joués pour de vrai : l'offre de Père à une âme noire
 * (Lust vient sans combattre ; accepter ou refuser change la suite), Barry le Boucher (le hachoir
 * levé avant de balayer, le sceau qui tient au premier effondrement), la proie figée d'une Pierre
 * vivante. Chaque règle est vérifiée, et
 * capturée dans {@code build/run/clientGameTest/screenshots}.
 */
public class FoeScenes implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!RenderShowcase.selected("foes")) {
			return;
		}
		try (TestSingleplayerContext sp = context.worldBuilder()
				.adjustSettings(c -> c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL)).create()) {
			sp.getServer().runCommand("time set 6000");
			sp.getServer().runCommand("weather clear");
			sp.getServer().runCommand("gamerule doMobSpawning false");
			sp.getServer().runCommand("difficulty easy");
			sp.getServer().runCommand("tp @p 0 -60 0 0 0");
			sp.getConnection().waitForChunksRender();
			context.runOnClient(mc -> {
				RenderShowcase.hideGui(mc, true);
				mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			});

			offerAccepted(context, sp);
			offerRefused(context, sp);
			barry(context, sp);
			absorbed(context, sp);
			wardenSouls(context, sp);
			stoneGestures(context, sp);
			condensedInHand(context, sp);
			greed(context, sp);
		}
	}

	/** Greed se promène en homme ; dès qu'il se bat, son Bouclier ultime se déploie. */
	private static void greed(ClientGameTestContext context, TestSingleplayerContext sp) {
		GreedEntity[] greed = new GreedEntity[1];
		onPlayer(context, sp, p -> {
			p.setHealth(p.getMaxHealth());
			greed[0] = FmabEntities.GREED.create(p.level(), EntitySpawnReason.COMMAND);
			greed[0].snapTo(p.getX() - 3, p.getY(), p.getZ() + 12, 165, 0);
			p.level().addFreshEntity(greed[0]);
		});
		context.waitTicks(10);
		context.takeScreenshot("foes_05_greed_human");
		onPlayer(context, sp, p -> {
			check(!greed[0].shielded(), "hors combat, Greed devrait être un homme, sans son bouclier");
			greed[0].setTarget(p);
		});
		context.waitTicks(GreedEntity.DEPLOY + 4);
		context.takeScreenshot("foes_06_greed_shield");
		onPlayer(context, sp, p -> {
			// Assez loin pour ne pas encore frapper (il retirerait son bouclier pour le coup).
			check(greed[0].shielded(), "en combat, le Bouclier ultime de Greed devrait se déployer");
			greed[0].discard();
			p.setHealth(p.getMaxHealth());
		});
	}

	/**
	 * La proie d'une Pierre vivante reste figée tant qu'on la tient, et le bras tendu ne reprend pas son
	 * élan à chaque pulsation ; lâchée, elle repart.
	 */
	private static void absorbed(ClientGameTestContext context, TestSingleplayerContext sp) {
		Husk[] husk = new Husk[1];
		Vec3[] from = new Vec3[1];
		long[] start = new long[1];
		onPlayer(context, sp, p -> {
			p.setHealth(p.getMaxHealth());
			FmabAttachments.LIVING_STONE.set(p, 50);
			husk[0] = EntityTypes.HUSK.create(p.level(), EntitySpawnReason.COMMAND);
			husk[0].snapTo(p.getX() + 5, p.getY(), p.getZ() + 5, 225, 0);
			p.level().addFreshEntity(husk[0]);
			husk[0].setTarget(p);
		});
		for (int pulse = 0; pulse < 6; pulse++) {
			onPlayer(context, sp, p -> {
				LivingStone.absorb(p, husk[0]);
				if (from[0] == null) {
					from[0] = husk[0].position();
					start[0] = FmabAttachments.POSE.get(p).start();
				}
			});
			context.waitTicks(2);
		}
		context.takeScreenshot("foes_04_absorbed_held");
		onPlayer(context, sp, p -> {
			check(husk[0].isAlive() && Paralysis.held(husk[0]), "la proie tenue devrait être paralysée");
			check(husk[0].position().distanceTo(from[0]) < 0.2,
					"la proie tenue ne devrait pas bouger, elle a fait " + husk[0].position().distanceTo(from[0]));
			check(FmabAttachments.POSE.get(p).start() == start[0],
					"le bras tendu ne devrait pas reprendre son élan à chaque pulsation");
			check(p.level().getEntitiesOfClass(SoulEyeEntity.class, husk[0].getBoundingBox().inflate(4)).isEmpty(),
					"l'œil ne s'ouvre que sous le grand cercle de la Pierre, pas sous la main d'une Pierre vivante");
		});
		context.waitTicks(20);
		onPlayer(context, sp, p -> {
			check(!Paralysis.held(husk[0]) && husk[0].getAttributeValue(Attributes.MOVEMENT_SPEED) > 0,
					"lâchée, la proie devrait pouvoir bouger de nouveau");
			husk[0].discard();
			FmabAttachments.LIVING_STONE.remove(p);
		});
	}

	/** Un Warden absorbé vaut selon sa vie : soixante-quinze âmes, pas trois comme une bête. */
	private static void wardenSouls(ClientGameTestContext context, TestSingleplayerContext sp) {
		int[] gained = new int[1];
		onPlayer(context, sp, p -> {
			FmabAttachments.LIVING_STONE.set(p, 50);
			var warden = EntityTypes.WARDEN.create(p.level(), EntitySpawnReason.COMMAND);
			warden.snapTo(p.getX() + 3, p.getY(), p.getZ() + 3, 0, 0);
			p.level().addFreshEntity(warden);
			warden.setHealth(1);
			LivingStone.absorb(p, warden);
			gained[0] = LivingStone.souls(p) - 50;
			warden.discard();
			FmabAttachments.LIVING_STONE.remove(p);
		});
		check(gained[0] == com.ajustor.fmab.stone.Souls.forHealth(500) && gained[0] == 75,
				"le Warden devrait rendre soixante-quinze âmes, il en a rendu " + gained[0]);
	}

	/**
	 * Une Pierre vivante absorbe la Pierre qu'elle tient, puis condense ses âmes dans du sang
	 * cristallisé : une Pierre à donner, et elle garde la sienne.
	 */
	private static void stoneGestures(ClientGameTestContext context, TestSingleplayerContext sp) {
		String[] result = new String[1];
		onPlayer(context, sp, p -> {
			p.getInventory().clearContent();
			FmabAttachments.LIVING_STONE.set(p, 50);
			ItemStack stone = new ItemStack(com.ajustor.fmab.registry.FmabItems.PHILOSOPHER_STONE);
			stone.setDamageValue(stone.getMaxDamage() - 30);
			p.setShiftKeyDown(true);
			boolean absorbed = LivingStone.absorbStone(p, stone);
			p.setShiftKeyDown(false);
			int afterAbsorb = LivingStone.souls(p);
			ItemStack blood = new ItemStack(com.ajustor.fmab.registry.FmabItems.CRYSTALLIZED_BLOOD, 2);
			p.setShiftKeyDown(true);
			LivingStone.condense(p, blood);
			p.setShiftKeyDown(false);
			int made = 0;
			for (ItemStack s : p.getInventory()) {
				if (s.is(com.ajustor.fmab.registry.FmabItems.PHILOSOPHER_STONE)) {
					made += com.ajustor.fmab.item.PhilosopherStoneItem.souls(s);
				}
			}
			result[0] = absorbed + " " + stone.isEmpty() + " " + afterAbsorb + " " + made + " " + LivingStone.souls(p)
					+ " " + blood.getCount();
			p.getInventory().clearContent();
			FmabAttachments.LIVING_STONE.remove(p);
		});
		// Absorbée, la Pierre de 30 disparaît (80 âmes) ; la Pierre condensée en prend 79, il en reste 1.
		check("true true 80 79 1 1".equals(result[0]), "absorber puis condenser une Pierre : " + result[0]);

		// Sans corps sur le cercle, la Pierre vivante en paie un de ses âmes : dix, plus celle de l'être.
		String being = sp.getServer().computeOnServer(server -> {
			ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
			FmabAttachments.LIVING_STONE.set(p, 50);
			net.minecraft.core.BlockPos circle = p.blockPosition().offset(4, 0, 0);
			com.ajustor.fmab.gate.HumanTransmutation.createBeing(p, p.level(), circle, com.ajustor.fmab.gate.BeingKind.DOG);
			var wolves = p.level().getEntitiesOfClass(net.minecraft.world.entity.animal.wolf.Wolf.class,
					new net.minecraft.world.phys.AABB(circle).inflate(2));
			String out = wolves.size() + " " + LivingStone.souls(p);
			wolves.forEach(net.minecraft.world.entity.Entity::discard);
			FmabAttachments.LIVING_STONE.remove(p);
			return out;
		});
		check("1 39".equals(being), "un être né des seules âmes d'une Pierre vivante : " + being);
	}

	/**
	 * Le vrai clic droit, accroupi : condensée du dernier sang tenu, la Pierre prend sa place dans la
	 * main au lieu de disparaître avec la pile épuisée ; absorbée puis refaite, elle est encore là. Avec
	 * deux sangs, il en reste un en main et la Pierre va au sac.
	 */
	private static void condensedInHand(ClientGameTestContext context, TestSingleplayerContext sp) {
		String[] result = new String[5];
		onPlayer(context, sp, p -> {
			p.getInventory().clearContent();
			p.getInventory().setSelectedSlot(0);
			FmabAttachments.LIVING_STONE.set(p, 50);
			p.setShiftKeyDown(true);
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FmabItems.CRYSTALLIZED_BLOOD));
			result[0] = useHeld(p, InteractionHand.MAIN_HAND);
			result[1] = useHeld(p, InteractionHand.MAIN_HAND);
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FmabItems.CRYSTALLIZED_BLOOD));
			result[2] = useHeld(p, InteractionHand.MAIN_HAND);

			p.getInventory().clearContent();
			FmabAttachments.LIVING_STONE.set(p, 50);
			p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(FmabItems.CRYSTALLIZED_BLOOD));
			result[3] = useHeld(p, InteractionHand.OFF_HAND);

			p.getInventory().clearContent();
			FmabAttachments.LIVING_STONE.set(p, 50);
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FmabItems.CRYSTALLIZED_BLOOD, 2));
			result[4] = useHeld(p, InteractionHand.MAIN_HAND);
			p.setShiftKeyDown(false);
			p.getInventory().clearContent();
			FmabAttachments.LIVING_STONE.remove(p);
		});
		// Pierres, leurs âmes, celles du joueur, sang restant, Pierre en main : toujours cinquante âmes en tout.
		check("1 49 1 0 true".equals(result[0]), "la Pierre condensée du dernier sang devrait être en main : " + result[0]);
		check("0 0 50 0 false".equals(result[1]), "la Pierre absorbée devrait rendre ses âmes : " + result[1]);
		check("1 49 1 0 true".equals(result[2]), "la seconde Pierre condensée devrait être là aussi : " + result[2]);
		check("1 49 1 0 true".equals(result[3]), "de la main gauche, la Pierre devrait y rester : " + result[3]);
		check("1 49 1 1 false".equals(result[4]), "avec deux sangs, il en reste un en main et la Pierre va au sac : " + result[4]);
	}

	/** Le clic droit dans le vide, par le chemin du jeu, puis ce que le joueur a : Pierres, âmes, sang. */
	private static String useHeld(ServerPlayer p, InteractionHand hand) {
		p.gameMode.useItem(p, p.level(), p.getItemInHand(hand), hand);
		int stones = 0;
		int souls = 0;
		for (ItemStack s : p.getInventory()) {
			if (s.is(FmabItems.PHILOSOPHER_STONE)) {
				stones += s.getCount();
				souls += PhilosopherStoneItem.souls(s);
			}
		}
		return stones + " " + souls + " " + LivingStone.souls(p) + " " + p.getInventory().countItem(FmabItems.CRYSTALLIZED_BLOOD)
				+ " " + p.getItemInHand(hand).is(FmabItems.PHILOSOPHER_STONE);
	}

	private static void onPlayer(ClientGameTestContext context, TestSingleplayerContext sp, Consumer<ServerPlayer> action) {
		sp.getServer().runOnServer(server -> action.accept(server.getPlayerList().getPlayers().getFirst()));
		sp.getConnection().waitForClientboundPackets();
		context.waitTicks(2);
	}

	private static List<HomunculusEntity> homunculi(ServerPlayer p) {
		return p.level().getEntitiesOfClass(HomunculusEntity.class, p.getBoundingBox().inflate(64));
	}

	/** Une âme noire reçoit la visite de Lust : une offre, pas un combat. */
	private static LustEntity[] envoy(ClientGameTestContext context, TestSingleplayerContext sp) {
		LustEntity[] lust = new LustEntity[1];
		onPlayer(context, sp, p -> {
			homunculi(p).forEach(HomunculusEntity::discard);
			p.setHealth(p.getMaxHealth());
		});
		// Les commandes de test : régler le karma, oublier la réponse et faire venir les homonculus.
		sp.getServer().runCommand("execute as @p run fmab karma -80");
		sp.getServer().runCommand("execute as @p run fmab offer");
		onPlayer(context, sp, p -> {
			check(Karma.of(p) == -80, "/fmab karma -80 devrait régler le karma, pas " + Karma.of(p));
			List<HomunculusEntity> came = homunculi(p);
			check(came.size() == 1 && came.getFirst() instanceof LustEntity,
					"une âme noire qui n'a pas répondu devrait recevoir Lust seule, pas " + came);
			lust[0] = (LustEntity) came.getFirst();
			check(lust[0].envoy() && lust[0].getTarget() == null, "Lust devrait venir porter l'offre, sans viser le joueur");
			lust[0].snapTo(p.getX() - 2.5, p.getY(), p.getZ() + 4, 150, 0);
		});
		context.waitTicks(40);
		onPlayer(context, sp, p -> {
			check(lust[0].isAlive() && lust[0].envoy(), "Lust devrait encore attendre la réponse");
			check(lust[0].getTarget() == null, "Lust ne devrait pas attaquer avant la réponse");
			check(p.getHealth() == p.getMaxHealth(), "le joueur ne devrait pas avoir été blessé avant de répondre");
		});
		return lust;
	}

	/** Oui : un noyau en acompte, Lust s'en va, et plus aucune visite ensuite. */
	private static void offerAccepted(ClientGameTestContext context, TestSingleplayerContext sp) {
		LustEntity[] lust = envoy(context, sp);
		context.takeScreenshot("foes_00_lust_offer");
		onPlayer(context, sp, p -> {
			p.getInventory().clearContent();
			p.interactOn(lust[0], InteractionHand.MAIN_HAND, Vec3.ZERO);
			check(Recruitment.ACCEPTED.equals(FmabAttachments.RECRUITMENT.get(p)), "l'offre devrait être acceptée");
			check(lust[0].isRemoved(), "Lust devrait s'en aller une fois l'offre acceptée");
			check(p.getInventory().countItem(FmabItems.PHILOSOPHER_STONE_CORE) == 1,
					"l'acompte de Père devrait être un noyau de Pierre");
			check(Karma.of(p) == -80 + Recruitment.ACCEPT_KARMA, "accepter devrait encore faire baisser le karma");
			LivingStone.visit(p);
			check(homunculi(p).isEmpty(), "une recrue ne devrait plus recevoir de visite");
		});
	}

	/** Non : Lust attaque aussitôt, et les visites suivantes sont des traques. */
	private static void offerRefused(ClientGameTestContext context, TestSingleplayerContext sp) {
		LustEntity[] lust = envoy(context, sp);
		onPlayer(context, sp, p -> {
			p.attack(lust[0]);
			check(Recruitment.REFUSED.equals(FmabAttachments.RECRUITMENT.get(p)), "frapper Lust devrait refuser l'offre");
			check(!lust[0].envoy() && lust[0].getTarget() == p, "Lust devrait attaquer le joueur qui a refusé");
			check(Karma.of(p) == -80 + Recruitment.REFUSE_KARMA, "refuser devrait faire remonter le karma");
		});
		context.waitTicks(10);
		context.takeScreenshot("foes_01_lust_refused");
		onPlayer(context, sp, p -> {
			homunculi(p).forEach(HomunculusEntity::discard);
			LivingStone.visit(p);
			List<HomunculusEntity> came = homunculi(p);
			check(came.size() == 1 && came.getFirst().getTarget() == p
					&& !(came.getFirst() instanceof LustEntity l && l.envoy()),
					"après un refus, la visite devrait être une traque hostile");
			came.forEach(HomunculusEntity::discard);
			p.setHealth(p.getMaxHealth());
		});
	}

	/** Barry lève son hachoir avant de frapper ; son sceau tient au premier effondrement. */
	private static void barry(ClientGameTestContext context, TestSingleplayerContext sp) {
		BarryEntity[] barry = new BarryEntity[1];
		onPlayer(context, sp, p -> {
			p.setHealth(p.getMaxHealth());
			barry[0] = FmabEntities.BARRY.create(p.level(), EntitySpawnReason.COMMAND);
			barry[0].snapTo(p.getX() - 2.2, p.getY(), p.getZ() + 3, 145, 0);
			p.level().addFreshEntity(barry[0]);
			barry[0].setTarget(p);
		});
		boolean raised = false;
		for (int t = 0; t < 80 && !raised; t += 2) {
			context.waitTicks(2);
			raised = sp.getServer().computeOnServer(server -> barry[0].windingUp());
		}
		check(raised, "Barry devrait lever son hachoir avant de frapper, son joueur à portée");
		float[] before = new float[1];
		onPlayer(context, sp, p -> before[0] = p.getHealth());
		context.takeScreenshot("foes_02_barry_windup");
		context.waitTicks(Butcher.SWEEP_WINDUP + 4);
		onPlayer(context, sp, p -> {
			check(p.getHealth() < before[0], "le coup de hachoir devrait toucher le joueur resté dans l'arc");
			p.setHealth(p.getMaxHealth());
			barry[0].hurtServer(p.level(), p.damageSources().playerAttack(p), 1000);
			check(barry[0].collapsed() && !barry[0].sealExposed(), "au premier effondrement, le sceau de Barry devrait tenir");
			p.interactOn(barry[0], InteractionHand.MAIN_HAND, Vec3.ZERO);
			check(barry[0].isAlive() && barry[0].collapsed(), "effacer le sceau ne devrait pas marcher au premier effondrement");
		});
		context.takeScreenshot("foes_03_barry_seal_guarded");
		context.waitTicks(Butcher.FIRST_REFORM + 10);
		onPlayer(context, sp, p -> {
			check(!barry[0].collapsed() && barry[0].getHealth() == barry[0].getMaxHealth(),
					"Barry devrait se relever vite, toute sa vie revenue");
			p.setHealth(p.getMaxHealth());
			barry[0].hurtServer(p.level(), p.damageSources().playerAttack(p), 1000);
			check(barry[0].collapsed() && barry[0].sealExposed(), "au second effondrement, le sceau devrait pouvoir s'effacer");
			p.interactOn(barry[0], InteractionHand.MAIN_HAND, Vec3.ZERO);
			check(!barry[0].isAlive(), "le sceau effacé, Barry devrait être vaincu");
		});
	}
}
