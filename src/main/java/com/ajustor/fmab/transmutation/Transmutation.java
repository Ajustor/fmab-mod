package com.ajustor.fmab.transmutation;

import com.ajustor.fmab.alchemy.ForbiddenCircles;
import com.ajustor.fmab.promised.PromisedDay;
import com.ajustor.fmab.alchemy.circle.CircleIssue;
import com.ajustor.fmab.alchemy.circle.LinkKind;
import com.ajustor.fmab.alchemy.circle.Stage;
import com.ajustor.fmab.alchemy.drawing.Drawing;
import com.ajustor.fmab.alchemy.glyph.Rank;
import com.ajustor.fmab.alchemy.knowledge.Knowledge;
import com.ajustor.fmab.alchemy.knowledge.KnowledgeNode;
import com.ajustor.fmab.alchemy.rules.Analysis;
import com.ajustor.fmab.block.CircleSize;
import com.ajustor.fmab.data.AlchemistData;
import com.ajustor.fmab.data.TransmutationPose;
import com.ajustor.fmab.homunculus.AntiAlchemy;
import com.ajustor.fmab.homunculus.Belly;
import com.ajustor.fmab.progress.Milestones;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.registry.FmabSounds;
import com.ajustor.fmab.stone.Karma;
import com.ajustor.fmab.stone.LivingStone;
import com.ajustor.fmab.stone.PhilosopherStones;
import com.ajustor.fmab.training.Trainings;
import com.ajustor.fmab.training.Trial;
import com.ajustor.fmab.util.PlayerMaps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import com.ajustor.fmab.platform.event.ServerEvents;
import com.ajustor.fmab.compat.EntityCompat;

/**
 * Activation d'un cercle par un alchimiste : le serveur relit le tracé, vérifie le savoir, le
 * rang et la concentration, puis déclenche les effets ou le rebond.
 */
public final class Transmutation {
	/** Au-delà de cette gravité, le rebond fait exploser le support. */
	private static final double SHATTERING_SEVERITY = 0.9;

	private Transmutation() {
	}

	/** Ce qu'a donné l'activation, pour qui l'a demandée (un gant s'use, par exemple). */
	public enum Result {
		/** Le cercle n'a pas réagi : rien n'est dépensé. */
		INERT,
		/** Pas assez de concentration : rien n'est dépensé. */
		TIRED,
		REBOUND,
		/** L'énergie est partie, mais rien n'a trouvé de matière ou de cible. */
		NOTHING,
		DONE
	}

	/** Deux alchimistes qui posent les paumes sur le même cercle à moins de ce délai fusionnent. */
	private static final int FUSION_WINDOW = 30;
	private static final double FUSION_POWER = 1.75;
	/** Le dernier à avoir touché chaque cercle inscrit, et quand. */
	private record Touch(UUID player, long time) {
	}

	private static final Map<GlobalPos, Touch> TOUCHES = new HashMap<>();
	/** Un cercle qui part tout seul (déclencheur) : l'auteur, loin de là, ne fait aucun geste. */
	private static boolean remote;
	/** Une Pierre vivante transmute les mains dans les poches : ni paume plaquée, ni mains tenues. */
	private static boolean gestureless;

	/** Un autre alchimiste vient-il de poser ses paumes sur ce cercle (sans encore le noter) ? */
	private static Optional<UUID> fusionPartner(ServerLevel level, BlockPos circle, ServerPlayer caster) {
		long now = level.getGameTime();
		TOUCHES.values().removeIf(t -> Math.abs(now - t.time()) > FUSION_WINDOW);
		Touch before = TOUCHES.get(GlobalPos.of(level.dimension(), circle));
		return before == null || before.player().equals(caster.getUUID()) ? Optional.empty()
				: Optional.of(before.player());
	}

	/** Note ce contact pour le suivant. */
	private static void touch(ServerLevel level, BlockPos circle, ServerPlayer caster) {
		TOUCHES.put(GlobalPos.of(level.dimension(), circle.immutable()), new Touch(caster.getUUID(), level.getGameTime()));
	}

	/** Les énergies se mêlent : on l'annonce aux deux. */
	private static void fuse(ServerLevel level, BlockPos circle, ServerPlayer caster, UUID partnerId) {
		ServerPlayer partner = level.getServer().getPlayerList().getPlayer(partnerId);
		Vec3 c = Vec3.atCenterOf(circle);
		level.sendParticles(ParticleTypes.END_ROD, c.x, c.y + 0.3, c.z, 40, 1, 0.2, 1, 0.05);
		caster.sendOverlayMessage(Component.translatable("transmutation.fmab.fused"));
		if (partner != null) {
			partner.sendOverlayMessage(Component.translatable("transmutation.fmab.fused"));
			Milestones.reach(partner, "fused");
		}
		Milestones.reach(caster, "fused");
	}

	/** L'alchimiste a donné sa Porte (voir SoulGifts) : plus aucune transmutation ne lui répond. */
	public static boolean gateless(ServerPlayer player) {
		return Boolean.TRUE.equals(FmabAttachments.GATELESS.get(player));
	}

	/** Un cercle armé qui part tout seul, au compte de son auteur, sans que celui-ci bouge. */
	public static Result activateRemotely(ServerLevel level, BlockPos circle, BlockState state, Drawing drawing,
			ServerPlayer author, CircleSize size) {
		boolean before = remote;
		remote = true;
		try {
			return activate(level, circle, state, drawing, author, size);
		} finally {
			remote = before;
		}
	}

	/** Transmute sans le moindre geste, comme une Pierre vivante. */
	public static void withoutGesture(Runnable action) {
		boolean before = gestureless;
		gestureless = true;
		try {
			action.run();
		} finally {
			gestureless = before;
		}
	}

	public static void register() {
		// Un nouveau monde (ou un serveur relancé) repart sans contacts en mémoire.
		ServerEvents.STOPPED.register(server -> TOUCHES.clear());
	}

	/**
	 * Un cercle inscrit sur une surface : en cas de rebond, c'est lui qui brûle. Sa taille règle la
	 * puissance et le coût.
	 */
	public static Result activate(ServerLevel level, BlockPos circle, BlockState state, Drawing drawing,
			ServerPlayer caster, CircleSize size) {
		return activate(level, circle, CircleFrame.of(state), drawing, caster, true, Integer.MAX_VALUE, size);
	}

	/** Un cercle porté (gant, tatouage) ou les mains jointes : de taille normale. */
	public static Result activate(ServerLevel level, BlockPos circle, CircleFrame frame, Drawing drawing,
			ServerPlayer caster, boolean inscribed, int maxStages) {
		return activate(level, circle, frame, drawing, caster, inscribed, maxStages, CircleSize.NORMAL);
	}

	/**
	 * @param circle    où le cercle agit : le bloc inscrit, ou la case devant la surface visée par un
	 *                  gant
	 * @param inscribed vrai pour un cercle inscrit, qui disparaît en cas de rebond
	 * @param maxStages étages que le support peut porter (un gant de tissu n'en porte qu'un)
	 * @param size      taille du cercle : portée, dégâts et coût en dépendent
	 */
	public static Result activate(ServerLevel level, BlockPos circle, CircleFrame frame, Drawing drawing,
			ServerPlayer caster, boolean inscribed, int maxStages, CircleSize size) {
		// Toute l'activation, lecture du cercle comprise : chaque effet est aussi mesuré à part.
		return SlowTransmutations.timed("activation du cercle", level, circle, caster,
				() -> perform(level, circle, frame, drawing, caster, inscribed, maxStages, size));
	}

	private static Result perform(ServerLevel level, BlockPos circle, CircleFrame frame, Drawing drawing,
			ServerPlayer caster, boolean inscribed, int maxStages, CircleSize size) {
		// Père capte l'énergie tectonique : autour de lui, rien ne s'allume.
		if (AntiAlchemy.blocks(level, circle, caster)) {
			return Result.INERT;
		}
		// Qui a donné sa Porte n'a plus d'alchimie : ni cercle, ni gantelet, ni mains jointes.
		if (gateless(caster)) {
			caster.sendOverlayMessage(Component.translatable("transmutation.fmab.gateless"));
			level.playSound(null, circle, SoundEvents.SAND_STEP, SoundSource.BLOCKS, 0.6f, 0.6f);
			return Result.INERT;
		}
		AlchemistData alchemist = FmabAttachments.ALCHEMIST.getOrCreate(caster);
		AlchemyRules rules = AlchemyRules.of(level.registryAccess());
		Knowledge knowledge = rules.knowledge(alchemist);
		Analysis analysis = rules.analyze(drawing, alchemist);

		if (analysis.outcome() == Analysis.Outcome.INERT) {
			CircleIssue first = analysis.issues().isEmpty() ? null : analysis.issues().getFirst();
			caster.sendOverlayMessage(first == null
					? Component.translatable("transmutation.fmab.inert")
					: IssueText.of(first));
			level.playSound(null, circle, SoundEvents.SAND_STEP, SoundSource.BLOCKS, 0.6f, 0.8f);
			return Result.INERT;
		}
		if (analysis.parsed().stages().size() > maxStages) {
			caster.sendOverlayMessage(Component.translatable("transmutation.fmab.support_too_small", maxStages));
			return Result.INERT;
		}
		boolean watch = StateWatch.empowers(caster);
		// Une Pierre philosophale en main (ou dans le corps) : ni concentration, ni rebond d'instabilité.
		Optional<ItemStack> stone = PhilosopherStones.held(caster);
		boolean living = LivingStone.fuels(caster);
		boolean amplified = stone.isPresent() || living;
		// Une pierre rouge impure amplifie, mais ne tient rien : le cercle rebondit comme sans elle.
		boolean steady = living || stone.filter(PhilosopherStones::pure).isPresent();
		// À deux sur le même cercle, les énergies se mêlent : plus fort, moitié moins cher.
		Optional<UUID> partner = inscribed && !remote ? fusionPartner(level, circle, caster) : Optional.empty();
		boolean fused = partner.isPresent();
		double fusion = fused ? FUSION_POWER : 1;
		// Le Jour promis : loin des points de sang scellés, l'alchimie ne donne que la moitié de sa force.
		double promised = PromisedDay.alchemy(level, circle);
		if (promised < 1) {
			caster.sendOverlayMessage(Component.translatable("promised.fmab.weakened"));
			fusion *= promised;
		}
		// Des relais tout autour : la transmutation porte sur tout le cercle géant. Ce sont les relais
		// qui portent l'énergie jusque-là : elle ne coûte pas plus que le cercle central.
		GreatCircle.Ring ring = inscribed ? GreatCircle.around(level, circle).orElse(null) : null;
		int cost = amplified ? 0 : (int) Math.ceil(StateWatch.cost(analysis.concentration(), watch) * size.cost()
				* (fused ? 0.5 : 1));
		float concentration = Concentration.of(caster);
		if (concentration < cost) {
			caster.sendOverlayMessage(Component.translatable("transmutation.fmab.tired",
					cost, (int) concentration));
			return Result.TIRED;
		}
		if (inscribed && !remote) {
			touch(level, circle, caster);
			partner.ifPresent(id -> fuse(level, circle, caster, id));
		}
		// Le prix (concentration, âmes de la Pierre) ne se paie que si l'énergie fait quelque chose :
		// une transmutation, ou un rebond. Un essai à vide ne coûte rien. Une Pierre vivante ne paie
		// rien de plus : ses âmes ne partent que pour la matière qui manque (voir MaterialPool).
		Runnable pay = () -> {
			// Relue : les copies en plus d'une recomposition ample en ont déjà pris (voir Scale).
			Concentration.set(caster, Concentration.of(caster) - cost);
			stone.ifPresent(s -> PhilosopherStones.drain(caster, s, PhilosopherStones.cost(analysis)));
		};
		// L'énergie est partie : quoi qu'il arrive, on s'est familiarisé avec les glyphes tracés.
		practiceGlyphs(caster, rules, analysis);

		double risk = analysis.risk();
		if (analysis.outcome() == Analysis.Outcome.REBOUND && !(steady && PhilosopherStones.steadies(analysis))) {
			// Au-delà du rang, un cercle bien bâti a ses chances : sa stabilité. Un cercle qui
			// rebondirait même à son rang n'en a aucune.
			double chance = rules.overRankChance(drawing, alchemist, analysis);
			if (chance <= 0 || caster.getRandom().nextDouble() >= chance) {
				pay.run();
				rebound(level, circle, frame, caster, analysis.reboundSeverity(), inscribed);
				return Result.REBOUND;
			}
			caster.sendOverlayMessage(Component.translatable("transmutation.fmab.over_rank_held"));
			risk = rules.analyze(drawing, alchemist.withRank(analysis.requiredRank())).risk();
		}
		// Un glyphe qu'on ne comprend pas peut tout faire basculer (sauf si la Pierre le tient).
		if (!steady && risk > 0 && caster.getRandom().nextDouble() < risk) {
			caster.sendSystemMessage(Component.translatable("transmutation.fmab.misunderstood"));
			pay.run();
			rebound(level, circle, frame, caster, risk, inscribed);
			return Result.REBOUND;
		}

		boolean anything = false;
		List<String> practiced = new ArrayList<>();
		List<String> done = new ArrayList<>();
		Effects.Result last = Effects.Result.DONE;
		// Résultat de l'étage précédent, pour les liaisons. Un étage sans effet est transparent.
		Effects.Result previous = Effects.Result.DONE;
		List<ItemStack> flow = new ArrayList<>();
		for (Stage stage : analysis.parsed().stages()) {
			List<Analysis.StageEffect> effects = analysis.effects().stream()
					.filter(e -> e.stage() == stage.index())
					.toList();
			if (effects.isEmpty() || !receives(stage, previous)) {
				continue;
			}
			if (stage.link() != LinkKind.SERIES) {
				// Seule une liaison en série transmet la matière ; le reste retombe sur le cercle.
				dropAll(level, circle, flow);
			}
			Effects.Result stageResult = Effects.Result.NO_TARGET;
			for (Analysis.StageEffect effect : effects) {
				EffectContext ctx = new EffectContext(level, circle, frame, caster, effect, flow, knowledge,
						watch ? StateWatch.RANGE_BONUS : 0,
						size.power() * (amplified ? PhilosopherStones.AMPLIFICATION : 1) * fusion, 0, ring);
				Effects.Result result = Effects.run(effect.combination(), ctx);
				flow.removeIf(ItemStack::isEmpty);
				if (result == Effects.Result.DONE) {
					stageResult = result;
					anything = true;
					practiced.add(effect.combination().school());
					done.add(effect.combination().effect());
				} else {
					last = result;
				}
			}
			previous = stageResult;
		}
		dropAll(level, circle, flow);
		// Le geste : la paume plaquée sur le cercle (les mains jointes, l'appelant les remplace).
		if (!remote && !gestureless) {
			EntityCompat.swing(caster, InteractionHand.MAIN_HAND, true);
			TransmutationPose.strike(caster, TransmutationPose.Kind.PALM, 14);
		}
		if (anything) {
			pay.run();
			// Un cercle parti tout seul ne se tient pas : l'auteur n'a pas la main dessus.
			if (inscribed && !remote) {
				CHANNELS.put(caster.getUUID(), new Channel(circle, level.getGameTime(), 0));
			}
			TransmutationLightning.discharge(level, circle, size.blocks() / 2.0, 1, amplified);
			// Le cercle géant s'allume avec lui (la Pierre allume le sien elle-même, au sacrifice).
			if (ring != null && !done.contains(ForbiddenCircles.PHILOSOPHER_STONE_EFFECT)) {
				GreatCircle.flash(level, ring, amplified);
			}
			// Le souffle de l'alchimie, puis le son de ce qu'elle a fait de la matière.
			level.playSound(null, circle, SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.5f, 1.4f);
			level.playSound(null, circle, schoolSound(practiced.getFirst()), SoundSource.PLAYERS, 1, 1);
			practice(caster, rules, knowledge, practiced);
			Trainings.onTransmutation(caster, analysis, frame, done);
			Belly.transmuted(caster);
			if (done.contains("fmab:repair")) {
				// Réparer ce qui est cassé : un peu de bien en ce monde.
				Karma.add(caster, 1);
			}
			return Result.DONE;
		}
		caster.sendOverlayMessage(Component.translatable(last == Effects.Result.NO_MATERIAL
				? "transmutation.fmab.no_material"
				: "transmutation.fmab.no_target"));
		TransmutationLightning.discharge(level, circle, size.blocks() / 2.0, 0.3, amplified);
		return Result.NOTHING;
	}

	/** Chaque école sonne comme sa matière : la pierre qui se pose, le métal frappé, l'eau, la flamme... */
	static SoundEvent schoolSound(String school) {
		return switch (school) {
			case "earth", "destruction" -> SoundEvents.STONE_PLACE;
			case "metal" -> SoundEvents.ANVIL_USE;
			case "water" -> SoundEvents.GLASS_PLACE;
			case "fire", "explosion" -> SoundEvents.FIRECHARGE_USE;
			case "air" -> SoundEvents.ENDER_DRAGON_FLAP;
			case "life", "medicine" -> SoundEvents.AMETHYST_BLOCK_CHIME;
			default -> SoundEvents.ILLUSIONER_CAST_SPELL;
		};
	}

	/**
	 * La pratique fait le rang, d'où que vienne la maîtrise : Apprenti, puis Alchimiste, puis Maître.
	 * L'examen d'État ne donne qu'un titre ; la Porte reste la Porte.
	 */
	public static AlchemistData promote(ServerPlayer player, AlchemistData data) {
		Rank next = promotes(data.rank(), data.totalMastery());
		if (next == null) {
			return data;
		}
		player.sendSystemMessage(Component.translatable("knowledge.fmab.promoted",
				Component.translatable(next.translationKey())));
		player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1, 1);
		return data.withRank(next);
	}

	/** Le rang que la maîtrise totale donne au-delà de celui qu'on a, ou {@code null}. */
	static Rank promotes(Rank rank, int totalMastery) {
		Rank earned = totalMastery >= Knowledge.MASTER_MASTERY ? Rank.STATE
				: totalMastery >= Knowledge.ALCHEMIST_MASTERY ? Rank.ALCHEMIST : Rank.APPRENTICE;
		return rank.atLeast(earned) ? null : earned;
	}

	/**
	 * Une transmutation qu'on prolonge en gardant la main sur le cercle.
	 *
	 * @param circle le cercle inscrit
	 * @param last   dernier tick où l'énergie a coulé
	 * @param growth combien de fois elle a été prolongée
	 */
	private record Channel(BlockPos circle, long last, int growth) {
	}

	private static final Map<UUID, Channel> CHANNELS = PlayerMaps.track(new HashMap<>());
	/** Le jeu répète le geste toutes les quatre ticks tant qu'on maintient le clic. */
	private static final int CHANNEL_GAP = 8;
	/** Au-delà, l'ouvrage ne grandit plus. */
	static final int MAX_GROWTH = 12;

	/**
	 * Ce qu'a grandi l'ouvrage à cette prolongation : un cran par geste. Une Pierre vivante n'attend
	 * pas : dès le premier, il a toute sa taille.
	 */
	static int growth(int prolonged, boolean living) {
		return living ? MAX_GROWTH : prolonged;
	}

	/** Cette prolongation (comptée à partir de 1) puise-t-elle une âme dans la Pierre ? */
	static boolean channelPaysASoul(int prolonged) {
		return prolonged % PhilosopherStones.CHANNEL_SOUL_EVERY == 1;
	}

	/**
	 * L'alchimiste garde la main sur le cercle qu'il vient d'activer : l'énergie continue de couler.
	 * Les ouvrages grandissent (un mur monte, une pique s'allonge) tant qu'il reste de la matière,
	 * les jets se répètent. Chaque prolongation coûte un peu de concentration ; avec une Pierre, une
	 * âme toutes les {@link PhilosopherStones#CHANNEL_SOUL_EVERY} prolongations.
	 *
	 * @return vrai si le geste prolonge une transmutation (il ne faut pas en lancer une nouvelle)
	 */
	public static boolean channel(ServerLevel level, BlockPos circle, BlockState state, Drawing drawing,
			ServerPlayer caster, CircleSize size) {
		Channel channel = CHANNELS.get(caster.getUUID());
		long now = level.getGameTime();
		if (channel == null || !channel.circle().equals(circle) || now - channel.last() > CHANNEL_GAP) {
			CHANNELS.remove(caster.getUUID());
			return false;
		}
		if (AntiAlchemy.blocks(level, circle, caster)) {
			CHANNELS.remove(caster.getUUID());
			return true;
		}
		if (channel.growth() >= MAX_GROWTH) {
			return true;
		}
		AlchemistData alchemist = FmabAttachments.ALCHEMIST.getOrCreate(caster);
		AlchemyRules rules = AlchemyRules.of(level.registryAccess());
		Analysis analysis = rules.analyze(drawing, alchemist);
		boolean living = LivingStone.fuels(caster);
		Optional<ItemStack> stone = PhilosopherStones.held(caster);
		boolean amplified = stone.isPresent() || living;
		if (!amplified && Concentration.of(caster) < 1) {
			caster.sendOverlayMessage(Component.translatable("transmutation.fmab.tired", 1, 0));
			CHANNELS.remove(caster.getUUID());
			return true;
		}
		int prolonged = channel.growth() + 1;
		CircleFrame frame = CircleFrame.of(state);
		Knowledge knowledge = rules.knowledge(alchemist);
		boolean watch = StateWatch.empowers(caster);
		boolean anything = false;
		GreatCircle.Ring ring = GreatCircle.around(level, circle).orElse(null);
		for (Analysis.StageEffect effect : analysis.effects()) {
			Effects.Channel mode = Effects.channel(effect.combination());
			if (mode == Effects.Channel.ONCE) {
				continue;
			}
			EffectContext ctx = new EffectContext(level, circle, frame, caster, effect, new ArrayList<>(), knowledge,
					watch ? StateWatch.RANGE_BONUS : 0,
					size.power() * (amplified ? PhilosopherStones.AMPLIFICATION : 1),
					mode == Effects.Channel.GROW ? growth(prolonged, living) : 0, ring);
			Effects.Result result = Effects.run(effect.combination(), ctx);
			anything |= result == Effects.Result.DONE;
		}
		if (!gestureless) {
			EntityCompat.swing(caster, InteractionHand.MAIN_HAND, true);
			TransmutationPose.strike(caster, TransmutationPose.Kind.HOLD, CHANNEL_GAP + 2);
		}
		if (!anything) {
			// Plus de matière, ou rien qui puisse grandir : l'énergie s'arrête.
			CHANNELS.remove(caster.getUUID());
			return true;
		}
		// La prolongation ne se paie que si elle a fait quelque chose.
		if (!amplified) {
			Concentration.set(caster, Concentration.of(caster) - 1);
		} else if (stone.isPresent() && channelPaysASoul(prolonged)) {
			PhilosopherStones.drain(caster, stone.get(), 1);
		}
		CHANNELS.put(caster.getUUID(), new Channel(circle, now, prolonged));
		TransmutationLightning.discharge(level, circle, size.blocks() / 2.0, 0.4, amplified);
		return true;
	}

	/**
	 * L'énergie revient sur l'alchimiste : quelques dégâts pour un cercle à peine instable, une
	 * explosion qui détruit le support pour un cercle inscrit qui n'avait aucune chance.
	 */
	private static void rebound(ServerLevel level, BlockPos circle, CircleFrame frame, ServerPlayer caster,
			double severity, boolean inscribed) {
		caster.hurtServer(level, level.damageSources().magic(), (float) (2 + 16 * severity));
		caster.sendOverlayMessage(Component.translatable("transmutation.fmab.rebound"));
		level.sendParticles(ParticleTypes.LARGE_SMOKE, circle.getX() + 0.5, circle.getY() + 0.2, circle.getZ() + 0.5,
				20, 0.6, 0.1, 0.6, 0.02);
		if (inscribed) {
			level.removeBlock(circle, false);
		}
		if (severity >= SHATTERING_SEVERITY && inscribed) {
			Vec3 c = Vec3.atCenterOf(circle);
			level.explode(null, c.x, c.y, c.z, 1.5f, Level.ExplosionInteraction.NONE);
			level.destroyBlock(circle.relative(frame.normal().getOpposite()), false);
		} else {
			level.playSound(null, circle, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1, 0.7f);
		}
		level.playSound(null, circle, FmabSounds.REBOUND, SoundSource.BLOCKS, 1, 1);
	}

	/**
	 * On apprend en pratiquant : chaque effet réussi fait progresser la maîtrise de son école. Les
	 * nœuds atteints sont annoncés, et un Apprenti assez expérimenté devient Alchimiste.
	 */
	private static void practice(ServerPlayer caster, AlchemyRules rules, Knowledge before, List<String> schools) {
		AlchemistData data = FmabAttachments.ALCHEMIST.getOrCreate(caster);
		for (String school : schools) {
			data = data.addMastery(school, Knowledge.MASTERY_PER_EFFECT);
		}
		Knowledge after = rules.knowledge(data);
		for (KnowledgeNode node : after.nodes()) {
			if (after.has(node.id()) && !before.has(node.id())) {
				caster.sendSystemMessage(Component.translatable("knowledge.fmab.unlocked",
						Component.translatable(node.nameKey())));
			}
		}
		FmabAttachments.ALCHEMIST.set(caster, promote(caster, data));
	}

	/**
	 * Chaque usage d'un glyphe pas encore compris rapproche de sa compréhension ; au bout de
	 * {@link AlchemistData#USES_TO_LEARN} usages, on le comprend.
	 */
	private static void practiceGlyphs(ServerPlayer caster, AlchemyRules rules, Analysis analysis) {
		AlchemistData data = FmabAttachments.ALCHEMIST.getOrCreate(caster);
		boolean understood = false;
		for (CircleIssue issue : analysis.issues()) {
			if (issue.kind() != CircleIssue.Kind.GLYPH_NOT_LEARNED) {
				continue;
			}
			String id = issue.detail();
			data = data.practiceGlyph(id);
			if (data.known().contains(id)) {
				rules.glyph(id).ifPresent(g -> caster.sendSystemMessage(Component.translatable(
						"transmutation.fmab.glyph_understood", Component.translatable(g.nameKey()))));
				understood = true;
			}
		}
		FmabAttachments.ALCHEMIST.set(caster, data);
		if (understood) {
			Trainings.achieve(caster, Trial.PRACTICE);
		}
	}

	/** L'étage reçoit-il l'énergie, compte tenu de sa liaison et du sort de l'étage précédent ? */
	private static boolean receives(Stage stage, Effects.Result previous) {
		if (stage.index() == 0) {
			return true;
		}
		return switch (stage.link()) {
			case NONE -> false;
			case SERIES -> previous == Effects.Result.DONE;
			case PARALLEL -> true;
			case CONDITIONAL -> previous != Effects.Result.DONE;
		};
	}

	/** Rien ne se perd : la matière que plus aucun étage n'utilise retombe sur le cercle. */
	private static void dropAll(ServerLevel level, BlockPos circle, List<ItemStack> flow) {
		Vec3 c = Vec3.atCenterOf(circle);
		for (ItemStack stack : flow) {
			if (!stack.isEmpty()) {
				level.addFreshEntity(new ItemEntity(level, c.x, c.y, c.z, stack));
			}
		}
		flow.clear();
	}

}
