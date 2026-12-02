package com.ajustor.fmab.gate;

import com.ajustor.fmab.Fmab;
import com.ajustor.fmab.FmabConfig;
import com.ajustor.fmab.alchemy.glyph.Rank;
import com.ajustor.fmab.block.TransmutationCircleBlockEntity;
import com.ajustor.fmab.data.AlchemistData;
import com.ajustor.fmab.data.GateState;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.transmutation.AlchemyRules;
import com.ajustor.fmab.transmutation.EffectContext;
import com.ajustor.fmab.transmutation.Effects;
import com.ajustor.fmab.transmutation.TransmutationLightning;
import com.ajustor.fmab.util.PlayerMaps;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import com.ajustor.fmab.platform.event.InteractionEvents;
import com.ajustor.fmab.platform.event.ServerEvents;
import com.ajustor.fmab.compat.EntityCompat;

/**
 * Le cercle d'âme (Humain et Fixer) : il appelle une âme qui erre devant la Porte et la fixe dans
 * l'armure posée sur le cercle, sur un porte-armure ou à même le sol. Le plastron décide de l'âme :
 * scellé, il appelle son propriétaire ; nu, il appelle l'âme qui attend depuis le plus longtemps.
 *
 * <p>Une âme prévoyante prépare ses sceaux : un plastron scellé à la table d'alchimiste, posé sur un
 * porte-armure debout sur un cercle d'âme. Si son armure cède, elle demande à la Vérité de la
 * rappeler dans l'un d'eux.
 */
public final class SoulBinding {
	/** Temps laissé au monde pour charger un sceau éloigné, en ticks. */
	private static final int RECALL_PATIENCE = 100;
	/** Rappels en cours : l'âme, les sceaux qui restent à essayer, le temps passé sur le premier. */
	private static final Map<UUID, Recall> RECALLS = PlayerMaps.track(new HashMap<>());

	/**
	 * @param anywhere l'âme retourne dans son ancienne armure, où qu'elle soit (sans cercle d'âme)
	 * @param home     faute d'armure retrouvée, où elle se réveille dans une armure neuve ; null pour
	 *                 un rappel ordinaire, qui la laisse errer
	 */
	private record Recall(List<Anchors.Anchor> left, int ticks, boolean anywhere, @Nullable Home home) {
		Recall(List<Anchors.Anchor> left, int ticks) {
			this(left, ticks, false, null);
		}

		Recall next(List<Anchors.Anchor> rest, int t) {
			return new Recall(rest, t, anywhere, home);
		}
	}

	private record Home(String dimension, BlockPos pos) {
	}

	private SoulBinding() {
	}

	public static void register() {
		Effects.register("fmab:soul_binding", SoulBinding::apply);
		// Poser un plastron scellé sur un porte-armure prépare un sceau.
		InteractionEvents.USE_ENTITY.register((player, level, hand, entity, hit) -> {
			if (entity instanceof ArmorStand stand && level instanceof ServerLevel server) {
				ItemStack held = player.getItemInHand(hand);
				SoulArmor.sealOf(held).ifPresent(owner -> Anchors.get(server.getServer())
						.add(owner, new Anchors.Anchor(server.dimension().identifier().toString(), stand.getUUID(),
								stand.blockPosition())));
			}
			return InteractionResult.PASS;
		});
		ServerEvents.END_TICK.register(SoulBinding::tickRecalls);
	}

	/** Une âme vient de perdre son armure : elle prend son tour dans la file. */
	public static void drift(ServerPlayer soul) {
		if (!FmabAttachments.ADRIFT_SINCE.has(soul)) {
			FmabAttachments.ADRIFT_SINCE.set(soul, soul.level().getGameTime());
		}
	}

	/**
	 * L'armure posée sur un cercle : un porte-armure qui porte un plastron, sinon un plastron au sol.
	 *
	 * @param stand le porte-armure, ou null
	 * @param loose le plastron posé au sol, ou null
	 */
	public record Armor(@Nullable ArmorStand stand, @Nullable ItemEntity loose) {
		public ItemStack chest() {
			return stand != null ? stand.getItemBySlot(EquipmentSlot.CHEST) : loose.getItem();
		}

		/** Elle est toujours là, entière. */
		public boolean present() {
			return stand != null ? stand.isAlive() && stand.getItemBySlot(EquipmentSlot.CHEST).is(ItemTags.CHEST_ARMOR)
					: loose.isAlive() && loose.getItem().is(ItemTags.CHEST_ARMOR);
		}
	}

	public static Optional<Armor> armorOn(ServerLevel level, BlockPos circle) {
		AABB area = new AABB(circle).inflate(1, 1, 1);
		ArmorStand stand = level.getEntitiesOfClass(ArmorStand.class, area,
				s -> s.getItemBySlot(EquipmentSlot.CHEST).is(ItemTags.CHEST_ARMOR)).stream()
				.findFirst().orElse(null);
		ItemEntity loose = stand != null ? null : level.getEntitiesOfClass(ItemEntity.class, area,
				e -> e.getItem().is(ItemTags.CHEST_ARMOR)).stream().findFirst().orElse(null);
		return stand == null && loose == null ? Optional.empty() : Optional.of(new Armor(stand, loose));
	}

	/** Les âmes qui errent devant la Porte, par ordre d'arrivée. */
	public static List<ServerPlayer> waiting(MinecraftServer server) {
		return server.getPlayerList().getPlayers().stream()
				.filter(SoulBinding::adrift)
				.sorted((a, b) -> Long.compare(adriftSince(a), adriftSince(b)))
				.toList();
	}

	/** Fixe cette âme dans l'armure posée sur le cercle. */
	public static void bind(ServerPlayer soul, ServerLevel level, BlockPos circle, Armor armor) {
		summon(soul, level, Vec3.atBottomCenterOf(circle), armor.stand(), armor.loose());
	}

	private static Effects.Result apply(EffectContext ctx) {
		ServerLevel level = ctx.level();
		Optional<Armor> armor = armorOn(level, ctx.circle());
		if (armor.isEmpty()) {
			ctx.caster().sendOverlayMessage(Component.translatable("gate.fmab.soul.no_armor"));
			return Effects.Result.NO_MATERIAL;
		}
		if (SoulArmor.sealOf(armor.get().chest()).filter(ctx.caster().getUUID()::equals).isPresent()
				&& !FmabAttachments.GATE.getOrCreate(ctx.caster()).soulBound()) {
			// Son propre sceau, et un corps : l'âme passe dans l'armure, le corps reste là (Barry).
			LeftBodies.leave(ctx.caster(), level, ctx.circle(), armor.get());
			return Effects.Result.DONE;
		}
		Optional<ServerPlayer> soul = soulFor(level.getServer(), armor.get().chest(), ctx.caster());
		if (soul.isEmpty()) {
			ctx.caster().sendOverlayMessage(Component.translatable("gate.fmab.soul.nobody"));
			return Effects.Result.NO_TARGET;
		}
		// L'âme d'un autre ne revient qu'au prix d'un membre (voir SoulOffering), sauf si le serveur
		// en a décidé autrement.
		if (soul.get() != ctx.caster() && FmabConfig.get().soulBindingRequiresSacrifice()) {
			ctx.caster().sendOverlayMessage(Component.translatable("gate.fmab.soul.needs_sacrifice"));
			return Effects.Result.NO_TARGET;
		}
		bind(soul.get(), level, ctx.circle(), armor.get());
		if (soul.get() != ctx.caster()) {
			ctx.caster().sendSystemMessage(Component.translatable("gate.fmab.soul.summoned_other",
					soul.get().getDisplayName()));
		}
		return Effects.Result.DONE;
	}

	/**
	 * L'âme qu'appelle ce plastron : son propriétaire s'il est scellé ; nu, l'âme en armure qui active
	 * le cercle (elle change d'armure), sinon l'âme errante qui attend depuis le plus longtemps.
	 */
	private static Optional<ServerPlayer> soulFor(MinecraftServer server, ItemStack chest, ServerPlayer caster) {
		Optional<UUID> seal = SoulArmor.sealOf(chest);
		if (seal.isPresent()) {
			ServerPlayer owner = server.getPlayerList().getPlayer(seal.get());
			return Optional.ofNullable(owner).filter(p -> adrift(p) || p == caster && inArmor(p));
		}
		if (inArmor(caster)) {
			return Optional.of(caster);
		}
		return waiting(server).stream().findFirst();
	}

	/** Les âmes errantes passent par ordre d'arrivée devant la Porte. */
	private static long adriftSince(ServerPlayer soul) {
		Long since = FmabAttachments.ADRIFT_SINCE.get(soul);
		return since == null ? Long.MAX_VALUE : since;
	}

	private static boolean inArmor(ServerPlayer player) {
		GateState gate = FmabAttachments.GATE.get(player);
		return gate != null && gate.inArmor();
	}

	public static boolean adrift(ServerPlayer player) {
		GateState gate = FmabAttachments.GATE.get(player);
		return gate != null && gate.adrift();
	}

	/**
	 * L'âme quitte l'Espace blanc et entre dans l'armure : le plastron devient son sceau, les autres
	 * pièces du porte-armure lui font un corps. Le porte-armure (ou le plastron posé) disparaît.
	 */
	private static void summon(ServerPlayer soul, ServerLevel level, Vec3 at, ArmorStand stand, ItemEntity loose) {
		if (inArmor(soul)) {
			leaveShell(soul, true);
		}
		Map<EquipmentSlot, ItemStack> pieces = new EnumMap<>(EquipmentSlot.class);
		if (stand != null) {
			for (EquipmentSlot slot : SoulArmor.SLOTS) {
				ItemStack piece = stand.getItemBySlot(slot);
				if (!piece.isEmpty() && SoulArmor.fits(slot, piece)) {
					pieces.put(slot, piece.copy());
				}
			}
			at = stand.position();
			stand.discard();
		} else {
			pieces.put(EquipmentSlot.CHEST, loose.getItem().copyWithCount(1));
			loose.getItem().shrink(1);
			if (loose.getItem().isEmpty()) {
				loose.discard();
			}
		}
		ItemStack chest = pieces.get(EquipmentSlot.CHEST);
		pieces.put(EquipmentSlot.CHEST, SoulArmor.sealOf(chest).isPresent() ? chest
				: SoulArmor.sealed(level.registryAccess(), soul.getUUID(), chest));
		FmabAttachments.GATE.set(soul, FmabAttachments.GATE.getOrCreate(soul).withAdrift(false));
		FmabAttachments.ADRIFT_SINCE.remove(soul);
		RECALLS.remove(soul.getUUID());
		GateOfTruth.leaveTruth(soul);
		soul.teleport(new TeleportTransition(level, at, Vec3.ZERO, soul.getYRot(), 0,
				TeleportTransition.DO_NOTHING));
		SoulArmor.inhabit(soul, pieces);
		soul.setHealth(soul.getMaxHealth());
		TransmutationLightning.discharge(level, BlockPos.containing(at), 1.5, 1);
		level.playSound(null, BlockPos.containing(at), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 1, 0.6f);
		soul.sendSystemMessage(Component.translatable("gate.fmab.soul.summoned"));
	}

	/**
	 * L'âme quitte son armure : elle reste debout, vide, sur un porte-armure.
	 *
	 * @param asSeal vrai si l'âme change d'armure : le plastron garde le sceau et devient un sceau de
	 *               rechange (y compris quand elle retrouve
	 *               son corps : l'armure l'attend, si la Vérité le reprend) ; faux pour une armure perdue
	 */
	public static void leaveShell(ServerPlayer soul, boolean asSeal) {
		ServerLevel level = soul.level();
		ArmorStand shell = EntityTypes.ARMOR_STAND.create(level, EntitySpawnReason.TRIGGERED);
		for (EquipmentSlot slot : SoulArmor.SLOTS) {
			ItemStack piece = soul.getItemBySlot(slot);
			soul.setItemSlot(slot, ItemStack.EMPTY);
			if (piece.isEmpty()) {
				continue;
			}
			if (shell != null) {
				shell.setItemSlot(slot, piece.copy());
			} else {
				EntityCompat.drop(soul, piece.copy());
			}
		}
		if (shell == null) {
			return;
		}
		shell.snapTo(soul.getX(), soul.getY(), soul.getZ(), soul.getYRot(), 0);
		level.addFreshEntity(shell);
		if (!asSeal) {
			return;
		}
		Anchors.get(level.getServer()).add(soul.getUUID(), new Anchors.Anchor(level.dimension().identifier().toString(),
				shell.getUUID(), shell.blockPosition()));
	}

	/** L'âme a-t-elle une armure qui l'attend quelque part (un sceau préparé, ou son ancienne armure) ? */
	public static boolean hasShell(ServerPlayer soul) {
		return !Anchors.get(soul.level().getServer()).of(soul.getUUID()).isEmpty();
	}

	/**
	 * La Vérité a repris le corps : l'âme retourne dans une de ses armures, où qu'elle soit. Faute
	 * d'en retrouver une, elle se réveille sur son cercle dans une armure de fer neuve.
	 */
	public static void recallShell(ServerPlayer soul, String dimension, BlockPos home) {
		List<Anchors.Anchor> anchors = new ArrayList<>(Anchors.get(soul.level().getServer()).of(soul.getUUID()));
		RECALLS.put(soul.getUUID(), new Recall(anchors, 0, true, new Home(dimension, home)));
		soul.sendSystemMessage(Component.translatable("gate.fmab.soul.searching"));
	}

	/** Aucune armure retrouvée : une armure de fer neuve, sur son cercle. */
	private static void newShell(MinecraftServer server, ServerPlayer soul, Home home) {
		ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(home.dimension())));
		Vec3 at = Vec3.atBottomCenterOf(home.pos());
		if (level == null) {
			level = server.overworld();
			at = Vec3.atBottomCenterOf(level.getRespawnData().pos());
		}
		FmabAttachments.GATE.set(soul, FmabAttachments.GATE.getOrCreate(soul).withAdrift(false));
		FmabAttachments.ADRIFT_SINCE.remove(soul);
		GateOfTruth.leaveTruth(soul);
		soul.teleport(new TeleportTransition(level, at, Vec3.ZERO, soul.getYRot(), 0, TeleportTransition.DO_NOTHING));
		SoulArmor.bindFirstTime(soul);
		soul.sendSystemMessage(Component.translatable("gate.fmab.soul.first_armor"));
	}

	/** L'âme demande à la Vérité de la rappeler dans un de ses sceaux préparés. */
	public static void recall(ServerPlayer soul) {
		if (RECALLS.containsKey(soul.getUUID())) {
			return;
		}
		List<Anchors.Anchor> anchors = new ArrayList<>(Anchors.get(soul.level().getServer()).of(soul.getUUID()));
		if (anchors.isEmpty()) {
			soul.sendSystemMessage(Component.translatable("gate.fmab.soul.no_anchor"));
			return;
		}
		soul.sendSystemMessage(Component.translatable("gate.fmab.soul.searching"));
		RECALLS.put(soul.getUUID(), new Recall(anchors, 0));
	}

	private static void tickRecalls(MinecraftServer server) {
		for (UUID id : List.copyOf(RECALLS.keySet())) {
			ServerPlayer soul = server.getPlayerList().getPlayer(id);
			Recall recall = RECALLS.get(id);
			if (soul != null && adrift(soul) && recall.left().isEmpty() && recall.home() != null) {
				RECALLS.remove(id);
				newShell(server, soul, recall.home());
				continue;
			}
			if (soul == null || !adrift(soul) || recall.left().isEmpty()) {
				RECALLS.remove(id);
				if (soul != null && adrift(soul)) {
					soul.sendSystemMessage(Component.translatable("gate.fmab.soul.no_anchor"));
				}
				continue;
			}
			Anchors.Anchor anchor = recall.left().getFirst();
			ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION,
					Identifier.parse(anchor.dimension())));
			ChunkPos chunk = ChunkPos.containing(anchor.pos());
			if (level != null && recall.ticks() == 0) {
				level.setChunkForced(chunk.x(), chunk.z(), true);
			}
			Optional<ArmorStand> stand = level == null ? Optional.empty()
					: Optional.ofNullable(level.getEntity(anchor.stand())).filter(ArmorStand.class::isInstance)
							.map(ArmorStand.class::cast);
			if (stand.isPresent() && ready(level, stand.get(), id, recall.anywhere())) {
				level.setChunkForced(chunk.x(), chunk.z(), false);
				summon(soul, level, stand.get().position(), stand.get(), null);
				continue;
			}
			if (level == null || stand.isPresent() || recall.ticks() >= RECALL_PATIENCE) {
				// Ce sceau n'est plus bon (porte-armure déplacé, plastron ôté, cercle effacé) : on l'oublie.
				if (level != null) {
					level.setChunkForced(chunk.x(), chunk.z(), false);
				}
				Anchors.get(server).remove(id, anchor);
				RECALLS.put(id, recall.next(recall.left().subList(1, recall.left().size()), 0));
				continue;
			}
			RECALLS.put(id, recall.next(recall.left(), recall.ticks() + 1));
		}
	}

	/**
	 * Le porte-armure porte-t-il le sceau de l'âme, debout sur un cercle d'âme ? Son ancienne armure
	 * la reprend sans cercle ({@code anywhere}).
	 */
	private static boolean ready(ServerLevel level, ArmorStand stand, UUID soul, boolean anywhere) {
		if (SoulArmor.sealOf(stand.getItemBySlot(EquipmentSlot.CHEST)).filter(soul::equals).isEmpty()) {
			return false;
		}
		if (anywhere) {
			return true;
		}
		if (!(level.getBlockEntity(stand.blockPosition()) instanceof TransmutationCircleBlockEntity circle)) {
			return false;
		}
		AlchemistData reader = AlchemistData.NEW.withRank(Rank.GATE);
		return AlchemyRules.of(level.registryAccess()).analyze(circle.drawing(), reader).effects().stream()
				.anyMatch(e -> e.combination().effect().equals("fmab:soul_binding"));
	}

	/** Les sceaux préparés, par âme : un porte-armure et l'endroit où il se tenait. */
	public static final class Anchors extends SavedData {
		public record Anchor(String dimension, UUID stand, BlockPos pos) {
			static final Codec<Anchor> CODEC = RecordCodecBuilder.create(i -> i.group(
					Codec.STRING.fieldOf("dimension").forGetter(Anchor::dimension),
					UUIDUtil.STRING_CODEC.fieldOf("stand").forGetter(Anchor::stand),
					BlockPos.CODEC.fieldOf("pos").forGetter(Anchor::pos)
			).apply(i, Anchor::new));
		}

		private static final Codec<Anchors> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Anchor.CODEC.listOf())
				.xmap(Anchors::new, a -> a.anchors);
		private static final SavedDataType<Anchors> TYPE = new SavedDataType<>(Fmab.id("soul_anchors"), Anchors::new,
				CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

		private final Map<UUID, List<Anchor>> anchors;

		public Anchors() {
			this(Map.of());
		}

		private Anchors(Map<UUID, List<Anchor>> anchors) {
			this.anchors = new HashMap<>();
			anchors.forEach((k, v) -> this.anchors.put(k, new ArrayList<>(v)));
		}

		public static Anchors get(MinecraftServer server) {
			return server.overworld().getDataStorage().computeIfAbsent(TYPE);
		}

		public List<Anchor> of(UUID soul) {
			return List.copyOf(anchors.getOrDefault(soul, List.of()));
		}

		public void add(UUID soul, Anchor anchor) {
			List<Anchor> list = anchors.computeIfAbsent(soul, k -> new ArrayList<>());
			list.removeIf(a -> a.stand().equals(anchor.stand()));
			list.add(anchor);
			setDirty();
		}

		public void remove(UUID soul, Anchor anchor) {
			List<Anchor> list = anchors.get(soul);
			if (list != null && list.remove(anchor)) {
				setDirty();
			}
		}
	}
}
