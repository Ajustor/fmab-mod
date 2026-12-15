package com.ajustor.fmab.entity;

import com.ajustor.fmab.item.BriggsSabreItem;
import com.ajustor.fmab.item.FirearmItem;
import com.ajustor.fmab.homunculus.FallenHomunculi;
import com.ajustor.fmab.homunculus.HomunculusRules;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.registry.FmabItems;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import com.ajustor.fmab.stone.Recruitment;
import com.ajustor.fmab.transmutation.TransmutationLightning;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Un homonculus : un être artificiel dont le cœur est une Pierre philosophale. Tant que la Pierre
 * contient des âmes, chaque mort n'est qu'un contretemps : il se reconstitue sur place, et la Pierre
 * s'épuise. Le nombre d'âmes est caché ; la reconstitution le laisse deviner, de plus en plus pâle.
 * À la dernière, il meurt pour de bon et laisse son noyau de Pierre.
 */
public abstract class HomunculusEntity extends Monster {
	/**
	 * Les recrues de Père sont épargnées (voir {@link Recruitment#spared}), et les serviteurs de Père
	 * ne s'en prennent qu'à qui menace ses plans ({@link HomunculusRules#threatens}) : ni le ciblage du
	 * jeu, ni celui de chaque homonculus ne visent les autres, tant qu'ils ne frappent pas.
	 */
	@Override
	public boolean canAttack(LivingEntity target) {
		if (target instanceof Player player) {
			boolean struck = player == getLastHurtByMob() || struckBy.contains(player.getUUID());
			String answer = FmabAttachments.RECRUITMENT.get(player);
			if (Recruitment.spared(answer, struck)) {
				return false;
			}
			Integer souls = FmabAttachments.LIVING_STONE.get(player);
			if (servesFather() && !HomunculusRules.threatens(answer, souls == null ? 0 : souls,
					FmabAttachments.SLAIN.getOrCreate(player), Boolean.TRUE.equals(FmabAttachments.SABOTEUR.get(player)),
					struck)) {
				return false;
			}
		}
		return super.canAttack(target);
	}

	/**
	 * Sert-il les plans de Père, et laisse-t-il donc tranquilles ceux qui ne les menacent pas ? Greed,
	 * qui n'en fait qu'à sa tête, et Père lui-même, dans son antre, n'épargnent personne.
	 */
	protected boolean servesFather() {
		return true;
	}

	/** Le joueur le plus proche qu'on peut attaquer (une recrue qui ne frappe pas n'en est pas un). */
	protected @Nullable Player nearestPrey(ServerLevel level, double reach) {
		return level.getNearestPlayer(getX(), getY(), getZ(), reach,
				entity -> entity instanceof Player player && canAttack(player));
	}

	/** Durée d'une reconstitution, en ticks : il ne bouge ni ne craint rien pendant ce temps. */
	private static final int REGENERATION = 60;
	private static final DustParticleOptions FLESH = new DustParticleOptions(0xB0101A, 1.2f);

	private final ServerBossEvent bossEvent;
	private int souls;
	private int regenerating;
	/** Apparu de lui-même (rôdeur, traqueur) plutôt que gardien d'un lieu : il peut repartir. */
	private boolean wanderer;
	/** Depuis combien de ticks aucun joueur n'est venu près de lui. */
	private int alone;
	/** Les joueurs qui l'ont frappé : il ne l'oublie pas, même longtemps après. */
	private final Set<UUID> struckBy = new HashSet<>();

	protected HomunculusEntity(EntityType<? extends Monster> type, Level level, int souls) {
		super(type, level);
		this.souls = souls;
		this.bossEvent = new ServerBossEvent(Mth.createInsecureUUID(random), getDisplayName(),
				BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10);
		setPersistenceRequired();
	}

	/** Sa sorte : l'identifiant de son type ({@code lust}, {@code envy}...). */
	public String kind() {
		return BuiltInRegistries.ENTITY_TYPE.getKey(getType()).getPath();
	}

	/**
	 * Est-il l'unique homonculus de son péché, enfant de Père ({@link FallenHomunculi}) ? Mort pour de bon,
	 * il ne revient plus nulle part.
	 */
	protected boolean unique() {
		return true;
	}

	/** Un homonculus venu de lui-même, qui repartira si personne ne l'approche. */
	public void markWanderer() {
		wanderer = true;
	}

	/** Peut-il s'en aller maintenant ? Envy, seulement tant qu'il n'est pas démasqué. */
	protected boolean mayVanish() {
		return true;
	}

	/**
	 * La barre de boss peut-elle se montrer, une fois le combat engagé ({@link BossBars#engaged}) ?
	 * Un homonculus déguisé ne s'annonce pas.
	 */
	protected boolean showBossBar() {
		return true;
	}

	/** Multiplicateur des dégâts subis : la faiblesse de l'homonculus. */
	protected float weakness(DamageSource source) {
		return 1;
	}

	public boolean regenerating() {
		return regenerating > 0;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		if (regenerating() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return false;
		}
		noteAttacker(source);
		float dealt = damage * weakness(source);
		// Les balles ne font guère que les ralentir : la Pierre referme la plaie.
		if (source.is(FirearmItem.BULLET)) {
			dealt *= FirearmItem.HOMUNCULUS_FACTOR;
		}
		ItemStack weapon = source.getWeaponItem();
		if (weapon != null && weapon.getItem() instanceof BriggsSabreItem) {
			dealt *= BriggsSabreItem.HOMUNCULUS_BONUS;
		}
		if (dealt >= getHealth() && souls > 0 && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			reconstitute(level);
			return true;
		}
		return super.hurtServer(level, source, dealt);
	}

	/**
	 * Retient le joueur qui le frappe : il devient une menace pour lui. À appeler aussi avant de parer ou
	 * d'esquiver un coup.
	 */
	protected void noteAttacker(DamageSource source) {
		if (source.getEntity() instanceof Player attacker && !attacker.isCreative()) {
			struckBy.add(attacker.getUUID());
		}
	}

	/** La mort n'est qu'un contretemps : la Pierre paie, et la chair se reforme. */
	private void reconstitute(ServerLevel level) {
		souls--;
		regenerating = REGENERATION;
		setHealth(getMaxHealth());
		setTarget(null);
		getNavigation().stop();
		level.playSound(null, blockPosition(), SoundEvents.ZOMBIE_VILLAGER_CURE, SoundSource.HOSTILE, 1, 0.6f);
		if (announcesReconstitution()) {
			Component name = getDisplayName();
			for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(32))) {
				p.sendSystemMessage(Component.translatable("homunculus.fmab.reconstitutes", name));
			}
		}
		onReconstitute(level);
	}

	/** Le message ordinaire de reconstitution ; Père annonce lui-même ses métamorphoses. */
	protected boolean announcesReconstitution() {
		return true;
	}

	/** Ce qui change quand l'homonculus se reconstitue (Envy change de forme, par exemple). */
	protected void onReconstitute(ServerLevel level) {
	}

	/** Les âmes qui restent dans la Pierre. */
	public int souls() {
		return souls;
	}

	/** Une Pierre vivante lui arrache des âmes ; il en rend au plus ce qu'il a. */
	public int takeSouls(int wanted) {
		int taken = Math.min(wanted, souls);
		souls -= taken;
		return taken;
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(level() instanceof ServerLevel level)) {
			return;
		}
		// Son péché est déjà tombé ailleurs : celui-ci (une structure générée avant) n'a plus lieu d'être.
		if (tickCount % 20 == 1 && unique() && FallenHomunculi.get(level.getServer()).fallen(kind())) {
			discard();
			return;
		}
		if (regenerating > 0) {
			regenerating--;
			getNavigation().stop();
			setDeltaMovement(getDeltaMovement().multiply(0, 1, 0));
			// La chair rouge et les éclairs de la Pierre ; d'autant plus pâles que la Pierre s'épuise.
			int intensity = 2 + Math.min(souls, 8);
			level.sendParticles(FLESH, getX(), getY(0.5), getZ(), intensity, getBbWidth() * 0.4, getBbHeight() * 0.4,
					getBbWidth() * 0.4, 0);
			if (tickCount % 3 == 0) {
				for (int i = 0; i < Math.max(1, intensity / 4); i++) {
					TransmutationLightning.arc(level, new Vec3(getX() + (random.nextDouble() - 0.5) * getBbWidth(),
							getY(random.nextDouble() * 0.8), getZ() + (random.nextDouble() - 0.5) * getBbWidth()), true);
				}
			}
		}
		BossBars.update(bossEvent, this, showBossBar() && BossBars.engaged(this));
		// Un rôdeur que personne n'approche finit par partir : ils ne s'accumulent pas dans le monde.
		if (wanderer && tickCount % 20 == 0) {
			boolean near = level.getNearestPlayer(this, HomunculusRules.NEAR) != null;
			alone = mayVanish() ? HomunculusRules.alone(alone, near, 20) : 0;
			if (HomunculusRules.vanishes(alone)) {
				discard();
			}
		}
	}

	@Override
	protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean killedByPlayer) {
		super.dropCustomDeathLoot(level, source, killedByPlayer);
		// Le noyau ne tombe que du premier homonculus de cette sorte que le joueur abat : pas de Pierres
		// à la chaîne avec les rôdeurs et les traqueurs.
		Set<String> slain = getLastHurtByPlayer() instanceof ServerPlayer killer
				? FmabAttachments.SLAIN.getOrCreate(killer) : Set.of();
		if (HomunculusRules.dropsCore(slain, BuiltInRegistries.ENTITY_TYPE.getKey(getType()).getPath())) {
			spawnAtLocation(level, new ItemStack(FmabItems.PHILOSOPHER_STONE_CORE));
		}
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		if (level() instanceof ServerLevel level) {
			Component name = getDisplayName();
			String slain = kind();
			if (unique()) {
				FallenHomunculi.get(level.getServer()).fall(slain);
			}
			// Tous ceux qui étaient là l'ont vu tomber, et son tueur aussi, même de loin (un fusil, un arc) :
			// le sceau de Père les reconnaîtra.
			Set<ServerPlayer> witnesses = new HashSet<>(level.getEntitiesOfClass(ServerPlayer.class,
					getBoundingBox().inflate(48)));
			if (source.getEntity() instanceof ServerPlayer killer) {
				witnesses.add(killer);
			}
			if (getLastHurtByPlayer() instanceof ServerPlayer last) {
				witnesses.add(last);
			}
			for (ServerPlayer p : witnesses) {
				p.sendSystemMessage(Component.translatable("homunculus.fmab.destroyed", name));
				Set<String> seen = new HashSet<>(FmabAttachments.SLAIN.getOrCreate(p));
				seen.add(slain);
				FmabAttachments.SLAIN.set(p, Set.copyOf(seen));
			}
		}
	}

	@Override
	public void stopSeenByPlayer(ServerPlayer player) {
		super.stopSeenByPlayer(player);
		bossEvent.removePlayer(player);
	}

	@Override
	public boolean removeWhenFarAway(double distSqr) {
		return false;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("souls", souls);
		output.putInt("regenerating", regenerating);
		output.putBoolean("wanderer", wanderer);
		output.putInt("alone", alone);
		output.store("struck_by", UUIDUtil.CODEC.listOf(), List.copyOf(struckBy));
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		souls = input.getIntOr("souls", souls);
		regenerating = input.getIntOr("regenerating", 0);
		wanderer = input.getBooleanOr("wanderer", false);
		alone = input.getIntOr("alone", 0);
		struckBy.clear();
		input.read("struck_by", UUIDUtil.CODEC.listOf()).ifPresent(struckBy::addAll);
		bossEvent.setName(getDisplayName());
	}

	/** Le joueur visé est-il à portée de vue et de coup ? */
	protected boolean canReach(Player target, double range) {
		return target.isAlive() && !target.isCreative() && !target.isSpectator() && distanceTo(target) <= range
				&& hasLineOfSight(target);
	}
}
