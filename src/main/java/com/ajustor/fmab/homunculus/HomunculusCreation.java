package com.ajustor.fmab.homunculus;

import com.ajustor.fmab.entity.HomunculusEntity;
import com.ajustor.fmab.network.FmabNetwork;
import com.ajustor.fmab.network.HomunculusMenuPayload;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.registry.FmabEntities;
import com.ajustor.fmab.stone.Karma;
import com.ajustor.fmab.stone.LivingStone;
import com.ajustor.fmab.transmutation.EffectContext;
import com.ajustor.fmab.transmutation.Effects;
import com.ajustor.fmab.util.PlayerMaps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Une Pierre vivante crée un homonculus, comme Père l'a fait de ses péchés : le cercle Humain et Cristal
 * (la Pierre au cœur d'un corps) avec Recomposer. La Pierre vivante qui le lance paie {@link #SOULS}
 * âmes et choisit le péché ; l'homonculus naît sur le cercle et la sert ({@link HomunculusEntity#serve}).
 * Elle peut en avoir {@link #MAX_SERVANTS} à la fois.
 */
public final class HomunculusCreation {
	public static final String EFFECT = "fmab:homunculus";
	/** Ce que coûte un homonculus à la Pierre vivante. */
	public static final int SOULS = 100;
	/** Pas plus d'homonculus à la fois au service d'une même Pierre vivante. */
	public static final int MAX_SERVANTS = 3;
	/** Le cercle n'attend pas plus d'une minute le choix du péché. */
	private static final int PATIENCE = 20 * 60;
	private static final double REACH = 8;
	private static final DustParticleOptions FLESH = new DustParticleOptions(0xB0101A, 1.4f);

	/** Les sept péchés, dans l'ordre du manga. */
	public static final Map<String, EntityType<? extends HomunculusEntity>> SINS = new LinkedHashMap<>();

	static {
		SINS.put("lust", FmabEntities.LUST);
		SINS.put("gluttony", FmabEntities.GLUTTONY);
		SINS.put("envy", FmabEntities.ENVY);
		SINS.put("greed", FmabEntities.GREED);
		SINS.put("sloth", FmabEntities.SLOTH);
		SINS.put("wrath", FmabEntities.WRATH);
		SINS.put("pride", FmabEntities.PRIDE);
	}

	private record Pending(ResourceKey<Level> dimension, BlockPos circle, long since) {
	}

	private static final Map<UUID, Pending> PENDING = PlayerMaps.track(new HashMap<>());

	private HomunculusCreation() {
	}

	public static void register() {
		Effects.register(EFFECT, HomunculusCreation::apply);
	}

	/**
	 * Peut-elle créer un homonculus ? Il faut être une Pierre vivante assez riche d'âmes, et ne pas avoir
	 * déjà tous ceux qu'on peut garder.
	 *
	 * @return null si oui, sinon la clé du message qui dit pourquoi
	 */
	public static String refusal(int souls, int servants) {
		if (souls <= 0) {
			return "homunculus.fmab.create.not_stone";
		}
		if (souls < SOULS) {
			return "homunculus.fmab.create.too_few";
		}
		return servants >= MAX_SERVANTS ? "homunculus.fmab.create.too_many" : null;
	}

	/** Les homonculus au service de cette Pierre vivante, dans ce monde. */
	public static List<? extends HomunculusEntity> servants(ServerLevel level, UUID master) {
		return level.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(HomunculusEntity.class),
				h -> h.isAlive() && h.master().map(master::equals).orElse(false));
	}

	private static Effects.Result apply(EffectContext ctx) {
		ServerPlayer caster = ctx.caster();
		if (caster == null) {
			return Effects.Result.NO_TARGET;
		}
		String refusal = refusal(LivingStone.souls(caster), servants(ctx.level(), caster.getUUID()).size());
		if (refusal != null && !caster.isCreative()) {
			caster.sendOverlayMessage(Component.translatable(refusal, SOULS, MAX_SERVANTS));
			return Effects.Result.NO_MATERIAL;
		}
		PENDING.put(caster.getUUID(), new Pending(ctx.level().dimension(), ctx.circle().immutable(),
				ctx.level().getGameTime()));
		List<String> labels = SINS.keySet().stream().map(sin -> "entity.fmab." + sin + "|").toList();
		FmabNetwork.send(caster, new HomunculusMenuPayload(HomunculusMenuPayload.CREATE, 0,
				List.copyOf(SINS.keySet()), labels));
		return Effects.Result.DONE;
	}

	/** Le péché choisi (ou rien : l'écran fermé). */
	public static void answer(ServerPlayer player, String sin) {
		Pending pending = PENDING.remove(player.getUUID());
		ServerLevel level = player.level();
		if (pending == null || sin.isEmpty() || !SINS.containsKey(sin) || level.dimension() != pending.dimension()
				|| level.getGameTime() - pending.since() > PATIENCE
				|| player.position().distanceTo(Vec3.atCenterOf(pending.circle())) > REACH) {
			if (!sin.isEmpty()) {
				player.sendOverlayMessage(Component.translatable("gate.fmab.choice.too_late"));
			}
			return;
		}
		create(player, pending.circle(), sin);
	}

	/**
	 * L'homonculus naît sur le cercle et sert la Pierre vivante, qui paie ses âmes (sauf en créatif).
	 *
	 * @return l'homonculus, ou null s'il n'a pas pu naître
	 */
	public static HomunculusEntity create(ServerPlayer creator, BlockPos circle, String sin) {
		ServerLevel level = creator.level();
		String refusal = refusal(LivingStone.souls(creator), servants(level, creator.getUUID()).size());
		if (refusal != null && !creator.isCreative()) {
			creator.sendOverlayMessage(Component.translatable(refusal, SOULS, MAX_SERVANTS));
			return null;
		}
		HomunculusEntity homunculus = SINS.get(sin).create(level, EntitySpawnReason.MOB_SUMMONED);
		if (homunculus == null) {
			return null;
		}
		if (!creator.isCreative()) {
			FmabAttachments.LIVING_STONE.set(creator, LivingStone.souls(creator) - SOULS);
			Karma.add(creator, -20);
		}
		homunculus.snapTo(circle.getX() + 0.5, circle.getY() + 0.1, circle.getZ() + 0.5, creator.getYRot() + 180, 0);
		homunculus.serve(creator.getUUID());
		level.addFreshEntity(homunculus);
		level.sendParticles(FLESH, homunculus.getX(), homunculus.getY(0.5), homunculus.getZ(), 80, 0.5, 1, 0.5, 0);
		level.playSound(null, circle, SoundEvents.ZOMBIE_VILLAGER_CURE, SoundSource.HOSTILE, 1.2f, 0.5f);
		creator.sendSystemMessage(Component.translatable("homunculus.fmab.created", homunculus.getDisplayName()));
		return homunculus;
	}
}
