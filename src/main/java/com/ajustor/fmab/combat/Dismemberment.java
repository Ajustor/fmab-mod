package com.ajustor.fmab.combat;

import com.ajustor.fmab.Fmab;
import com.ajustor.fmab.FmabConfig;
import com.ajustor.fmab.data.GateState;
import com.ajustor.fmab.gate.BodyPart;
import com.ajustor.fmab.gate.Tolls;
import com.ajustor.fmab.platform.event.LivingEvents;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.util.Modifiers;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.block.Blocks;

import java.util.EnumSet;
import java.util.Set;

/**
 * L'enchantement de démembrement : un coup qui vise un bras ou une jambe peut le trancher. Seule la
 * chair se coupe : ni les os d'un squelette, ni l'acier d'un automail ou d'une armure d'âme.
 *
 * <p>Un joueur perd son membre comme devant la Porte : pour de bon, jusqu'à un automail ou un rachat
 * à la Vérité (le serveur peut l'interdire, voir {@link FmabConfig#dismemberPlayers()}). Un mob perd
 * le sien jusqu'à sa mort : sans bras il lâche son arme et frappe moins fort, sans jambe il boite.
 */
public final class Dismemberment {
	public static final ResourceKey<Enchantment> ENCHANTMENT =
			ResourceKey.create(Registries.ENCHANTMENT, Fmab.id("dismemberment"));
	/** Les êtres de chair à la silhouette humaine : leurs bras et leurs jambes se voient, et se coupent. */
	public static final TagKey<EntityType<?>> FLESH =
			TagKey.create(Registries.ENTITY_TYPE, Fmab.id("dismemberable"));
	/** La chance de trancher, par niveau, quand le coup vise un membre. */
	public static final double CHANCE_PER_LEVEL = 0.15;
	/** Ce qu'une jambe en moins retire à la vitesse d'un mob. */
	private static final double LEG_SPEED = -0.35;
	/** Ce qu'un bras en moins retire aux coups d'un mob. */
	private static final double ARM_DAMAGE = -0.4;
	/** La portée du regard qui vise, au-delà de celle de l'attaque. */
	private static final double AIM_REACH = 8;

	private Dismemberment() {
	}

	public static void register() {
		LivingEvents.AFTER_DAMAGE.register((target, source, baseDamage, damage, blocked) -> {
			// Seul un coup porté de la main, et qui vise : pas une flèche, pas un mob qui frappe au hasard.
			if (blocked || damage <= 0 || !(source.getEntity() instanceof ServerPlayer attacker)
					|| source.getDirectEntity() != attacker || !(target.level() instanceof ServerLevel)) {
				return;
			}
			ItemStack weapon = source.getWeaponItem() != null ? source.getWeaponItem() : attacker.getMainHandItem();
			int level = level(attacker, weapon);
			if (level <= 0) {
				return;
			}
			LimbAim.aimed(target, attacker.getEyePosition(), attacker.getLookAngle(), AIM_REACH)
					.ifPresent(part -> strike(attacker, target, part, level, attacker.getRandom().nextDouble()));
		});
	}

	/** Le niveau de démembrement de cette arme. */
	public static int level(Player attacker, ItemStack weapon) {
		return attacker.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(ENCHANTMENT)
				.map(holder -> EnchantmentHelper.getItemEnchantmentLevel(holder, weapon))
				.orElse(0);
	}

	/**
	 * Le coup a visé ce membre : le tranche-t-il ? Le tirage {@code roll} (uniforme dans [0, 1)) doit
	 * passer sous la chance du niveau.
	 *
	 * @return vrai si le membre est tombé
	 */
	public static boolean strike(ServerPlayer attacker, LivingEntity target, BodyPart part, int level, double roll) {
		if (roll >= CHANCE_PER_LEVEL * level || !severable(target, part)) {
			return false;
		}
		ServerLevel world = (ServerLevel) target.level();
		if (target instanceof ServerPlayer player) {
			GateState gate = FmabAttachments.GATE.getOrCreate(player);
			FmabAttachments.GATE.set(player, gate.sever(part));
			Tolls.dropFromLostHands(player, FmabAttachments.GATE.getOrCreate(player));
			player.sendSystemMessage(Component.translatable("dismemberment.fmab.lost",
					Component.translatable(part.translationKey())).withStyle(s -> s.withColor(0xB0201A)));
		} else {
			Set<BodyPart> severed = EnumSet.noneOf(BodyPart.class);
			severed.addAll(severed(target));
			severed.add(part);
			FmabAttachments.SEVERED.set(target, Set.copyOf(severed));
			hobble(world, target, severed, part);
		}
		attacker.sendOverlayMessage(Component.translatable("dismemberment.fmab.severed"));
		world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState()),
				target.getX(), target.getY(part.leg() ? 0.2 : 0.6), target.getZ(), 30, 0.25, 0.2, 0.25, 0.1);
		world.playSound(null, target.blockPosition(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1, 0.6f);
		return true;
	}

	/**
	 * Ce membre est-il de chair, et encore là ? Un joueur : pas une âme en armure, pas un membre déjà
	 * perdu (ou remplacé par un automail), et seulement si le serveur le permet. Un mob : de la chair,
	 * d'une silhouette humaine.
	 */
	public static boolean severable(LivingEntity target, BodyPart part) {
		if (!part.limb()) {
			return false;
		}
		if (target instanceof Player player) {
			GateState gate = FmabAttachments.GATE.getOrCreate(player);
			return FmabConfig.get().dismemberPlayers() && !gate.soulBound() && !gate.lost(part);
		}
		return target.getType().builtInRegistryHolder().is(FLESH) && !severed(target).contains(part);
	}

	/** Les membres qu'a perdus ce mob. */
	public static Set<BodyPart> severed(LivingEntity entity) {
		Set<BodyPart> severed = FmabAttachments.SEVERED.get(entity);
		return severed == null ? Set.of() : severed;
	}

	/** Un bras en moins lâche ce qu'il tenait et frappe moins fort ; une jambe en moins ralentit. */
	private static void hobble(ServerLevel world, LivingEntity target, Set<BodyPart> severed, BodyPart part) {
		if (part.arm()) {
			boolean right = part == BodyPart.RIGHT_ARM;
			boolean mainRight = !(target instanceof Mob mob) || mob.getMainArm() == HumanoidArm.RIGHT;
			InteractionHand hand = right == mainRight ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
			ItemStack held = target.getItemInHand(hand);
			if (!held.isEmpty()) {
				target.spawnAtLocation(world, held.copy());
				target.setItemInHand(hand, ItemStack.EMPTY);
			}
			if (target instanceof Mob mob) {
				mob.setCanPickUpLoot(false);
			}
			long arms = severed.stream().filter(BodyPart::arm).count();
			Modifiers.set(target, Attributes.ATTACK_DAMAGE, Fmab.id("severed_arms"), ARM_DAMAGE * arms,
					AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		} else {
			long legs = severed.stream().filter(BodyPart::leg).count();
			Modifiers.set(target, Attributes.MOVEMENT_SPEED, Fmab.id("severed_legs"), LEG_SPEED * legs,
					AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		}
	}
}
