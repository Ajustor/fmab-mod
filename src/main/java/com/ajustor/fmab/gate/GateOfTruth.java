package com.ajustor.fmab.gate;

import com.ajustor.fmab.Fmab;
import com.ajustor.fmab.alchemy.glyph.Glyph;
import com.ajustor.fmab.alchemy.glyph.Rank;
import com.ajustor.fmab.data.AlchemistData;
import com.ajustor.fmab.data.GateState;
import com.ajustor.fmab.entity.GateHandEntity;
import com.ajustor.fmab.entity.TruthEntity;
import com.ajustor.fmab.network.CinematicPayload;
import com.ajustor.fmab.promised.NationalCircle;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.registry.FmabBlocks;
import com.ajustor.fmab.registry.FmabEntities;
import com.ajustor.fmab.registry.FmabSounds;
import com.ajustor.fmab.stone.LivingStone;
import com.ajustor.fmab.transmutation.AlchemyRules;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.ajustor.fmab.tattoo.TattooRitual;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import com.ajustor.fmab.network.FmabNetwork;
import com.ajustor.fmab.network.OpenTruthPayload;
import com.ajustor.fmab.network.TruthChoicePayload;
import com.ajustor.fmab.util.PlayerMaps;
import com.ajustor.fmab.platform.event.PlayerEvents;
import com.ajustor.fmab.platform.event.ServerEvents;
import com.ajustor.fmab.compat.EntityCompat;

/**
 * La visite de l'Espace blanc : l'alchimiste arrive devant sa Porte, face à sa Vérité (sa copie toute
 * blanche), qui lui parle ; la Porte s'ouvre, le savoir déferle, la Vérité prend son péage et le
 * porte désormais, et l'alchimiste se réveille sur son cercle. Chaque alchimiste a sa Porte, à son
 * propre emplacement de l'Espace blanc.
 *
 * <p>Qui porte une Pierre philosophale peut, le péage payé, racheter ce que la Vérité lui a pris
 * (voir {@link StoneBargain}).
 *
 * <p>Qui a déjà ouvert sa Porte n'est pas obligé de la rouvrir : la Vérité lui demande. Il peut rester
 * dans l'Espace blanc, chez lui, et lui demander de le renvoyer quand il veut (voir {@link #answer}).
 *
 * <p>Une âme qui a perdu son armure erre ici jusqu'à ce qu'un cercle d'âme l'appelle (voir
 * {@link SoulBinding}).
 */
public final class GateOfTruth {
	public static final ResourceKey<Level> WHITE_SPACE = ResourceKey.create(Registries.DIMENSION, Fmab.id("white_space"));

	/** Distance entre les Portes de deux alchimistes. */
	private static final int SPACING = 64;
	private static final int SLOTS = 1024;
	/** Par rapport à l'emplacement de l'alchimiste : où il se tient, où est sa Vérité, sa Porte. */
	private static final Vec3 ARRIVAL = new Vec3(0.5, 1, 6.5);
	private static final Vec3 TRUTH = new Vec3(0.5, 1, 3.5);
	private static final int GATE_Z = -2;
	private static final int GATE_HALF_WIDTH = 4;
	private static final int GATE_HEIGHT = 12;

	private static final int GREETING = 40;
	private static final int PRESENTATION = 110;
	/** Qui a déjà ouvert sa Porte : la Vérité lui demande s'il veut la rouvrir, et la visite attend. */
	public static final int QUESTION = 160;
	private static final int OPENING = 190;
	/** Les deux battants s'écartent depuis le centre, une paire de colonnes tous les {@link #DOOR_PERIOD} ticks. */
	private static final int DOOR_PERIOD = 4;
	private static final int DOOR_STEPS = GATE_HALF_WIDTH - 1;
	private static final int KNOWLEDGE = 250;
	private static final int TOLL = 330;
	/** Le péage pris, la Vérité vue : les bras le lâchent et la Porte se referme, des bords vers le centre. */
	private static final int CLOSING = TOLL + 10;
	/** Le péage payé, la Vérité propose de racheter ce qu'elle a pris contre les âmes d'une Pierre. */
	private static final int BARGAIN = 350;
	private static final int RETURN = 400;
	/** Le temps que les bras noirs mettent à tirer l'alchimiste dans la Porte, depuis son cercle. */
	public static final int PULL = 50;
	/** Une âme errante qui s'éloigne plus loin que ça de sa Porte se fait rattraper. */
	private static final double STRAY = 16;
	/** Une âme errante entend la Vérité se moquer d'elle toutes les minutes. */
	private static final int MOCKERY_PERIOD = 1200;
	private static final int MOCKERIES = 5;

	/** Ceux à qui la Vérité a posé la question pendant cette connexion : on ne la repose pas à chaque tick. */
	private static final Map<UUID, Boolean> ASKED = PlayerMaps.track(new HashMap<>());

	private GateOfTruth() {
	}

	/**
	 * La Vérité demande-t-elle s'il faut rouvrir la Porte ? Seulement à qui l'a déjà ouverte, a encore
	 * un corps ou une armure pour repartir, et n'a pas encore répondu.
	 */
	static boolean asks(int openings, boolean adrift, int choice) {
		return openings > 0 && !adrift && choice == GateState.Visit.UNDECIDED;
	}

	private static boolean waitsForAnswer(GateState gate, GateState.Visit visit) {
		return visit.ticks() == QUESTION && asks(gate.openings(), gate.adrift(), visit.choice());
	}

	/** Ce que fait la visite arrivée au marché ({@link #BARGAIN}). */
	enum AtBargain {
		/** La Vérité propose le marché, s'il y a de quoi racheter et une Pierre pour payer. */
		OFFER,
		/** Elle attend : l'alchimiste marchande, ou il revient en pleine visite et son écran n'est pas prêt. */
		WAIT,
		/** Le marché est réglé : la visite reprend, sans le reproposer. */
		GO
	}

	static AtBargain atBargain(boolean open, boolean settled, boolean clientLoaded) {
		if (open) {
			return AtBargain.WAIT;
		}
		if (settled) {
			return AtBargain.GO;
		}
		return clientLoaded ? AtBargain.OFFER : AtBargain.WAIT;
	}

	public static void register() {
		// Revenu en pleine visite : la cinématique reprend là où elle en était.
		PlayerEvents.JOIN.register((player, server) -> {
			GateState gate = FmabAttachments.GATE.get(player);
			if (gate != null && gate.openings() > 0) {
				// Ouverte avant que Père ne compte ses sacrifices : elle compte quand même.
				NationalCircle.get(server).sacrifice(player.getUUID());
			}
			if (gate == null || gate.visit().isEmpty()) {
				return;
			}
			int t = gate.visit().get().ticks();
			if (gate.visit().get().staying() || waitsForAnswer(gate, gate.visit().get())) {
				// Chez lui dans l'Espace blanc, ou la question en suspens : pas de bandes noires.
				return;
			}
			if (t < -1) {
				CinematicPayload.play(player, CinematicPayload.GATE_PULL, -t);
			} else if (t >= 0 && t < RETURN) {
				CinematicPayload.play(player, CinematicPayload.GATE, RETURN + 2 - t);
				if (t >= KNOWLEDGE && t < TOLL) {
					CinematicPayload.play(player, CinematicPayload.GATE_KNOWLEDGE, TOLL - t);
				}
			}
		});
		// Mort pendant qu'on l'aspirait : revenu à la vie, il est de nouveau happé.
		PlayerEvents.AFTER_RESPAWN.register((oldPlayer, player, alive) -> {
			GateState gate = FmabAttachments.GATE.get(player);
			if (gate != null && gate.visit().isPresent() && gate.visit().get().ticks() < -1) {
				CinematicPayload.play(player, CinematicPayload.GATE_PULL, -gate.visit().get().ticks());
			}
		});
		ServerEvents.END_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				GateState gate = FmabAttachments.GATE.get(player);
				if (gate != null && gate.visit().isPresent()) {
					step(server, player, gate, gate.visit().get());
				} else if (gate != null && gate.adrift()) {
					drift(server, player, gate);
				} else if (player.level().dimension() == WHITE_SPACE && player.tickCount % 20 == 0) {
					// Personne ne reste dans l'Espace blanc sans y avoir été appelé.
					sendHome(server, player, null);
				}
			}
		});
	}

	/** L'emplacement de la Porte de ce joueur dans l'Espace blanc. */
	private static BlockPos origin(ServerPlayer player) {
		return new BlockPos(Math.floorMod(player.getUUID().hashCode(), SLOTS) * SPACING, 0, 0);
	}

	private static Vec3 at(ServerPlayer player, Vec3 local) {
		return Vec3.atLowerCornerOf(origin(player)).add(local);
	}

	private static void step(MinecraftServer server, ServerPlayer player, GateState gate, GateState.Visit visit) {
		// Mort pendant qu'on l'aspire : la Porte attend qu'il revienne à la vie.
		if (!player.isAlive()) {
			return;
		}
		ServerLevel space = server.getLevel(WHITE_SPACE);
		if (space == null) {
			Fmab.LOGGER.error("Dimension {} introuvable : la Porte ne peut pas s'ouvrir", WHITE_SPACE.identifier());
			FmabAttachments.GATE.set(player, gate.withVisit(null));
			return;
		}
		if (visit.staying()) {
			if (player.level() != space) {
				// Mort, ou reparti par un autre chemin : il n'est plus chez lui.
				FmabAttachments.GATE.set(player, gate.withVisit(null));
				leaveTruth(player);
			}
			return;
		}
		if (visit.ticks() < -1 && player.level() != space) {
			// Les bras noirs le tiennent : il ne bouge plus, le monde s'assombrit.
			player.setDeltaMovement(player.getDeltaMovement().multiply(0.2, 0.2, 0.2));
			EntityCompat.syncVelocity(player);
			FmabAttachments.GATE.set(player, gate.withVisit(visit.tick()));
			return;
		}
		if (visit.ticks() < 0 || player.level() != space) {
			if (visit.ticks() >= 0) {
				// Revenu d'ailleurs au milieu de la visite : on la reprend au début.
				visit = new GateState.Visit(visit.dimension(), visit.origin(), visit.ambition(), visit.severe(), -1);
			}
			if (arrive(space, player, gate)) {
				FmabAttachments.GATE.set(player, gate.withVisit(visit.tick()));
			}
			return;
		}
		int t = visit.ticks();
		if (waitsForAnswer(gate, visit)) {
			// La visite attend sa réponse ; la question ne se pose qu'une fois l'écran prêt.
			if (!ASKED.containsKey(player.getUUID()) && player.connection.hasClientLoaded()) {
				ASKED.put(player.getUUID(), true);
				Optional<TruthEntity> truth = truth(space, player);
				if (truth.isEmpty()) {
					FmabAttachments.GATE.set(player, gate.withVisit(visit.withChoice(GateState.Visit.REOPEN).tick()));
					return;
				}
				// Les bandes noires s'écartent : il a le choix, et le temps.
				CinematicPayload.play(player, CinematicPayload.GATE, 0);
				say(player, "truth.fmab.reopen.ask");
				player.sendSystemMessage(Component.translatable("truth.fmab.reopen.ask_hint")
						.withStyle(s -> s.withColor(0x707070)));
				ask(player, truth.get(), OpenTruthPayload.RETURNING);
			}
			return;
		}
		if (t == BARGAIN) {
			// La visite reste à cet instant tant qu'on marchande. Revenu en pleine visite (le marché oublié
			// à la déconnexion), l'alchimiste se le voit reproposer.
			boolean open = StoneBargain.holds(player);
			switch (atBargain(open, StoneBargain.settled(player), player.connection.hasClientLoaded())) {
				case WAIT -> {
					return;
				}
				case OFFER -> {
					if (StoneBargain.offer(player)) {
						say(player, "truth.fmab.bargain.offer");
						return;
					}
				}
				case GO -> {
				}
			}
			StoneBargain.forget(player);
		}
		// Ce qu'elle dit dépend de combien de fois on est déjà venu la voir.
		String tier = familiarity(gate.openings());
		switch (t) {
			case GREETING -> say(player, "truth.fmab.greeting." + tier);
			case PRESENTATION -> say(player, "truth.fmab.presentation." + tier);
			case OPENING -> open(space, player);
			case KNOWLEDGE -> knowledge(space, player);
			case TOLL -> gate = toll(space, player, gate, visit);
			default -> {
			}
		}
		if (t > OPENING && t <= OPENING + DOOR_PERIOD * (DOOR_STEPS - 1) && (t - OPENING) % DOOR_PERIOD == 0) {
			int step = (t - OPENING) / DOOR_PERIOD;
			openDoors(space, player, step);
			if (step == DOOR_STEPS - 1) {
				releaseArms(space, player, t);
			}
		}
		if (t == CLOSING) {
			// Les bras l'ont traîné jusqu'au seuil : ils le rejettent devant la Porte avant qu'elle se
			// referme, pour qu'il ne reste pas pris dans la pierre.
			Vec3 back = at(player, ARRIVAL);
			player.teleportTo(back.x, back.y, back.z);
			player.setDeltaMovement(Vec3.ZERO);
			EntityCompat.syncVelocity(player);
		}
		if (t >= CLOSING && t < CLOSING + DOOR_PERIOD * DOOR_STEPS && (t - CLOSING) % DOOR_PERIOD == 0) {
			closeDoors(space, player, (t - CLOSING) / DOOR_PERIOD);
		}
		if (t > OPENING && t < TOLL && t % 4 == 0) {
			blackArms(space, player);
		}
		if (t >= RETURN) {
			close(space, player);
			FmabAttachments.GATE.set(player, gate.withVisit(null));
			if (gate.adrift() && SoulBinding.hasShell(player)) {
				SoulBinding.drift(player);
				SoulBinding.recallShell(player, visit.dimension(), visit.origin());
			} else if (gate.adrift()) {
				SoulBinding.drift(player);
				mock(player);
			} else {
				leaveTruth(player);
				sendHome(server, player, visit);
			}
			return;
		}
		FmabAttachments.GATE.set(player, gate.withVisit(visit.tick()));
	}

	private static void ask(ServerPlayer player, TruthEntity truth, int mode) {
		FmabNetwork.send(player, new OpenTruthPayload(truth.getId(), false, mode));
	}

	/**
	 * Parler à sa Vérité pendant la visite : la question en suspens revient, et qui est resté chez lui
	 * peut rentrer ou rouvrir sa Porte.
	 *
	 * @return vrai si la Vérité a répondu
	 */
	public static boolean talk(ServerPlayer player, TruthEntity truth) {
		GateState gate = FmabAttachments.GATE.getOrCreate(player);
		if (gate.visit().isEmpty()) {
			return false;
		}
		GateState.Visit visit = gate.visit().get();
		if (visit.staying()) {
			ask(player, truth, OpenTruthPayload.STAYING);
			return true;
		}
		if (waitsForAnswer(gate, visit)) {
			ask(player, truth, OpenTruthPayload.RETURNING);
			return true;
		}
		return false;
	}

	/**
	 * La réponse à la Vérité : rouvrir la Porte (la visite reprend, péage compris), rester dans
	 * l'Espace blanc comme chez soi, ou rentrer sur son cercle sans rien payer.
	 */
	public static void answer(ServerPlayer player, String choice) {
		MinecraftServer server = player.level().getServer();
		ServerLevel space = server.getLevel(WHITE_SPACE);
		GateState gate = FmabAttachments.GATE.getOrCreate(player);
		if (space == null || player.level() != space || gate.visit().isEmpty()) {
			return;
		}
		GateState.Visit visit = gate.visit().get();
		boolean asked = waitsForAnswer(gate, visit);
		if (!asked && !visit.staying()) {
			return;
		}
		ASKED.remove(player.getUUID());
		switch (choice) {
			case TruthChoicePayload.REOPEN -> {
				GateState.Visit go = visit.withChoice(GateState.Visit.REOPEN).withTicks(QUESTION + 1);
				FmabAttachments.GATE.set(player, gate.withVisit(go));
				// Revenu devant sa Porte, d'où qu'il soit dans l'Espace blanc.
				Vec3 back = at(player, ARRIVAL);
				player.teleportTo(back.x, back.y, back.z);
				player.setYRot(180);
				player.setDeltaMovement(Vec3.ZERO);
				EntityCompat.syncVelocity(player);
				CinematicPayload.play(player, CinematicPayload.GATE, RETURN + 2 - go.ticks());
				say(player, "truth.fmab.reopen.yes");
			}
			case TruthChoicePayload.STAY -> {
				if (asked) {
					FmabAttachments.GATE.set(player, gate.withVisit(visit.withChoice(GateState.Visit.STAYING)));
					say(player, "truth.fmab.reopen.stay");
					player.sendSystemMessage(Component.translatable("truth.fmab.reopen.stay_hint")
							.withStyle(s -> s.withColor(0x707070)));
				}
			}
			case TruthChoicePayload.LEAVE -> {
				say(player, "truth.fmab.reopen.leave");
				FmabAttachments.GATE.set(player, gate.withVisit(null));
				leaveTruth(player);
				sendHome(server, player, visit);
			}
			default -> {
			}
		}
	}

	/** Une âme sans armure attend devant sa Porte, face à sa Vérité, qui ne se prive pas de s'en moquer. */
	private static void drift(MinecraftServer server, ServerPlayer player, GateState gate) {
		ServerLevel space = server.getLevel(WHITE_SPACE);
		if (space == null) {
			return;
		}
		if (player.level() == space) {
			if (player.tickCount % MOCKERY_PERIOD == 0) {
				mock(player);
			}
			reclaim(space, player);
			return;
		}
		arrive(space, player, gate);
		SoulBinding.drift(player);
		mock(player);
	}

	/**
	 * Le piège de l'Espace blanc : une âme errante qui s'éloigne de sa Porte voit des bras noirs en
	 * jaillir et la ramener devant elle. On n'échappe pas à la Vérité.
	 */
	private static void reclaim(ServerLevel space, ServerPlayer player) {
		if (player.tickCount % 20 != 0 || player.position().distanceTo(at(player, ARRIVAL)) < STRAY) {
			return;
		}
		BlockPos o = origin(player);
		for (int i = 0; i < 3; i++) {
			double x = o.getX() + 0.5 + (space.getRandom().nextDouble() - 0.5) * 2 * (GATE_HALF_WIDTH - 1.5);
			GateHandEntity.reach(space, new Vec3(x, o.getY() + 1.5, o.getZ() + GATE_Z - 0.5), player, 50, 0.12);
		}
		space.playSound(null, player.blockPosition(), FmabSounds.GATE_HANDS, SoundSource.PLAYERS, 1.5f, 0.7f);
		say(player, "truth.fmab.reclaim");
	}

	/** Plus on revient, plus la Vérité devient familière. */
	private static String familiarity(int openings) {
		if (openings == 0) {
			return "first";
		}
		if (openings == 1) {
			return "again";
		}
		return openings < 4 ? "regular" : "friend";
	}

	/** Une âme sans corps qui revient devant sa Porte : la Vérité trouve ça très drôle. */
	private static void mock(ServerPlayer player) {
		say(player, "truth.fmab.mock." + (1 + player.getRandom().nextInt(MOCKERIES)));
		player.sendSystemMessage(Component.translatable("truth.fmab.mock_hint").withStyle(s -> s.withColor(0x707070)));
	}

	/** @return vrai si l'alchimiste est bien arrivé devant sa Porte */
	private static boolean arrive(ServerLevel space, ServerPlayer player, GateState gate) {
		build(space, player);
		if (player.teleport(new TeleportTransition(space, at(player, ARRIVAL), Vec3.ZERO, 180, 0,
				TeleportTransition.DO_NOTHING)) == null) {
			return false;
		}
		truth(space, player).ifPresentOrElse(t -> t.mirror(player, gate.lost()), () -> {
			TruthEntity truth = FmabEntities.TRUTH.create(space, EntitySpawnReason.TRIGGERED);
			if (truth != null) {
				Vec3 pos = at(player, TRUTH);
				truth.snapTo(pos.x, pos.y, pos.z, 0, 0);
				truth.mirror(player, gate.lost());
				space.addFreshEntity(truth);
			}
		});
		space.playSound(null, BlockPos.containing(at(player, ARRIVAL)), SoundEvents.AMETHYST_BLOCK_RESONATE,
				SoundSource.PLAYERS, 1, 0.5f);
		CinematicPayload.play(player, CinematicPayload.GATE, RETURN + 2);
		// Il a vu sa Porte : Père le compte parmi ses sacrifices.
		NationalCircle.get(space.getServer()).sacrifice(player.getUUID());
		return true;
	}

	/** La Vérité de ce joueur, devant sa Porte. */
	private static Optional<TruthEntity> truth(ServerLevel space, ServerPlayer player) {
		return space.getEntitiesOfClass(TruthEntity.class, new AABB(BlockPos.containing(at(player, TRUTH))).inflate(8),
						t -> t.owner().filter(player.getUUID()::equals).isPresent())
				.stream().findFirst();
	}

	/** La Vérité rend ce qu'elle avait volé : elle ne le porte plus. */
	public static void returnParts(ServerPlayer player) {
		ServerLevel space = player.level().getServer().getLevel(WHITE_SPACE);
		if (space != null) {
			truth(space, player).ifPresent(t -> t.setStolen(FmabAttachments.GATE.getOrCreate(player).lost()));
		}
	}

	/** On quitte l'Espace blanc : la Vérité ne reste pas seule devant une Porte fermée. */
	public static void leaveTruth(ServerPlayer player) {
		ServerLevel space = player.level().getServer().getLevel(WHITE_SPACE);
		if (space != null) {
			truth(space, player).ifPresent(TruthEntity::discard);
		}
	}

	/**
	 * La Porte fermée : un mur de pierre sculptée, et rien derrière. Les ténèbres n'apparaissent que
	 * dans l'embrasure, le temps qu'elle est ouverte (voir {@link #openDoors}).
	 */
	private static void build(ServerLevel space, ServerPlayer player) {
		BlockPos o = origin(player);
		BlockState air = Blocks.AIR.defaultBlockState();
		// Le monument autour des battants : socle, piliers, linteau, corniche (voir GateFrame).
		int reach = GateFrame.reach(GATE_HALF_WIDTH);
		for (int x = -reach; x < reach; x++) {
			for (int y = 0; y <= GateFrame.top(GATE_HEIGHT); y++) {
				if (GateFrame.at(x, y, GATE_HALF_WIDTH, GATE_HEIGHT)) {
					// Une pierre plus sombre que les battants : le cadre se détache sur le blanc.
					boolean ledge = y == 0 || y > GATE_HEIGHT + GateFrame.THICKNESS;
					space.setBlockAndUpdate(o.offset(x, y, GATE_Z),
							(ledge ? Blocks.DEEPSLATE_TILES : Blocks.POLISHED_DEEPSLATE).defaultBlockState());
				}
			}
		}
		for (int x = -GATE_HALF_WIDTH; x < GATE_HALF_WIDTH; x++) {
			for (int y = 1; y <= GATE_HEIGHT; y++) {
				space.setBlockAndUpdate(o.offset(x, y, GATE_Z), FmabBlocks.GATE_STONE.defaultBlockState());
				// Les Portes d'avant gardaient un mur de ténèbres dans le dos : on l'efface.
				space.setBlockAndUpdate(o.offset(x, y, GATE_Z - 1), air);
			}
		}
	}

	private static void close(ServerLevel space, ServerPlayer player) {
		build(space, player);
	}

	/** La Porte s'ébranle : le grondement, puis les battants qui s'écartent (voir {@link #openDoors}). */
	private static void open(ServerLevel space, ServerPlayer player) {
		BlockPos o = origin(player);
		space.playSound(null, o.offset(0, 4, GATE_Z), FmabSounds.GATE_OPEN, SoundSource.PLAYERS, 3, 1);
		say(player, "truth.fmab.opening");
		openDoors(space, player, 0);
	}

	/**
	 * Les battants s'écartent d'une paire de colonnes, du centre vers les bords ; l'encre des ténèbres
	 * s'échappe par la fente.
	 */
	private static void openDoors(ServerLevel space, ServerPlayer player, int step) {
		BlockPos o = origin(player);
		BlockState air = Blocks.AIR.defaultBlockState();
		for (int x : new int[]{-1 - step, step}) {
			for (int y = 1; y < GATE_HEIGHT; y++) {
				space.setBlockAndUpdate(o.offset(x, y, GATE_Z - 1), FmabBlocks.GATE_DARKNESS.defaultBlockState());
				space.setBlockAndUpdate(o.offset(x, y, GATE_Z), air);
			}
			space.sendParticles(ParticleTypes.SQUID_INK, o.getX() + x + 0.5, o.getY() + GATE_HEIGHT / 2.0,
					o.getZ() + GATE_Z + 0.6, 6, 0.2, GATE_HEIGHT / 3.0, 0.1, 0.01);
			space.sendParticles(ParticleTypes.LARGE_SMOKE, o.getX() + x + 0.5, o.getY() + GATE_HEIGHT / 2.0,
					o.getZ() + GATE_Z + 0.6, 20, 0.2, GATE_HEIGHT / 3.0, 0.1, 0.01);
		}
		space.playSound(null, o.offset(0, 4, GATE_Z), SoundEvents.DEEPSLATE_BREAK, SoundSource.PLAYERS, 2,
				0.4f + step * 0.08f);
	}

	/** Les battants se rejoignent, des bords vers le centre ; les ténèbres disparaissent derrière eux. */
	private static void closeDoors(ServerLevel space, ServerPlayer player, int step) {
		BlockPos o = origin(player);
		BlockState air = Blocks.AIR.defaultBlockState();
		for (int x : new int[]{-DOOR_STEPS + step, DOOR_STEPS - 1 - step}) {
			for (int y = 1; y < GATE_HEIGHT; y++) {
				space.setBlockAndUpdate(o.offset(x, y, GATE_Z), FmabBlocks.GATE_STONE.defaultBlockState());
				space.setBlockAndUpdate(o.offset(x, y, GATE_Z - 1), air);
			}
		}
		space.playSound(null, o.offset(0, 4, GATE_Z), SoundEvents.DEEPSLATE_BREAK, SoundSource.PLAYERS, 2,
				0.6f - step * 0.08f);
		if (step == DOOR_STEPS - 1) {
			space.playSound(null, o.offset(0, 4, GATE_Z), SoundEvents.IRON_DOOR_CLOSE, SoundSource.PLAYERS, 3, 0.4f);
		}
	}

	/** La Porte grande ouverte : les bras noirs sortent des ténèbres et viennent le chercher. */
	private static void releaseArms(ServerLevel space, ServerPlayer player, int t) {
		BlockPos o = origin(player);
		for (int i = 0; i < 10; i++) {
			// Répartis sur toute la largeur, d'un bord à l'autre, à des hauteurs variées.
			double x = o.getX() + 0.5 + ((i + space.getRandom().nextDouble()) / 10 - 0.5) * 2 * (GATE_HALF_WIDTH - 1.5);
			double y = o.getY() + 1.2 + space.getRandom().nextDouble() * 4;
			// Ils le tiennent jusqu'au péage, et rentrent quand la Porte se referme.
			GateHandEntity.reach(space, new Vec3(x, y, o.getZ() + GATE_Z - 0.5), player, CLOSING - t, 0.035);
		}
		space.playSound(null, player.blockPosition(), FmabSounds.GATE_HANDS, SoundSource.PLAYERS, 1.5f, 0.8f);
	}

	/**
	 * Le savoir déferle : des images, trop, trop vite. Ce qu'il y a derrière la Porte, c'est le savoir
	 * alchimique tout entier : l'alchimiste en revient en comprenant tous les glyphes.
	 */
	private static void knowledge(ServerLevel space, ServerPlayer player) {
		player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 160, 0, false, false));
		space.playSound(null, player.blockPosition(), FmabSounds.GATE_KNOWLEDGE, SoundSource.PLAYERS, 2, 1);
		say(player, "truth.fmab.knowledge");
		// Derrière la Porte : l'œil, le torrent des symboles, puis le blanc.
		CinematicPayload.play(player, CinematicPayload.GATE_KNOWLEDGE, TOLL - KNOWLEDGE);
		AlchemistData me = FmabAttachments.ALCHEMIST.getOrCreate(player);
		int before = me.known().size();
		for (Glyph glyph : AlchemyRules.of(space.registryAccess()).glyphs()) {
			me = me.learn(glyph.id());
		}
		if (me.known().size() > before) {
			FmabAttachments.ALCHEMIST.set(player, me);
			player.sendSystemMessage(Component.translatable("gate.fmab.knowledge_learned", me.known().size() - before)
					.withStyle(s -> s.withColor(0xE0D8B0)));
		}
	}

	/**
	 * L'alchimiste est happé par son propre cercle : des bras noirs en jaillissent tout autour et le
	 * tiennent, le monde s'éteint, puis la Porte l'avale (voir {@link #PULL}).
	 */
	public static void pullFromCircle(ServerLevel level, BlockPos circle, ServerPlayer caster) {
		Vec3 center = Vec3.atBottomCenterOf(circle);
		for (int i = 0; i < 7; i++) {
			double a = Math.PI * 2 * i / 7;
			Vec3 from = center.add(Math.cos(a) * 2.2, 0.05, Math.sin(a) * 2.2);
			GateHandEntity.reach(level, from, caster, PULL + 10, 0.05);
		}
		level.playSound(null, circle, FmabSounds.GATE_HANDS, SoundSource.PLAYERS, 2, 0.8f);
		CinematicPayload.play(caster, CinematicPayload.GATE_PULL, PULL);
	}

	/** Les bras noirs sortent de la Porte et tirent l'alchimiste vers elle. */
	private static void blackArms(ServerLevel space, ServerPlayer player) {
		BlockPos o = origin(player);
		for (int i = 0; i < 3; i++) {
			double x = o.getX() + 0.5 + (space.getRandom().nextDouble() - 0.5) * 2 * (GATE_HALF_WIDTH - 1);
			double y = 1 + space.getRandom().nextDouble() * (GATE_HEIGHT - 2);
			double z = o.getZ() + GATE_Z + 0.5;
			Vec3 toward = player.position().add(0, 1, 0).subtract(x, y, z).normalize().scale(0.6);
			space.sendParticles(ParticleTypes.SQUID_INK, x, y, z, 0, toward.x, toward.y, toward.z, 1);
		}
		player.push(0, 0, -0.02);
		EntityCompat.syncVelocity(player);
		if (space.getRandom().nextInt(6) == 0) {
			space.playSound(null, player.blockPosition(), FmabSounds.GATE_HANDS, SoundSource.PLAYERS, 0.8f,
					0.8f + space.getRandom().nextFloat() * 0.4f);
		}
	}

	/**
	 * La Vérité prend son dû et le porte. La première fois qu'elle prend le corps, l'âme se retrouve
	 * dans une armure de fer ; à une âme déjà dans une armure, elle arrache le sceau : l'âme le retrace
	 * en revenant, et son armure en sort cabossée.
	 */
	private static GateState toll(ServerLevel space, ServerPlayer player, GateState gate, GateState.Visit visit) {
		if (LivingStone.souls(player) > 0) {
			// Une Pierre vivante a déjà tout payé ; la Porte s'est ouverte quand même, elle compte.
			say(player, "truth.fmab.toll.living_stone");
			GateState opened = gate.openWithoutToll();
			FmabAttachments.GATE.set(player, opened);
			return opened;
		}
		BodyPart part = TollChooser.choose(gate.lost(), visit.ambition(), visit.severe(), player.getRandom().nextDouble());
		GateState paid;
		if (part == BodyPart.BODY && gate.soulBound()) {
			paid = gate.payWithSeal();
			// L'armure n'est plus détruite : l'âme y revient, sans dépendre d'une armure laissée ailleurs.
			SoulArmor.batter(player);
			say(player, "truth.fmab.toll.seal");
			player.sendSystemMessage(Component.translatable("gate.fmab.soul.seal_redrawn")
					.withStyle(s -> s.withColor(0xB0201A)));
		} else {
			paid = gate.pay(part);
			say(player, "truth.fmab.toll." + familiarity(gate.openings()));
			player.sendSystemMessage(Component.translatable("gate.fmab.toll_taken",
					Component.translatable(part.translationKey())).withStyle(s -> s.withColor(0xB0201A)));
			if (part == BodyPart.BODY && SoulBinding.hasShell(player)) {
				// Une armure l'attend quelque part (l'ancienne, ou un sceau préparé) : l'âme y retournera
				// au sortir de l'Espace blanc.
				paid = paid.withAdrift(true);
				player.sendSystemMessage(Component.translatable("gate.fmab.soul.old_armor"));
				SoulArmor.giveNotes(player);
			} else if (part == BodyPart.BODY) {
				SoulArmor.bindFirstTime(player);
				player.sendSystemMessage(Component.translatable("gate.fmab.soul.first_armor"));
				SoulArmor.giveNotes(player);
			}
		}
		FmabAttachments.GATE.set(player, paid);
		TattooRitual.forgetLostArms(player);
		GateState taken = paid;
		truth(space, player).ifPresent(t -> t.setStolen(taken.lost()));
		space.playSound(null, player.blockPosition(), SoundEvents.PLAYER_HURT, SoundSource.PLAYERS, 1, 0.5f);
		Tolls.dropFromLostHands(player, paid);
		AlchemistData me = FmabAttachments.ALCHEMIST.getOrCreate(player);
		if (!me.rank().atLeast(Rank.GATE)) {
			FmabAttachments.ALCHEMIST.set(player, me.withRank(Rank.GATE));
			player.sendSystemMessage(Component.translatable("gate.fmab.initiated",
					Component.translatable(Rank.GATE.translationKey())));
		}
		return paid;
	}

	private static void say(ServerPlayer player, String key) {
		player.sendSystemMessage(Component.translatable(key).withStyle(s -> s.withItalic(true).withColor(0x9A9A9A)));
	}

	/** Le réveil sur le cercle, ou au point d'apparition si le cercle n'est plus accessible. */
	private static void sendHome(MinecraftServer server, ServerPlayer player, GateState.Visit visit) {
		ServerLevel home = null;
		Vec3 target = null;
		if (visit != null) {
			home = server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(visit.dimension())));
			target = Vec3.atBottomCenterOf(visit.origin());
		}
		if (home == null) {
			home = server.overworld();
			target = Vec3.atBottomCenterOf(home.getRespawnData().pos());
		}
		player.teleport(new TeleportTransition(home, target, Vec3.ZERO, player.getYRot(), 0,
				TeleportTransition.DO_NOTHING));
		player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 100, 2, false, false));
	}
}
