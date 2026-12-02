package com.ajustor.fmab.gate;

import com.ajustor.fmab.data.GateState;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.compat.EntityCompat;
import com.ajustor.fmab.platform.event.InteractionEvents;
import com.ajustor.fmab.platform.event.ServerEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Passer son âme dans une armure en laissant son corps sur place, comme Barry le Boucher. Le corps
 * reste debout, à son image, et attend : l'âme le réintègre en le touchant main nue. Si le sceau de
 * l'armure est effacé, l'âme ne part pas errer : elle rentre dans son corps, où qu'il soit.
 *
 * <p>Le corps est un mannequin à l'apparence du joueur, marqué à son nom. Il ne se blesse pas.
 */
public final class LeftBodies {
	public static final String TAG = "fmab_left_body";
	private static final String OWNER = "fmab_body_of:";
	/** Les corps que leur âme a regagnés de loin : on les efface dès que leur tronçon est chargé. */
	private static final Set<UUID> STALE = new HashSet<>();

	private LeftBodies() {
	}

	public static void register() {
		InteractionEvents.USE_ENTITY.register((player, level, hand, entity, hit) -> {
			if (!(entity instanceof Mannequin body) || !(player instanceof ServerPlayer soul)
					|| !player.getItemInHand(hand).isEmpty()) {
				return InteractionResult.PASS;
			}
			return touch(soul, body) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
		ServerEvents.END_TICK.register(server -> {
			if (STALE.isEmpty() || server.getTickCount() % 20 != 0) {
				return;
			}
			for (ServerLevel level : server.getAllLevels()) {
				STALE.removeIf(id -> {
					Entity e = level.getEntity(id);
					if (e != null) {
						e.discard();
						return true;
					}
					return false;
				});
			}
		});
		ServerEvents.STOPPED.register(server -> STALE.clear());
	}

	/**
	 * L'âme touche son corps, main nue : elle le réintègre.
	 *
	 * @return vrai si c'était un corps laissé par cette âme
	 */
	public static boolean touch(ServerPlayer soul, Mannequin body) {
		if (!body.entityTags().contains(TAG) || ownerOf(body).filter(soul.getUUID()::equals).isEmpty()) {
			return false;
		}
		GateState gate = FmabAttachments.GATE.getOrCreate(soul);
		if (gate.body().filter(b -> b.entity().equals(body.getUUID())).isEmpty()) {
			// Un corps qu'il n'habite plus (il en a retrouvé un autre) : il s'efface.
			body.discard();
			return true;
		}
		if (!gate.inArmor() || gate.visit().isPresent()) {
			return false;
		}
		reenter(soul, body);
		return true;
	}

	static Optional<UUID> ownerOf(Entity body) {
		return body.entityTags().stream().filter(t -> t.startsWith(OWNER))
				.map(t -> UUID.fromString(t.substring(OWNER.length()))).findFirst();
	}

	/**
	 * L'âme du lanceur passe dans l'armure posée sur le cercle ; son corps reste où il se tenait.
	 */
	static void leave(ServerPlayer caster, ServerLevel level, BlockPos circle, SoulBinding.Armor armor) {
		Mannequin body = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.TRIGGERED);
		if (body == null) {
			return;
		}
		ItemStack face = new ItemStack(Items.PLAYER_HEAD);
		face.set(DataComponents.PROFILE, ResolvableProfile.createResolved(caster.getGameProfile()));
		body.applyComponentsFromItemStack(face);
		body.snapTo(caster.getX(), caster.getY(), caster.getZ(), caster.getYRot(), 0);
		body.setYHeadRot(caster.getYRot());
		body.setCustomName(Component.translatable("entity.fmab.left_body", caster.getDisplayName()));
		body.addTag(TAG);
		body.addTag(OWNER + caster.getUUID());
		EntityCompat.setInvulnerable(body, true);
		level.addFreshEntity(body);
		SoulBinding.bind(caster, level, circle, armor);
		GateState gate = FmabAttachments.GATE.getOrCreate(caster);
		FmabAttachments.GATE.set(caster, gate.withBody(new GateState.LeftBody(
				level.dimension().identifier().toString(), body.blockPosition(), body.getUUID())));
		level.sendParticles(ParticleTypes.SOUL, body.getX(), body.getY(1), body.getZ(), 30, 0.3, 0.5, 0.3, 0.02);
		caster.sendSystemMessage(Component.translatable("gate.fmab.soul.left_body").withStyle(s -> s.withColor(0xB0201A)));
	}

	/** L'âme regagne son corps : l'armure reste debout, vide, et reste un de ses sceaux. */
	private static void reenter(ServerPlayer soul, Mannequin body) {
		ServerLevel level = (ServerLevel) body.level();
		SoulBinding.leaveShell(soul, true);
		soul.teleport(new TeleportTransition(level, body.position(), Vec3.ZERO, body.getYRot(), 0,
				TeleportTransition.DO_NOTHING));
		body.discard();
		back(soul);
		level.sendParticles(ParticleTypes.SOUL, soul.getX(), soul.getY(1), soul.getZ(), 30, 0.3, 0.5, 0.3, 0.02);
		level.playSound(null, soul.blockPosition(), SoundEvents.ZOMBIE_VILLAGER_CURE, SoundSource.PLAYERS, 0.6f, 1.4f);
		soul.sendSystemMessage(Component.translatable("gate.fmab.soul.reentered"));
	}

	/**
	 * Le sceau effacé, l'âme ne va pas errer devant la Porte : son corps l'attend, elle y rentre, où
	 * qu'il soit.
	 */
	static void recall(ServerPlayer soul) {
		GateState.LeftBody left = FmabAttachments.GATE.getOrCreate(soul).body().orElseThrow();
		MinecraftServer server = soul.level().getServer();
		ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(left.dimension())));
		if (level == null) {
			level = server.overworld();
		}
		soul.teleport(new TeleportTransition(level, Vec3.atBottomCenterOf(left.pos()), Vec3.ZERO, soul.getYRot(), 0,
				TeleportTransition.DO_NOTHING));
		Entity body = level.getEntity(left.entity());
		if (body != null) {
			body.discard();
		} else {
			STALE.add(left.entity());
		}
		back(soul);
		soul.sendSystemMessage(Component.translatable("gate.fmab.soul.body_recalled").withStyle(s -> s.withColor(0xB0201A)));
	}

	private static void back(ServerPlayer soul) {
		GateState gate = FmabAttachments.GATE.getOrCreate(soul);
		FmabAttachments.GATE.set(soul, gate.withBody(null).withAdrift(false));
		soul.setHealth(soul.getMaxHealth());
	}
}
