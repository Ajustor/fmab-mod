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
		if (master != null) {
			return mastered(target) && super.canAttack(target);
		}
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

	/**
	 * Un homonculus d'une Pierre vivante : il ne s'en prend ni à son maître, ni à ceux qui ont rallié sa
	 * cause, ni aux autres créatures du maître ; parmi les joueurs, seulement à celui qu'il traque, à qui
	 * l'a frappé et à qui s'en est pris à son maître.
	 */
	private boolean mastered(LivingEntity target) {
		if (target.getUUID().equals(master)) {
			return false;
		}
		if (target instanceof HomunculusEntity other && master.equals(other.master)) {
			return false;
		}
		if (target instanceof ChimeraBeastEntity chimera && chimera.master().map(master::equals).orElse(false)) {
			return false;
		}
		if (target instanceof Player player) {
			UUID id = player.getUUID();
			return HomunculusRules.servantAttacks(master, id, FmabAttachments.CAUSE.get(player),
					mission == Mission.HUNT && id.equals(missionTarget), struckBy.contains(id) || foes.contains(id));
		}
		return true;
	}

	/**
	 * Ses coups de zone (l'aspiration de Gluttony, la charge de Sloth) peuvent-ils prendre cet être ? Pour
	 * un homonculus d'une Pierre vivante, ni son maître, ni ses ralliés, ni ses créatures.
	 */
	protected boolean spares(net.minecraft.world.entity.Entity e) {
		return master == null || !(e instanceof LivingEntity living) || mastered(living);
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
	/** La Pierre vivante qui l'a créé, s'il n'est pas un enfant de Père. */
	private @Nullable UUID master;
	/** Les joueurs qui s'en sont pris à son maître. */
	private final Set<UUID> foes = new HashSet<>();

	/** Ce que son maître lui a demandé. */
	public enum Mission {
		/** Rien : il le suit et le protège. */
		NONE,
		/** Rallier un joueur à la cause de son maître. */
		RALLY,
		/** Traquer un joueur. */
		HUNT
	}

	private Mission mission = Mission.NONE;
	private @Nullable UUID missionTarget;
	private int missionTicks;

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
		return master == null;
	}

	/** La Pierre vivante qui l'a créé, s'il en a une. */
	public java.util.Optional<UUID> master() {
		return java.util.Optional.ofNullable(master);
	}

	/** Créé par cette Pierre vivante : il la sert. */
	public void serve(UUID creator) {
		master = creator;
		wanderer = false;
	}

	public Mission mission() {
		return mission;
	}

	public @Nullable UUID missionTarget() {
		return missionTarget;
	}

	/**
	 * Une mission de son maître : il part rejoindre le joueur visé (il disparaît, et reparaît près de lui),
	 * ou rentre auprès de son maître ({@link Mission#NONE}).
	 */
	public void send(Mission what, @Nullable ServerPlayer target) {
		if (!(level() instanceof ServerLevel level)) {
			return;
		}
		mission = target == null ? Mission.NONE : what;
		missionTarget = target == null ? null : target.getUUID();
		missionTicks = 0;
		setTarget(null);
		getNavigation().stop();
		if (target != null) {
			appear(level, target.position(), target.getYRot());
			if (mission == Mission.RALLY) {
				target.sendSystemMessage(Component.translatable("homunculus.fmab.rally", getDisplayName(), masterName(level)));
			} else {
				target.sendSystemMessage(Component.translatable("homunculus.fmab.hunt", getDisplayName()));
			}
		}
	}

	/** Le nom de son maître, ou un nom quelconque s'il n'est pas là. */
	private Component masterName(ServerLevel level) {
		ServerPlayer owner = master == null ? null : level.getServer().getPlayerList().getPlayer(master);
		return owner == null ? Component.translatable("homunculus.fmab.someone") : owner.getDisplayName();
	}

	/** Il disparaît dans une fumée rouge et reparaît à quelques pas de ce point. */
	private void appear(ServerLevel level, Vec3 near, float yaw) {
		level.sendParticles(FLESH, getX(), getY(0.5), getZ(), 30, 0.4, 0.8, 0.4, 0);
		double angle = random.nextDouble() * Math.PI * 2;
		snapTo(near.x + Math.cos(angle) * 3, near.y, near.z + Math.sin(angle) * 3, yaw + 180, 0);
		level.sendParticles(FLESH, getX(), getY(0.5), getZ(), 30, 0.4, 0.8, 0.4, 0);
		level.playSound(null, blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 0.8f, 0.6f);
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
		if (source.getEntity() instanceof Player attacker && mission == Mission.RALLY
				&& attacker.getUUID().equals(missionTarget) && level() instanceof ServerLevel level) {
			// Le frapper, c'est répondre non : il rentre, sans rancune (pas de traque).
			attacker.sendSystemMessage(Component.translatable("homunculus.fmab.rally_refused", getDisplayName()));
			home(level);
			return;
		}
		if (source.getEntity() instanceof Player attacker && !attacker.isCreative()
				&& !attacker.getUUID().equals(master)) {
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
		if (master != null && regenerating == 0) {
			serveMaster(level);
		}
		// Un rôdeur que personne n'approche finit par partir : ils ne s'accumulent pas dans le monde.
		if (wanderer && tickCount % 20 == 0) {
			boolean near = level.getNearestPlayer(this, HomunculusRules.NEAR) != null;
			alone = mayVanish() ? HomunculusRules.alone(alone, near, 20) : 0;
			if (HomunculusRules.vanishes(alone)) {
				discard();
			}
		}
	}

	/** Le service : sa mission s'il en a une, sinon suivre son maître et le défendre. */
	private void serveMaster(ServerLevel level) {
		if (mission != Mission.NONE) {
			missionTicks++;
			ServerPlayer target = missionTarget == null ? null : level.getServer().getPlayerList().getPlayer(missionTarget);
			HomunculusRules.MissionState state = HomunculusRules.mission(mission == Mission.HUNT,
					target != null && target.isAlive() && target.level() == level,
					target == null ? Double.MAX_VALUE : distanceTo(target), missionTicks);
			switch (state) {
				case GO_ON -> {
					if (mission == Mission.HUNT) {
						if (getTarget() != target) {
							setTarget(target);
						}
					} else if (tickCount % 10 == 0 && distanceTo(target) > 3) {
						// Il vient parler, sans attaquer.
						setTarget(null);
						getNavigation().moveTo(target, 1.0);
					}
				}
				case REFUSED -> {
					if (target != null) {
						target.sendSystemMessage(Component.translatable("homunculus.fmab.rally_refused", getDisplayName()));
					}
					home(level);
				}
				case OVER -> home(level);
			}
			return;
		}
		if (tickCount % 10 != 0) {
			return;
		}
		ServerPlayer owner = level.getServer().getPlayerList().getPlayer(master);
		if (owner == null || owner.level() != level) {
			return;
		}
		// Qui s'en prend à son maître s'en prend à lui.
		LivingEntity threat = owner.getLastHurtByMob();
		if (threat != null && threat != this && threat.isAlive() && getTarget() == null) {
			if (threat instanceof Player player) {
				foes.add(player.getUUID());
			}
			if (canAttack(threat)) {
				setTarget(threat);
			}
		}
		double d = distanceToSqr(owner);
		if (d > 40 * 40) {
			appear(level, owner.position(), owner.getYRot());
			getNavigation().stop();
		} else if (getTarget() == null && d > 6 * 6) {
			getNavigation().moveTo(owner, 1.2);
		}
	}

	/** La mission finie, il rentre auprès de son maître, s'il est là ; sinon il reste où il est. */
	private void home(ServerLevel level) {
		mission = Mission.NONE;
		missionTarget = null;
		missionTicks = 0;
		setTarget(null);
		ServerPlayer owner = master == null ? null : level.getServer().getPlayerList().getPlayer(master);
		if (owner != null && owner.level() == level) {
			appear(level, owner.position(), owner.getYRot());
		}
	}

	/**
	 * Le joueur qu'il est venu rallier lui répond oui (un clic) : il rejoint la cause de son maître. Son
	 * maître, lui, lui donne ses ordres.
	 */
	@Override
	protected net.minecraft.world.InteractionResult mobInteract(Player player, net.minecraft.world.InteractionHand hand) {
		if (master == null) {
			return super.mobInteract(player, hand);
		}
		if (!(player instanceof ServerPlayer server) || regenerating()) {
			return net.minecraft.world.InteractionResult.SUCCESS;
		}
		if (player.getUUID().equals(master)) {
			com.ajustor.fmab.homunculus.HomunculusOrders.open(server, this);
			return net.minecraft.world.InteractionResult.SUCCESS;
		}
		if (mission == Mission.RALLY && player.getUUID().equals(missionTarget)) {
			FmabAttachments.CAUSE.set(server, master);
			server.sendSystemMessage(Component.translatable("homunculus.fmab.rallied", masterName(server.level())));
			ServerPlayer owner = server.level().getServer().getPlayerList().getPlayer(master);
			if (owner != null) {
				owner.sendSystemMessage(Component.translatable("homunculus.fmab.rallied_master", server.getDisplayName()));
			}
			home(server.level());
			return net.minecraft.world.InteractionResult.SUCCESS;
		}
		return super.mobInteract(player, hand);
	}

	@Override
	protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean killedByPlayer) {
		super.dropCustomDeathLoot(level, source, killedByPlayer);
		if (master != null) {
			// Créé par une Pierre vivante : pas de noyau à la chaîne avec ses propres créatures.
			return;
		}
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
			if (!unique()) {
				// Créé par une Pierre vivante : ni le sceau ni les enfants de Père n'en tiennent compte.
				return;
			}
			FallenHomunculi.get(level.getServer()).fall(slain);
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
		if (master != null) {
			output.store("master", UUIDUtil.CODEC, master);
			output.store("foes", UUIDUtil.CODEC.listOf(), List.copyOf(foes));
			output.putString("mission", mission.name());
			if (missionTarget != null) {
				output.store("mission_target", UUIDUtil.CODEC, missionTarget);
			}
			output.putInt("mission_ticks", missionTicks);
		}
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
		master = input.read("master", UUIDUtil.CODEC).orElse(null);
		foes.clear();
		input.read("foes", UUIDUtil.CODEC.listOf()).ifPresent(foes::addAll);
		mission = input.getString("mission").map(m -> {
			try {
				return Mission.valueOf(m);
			} catch (IllegalArgumentException e) {
				return Mission.NONE;
			}
		}).orElse(Mission.NONE);
		missionTarget = input.read("mission_target", UUIDUtil.CODEC).orElse(null);
		missionTicks = input.getIntOr("mission_ticks", 0);
		bossEvent.setName(getDisplayName());
	}

	/** Le joueur visé est-il à portée de vue et de coup ? */
	protected boolean canReach(Player target, double range) {
		return target.isAlive() && !target.isCreative() && !target.isSpectator() && distanceTo(target) <= range
				&& hasLineOfSight(target);
	}
}
