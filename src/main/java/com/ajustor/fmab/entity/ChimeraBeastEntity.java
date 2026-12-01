package com.ajustor.fmab.entity;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.Optional;
import java.util.UUID;

/**
 * Une chimère massive : un lion greffé d'un serpent et d'un bouc, sortie des laboratoires de
 * l'armée. Elle se dresse avant de frapper, et sa queue de serpent empoisonne. Celle qu'un alchimiste
 * fabrique lui obéit : elle le suit, chasse les monstres et défend son maître, sans jamais l'attaquer.
 */
public class ChimeraBeastEntity extends Monster {
	private static final EntityDataAccessor<Boolean> REARING =
			SynchedEntityData.defineId(ChimeraBeastEntity.class, EntityDataSerializers.BOOLEAN);
	/** Sa forme ({@link ChimeraKind}), selon ce qu'on a fondu : le client la dessine en conséquence. */
	private static final EntityDataAccessor<Integer> KIND =
			SynchedEntityData.defineId(ChimeraBeastEntity.class, EntityDataSerializers.INT);
	/** Les mots qui restent à la chimère humaine, dits de loin en loin à son maître. */
	public static final int HUMAN_WORDS = 4;
	/** Le griffon tombe à cette vitesse au plus : il plane. */
	private static final double GLIDE = -0.12;
	private int rearTicks;
	private float rearBefore;
	private float rearNow;
	/** Son créateur, si elle en a un. */
	private UUID master;

	public ChimeraBeastEntity(EntityType<? extends Monster> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes()
				.add(Attributes.MAX_HEALTH, 40)
				.add(Attributes.MOVEMENT_SPEED, 0.27)
				.add(Attributes.ATTACK_DAMAGE, 7)
				.add(Attributes.FOLLOW_RANGE, 24)
				.add(Attributes.KNOCKBACK_RESISTANCE, 0.4);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(REARING, false);
		builder.define(KIND, ChimeraKind.LION.ordinal());
	}

	public ChimeraKind kind() {
		return ChimeraKind.byOrdinal(entityData.get(KIND));
	}

	/**
	 * Donne à la chimère sa forme, et le corps qui va avec : la bête cornue est lourde et frappe fort,
	 * la chimère humaine est faible, la salamandre et le griffon plus vifs.
	 */
	public void setKind(ChimeraKind kind) {
		entityData.set(KIND, kind.ordinal());
		double health = switch (kind) {
			case HORNED -> 55;
			case HUMAN -> 16;
			case GRIFFON, SALAMANDER -> 34;
			default -> 40;
		};
		double damage = switch (kind) {
			case HORNED -> 9;
			case HUMAN -> 1;
			case SALAMANDER -> 6;
			default -> 7;
		};
		double speed = switch (kind) {
			case HORNED -> 0.24;
			case HUMAN -> 0.25;
			case GRIFFON, SALAMANDER -> 0.3;
			default -> 0.27;
		};
		getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
		getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(damage);
		getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(speed);
		setHealth(getMaxHealth());
	}

	/** Dressée sur ses pattes arrière, au moment de frapper. */
	public boolean rearing() {
		return entityData.get(REARING);
	}

	/** Où en est la chimère qui se dresse, de 0 à 1 (côté client, pour l'animer en douceur). */
	public float rearAmount(float partialTicks) {
		return rearBefore + (rearNow - rearBefore) * partialTicks;
	}

	@Override
	protected void registerGoals() {
		goalSelector.addGoal(0, new FloatGoal(this));
		goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.2, false));
		goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7));
		goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 10));
		goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		targetSelector.addGoal(1, new HurtByTargetGoal(this));
		// Sauvage, elle chasse les joueurs ; liée à un maître, les monstres.
		targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
				(target, level) -> master == null));
		targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Monster.class, 10, true, false,
				(target, level) -> master != null && kind() != ChimeraKind.HUMAN && !(target instanceof ChimeraBeastEntity)
						&& !(target instanceof Creeper)));
	}

	/** Elle obéit désormais à ce joueur. */
	public void bindTo(Player creator) {
		bindTo(creator.getUUID());
	}

	/** Elle obéit désormais à ce joueur, connecté ou non. */
	public void bindTo(UUID creator) {
		master = creator;
		setPersistenceRequired();
	}

	public Optional<UUID> master() {
		return Optional.ofNullable(master);
	}

	/** Liée à un maître, elle veille sur son sommeil au lieu de l'empêcher. */
	@Override
	public boolean isPreventingPlayerRest(ServerLevel level, Player player) {
		return master == null && super.isPreventingPlayerRest(level, player);
	}

	@Override
	public boolean canAttack(LivingEntity target) {
		// La chimère humaine ne fait de mal à personne : elle n'en a plus la force, ni l'envie.
		return kind() != ChimeraKind.HUMAN && !(master != null && target.getUUID().equals(master))
				&& super.canAttack(target);
	}

	/** La salamandre respire sous l'eau. */
	@Override
	public boolean canBreatheUnderwater() {
		return kind() == ChimeraKind.SALAMANDER || super.canBreatheUnderwater();
	}

	/** Le griffon plane : il ne se fait pas mal en tombant. */
	@Override
	public boolean causeFallDamage(double fallDistance, float multiplier, net.minecraft.world.damagesource.DamageSource source) {
		return kind() != ChimeraKind.GRIFFON && super.causeFallDamage(fallDistance, multiplier, source);
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		entityData.set(REARING, true);
		rearTicks = 12;
		boolean hit = super.doHurtTarget(level, target);
		if (!hit || !(target instanceof LivingEntity living)) {
			return hit;
		}
		switch (kind()) {
			// La queue de serpent du lion-loup, et les crochets de ce qui est cousu, empoisonnent.
			case LION, STITCHED -> {
				if (random.nextInt(3) == 0) {
					living.addEffect(new MobEffectInstance(MobEffects.POISON, 80, 0));
				}
			}
			// La bête cornue charge : elle projette ce qu'elle frappe.
			case HORNED -> {
				double dx = living.getX() - getX(), dz = living.getZ() - getZ();
				double len = Math.max(0.1, Math.sqrt(dx * dx + dz * dz));
				living.push(dx / len * 1.6, 0.5, dz / len * 1.6);
				com.ajustor.fmab.compat.EntityCompat.syncVelocity(living);
			}
			// La salamandre attrape de la langue : elle tire sa proie à elle.
			case SALAMANDER -> {
				double dx = getX() - living.getX(), dz = getZ() - living.getZ();
				double len = Math.max(0.1, Math.sqrt(dx * dx + dz * dz));
				living.push(dx / len * 0.8, 0.15, dz / len * 0.8);
				com.ajustor.fmab.compat.EntityCompat.syncVelocity(living);
			}
			default -> {
			}
		}
		return hit;
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (rearTicks > 0 && --rearTicks == 0) {
			entityData.set(REARING, false);
		}
		rearBefore = rearNow;
		rearNow = Math.clamp(rearNow + (rearing() ? 0.3f : -0.2f), 0, 1);
		if (master != null && level() instanceof ServerLevel level && tickCount % 10 == 0) {
			follow(level);
		}
		ChimeraKind kind = kind();
		// Le griffon déploie ses ailes et plane.
		if (kind == ChimeraKind.GRIFFON && !onGround() && getDeltaMovement().y < GLIDE) {
			setDeltaMovement(getDeltaMovement().multiply(1, 0, 1).add(0, GLIDE, 0));
			resetFallDistance();
		}
		// La salamandre file sous l'eau vers sa proie.
		if (kind == ChimeraKind.SALAMANDER && isInWater() && getTarget() != null) {
			var to = getTarget().position().subtract(position()).normalize().scale(0.06);
			setDeltaMovement(getDeltaMovement().add(to));
		}
		// La chimère humaine parle encore, un peu, à celui qui l'a faite.
		if (kind == ChimeraKind.HUMAN && master != null && level() instanceof ServerLevel level
				&& tickCount % 600 == 0 && random.nextInt(3) == 0) {
			ServerPlayer owner = level.getServer().getPlayerList().getPlayer(master);
			if (owner != null && owner.level() == level && distanceToSqr(owner) < 16 * 16) {
				owner.sendSystemMessage(net.minecraft.network.chat.Component.translatable("entity.fmab.chimera_beast.words."
						+ random.nextInt(HUMAN_WORDS)).withStyle(net.minecraft.ChatFormatting.GRAY,
						net.minecraft.ChatFormatting.ITALIC));
			}
		}
	}

	/** En plein vol, ailes ouvertes (côté client, pour l'animer). */
	public boolean airborne() {
		return !onGround() && !isInWater();
	}

	/** Elle suit son maître, défend celui qui l'attaque, et le rejoint s'il s'éloigne trop. */
	private void follow(ServerLevel level) {
		ServerPlayer owner = level.getServer().getPlayerList().getPlayer(master);
		if (owner == null || owner.level() != level) {
			return;
		}
		LivingEntity threat = owner.getLastHurtByMob();
		if (threat != null && threat != this && threat.isAlive() && getTarget() == null) {
			setTarget(threat);
		}
		double d = distanceToSqr(owner);
		if (d > 40 * 40) {
			snapTo(owner.getX(), owner.getY(), owner.getZ(), getYRot(), 0);
			getNavigation().stop();
		} else if (getTarget() == null && d > 8 * 8) {
			getNavigation().moveTo(owner, 1.2);
		}
	}

	@Override
	public boolean removeWhenFarAway(double distSqr) {
		return master == null && super.removeWhenFarAway(distSqr);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		if (master != null) {
			output.store("master", UUIDUtil.CODEC, master);
		}
		output.putString("kind", kind().serializedName());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		master = input.read("master", UUIDUtil.CODEC).orElse(null);
		// Une chimère d'avant les formes était un lion-loup.
		entityData.set(KIND, ChimeraKind.byName(input.getStringOr("kind", "lion")).ordinal());
	}
}
