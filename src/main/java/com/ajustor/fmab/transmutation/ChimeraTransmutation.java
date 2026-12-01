package com.ajustor.fmab.transmutation;

import com.ajustor.fmab.entity.ChimeraBeastEntity;
import com.ajustor.fmab.entity.ChimeraKind;
import com.ajustor.fmab.platform.event.ServerEvents;
import com.ajustor.fmab.progress.Milestones;
import com.ajustor.fmab.registry.FmabEntities;
import com.ajustor.fmab.stone.Karma;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * La fabrication d'une chimère (glyphe Humain + Décomposer, école de la Vie) : deux êtres posés dans
 * le cercle s'élèvent, tournent l'un autour de l'autre en se rapprochant, et se fondent en une seule
 * créature qui obéit à son créateur. Sa forme dépend de ce qu'on a fondu ({@link ChimeraKind}) ; un
 * villageois et un chien donnent la chimère humaine de Shou Tucker. Un tabou : le karma chute
 * lourdement, et plus encore quand un homme y passe.
 */
public final class ChimeraTransmutation {
	private static final int KARMA = -15;
	/** Fondre un homme dans une bête : le pire de ce que l'alchimie permet. */
	private static final int HUMAN_KARMA = -40;
	/** Pas plus de chimères liées à un même alchimiste. */
	static final int MAX_BOUND = 3;
	/** La durée de la fusion, en ticks : les deux êtres s'élèvent, tournent et se fondent. */
	public static final int FUSION_TICKS = 50;
	private static final DustParticleOptions FLESH = new DustParticleOptions(0x9A3040, 1.2f);
	private static final DustParticleOptions LIGHT = new DustParticleOptions(0xF0E0C0, 1.0f);
	/** Les fusions en cours. */
	private static final List<Fusion> FUSIONS = new ArrayList<>();

	private ChimeraTransmutation() {
	}

	/** Deux êtres qui se fondent au-dessus d'un cercle, pour qui, et ce qu'ils deviendront. */
	private record Fusion(ServerLevel level, BlockPos circle, List<LivingEntity> beings, UUID creator,
			ChimeraKind kind, double graft, int[] ticks) {
	}

	public static void register() {
		Effects.register("fmab:chimera", ChimeraTransmutation::apply);
		ServerEvents.END_TICK.register(ChimeraTransmutation::tick);
	}

	private static Effects.Result apply(EffectContext ctx) {
		ServerLevel level = ctx.level();
		Optional<List<LivingEntity>> pair = pair(level, ctx);
		if (pair.isEmpty()) {
			return Effects.Result.NO_TARGET;
		}
		UUID creator = ctx.caster().getUUID();
		int bound = level.getEntities(FmabEntities.CHIMERA_BEAST,
				c -> c.isAlive() && c.master().map(creator::equals).orElse(false)).size();
		if (bound >= MAX_BOUND && !ctx.caster().isCreative()) {
			ctx.caster().sendSystemMessage(Component.translatable("transmutation.fmab.chimera_limit", MAX_BOUND));
			return Effects.Result.NO_TARGET;
		}
		List<LivingEntity> beings = pair.get();
		ChimeraKind kind = ChimeraKind.of(beings.get(0).getType(), beings.get(1).getType());
		// Saisis par le cercle : ils ne bougent plus, ne tombent plus, ne se défendent plus.
		for (LivingEntity being : beings) {
			if (being instanceof Mob mob) {
				mob.setNoAi(true);
			}
			being.setNoGravity(true);
			com.ajustor.fmab.compat.EntityCompat.setInvulnerable(being, true);
		}
		// Une greffe maîtrisée tient mieux : la chimère est plus robuste.
		double graft = ctx.knowledge() == null ? 0 : ctx.knowledge().perk("life", "chimera_vigor");
		FUSIONS.add(new Fusion(level, ctx.circle(), beings, creator, kind, graft, new int[1]));
		level.playSound(null, ctx.circle(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.2f, 0.5f);
		ServerPlayer caster = ctx.caster();
		if (!caster.isCreative()) {
			Karma.add(caster, kind == ChimeraKind.HUMAN ? HUMAN_KARMA : KARMA);
		}
		return Effects.Result.DONE;
	}

	/**
	 * Les deux êtres à fondre : un villageois et un chien s'ils y sont (la chimère de Tucker), sinon
	 * les deux premières bêtes. Pas les compagnons des autres : ni bête apprivoisée (chevaux compris),
	 * nommée, en laisse ou montée, ni petit.
	 */
	private static Optional<List<LivingEntity>> pair(ServerLevel level, EffectContext ctx) {
		var area = ctx.onCircle().inflate(1, 1, 1);
		List<Animal> beasts = level.getEntitiesOfClass(Animal.class, area,
				a -> a.isAlive() && !a.isBaby() && !(a instanceof OwnableEntity o && o.getOwnerReference() != null)
						&& !a.hasCustomName() && !a.isLeashed() && !a.isVehicle() && !a.isNoAi());
		List<Villager> villagers = level.getEntitiesOfClass(Villager.class, area,
				v -> v.isAlive() && !v.isBaby() && !v.hasCustomName() && !v.isLeashed() && !v.isNoAi());
		Optional<Animal> dog = beasts.stream().filter(b -> b.getType() == EntityTypes.WOLF).findFirst();
		if (!villagers.isEmpty() && dog.isPresent()) {
			return Optional.of(List.of(villagers.getFirst(), dog.get()));
		}
		if (beasts.size() < 2) {
			return Optional.empty();
		}
		return Optional.of(List.of(beasts.get(0), beasts.get(1)));
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Fusion> it = FUSIONS.iterator(); it.hasNext(); ) {
			Fusion fusion = it.next();
			if (fusion.level().getServer() != server) {
				it.remove();
				continue;
			}
			int t = ++fusion.ticks()[0];
			if (t < FUSION_TICKS) {
				spin(fusion, t);
			} else {
				it.remove();
				finish(fusion);
			}
		}
	}

	/**
	 * Ils s'élèvent au-dessus du cercle et tournent l'un autour de l'autre, de plus en plus près et de
	 * plus en plus vite, dans une lumière qui monte.
	 */
	private static void spin(Fusion fusion, int t) {
		ServerLevel level = fusion.level();
		double progress = t / (double) FUSION_TICKS;
		Vec3 center = Vec3.atBottomCenterOf(fusion.circle()).add(0, 0.4 + Math.min(1, progress * 2) * 1.2, 0);
		double radius = 1.4 * (1 - progress);
		double angle = progress * progress * Math.PI * 8;
		List<LivingEntity> beings = fusion.beings();
		for (int i = 0; i < beings.size(); i++) {
			LivingEntity being = beings.get(i);
			if (being.isRemoved()) {
				continue;
			}
			double a = angle + i * Math.PI;
			Vec3 at = center.add(Math.cos(a) * radius, Math.sin(progress * Math.PI * 3 + i) * 0.15, Math.sin(a) * radius);
			being.snapTo(at.x, at.y - being.getBbHeight() / 2, at.z, being.getYRot() + 18, 0);
			being.setDeltaMovement(Vec3.ZERO);
			level.sendParticles(FLESH, at.x, at.y, at.z, 3, 0.2, 0.2, 0.2, 0);
		}
		level.sendParticles(LIGHT, center.x, center.y, center.z, 2 + (int) (progress * 10), 0.3, 0.3, 0.3, 0);
		if (t % 12 == 0) {
			level.playSound(null, fusion.circle(), SoundEvents.ZOMBIE_VILLAGER_CURE, SoundSource.PLAYERS,
					0.4f + (float) progress * 0.6f, 0.5f + (float) progress);
		}
	}

	/** L'éclair : ils ne font plus qu'un, et la chimère tombe sur le cercle. */
	private static void finish(Fusion fusion) {
		ServerLevel level = fusion.level();
		BlockPos c = fusion.circle();
		for (LivingEntity being : fusion.beings()) {
			if (!being.isRemoved()) {
				level.sendParticles(FLESH, being.getX(), being.getY(0.5), being.getZ(), 40, 0.4, 0.4, 0.4, 0);
				being.discard();
			}
		}
		ChimeraBeastEntity chimera = FmabEntities.CHIMERA_BEAST.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (chimera == null) {
			return;
		}
		chimera.setKind(fusion.kind());
		chimera.snapTo(c.getX() + 0.5, c.getY() + 1.2, c.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
		chimera.bindTo(fusion.creator());
		if (fusion.graft() > 0) {
			chimera.getAttribute(Attributes.MAX_HEALTH).setBaseValue(chimera.getMaxHealth() * (1 + fusion.graft() * 0.5));
			chimera.setHealth(chimera.getMaxHealth());
		}
		level.addFreshEntity(chimera);
		level.sendParticles(ParticleTypes.EXPLOSION, c.getX() + 0.5, c.getY() + 1.5, c.getZ() + 0.5, 1, 0, 0, 0, 0);
		level.sendParticles(FLESH, c.getX() + 0.5, c.getY() + 1.2, c.getZ() + 0.5, 120, 0.9, 0.7, 0.9, 0);
		level.sendParticles(LIGHT, c.getX() + 0.5, c.getY() + 1.2, c.getZ() + 0.5, 60, 1.2, 0.9, 1.2, 0.05);
		level.playSound(null, c, SoundEvents.ZOMBIE_VILLAGER_CONVERTED, SoundSource.PLAYERS, 1.2f, 0.6f);
		ServerPlayer caster = level.getServer().getPlayerList().getPlayer(fusion.creator());
		if (caster != null) {
			caster.sendSystemMessage(Component.translatable(fusion.kind() == ChimeraKind.HUMAN
					? "transmutation.fmab.chimera_human" : "transmutation.fmab.chimera_made").withStyle(ChatFormatting.DARK_RED));
			Milestones.reach(caster, "chimera");
		}
	}

	/** Une fusion est-elle en cours ? (pour les tests) */
	public static boolean fusing() {
		return !FUSIONS.isEmpty();
	}
}
