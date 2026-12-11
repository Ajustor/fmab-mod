package com.ajustor.fmab.transmutation;

import com.ajustor.fmab.alchemy.drawing.Drawing;
import com.ajustor.fmab.block.TransmutationCircleBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import java.util.Comparator;
import java.util.Optional;
import com.ajustor.fmab.alchemy.glyph.Rank;
import com.ajustor.fmab.data.Gloves;
import com.ajustor.fmab.data.Notebooks;
import com.ajustor.fmab.data.TransmutationPose;
import com.ajustor.fmab.gate.Automails;
import com.ajustor.fmab.gate.BodyPart;
import com.ajustor.fmab.gate.Tolls;
import com.ajustor.fmab.gate.Wheelchairs;
import com.ajustor.fmab.item.GloveItem;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.registry.FmabComponents;
import com.ajustor.fmab.registry.FmabItems;
import com.ajustor.fmab.registry.FmabSounds;
import com.ajustor.fmab.stone.LivingStone;
import com.ajustor.fmab.tattoo.BodyCircles;
import com.ajustor.fmab.tattoo.TattooSlot;
import com.ajustor.fmab.training.Trainings;
import com.ajustor.fmab.training.Trial;
import com.ajustor.fmab.util.Throttle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import com.ajustor.fmab.compat.EntityCompat;
import com.ajustor.fmab.alchemy.rules.Analysis;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Lancer le cercle d'un gant : sur la surface visée, à portée de main (ou à distance pour les gants
 * à silex), comme si on l'y avait tracé. Il faut avoir la main libre.
 */
public final class GloveCasting {
	/** Un rebond abîme le gant bien plus qu'un usage normal. */
	private static final int REBOUND_WEAR = 8;
	/** Délai entre deux frappes de gantelet, en ticks. */
	private static final int STRIKE_COOLDOWN = 20;
	/**
	 * Un lancer de gants ou un claquement de mains par demi-seconde : le serveur ne suit pas un client
	 * plus pressé. Une Pierre vivante, elle, n'attend pas.
	 */
	private static final Throttle CASTS = new Throttle(10);
	/** Les éléments qu'on tire de l'air, sans surface où puiser. */
	private static final Set<String> FROM_THE_AIR = Set.of("air", "fire", "water");

	private GloveCasting() {
	}

	/**
	 * @param combine joindre les mains : les cercles des deux gants agissent l'un après l'autre
	 */
	public static void cast(ServerPlayer player, boolean combine) {
		if (!player.isAlive() || player.isSpectator()
				|| !CASTS.pass(player.getUUID(), player.level().getGameTime())) {
			return;
		}
		// Une Pierre vivante n'a pas besoin de ses mains : comme Hohenheim, elle transmute les mains
		// dans les poches, même quand elles sont prises.
		if (combine && com.ajustor.fmab.stone.LivingStone.is(player)) {
			Transmutation.withoutGesture(() -> clap(player, false));
			return;
		}
		if (Wheelchairs.handsBusy(player)) {
			// Les mains font tourner des roues, ou tiennent des poignées.
			player.sendOverlayMessage(Component.translatable("wheelchair.fmab.hands_busy"));
			return;
		}
		if (combine && FmabAttachments.ALCHEMIST.getOrCreate(player).rank().atLeast(Rank.GATE)) {
			clap(player, true);
			return;
		}
		if (!player.getMainHandItem().isEmpty()) {
			player.sendOverlayMessage(Component.translatable("transmutation.fmab.hand_not_free"));
			return;
		}
		boolean right = hasCircle(player, false);
		boolean left = hasCircle(player, true);
		if (!right && !left) {
			// Sans cercle, les gants de Mustang claquent quand même : une gerbe de feu au loin.
			if (GloveArts.bare(player, GloveItem.Kind.SPARK)) {
				GloveArts.snap(player);
				return;
			}
			player.sendOverlayMessage(Component.translatable("transmutation.fmab.no_glove_circle"));
			return;
		}
		// La main droite d'abord ; la gauche suit quand on joint les mains.
		if (!castHand(player, !right, null, null) || !combine || !right || !left) {
			return;
		}
		castHand(player, true, null, null);
	}

	/**
	 * Qui a vu la Porte joint les mains et transmute sans toucher de cercle, comme Edward : un cercle
	 * tracé à ses pieds s'active ; sinon le cercle sélectionné dans le carnet (ou sur la roue des
	 * cercles) agit au sol, sous ses pieds, comme si les paumes s'y posaient. Il faut deux mains,
	 * libres ou tenant une Pierre philosophale (ou un schéma à bâtir).
	 *
	 * <p>Une Pierre vivante fait de même sans geste ({@code hands} faux) : ni claquement, ni mains
	 * libres, ni bras en état.
	 */
	private static void clap(ServerPlayer player, boolean hands) {
		if (hands && (Tolls.disabled(player, BodyPart.LEFT_ARM) || Tolls.disabled(player, BodyPart.RIGHT_ARM))) {
			player.sendOverlayMessage(Component.translatable("transmutation.fmab.clap_needs_hands"));
			return;
		}
		// Un schéma de Create placé, tenu en main : les mains jointes bâtissent sa structure, sans cercle.
		if (Schematics.held(player).isPresent()) {
			Schematics.clap(player);
			gesture(player, hands);
			return;
		}
		// Une Pierre philosophale se tient entre les paumes jointes ; rien d'autre.
		if (hands && (!clapsWith(player.getMainHandItem()) || !clapsWith(player.getOffhandItem()))) {
			player.sendOverlayMessage(Component.translatable("transmutation.fmab.hand_not_free"));
			return;
		}
		ServerLevel level = player.level();
		// Un cercle tracé à ses pieds : les mains jointes l'activent, sans qu'il faille le toucher.
		Optional<BlockPos> drawn = circleAtFeet(level, player.blockPosition());
		if (drawn.isPresent() && level.getBlockEntity(drawn.get()) instanceof TransmutationCircleBlockEntity inscribed) {
			BlockPos pos = drawn.get();
			BlockState state = level.getBlockState(pos);
			if (!Transmutation.channel(level, pos, state, inscribed.drawing(), player, inscribed.size())) {
				Transmutation.activate(level, pos, state, inscribed.drawing(), player, inscribed.size());
			}
			gesture(player, hands);
			return;
		}
		Drawing drawing = Notebooks.selected(player);
		if (drawing.isEmpty()) {
			player.sendOverlayMessage(Component.translatable("transmutation.fmab.clap_no_circle"));
			return;
		}
		// Les paumes se posent au sol, sous ses pieds : le cercle du carnet y agit, tourné comme lui.
		BlockPos circle = player.blockPosition();
		CircleFrame frame = CircleFrame.forFace(Direction.UP, player.getDirection());
		if (!grounded(level, circle) && needsSurface(elements(player, drawing)) && !bladeFromArm(player, drawing)) {
			// En l'air, il n'y a de matière que l'air, le feu et l'eau (et le métal d'un bras d'automail).
			player.sendOverlayMessage(Component.translatable("transmutation.fmab.no_surface"));
			return;
		}
		Transmutation.activate(player.level(), circle, frame, drawing, player, false, Integer.MAX_VALUE);
		gesture(player, hands);
	}

	/**
	 * Le claquement de mains, qu'on entend et qu'on voit. Il vient après la transmutation, dont il
	 * remplace le geste de la paume ; une Pierre vivante n'en fait aucun.
	 */
	private static void gesture(ServerPlayer player, boolean hands) {
		if (!hands) {
			return;
		}
		player.level().playSound(null, player.blockPosition(), FmabSounds.CLAP, SoundSource.PLAYERS, 1, 1);
		EntityCompat.swing(player, InteractionHand.OFF_HAND, true);
		TransmutationPose.strike(player, TransmutationPose.Kind.CLAP, 14);
	}

	/** Le cercle tracé le plus près de ces pieds : sur le bloc même, dessous, ou juste à côté. */
	static Optional<BlockPos> circleAtFeet(ServerLevel level, BlockPos feet) {
		return BlockPos.betweenClosedStream(feet.offset(-1, -1, -1), feet.offset(1, 0, 1))
				.filter(p -> level.getBlockEntity(p) instanceof TransmutationCircleBlockEntity c && !c.drawing().isEmpty())
				.map(BlockPos::immutable)
				.min(Comparator.comparingDouble(p -> p.distSqr(feet)));
	}

	/** Y a-t-il un sol sous ces pieds, où poser les paumes ? */
	private static boolean grounded(ServerLevel level, BlockPos feet) {
		return !level.getBlockState(feet.below()).isAir() || !level.getBlockState(feet).isAir();
	}

	/**
	 * Faut-il une surface pour ces éléments (ceux de chaque effet du cercle) ? Oui dès que l'un d'eux
	 * puise dans la matière : la terre, les métaux, la chair… L'air, le feu et l'eau se tirent de l'air
	 * ambiant.
	 */
	public static boolean needsSurface(Collection<? extends Collection<String>> elements) {
		return elements.stream().anyMatch(effect -> !FROM_THE_AIR.containsAll(effect));
	}

	/**
	 * Une lame-bras sur un bras d'automail en état : le métal vient du bras lui-même, comme chez Ed, et
	 * le claquement se passe de surface (le même claquement fait rentrer la lame).
	 */
	private static boolean bladeFromArm(ServerPlayer player, Drawing drawing) {
		Analysis analysis = AlchemyRules.of(player.level().registryAccess())
				.analyze(drawing, FmabAttachments.ALCHEMIST.getOrCreate(player));
		return onlyArmBlade(analysis.effects().stream().map(effect -> effect.combination().effect()).toList())
				&& Automails.armToTransmute(player).isPresent();
	}

	/** Le cercle ne fait-il qu'une lame-bras ? */
	public static boolean onlyArmBlade(Collection<String> effects) {
		return !effects.isEmpty() && effects.stream().allMatch("fmab:arm_blade"::equals);
	}

	/** Les éléments de chaque effet du cercle, tels que cet alchimiste le comprend. */
	private static List<Set<String>> elements(ServerPlayer player, Drawing drawing) {
		Analysis analysis = AlchemyRules.of(player.level().registryAccess())
				.analyze(drawing, FmabAttachments.ALCHEMIST.getOrCreate(player));
		return analysis.effects().stream().map(effect -> effect.combination().elements()).toList();
	}

	private static boolean clapsWith(ItemStack held) {
		return held.isEmpty() || held.is(FmabItems.PHILOSOPHER_STONE) || held.is(FmabItems.RED_STONE_SHARD);
	}

	/**
	 * Une main porte-t-elle un cercle : celui de son gant, ou, paume nue, celui de son tatouage (ou de sa
	 * gravure, sur un bras d'automail) ?
	 */
	private static boolean hasCircle(ServerPlayer player, boolean left) {
		ItemStack glove = FmabAttachments.GLOVES.getOrCreate(player).get(left);
		if (!glove.isEmpty()) {
			return inscribed(glove);
		}
		return BodyCircles.circle(player, TattooSlot.palm(left)).isPresent();
	}

	private static boolean castHand(ServerPlayer player, boolean left, BlockPos target, Direction face) {
		Gloves gloves = FmabAttachments.GLOVES.getOrCreate(player);
		if (!gloves.get(left).isEmpty()) {
			return castWith(player, gloves, left, target, face);
		}
		// Paume nue tatouée, ou gravée dans l'automail : le cercle fait partie du corps, il ne s'use pas.
		TattooSlot palm = TattooSlot.palm(left);
		Drawing drawing = BodyCircles.circle(player, palm).orElse(null);
		if (drawing == null) {
			return false;
		}
		BlockHitResult hit = aimed(player, player.blockInteractionRange());
		if (hit == null) {
			return false;
		}
		Transmutation.Result result = Transmutation.activate(player.level(), hit.getBlockPos().relative(hit.getDirection()),
				CircleFrame.forFace(hit.getDirection(), player.getDirection()), drawing, player, false, palm.stages());
		return result != Transmutation.Result.INERT && result != Transmutation.Result.TIRED;
	}

	/** La surface visée, ou null (avec un message) s'il n'y en a pas à portée. */
	private static BlockHitResult aimed(ServerPlayer player, double reach) {
		HitResult hit = player.pick(reach, 1, false);
		if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK) {
			player.sendOverlayMessage(Component.translatable("transmutation.fmab.no_surface"));
			return null;
		}
		return block;
	}

	/**
	 * Le joueur frappe-t-il avec un gantelet gravé, main libre ? Valable des deux côtés : le client
	 * doit lui aussi renoncer à casser le bloc.
	 */
	public static boolean canStrike(Player player) {
		return strikingHand(player) != null;
	}

	/**
	 * Un gantelet frappe un bloc : son cercle s'applique sur la face frappée.
	 */
	public static void strike(ServerPlayer player, BlockPos pos, Direction face) {
		Boolean left = strikingHand(player);
		if (left == null) {
			return;
		}
		Gloves gloves = FmabAttachments.GLOVES.getOrCreate(player);
		ItemStack glove = gloves.get(left);
		if (player.getCooldowns().isOnCooldown(glove)) {
			return;
		}
		player.getCooldowns().addCooldown(glove, STRIKE_COOLDOWN);
		if (!inscribed(glove)) {
			// Sans cercle gravé, les gantelets d'Armstrong font jaillir une ligne de piques.
			GloveArts.punch(player, pos);
			return;
		}
		castWith(player, gloves, left, pos, face);
	}

	/** Main du gantelet (vrai pour la gauche), gravé ou non, ou null s'il n'y en a pas ou que la main est prise. */
	private static Boolean strikingHand(Player player) {
		if (!player.getMainHandItem().isEmpty()) {
			return null;
		}
		Gloves gloves = FmabAttachments.GLOVES.get(player);
		if (gloves == null) {
			return null;
		}
		for (boolean left : new boolean[]{false, true}) {
			ItemStack glove = gloves.get(left);
			if (glove.getItem() instanceof GloveItem item && item.kind().striking()) {
				return left;
			}
		}
		return null;
	}

	/**
	 * @return vrai si l'énergie est partie (le second gant d'une combinaison peut suivre)
	 */
	private static boolean castWith(ServerPlayer player, Gloves gloves, boolean left, BlockPos target, Direction face) {
		ItemStack glove = gloves.get(left);
		if (!(glove.getItem() instanceof GloveItem item)) {
			return false;
		}
		ServerLevel level = player.level();
		Drawing drawing = glove.get(FmabComponents.GLOVE_CIRCLE);
		BlockPos circle;
		CircleFrame frame;
		if (target != null) {
			circle = target.relative(face);
			frame = CircleFrame.forFace(face, player.getDirection());
		} else if (item.kind().reach() > 0) {
			// Les gants de Mustang visent au loin : une surface, une créature, ou le vide si le cercle
			// n'appelle que l'air, le feu ou l'eau (comme tracé au sol à cet endroit).
			GloveArts.Aim aim = GloveArts.aim(player, item.kind().reach());
			if (aim.face() != null) {
				frame = CircleFrame.forFace(aim.face(), player.getDirection());
			} else if (!needsSurface(elements(player, drawing))) {
				frame = CircleFrame.forFace(Direction.UP, player.getDirection());
			} else {
				player.sendOverlayMessage(Component.translatable("transmutation.fmab.no_surface"));
				return false;
			}
			circle = aim.at();
		} else {
			BlockHitResult block = aimed(player, player.blockInteractionRange());
			if (block == null) {
				return false;
			}
			circle = block.getBlockPos().relative(block.getDirection());
			frame = CircleFrame.forFace(block.getDirection(), player.getDirection());
		}
		if (item.kind().reach() > 0) {
			// Mouillé, le gant ne fait pas d'étincelle : Mustang sous la pluie est inutile.
			if (player.isInWaterOrRain()) {
				player.sendOverlayMessage(Component.translatable("transmutation.fmab.glove_wet"));
				level.playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.5f, 1.6f);
				return false;
			}
			// Le claquement de doigts : l'étincelle part du gant et file jusqu'à la cible.
			level.playSound(null, player.blockPosition(), SoundEvents.FLINTANDSTEEL_USE, SoundSource.PLAYERS, 1, 1.4f);
			Vec3 from = player.getEyePosition().add(player.getLookAngle().scale(0.6)).subtract(0, 0.3, 0);
			Vec3 step = Vec3.atCenterOf(circle).subtract(from);
			int points = (int) (step.length() * 2);
			for (int i = 0; i <= points; i++) {
				Vec3 at = from.add(step.scale((double) i / Math.max(1, points)));
				level.sendParticles(ParticleTypes.SMALL_FLAME, at.x, at.y, at.z, 1, 0.02, 0.02, 0.02, 0);
			}
		}
		Transmutation.Result result = Transmutation.activate(level, circle, frame, drawing, player, false,
				item.kind().stages());
		if (result == Transmutation.Result.DONE) {
			// L'épreuve d'Izumi : transmuter avec un gant, sans rien tracer.
			Trainings.achieve(player, Trial.GLOVES);
		}
		int wear = switch (result) {
			case INERT, TIRED -> 0;
			case REBOUND -> REBOUND_WEAR;
			case NOTHING, DONE -> 1;
		};
		if (wear > 0 && !player.isCreative()) {
			ItemStack worn = glove.copy();
			worn.hurtAndBreak(wear, level, player, broken -> player.sendOverlayMessage(
					Component.translatable("transmutation.fmab.glove_broken")));
			Gloves now = FmabAttachments.GLOVES.getOrCreate(player);
			FmabAttachments.GLOVES.set(player, now.with(left, worn.isEmpty() ? ItemStack.EMPTY : worn));
		}
		return result != Transmutation.Result.INERT && result != Transmutation.Result.TIRED;
	}

	private static boolean inscribed(ItemStack glove) {
		return glove.getItem() instanceof GloveItem && glove.has(FmabComponents.GLOVE_CIRCLE);
	}
}
