package com.ajustor.fmab.transmutation;

import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Item;
import com.ajustor.fmab.alchemy.exchange.ExchangeValue;
import com.ajustor.fmab.alchemy.exchange.Family;
import com.ajustor.fmab.alchemy.exchange.RepairCost;
import com.ajustor.fmab.gate.Automails;
import com.ajustor.fmab.gate.BodyPart;
import com.ajustor.fmab.item.AutomailItem;
import com.ajustor.fmab.item.TransmutedWeaponItem;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.registry.FmabItems;
import com.ajustor.fmab.registry.FmabTags;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Repairable;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;
import com.ajustor.fmab.compat.EntityCompat;

/**
 * Les effets que les combinaisons peuvent déclencher, par identifiant ({@code fmab:wall}...).
 *
 * <p>Chacun suit les trois étapes : la compréhension a été vérifiée avant (glyphes appris), la
 * décomposition prend la matière à l'étage précédent, dans le monde ou dans les objets posés, la
 * recomposition la reforme. La matière déplacée garde sa nature : un mur de terre est fait de la
 * terre creusée.
 */
public final class Effects {
	public enum Result {
		DONE,
		/** Pas assez de matière de l'élément visé. */
		NO_MATERIAL,
		/** Rien à transformer à portée. */
		NO_TARGET
	}

	@FunctionalInterface
	public interface Effect {
		Result apply(EffectContext ctx);
	}

	/** Ce que fait un effet quand l'alchimiste garde la main sur le cercle. */
	public enum Channel {
		/** Rien de plus : l'effet a lieu une fois. */
		ONCE,
		/** L'ouvrage grandit (un mur monte, une pique s'allonge), tant qu'il y a de la matière. */
		GROW,
		/** L'effet se répète (un jet de flammes continu). */
		REPEAT
	}

	private static final Map<String, Channel> CHANNELS = new HashMap<>();

	private static final Map<String, Effect> EFFECTS = new HashMap<>();
	private static final int WALL_HEIGHT = 3;
	private static final int SPIKE_HEIGHT = 3;
	private static final float SPIKE_DAMAGE = 6;
	/** Masse d'une lame de fer : deux lingots. */
	private static final int BLADE_MASS = 18;
	/** Un lingot (9) répare un quart de la durabilité, comme à l'enclume. */
	private static final int INGOT_MASS = 9;
	private static final float FLAME_DAMAGE = 4;
	private static final float BURST_DAMAGE = 7;
	/** Distance à laquelle une pique ou un mur de glace va chercher son eau. */
	private static final int ICE_REACH = 3;
	/** Puissance d'une détonation, avant le savoir (une TNT vaut 4). */
	private static final float BLAST_POWER = 2;
	/** Une lance de pierre demande deux blocs. */
	private static final int LANCE_BLOCKS = 2;
	/** La brume : son rayon de base, et sa durée de base en ticks. */
	private static final float MIST_RADIUS = 2.5f;
	private static final int MIST_TICKS = 20 * 8;
	/**
	 * La lame-bras et la lance de pierre sont des savoirs : sans eux, Fer ou Terre + Recomposer ne
	 * fait que copier un modèle.
	 */
	private static final String ARM_BLADE_KNOWLEDGE = "fmab:metal/arm_blade";
	private static final String STONE_LANCE_KNOWLEDGE = "fmab:earth/stone_lance";
	/** Un charbon cuit huit objets, comme au fourneau. */
	private static final int ITEMS_PER_FUEL = 8;

	static {
		register("fmab:wall", Effects::wall);
		register("fmab:spike", Effects::spike);
		register("fmab:blade", Effects::blade);
		register("fmab:ice_platform", Effects::icePlatform);
		register("fmab:decompose", Effects::decompose);
		register("fmab:repair", Effects::repair);
		register("fmab:flame_jet", ctx -> flames(ctx, 0, ctx.damage(FLAME_DAMAGE), 1));
		register("fmab:flame_burst", ctx -> flames(ctx, 1, ctx.damage(BURST_DAMAGE), 2));
		register("fmab:gust", Effects::gust);
		register("fmab:smelt", Effects::smelt);
		register("fmab:stone_lance", Effects::stoneLance);
		register("fmab:arm_blade", Effects::armBlade);
		register("fmab:ice_spike", Effects::iceSpike);
		register("fmab:mist", Effects::mist);
		register("fmab:detonate", Effects::detonate);
		register("fmab:recompose", Recomposition::recompose);
		register("fmab:dismantle", Recomposition::dismantleEffect);
		register("fmab:fell", Works::fell);
		register("fmab:harvest", Works::harvest);
		register("fmab:grow", Works::grow);
		register("fmab:bridge", Works::bridge);
		register("fmab:level", Works::level);
		for (String grows : new String[]{"fmab:wall", "fmab:spike", "fmab:ice_spike"}) {
			CHANNELS.put(grows, Channel.GROW);
		}
		for (String repeats : new String[]{"fmab:flame_jet", "fmab:flame_burst", "fmab:gust"}) {
			CHANNELS.put(repeats, Channel.REPEAT);
		}
	}

	public static Channel channel(String id) {
		return CHANNELS.getOrDefault(id, Channel.ONCE);
	}

	/** Le canal d'une combinaison : celui de son effet codé, ou celui que son effet en données demande. */
	public static Channel channel(com.ajustor.fmab.alchemy.rules.Combination c) {
		if (c.spec().isPresent() && c.spec().get().has("channel")) {
			return Channel.valueOf(c.spec().get().get("channel").getAsString().toUpperCase(java.util.Locale.ROOT));
		}
		return channel(c.effect());
	}

	/** Déclenche l'effet d'une combinaison : décrit en données s'il l'est, sinon l'effet codé de ce nom. */
	public static Result run(com.ajustor.fmab.alchemy.rules.Combination c, EffectContext ctx) {
		return SlowTransmutations.timed(c.id(), ctx.level(), ctx.circle(), ctx.caster(), () -> apply(c, ctx));
	}

	private static Result apply(com.ajustor.fmab.alchemy.rules.Combination c, EffectContext ctx) {
		if (Schematics.aimed(c, ctx.stage().aims())) {
			return Schematics.build(ctx);
		}
		if (c.spec().isPresent()) {
			return DataEffects.apply(ctx, c.spec().get());
		}
		return get(c.effect()).map(e -> e.apply(ctx)).orElse(Result.NO_TARGET);
	}

	private Effects() {
	}

	/** Point d'extension : un autre mod peut brancher ses effets sur la table des combinaisons. */
	public static void register(String id, Effect effect) {
		EFFECTS.put(id, effect);
	}

	public static Optional<Effect> get(String id) {
		return Optional.ofNullable(EFFECTS.get(id));
	}

	/**
	 * Terre + Fixer : un mur se lève devant le cercle, fait de la terre creusée juste devant lui.
	 * Le nœud « Mur épais » lui ajoute des couches.
	 */
	private static Result wall(EffectContext ctx) {
		if (ctx.great()) {
			return greatWall(ctx);
		}
		ServerLevel level = ctx.level();
		Direction d = ctx.horizontalDirection();
		Direction along = d.getClockWise();
		TagKey<Block> earth = FmabTags.elementBlocks("earth");
		int thickness = 1 + (int) ctx.perk("wall_thickness");
		int moved = 0;
		for (int layer = 0; layer < thickness; layer++) {
			BlockPos center = ctx.origin().relative(d, 2 + layer);
			for (int i = -ctx.range(); i <= ctx.range(); i++) {
				BlockPos column = surface(level, center.relative(along, i));
				if (column == null) {
					continue;
				}
				// La terre vient de devant le mur : derrière sa dernière couche.
				List<BlockPos> quarry = new ArrayList<>();
				for (int k = 1; k <= ctx.grown(WALL_HEIGHT); k++) {
					quarry.add(column.relative(d, thickness - layer).below(k));
				}
				moved += raise(ctx, quarry, column, Direction.UP, earth, ctx.grown(WALL_HEIGHT), 0);
			}
		}
		return moved > 0 ? Result.DONE : Result.NO_MATERIAL;
	}

	/**
	 * Le mur d'un cercle géant : il se lève tout autour, sur le tour du cercle, en passant par les
	 * relais. La terre vient de juste dehors ; le nœud « Mur épais » l'épaissit vers l'extérieur.
	 */
	private static Result greatWall(EffectContext ctx) {
		ServerLevel level = ctx.level();
		TagKey<Block> earth = FmabTags.elementBlocks("earth");
		int thickness = 1 + (int) ctx.perk("wall_thickness");
		int moved = 0;
		for (int layer = 0; layer < thickness; layer++) {
			double radius = ctx.ring().radius() + layer;
			for (BlockPos at : GreatCircle.circumference(ctx.circle(), radius)) {
				BlockPos column = surface(level, at);
				if (column == null) {
					continue;
				}
				// La terre vient de dehors, juste derrière la dernière couche.
				BlockPos outside = outward(ctx.circle(), column, thickness - layer);
				List<BlockPos> quarry = new ArrayList<>();
				for (int k = 1; k <= ctx.grown(WALL_HEIGHT); k++) {
					quarry.add(outside.below(k));
				}
				moved += raise(ctx, quarry, column, Direction.UP, earth, ctx.grown(WALL_HEIGHT), 0);
			}
		}
		return moved > 0 ? Result.DONE : Result.NO_MATERIAL;
	}

	/** Le point à {@code steps} blocs de {@code p}, en s'éloignant du centre. */
	private static BlockPos outward(BlockPos center, BlockPos p, int steps) {
		double dx = p.getX() - center.getX(), dz = p.getZ() - center.getZ();
		double len = Math.max(1e-6, Math.sqrt(dx * dx + dz * dz));
		return p.offset((int) Math.round(dx / len * steps), 0, (int) Math.round(dz / len * steps));
	}

	/**
	 * Les créatures de la zone d'un cercle géant que l'effet n'épargne pas, les plus proches du centre
	 * d'abord, au plus {@code max}.
	 */
	static List<LivingEntity> prey(EffectContext ctx, int max) {
		BlockPos o = ctx.origin();
		List<LivingEntity> prey = new ArrayList<>(ctx.level().getEntitiesOfClass(LivingEntity.class,
				new AABB(o).inflate(ctx.reach(), ctx.range() + 4, ctx.reach()),
				e -> e.isAlive() && !ctx.spares(e) && ctx.within(e.blockPosition())));
		prey.sort(Comparator.comparingDouble(e -> e.distanceToSqr(Vec3.atCenterOf(o))));
		return prey.subList(0, Math.min(max, prey.size()));
	}

	/** Au plus tant de piques ou de charges dans un cercle géant : une ville, pas un pays. */
	private static final int GREAT_TARGETS = 24;

	/**
	 * Terre + Projeter : une pique jaillit à portée, dans la direction du cercle. La pierre vient
	 * de l'étage précédent s'il en a décomposé, sinon du sol tout autour de sa base. Sur un mur ou
	 * un plafond, la pique sort droit de la surface, faite de la pierre qui entoure le support.
	 */
	private static Result spike(EffectContext ctx) {
		ServerLevel level = ctx.level();
		TagKey<Block> earth = FmabTags.elementBlocks("earth");
		CircleFrame frame = ctx.frame();
		if (!frame.onFloor()) {
			BlockPos support = ctx.support();
			// Les huit blocs qui entourent le support, dans le plan de la surface.
			List<BlockPos> quarry = new ArrayList<>();
			for (int a = -1; a <= 1; a++) {
				for (int b = -1; b <= 1; b++) {
					if (a != 0 || b != 0) {
						quarry.add(support.relative(frame.pageRight(), a).relative(frame.pageUp(), b));
					}
				}
			}
			int raised = raise(ctx, quarry, ctx.circle().relative(frame.normal()), frame.normal(), earth,
					ctx.grown(SPIKE_HEIGHT), ctx.damage(SPIKE_DAMAGE));
			return raised > 0 ? Result.DONE : Result.NO_MATERIAL;
		}
		if (ctx.great()) {
			// Un cercle géant : une pique sous chaque créature de la zone qu'il n'épargne pas.
			List<LivingEntity> prey = prey(ctx, GREAT_TARGETS);
			if (prey.isEmpty()) {
				return Result.NO_TARGET;
			}
			int raised = 0;
			for (LivingEntity target : prey) {
				BlockPos under = surface(level, target.blockPosition());
				if (under != null) {
					List<BlockPos> around = new ArrayList<>();
					for (Direction s : Direction.Plane.HORIZONTAL) {
						around.add(under.relative(s).below());
					}
					raised += raise(ctx, around, under, Direction.UP, earth, ctx.grown(SPIKE_HEIGHT), ctx.damage(SPIKE_DAMAGE));
				}
			}
			return raised > 0 ? Result.DONE : Result.NO_MATERIAL;
		}
		BlockPos column = surface(level, ctx.origin().relative(ctx.direction(), ctx.range()));
		if (column == null) {
			return Result.NO_TARGET;
		}
		List<BlockPos> quarry = new ArrayList<>();
		// Plus la pique s'allonge, plus elle va chercher sa pierre profond.
		for (int depth = 1; depth <= 1 + ctx.growth() / 3; depth++) {
			for (Direction side : Direction.Plane.HORIZONTAL) {
				quarry.add(column.relative(side).below(depth));
				quarry.add(column.relative(side).relative(side.getClockWise()).below(depth));
			}
		}
		int raised = raise(ctx, quarry, column, Direction.UP, earth, ctx.grown(SPIKE_HEIGHT), ctx.damage(SPIKE_DAMAGE));
		// Les glyphes de cibles : une pique de plus sous chacune des créatures les plus proches.
		if (ctx.stage().targets() > 0) {
			List<LivingEntity> prey = level.getEntitiesOfClass(LivingEntity.class,
					new AABB(ctx.origin()).inflate(ctx.range() * 2.0), e -> e.isAlive() && !ctx.spares(e));
			prey.sort(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(Vec3.atCenterOf(ctx.origin()))));
			for (LivingEntity target : prey.subList(0, Math.min(ctx.stage().targets(), prey.size()))) {
				BlockPos under = surface(level, target.blockPosition());
				if (under != null) {
					List<BlockPos> around = new ArrayList<>();
					for (Direction s : Direction.Plane.HORIZONTAL) {
						around.add(under.relative(s).below());
					}
					raised += raise(ctx, around, under, Direction.UP, earth, ctx.grown(SPIKE_HEIGHT), ctx.damage(SPIKE_DAMAGE));
				}
			}
		}
		return raised > 0 ? Result.DONE : Result.NO_MATERIAL;
	}

	/**
	 * Les cases que couvre un effet dirigé, selon la forme de l'étage : en ligne (large de
	 * {@code 2 × halfWidth + 1}), en cône qui s'évase d'un bloc tous les deux, ou tout autour du cercle.
	 */
	static List<BlockPos> area(EffectContext ctx, int halfWidth) {
		BlockPos o = ctx.origin();
		int range = ctx.range();
		List<BlockPos> out = new ArrayList<>();
		// Un cercle géant couvre toute sa zone, quelle que soit la forme de l'étage.
		if (ctx.great() || ctx.stage().shape().equals("circle")) {
			range = ctx.reach();
			for (int dx = -range; dx <= range; dx++) {
				for (int dz = -range; dz <= range; dz++) {
					double r = Math.sqrt(dx * dx + dz * dz);
					if (r >= 1 && r <= range + 0.5) {
						out.add(o.offset(dx, 0, dz));
					}
				}
			}
			return out;
		}
		Direction d = ctx.direction();
		Direction side = d.getAxis().isHorizontal() ? d.getClockWise() : ctx.frame().pageRight();
		boolean cone = ctx.stage().shape().equals("cone");
		for (int i = 1; i <= range; i++) {
			int half = cone ? halfWidth + i / 2 : halfWidth;
			for (int w = -half; w <= half; w++) {
				out.add(o.relative(d, i).relative(side, w));
			}
		}
		return out;
	}

	/**
	 * Fer + Projeter : une lame de fer, forgée avec le fer posé sur le cercle ou porté. L'alchimie
	 * l'affûte et la renforce : elle vaut mieux qu'une épée de forge.
	 */
	private static Result blade(EffectContext ctx) {
		MaterialPool pool = MaterialPool.collect(ctx, "iron", Family.METAL);
		if (!pool.consume(BLADE_MASS)) {
			return Result.NO_MATERIAL;
		}
		ItemStack sword = new ItemStack(Items.IRON_SWORD);
		var enchantments = ctx.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
		sword.enchant(enchantments.getOrThrow(Enchantments.SHARPNESS), 1);
		sword.enchant(enchantments.getOrThrow(Enchantments.UNBREAKING), 1);
		sword.set(DataComponents.CUSTOM_NAME, Component.translatable("item.fmab.transmuted_blade"));
		if (ctx.stage().infused("fire")) {
			sword.enchant(ctx.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
					.getOrThrow(Enchantments.FIRE_ASPECT), 1);
		}
		drop(ctx, sword);
		return Result.DONE;
	}

	/** Eau + Fixer : l'eau autour du cercle se fige en glace. */
	private static Result icePlatform(EffectContext ctx) {
		ServerLevel level = ctx.level();
		BlockPos origin = ctx.origin();
		int r = ctx.reach() + 1;
		int frozen = 0;
		for (BlockPos p : BlockPos.betweenClosed(origin.offset(-r, -2, -r), origin.offset(r, 0, r))) {
			double dx = p.getX() - origin.getX(), dz = p.getZ() - origin.getZ();
			if (dx * dx + dz * dz > r * r + 0.5) {
				continue;
			}
			BlockState state = level.getBlockState(p);
			if (state.is(Blocks.WATER) && state.getFluidState().isSourceOfType(Fluids.WATER)
					&& !level.getBlockState(p.above()).getFluidState().is(Fluids.WATER)) {
				level.setBlockAndUpdate(p, Blocks.ICE.defaultBlockState());
				frozen++;
			}
		}
		return frozen > 0 ? Result.DONE : Result.NO_TARGET;
	}

	/**
	 * Terre + Décomposer : la terre sous le cercle, support compris, se brise en ressources. Elles passent à
	 * l'étage suivant, ou retombent sur le cercle. Avec une flèche de direction, ou tracé sur un mur ou
	 * un plafond, le cercle creuse un tunnel ({@link Works#tunnel}).
	 */
	private static Result decompose(EffectContext ctx) {
		// Les objets de pierre posés sur le cercle se défont aussi : on en comprend la structure.
		int dismantled = Recomposition.dismantle(ctx);
		if (!ctx.stage().aimsBlocks()) {
			return dismantled > 0 ? Result.DONE : Result.NO_TARGET;
		}
		if (ctx.stage().hasDirection() || !ctx.frame().onFloor()) {
			// Une flèche, ou un cercle sur un mur : un tunnel plutôt qu'un puits.
			Result bored = Works.tunnel(ctx);
			return dismantled > 0 ? Result.DONE : bored;
		}
		if (ctx.great()) {
			int dug = moat(ctx);
			return dug + dismantled > 0 ? Result.DONE : Result.NO_TARGET;
		}
		ServerLevel level = ctx.level();
		TagKey<Block> earth = FmabTags.elementBlocks("earth");
		BlockPos center = ctx.origin().below();
		int r = ctx.range();
		int broken = 0;
		// Le support aussi se brise, et le cercle tracé dessus avec lui.
		for (BlockPos p : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, 0, r))) {
			BlockState state = level.getBlockState(p);
			if (state.is(earth) && !state.hasBlockEntity() && state.getDestroySpeed(level, p) >= 0) {
				BlockPos at = p.immutable();
				ctx.flow().addAll(Block.getDrops(state, level, at, null));
				level.destroyBlock(at, false, ctx.caster());
				broken++;
			}
		}
		return broken + dismantled > 0 ? Result.DONE : Result.NO_TARGET;
	}

	/**
	 * Le puits d'un cercle géant serait un gouffre : il creuse plutôt une douve sur son tour, aussi
	 * profonde que le cercle porte. La terre passe à l'étage suivant, comme celle d'un puits.
	 */
	private static int moat(EffectContext ctx) {
		ServerLevel level = ctx.level();
		TagKey<Block> earth = FmabTags.elementBlocks("earth");
		int broken = 0;
		for (BlockPos at : GreatCircle.circumference(ctx.circle(), ctx.ring().radius())) {
			BlockPos top = surface(level, at);
			if (top == null) {
				continue;
			}
			for (int k = 1; k <= ctx.range(); k++) {
				BlockPos p = top.below(k);
				BlockState state = level.getBlockState(p);
				if (state.is(earth) && !state.hasBlockEntity() && state.getDestroySpeed(level, p) >= 0) {
					ctx.flow().addAll(Block.getDrops(state, level, p, null));
					level.destroyBlock(p, false, ctx.caster());
					broken++;
				}
			}
		}
		return broken;
	}

	/**
	 * Élément + Réparer : ce qui est posé sur le cercle et se répare avec une matière de cet élément
	 * (le fer pour le fer, les planches pour le bois, le diamant pour le carbone, le cuir pour la
	 * fibre…) retrouve sa durabilité, payée en matière du même élément et de la même famille. Une âme
	 * scellée dans une armure, debout sur le cercle, est réparée de même.
	 */
	private static Result repair(EffectContext ctx) {
		if (!ctx.stage().aimsItems()) {
			return Result.NO_TARGET;
		}
		ServerLevel level = ctx.level();
		String element = ctx.stage().combination().elements().iterator().next();
		TagKey<Item> materials = FmabTags.elementItems(element);
		List<ItemStack> damaged = new ArrayList<>();
		for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, ctx.onCircle())) {
			damaged.add(entity.getItem());
		}
		// Une âme scellée dans une armure, debout sur le cercle : on la répare comme Ed répare Al.
		for (ServerPlayer soul : level.getEntitiesOfClass(ServerPlayer.class, ctx.onCircle().expandTowards(0, 1, 0),
				p -> FmabAttachments.GATE.getOrCreate(p).soulBound())) {
			for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
					EquipmentSlot.FEET}) {
				damaged.add(soul.getItemBySlot(slot));
			}
		}
		// Les automails de qui se tient sur le cercle, même hors d'usage : Ed n'attend pas Winry.
		List<Runnable> refit = new ArrayList<>();
		for (ServerPlayer wearer : level.getEntitiesOfClass(ServerPlayer.class, ctx.onCircle().expandTowards(0, 1, 0))) {
			for (BodyPart limb : Automails.LIMBS) {
				ItemStack piece = FmabAttachments.AUTOMAIL.getOrCreate(wearer).get(limb).copy();
				if (piece.getItem() instanceof AutomailItem && piece.isDamaged()) {
					damaged.add(piece);
					refit.add(() -> FmabAttachments.AUTOMAIL.set(wearer,
							FmabAttachments.AUTOMAIL.getOrCreate(wearer).with(limb, piece)));
				}
			}
		}
		boolean target = false;
		boolean repaired = false;
		Map<Family, MaterialPool> pools = new HashMap<>();
		for (ItemStack stack : damaged) {
			Optional<ExchangeValue> unit = stack.isDamaged() ? repairUnit(level, stack, materials) : Optional.empty();
			if (unit.isEmpty()) {
				continue;
			}
			target = true;
			MaterialPool pool = pools.computeIfAbsent(unit.get().family(),
					family -> MaterialPool.collect(ctx, element, family));
			int max = stack.getMaxDamage();
			int mass = unit.get().mass();
			int used = Math.min(RepairCost.massFor(stack.getDamageValue(), max, mass), pool.available());
			if (used <= 0 || !pool.consume(used)) {
				continue;
			}
			stack.setDamageValue(Math.max(0, stack.getDamageValue() - RepairCost.restored(used, max, mass)));
			repaired = true;
		}
		refit.forEach(Runnable::run);
		return repaired ? Result.DONE : target ? Result.NO_MATERIAL : Result.NO_TARGET;
	}

	/**
	 * La matière de cet élément qui répare cet objet (son composant {@code repairable}, comme à
	 * l'enclume), et sa valeur d'échange : la plus légère, si plusieurs conviennent.
	 */
	private static Optional<ExchangeValue> repairUnit(ServerLevel level, ItemStack stack, TagKey<Item> element) {
		if (stack.getItem() instanceof AutomailItem) {
			// L'automail est d'acier : le fer le répare, comme chez Winry.
			ItemStack iron = new ItemStack(Items.IRON_INGOT);
			return iron.is(element) ? MaterialPool.valueOf(level, iron) : Optional.empty();
		}
		Repairable repairable = stack.get(DataComponents.REPAIRABLE);
		if (repairable == null) {
			return Optional.empty();
		}
		return repairable.items().stream()
				.map(holder -> new ItemStack(holder.value()))
				.filter(unit -> unit.is(element))
				.map(unit -> MaterialPool.valueOf(level, unit))
				.flatMap(Optional::stream)
				.min(java.util.Comparator.comparingInt(ExchangeValue::mass));
	}

	/**
	 * Feu + Projeter (jet) et Feu + Air + Projeter (combustion amplifiée) : une traînée de flammes
	 * qui brûle ce qu'elle touche. Le feu ne naît pas de rien : il consomme du combustible.
	 *
	 * @param halfWidth 0 pour un jet d'un bloc de large, 1 pour un cône de trois
	 */
	private static Result flames(EffectContext ctx, int halfWidth, float damage, int fuel) {
		MaterialPool pool = MaterialPool.collect(ctx, "fire", null);
		if (!pool.consume(fuel)) {
			return Result.NO_MATERIAL;
		}
		ServerLevel level = ctx.level();
		// Un cercle géant ne met pas le feu à toute une ville : un anneau de flammes court sur son tour.
		List<BlockPos> cells = ctx.great() ? GreatCircle.circumference(ctx.circle(), ctx.ring().radius())
				: area(ctx, halfWidth);
		if (ctx.great() && !pool.consume(fuel * cells.size() / GREAT_FLAMES_PER_FUEL)) {
			return Result.NO_MATERIAL;
		}
		for (BlockPos cell : cells) {
			int i = ctx.great() ? Integer.MAX_VALUE : (int) Math.round(Math.sqrt(cell.distSqr(ctx.origin())));
			BlockPos p = surface(level, cell);
			if (p == null) {
				continue;
			}
			level.sendParticles(ParticleTypes.FLAME, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5,
					6, 0.3, 0.3, 0.3, 0.02);
			if (level.getBlockState(p).isAir() && i > 1) {
				level.setBlockAndUpdate(p, BaseFireBlock.getState(level, p));
			}
			for (Entity e : level.getEntities((Entity) null, new AABB(p).expandTowards(0, 1, 0), Entity::isAlive)) {
				if (!ctx.spares(e) && e instanceof LivingEntity living) {
					living.hurtServer(level, ctx.fire(), damage);
					living.igniteForSeconds(ctx.lasting(4));
					ctx.afflict(living);
				}
			}
		}
		return Result.DONE;
	}

	/** Un combustible de plus tous les tant de blocs de l'anneau de flammes d'un cercle géant. */
	private static final int GREAT_FLAMES_PER_FUEL = 16;

	/** Air + Projeter : une rafale qui repousse tout dans la direction du cercle et éteint les feux. */
	private static Result gust(EffectContext ctx) {
		ServerLevel level = ctx.level();
		Direction d = ctx.direction();
		BlockPos start = ctx.origin();
		BlockPos end = start.relative(d, ctx.range());
		// Un cercle géant souffle depuis son centre, sur toute sa zone.
		String shape = ctx.great() ? "circle" : ctx.stage().shape();
		AABB area = shape.equals("circle")
				? new AABB(start).inflate(ctx.reach(), 1.5, ctx.reach())
				: new AABB(Vec3.atCenterOf(start), Vec3.atCenterOf(end))
						.inflate(shape.equals("cone") ? 1.5 + ctx.range() / 2.0 : 1.5, 1.5,
								shape.equals("cone") ? 1.5 + ctx.range() / 2.0 : 1.5);
		int pushed = 0;
		for (Entity e : level.getEntities((Entity) null, area, Entity::isAlive)) {
			if (e == ctx.caster() || ctx.spares(e) || ctx.great() && !ctx.within(e.blockPosition())) {
				continue;
			}
			if (shape.equals("circle")) {
				// Tout autour : on repousse en s'éloignant du cercle.
				Vec3 away = e.position().subtract(Vec3.atCenterOf(start)).multiply(1, 0, 1).normalize();
				e.push(away.x * 1.6, 0.4, away.z * 1.6);
			} else {
				e.push(d.getStepX() * 1.6, 0.4, d.getStepZ() * 1.6);
			}
			EntityCompat.syncVelocity(e);
			if (e instanceof LivingEntity living) {
				ctx.afflict(living);
			}
			pushed++;
		}
		for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(area.minX, area.minY, area.minZ),
				BlockPos.containing(area.maxX, area.maxY, area.maxZ))) {
			if (level.getBlockState(p).is(Blocks.FIRE)) {
				level.removeBlock(p, false);
			}
		}
		level.sendParticles(ParticleTypes.CLOUD, start.getX() + 0.5 + d.getStepX(), start.getY() + 0.8,
				start.getZ() + 0.5 + d.getStepZ(), 20, d.getStepX() * 0.5, 0.2, d.getStepZ() * 0.5, 0.3);
		return pushed > 0 ? Result.DONE : Result.NO_TARGET;
	}

	/** Feu + Décomposer : les objets posés sur le cercle fondent comme au fourneau. */
	private static Result smelt(EffectContext ctx) {
		ServerLevel level = ctx.level();
		List<ItemStack> sources = new ArrayList<>(ctx.flow());
		for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, ctx.onCircle())) {
			sources.add(entity.getItem());
		}
		int smeltable = 0;
		for (ItemStack stack : sources) {
			if (cooked(level, stack).isPresent()) {
				smeltable += stack.getCount();
			}
		}
		if (smeltable == 0) {
			return Result.NO_TARGET;
		}
		MaterialPool fuel = MaterialPool.collect(ctx, "fire", null);
		int batches = Math.min(fuel.available(), (smeltable + ITEMS_PER_FUEL - 1) / ITEMS_PER_FUEL);
		if (batches == 0) {
			return Result.NO_MATERIAL;
		}
		fuel.consume(batches);
		int budget = batches * ITEMS_PER_FUEL;
		List<ItemStack> results = new ArrayList<>();
		for (ItemStack stack : sources) {
			Optional<ItemStack> result = cooked(level, stack);
			if (result.isEmpty() || budget == 0) {
				continue;
			}
			int count = Math.min(budget, stack.getCount());
			budget -= count;
			stack.shrink(count);
			results.add(result.get().copyWithCount(result.get().getCount() * count));
		}
		ctx.flow().removeIf(ItemStack::isEmpty);
		ctx.flow().addAll(results);
		return Result.DONE;
	}

	/**
	 * L'arme n'est pas encore dans le savoir du joueur : on nomme ce qui lui manque et comment l'avoir
	 * (la maîtrise de l'école, ou le combat d'entraînement contre Izumi), plutôt que de le laisser
	 * chercher un modèle à copier.
	 */
	private static void lacking(EffectContext ctx, String school, String node) {
		ctx.caster().sendSystemMessage(Component.translatable("transmutation.fmab.weapon.locked",
				Component.translatable("knowledge.fmab." + school + "." + node),
				Component.translatable("knowledge.fmab.school." + school), WEAPON_MASTERY));
	}

	/** La maîtrise de l'école qui ouvre la lance de pierre et la lame-bras (voir leurs nœuds de savoir). */
	private static final int WEAPON_MASTERY = 45;

	/**
	 * Terre + Recomposer : une lance tirée du sol, faite de deux blocs de terre ou de pierre. Elle se
	 * défait au bout d'une minute et rend ces deux blocs.
	 */
	private static Result stoneLance(EffectContext ctx) {
		Optional<Result> copied = Recomposition.copy(ctx);
		if (copied.isPresent()) {
			return copied.get();
		}
		if (!ctx.knowledge().has(STONE_LANCE_KNOWLEDGE)) {
			lacking(ctx, "earth", "stone_lance");
			return Result.NO_TARGET;
		}
		ServerLevel level = ctx.level();
		TagKey<Block> earth = FmabTags.elementBlocks("earth");
		List<BlockState> taken = new ArrayList<>();
		while (taken.size() < LANCE_BLOCKS) {
			BlockState fromFlow = fromFlow(ctx, earth);
			if (fromFlow == null) {
				break;
			}
			if (!taken.isEmpty() && !fromFlow.is(taken.getFirst().getBlock())) {
				// Une autre sorte de terre : elle retourne d'où elle vient.
				ctx.flow().add(new ItemStack(fromFlow.getBlock()));
				break;
			}
			taken.add(fromFlow);
		}
		List<BlockPos> dug = new ArrayList<>();
		BlockPos below = ctx.origin().below();
		for (Direction side : Direction.Plane.HORIZONTAL) {
			// Les blocs creusés comptent déjà dans « taken » : ne pas les compter deux fois.
			if (taken.size() >= LANCE_BLOCKS) {
				break;
			}
			BlockPos p = below.relative(side);
			BlockState state = level.getBlockState(p);
			// La lance rend en se défaisant les blocs qu'elle a pris : tous de la même sorte, sans quoi
			// elle changerait de la terre en pierre (ou en deepslate).
			boolean same = taken.isEmpty() || state.is(taken.getFirst().getBlock());
			if (state.is(earth) && !state.hasBlockEntity() && same) {
				dug.add(p);
				taken.add(state);
			}
		}
		if (taken.size() < LANCE_BLOCKS) {
			// Rien n'est consommé : ce qui venait de l'étage précédent y retourne.
			for (int i = 0; i < taken.size() - dug.size(); i++) {
				ctx.flow().add(new ItemStack(taken.get(i).getBlock()));
			}
			return Result.NO_MATERIAL;
		}
		dug.forEach(p -> level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState()));
		ItemStack remains = new ItemStack(taken.getFirst().getBlock(), LANCE_BLOCKS);
		give(ctx, TransmutedWeaponItem.create(FmabItems.STONE_LANCE, level, remains));
		return Result.DONE;
	}

	/**
	 * Fer + Recomposer : une lame-bras, d'un lingot de fer, qu'elle rend en se défaisant. Qui porte un
	 * bras d'automail le transmute lui-même : une lame sort de l'avant-bras, ou y rentre si elle y est
	 * déjà.
	 */
	private static Result armBlade(EffectContext ctx) {
		// Un modèle posé sur le cercle : on le copie au lieu de forger la lame.
		Optional<Result> copied = Recomposition.copy(ctx);
		if (copied.isPresent()) {
			return copied.get();
		}
		if (!ctx.knowledge().has(ARM_BLADE_KNOWLEDGE)) {
			lacking(ctx, "metal", "arm_blade");
			return Result.NO_TARGET;
		}
		if (Automails.transmuteArm(ctx.caster())) {
			return Result.DONE;
		}
		MaterialPool pool = MaterialPool.collect(ctx, "iron", Family.METAL);
		if (!pool.consume(INGOT_MASS)) {
			return Result.NO_MATERIAL;
		}
		ItemStack blade = TransmutedWeaponItem.create(FmabItems.ARM_BLADE, ctx.level(), new ItemStack(Items.IRON_INGOT));
		if (ctx.stage().infused("fire")) {
			blade.enchant(ctx.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
					.getOrThrow(Enchantments.FIRE_ASPECT), 1);
		}
		give(ctx, blade);
		return Result.DONE;
	}

	/** Une arme transmutée va droit dans la main de l'alchimiste, ou à ses pieds. */
	private static void give(EffectContext ctx, ItemStack stack) {
		if (!ctx.caster().getInventory().add(stack)) {
			drop(ctx, stack);
		}
	}

	/** L'eau se fige : glace tassée, qui ne fond pas. */
	private static BlockState frozen(BlockState state) {
		return Blocks.PACKED_ICE.defaultBlockState();
	}

	/** L'eau, la glace et la neige à portée d'un point, les plus proches d'abord. */
	private static List<BlockPos> waterAround(ServerLevel level, BlockPos center, int r) {
		TagKey<Block> water = FmabTags.elementBlocks("water");
		List<BlockPos> out = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(center.offset(-r, -2, -r), center.offset(r, 1, r))) {
			BlockState state = level.getBlockState(p);
			if (state.is(water) && (!state.is(Blocks.WATER) || state.getFluidState().isSource())) {
				out.add(p.immutable());
			}
		}
		out.sort(Comparator.comparingDouble(p -> p.distSqr(center)));
		return out;
	}

	/**
	 * Eau + Projeter : une pique de glace jaillit à portée, faite de l'eau, de la glace ou de la
	 * neige qui l'entoure. Ce qu'elle touche est ralenti.
	 */
	private static Result iceSpike(EffectContext ctx) {
		ServerLevel level = ctx.level();
		if (ctx.great()) {
			// Un cercle géant : une pique de glace sous chaque créature de la zone, de l'eau qui l'entoure.
			List<LivingEntity> prey = prey(ctx, GREAT_TARGETS);
			int raised = 0;
			for (LivingEntity target : prey) {
				BlockPos under = surface(level, target.blockPosition());
				if (under != null && raise(ctx, waterAround(level, under, ICE_REACH), under, Direction.UP,
						FmabTags.elementBlocks("water"), ctx.grown(SPIKE_HEIGHT), ctx.damage(SPIKE_DAMAGE),
						Effects::frozen) > 0) {
					target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 100, 2));
					raised++;
				}
			}
			return prey.isEmpty() ? Result.NO_TARGET : raised > 0 ? Result.DONE : Result.NO_MATERIAL;
		}
		BlockPos column = surface(level, ctx.origin().relative(ctx.horizontalDirection(), ctx.range()));
		if (column == null) {
			return Result.NO_TARGET;
		}
		int raised = raise(ctx, waterAround(level, column, ICE_REACH), column, Direction.UP,
				FmabTags.elementBlocks("water"), ctx.grown(SPIKE_HEIGHT), ctx.damage(SPIKE_DAMAGE), Effects::frozen);
		if (raised > 0) {
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(column).inflate(1.5))) {
				if (e != ctx.caster()) {
					e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 100, 2));
				}
			}
		}
		return raised > 0 ? Result.DONE : Result.NO_MATERIAL;
	}

	/**
	 * Eau + Air + Fixer : une brume épaisse se lève devant le cercle et aveugle ceux qu'elle
	 * enveloppe. Plus le cercle porte loin, plus elle est large et longue.
	 */
	private static Result mist(EffectContext ctx) {
		ServerLevel level = ctx.level();
		// Un cercle géant noie toute sa zone dans la brume, depuis son centre.
		BlockPos at = ctx.great() ? ctx.circle() : ctx.origin().relative(ctx.horizontalDirection(), ctx.range() + 2);
		AreaEffectCloud cloud = new AreaEffectCloud(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		cloud.setRadius(ctx.great() ? (float) ctx.ring().radius() : MIST_RADIUS + ctx.range());
		cloud.setDuration(ctx.lasting(MIST_TICKS + 40 * ctx.range()));
		cloud.setWaitTime(0);
		cloud.setRadiusPerTick(0);
		cloud.setCustomParticle(ParticleTypes.CLOUD);
		cloud.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 60));
		if (ctx.caster() != null) {
			cloud.setOwner(ctx.caster());
		}
		level.addFreshEntity(cloud);
		return Result.DONE;
	}

	/**
	 * Feu + Air + Décomposer : la matière visée devient explosif et saute. Le bloc qui explose
	 * disparaît : c'est lui qui a été transmuté. Les dégâts aux blocs suivent la règle mobGriefing.
	 */
	private static Result detonate(EffectContext ctx) {
		ServerLevel level = ctx.level();
		if (ctx.great()) {
			return greatDetonation(ctx);
		}
		BlockPos target = surface(level, ctx.origin().relative(ctx.horizontalDirection(), ctx.range()));
		if (target == null) {
			return Result.NO_TARGET;
		}
		BlockPos charge = target.below();
		BlockState state = level.getBlockState(charge);
		if (state.isAir() || state.hasBlockEntity() || state.getDestroySpeed(level, charge) < 0) {
			return Result.NO_MATERIAL;
		}
		// L'explosif se fait avec du soufre : une pincée par détonation.
		if (!takeOne(ctx, FmabTags.elementItems("sulfur"))) {
			return Result.NO_MATERIAL;
		}
		level.removeBlock(charge, false);
		float power = ctx.damage(BLAST_POWER + (float) ctx.perk("blast_power"));
		Vec3 c = Vec3.atCenterOf(charge);
		level.explode(ctx.caster(), c.x, c.y, c.z, power, Level.ExplosionInteraction.MOB);
		return Result.DONE;
	}

	/**
	 * Un cercle géant fait sauter le sol sous chaque créature de sa zone qu'il n'épargne pas : une
	 * pincée de soufre par charge, tant qu'il y en a.
	 */
	private static Result greatDetonation(EffectContext ctx) {
		ServerLevel level = ctx.level();
		List<LivingEntity> prey = prey(ctx, GREAT_TARGETS);
		if (prey.isEmpty()) {
			return Result.NO_TARGET;
		}
		float power = ctx.damage(BLAST_POWER + (float) ctx.perk("blast_power"));
		int blasts = 0;
		for (LivingEntity target : prey) {
			BlockPos charge = target.blockPosition().below();
			BlockState state = level.getBlockState(charge);
			if (state.isAir() || state.hasBlockEntity() || state.getDestroySpeed(level, charge) < 0) {
				continue;
			}
			if (!takeOne(ctx, FmabTags.elementItems("sulfur"))) {
				break;
			}
			level.removeBlock(charge, false);
			Vec3 c = Vec3.atCenterOf(charge);
			level.explode(ctx.caster(), c.x, c.y, c.z, power, Level.ExplosionInteraction.MOB);
			blasts++;
		}
		return blasts > 0 ? Result.DONE : Result.NO_MATERIAL;
	}

	/**
	 * Prend un objet de ce tag : dans la matière de l'étage précédent, sur le cercle, puis dans
	 * l'inventaire de l'alchimiste (un gant n'a pas de cercle où poser quoi que ce soit).
	 */
	static boolean takeOne(EffectContext ctx, TagKey<Item> tag) {
		for (ItemStack stack : ctx.flow()) {
			if (stack.is(tag) && !stack.isEmpty()) {
				stack.shrink(1);
				return true;
			}
		}
		for (ItemEntity entity : ctx.level().getEntitiesOfClass(ItemEntity.class, ctx.onCircle())) {
			if (entity.getItem().is(tag)) {
				entity.getItem().shrink(1);
				return true;
			}
		}
		ServerPlayer caster = ctx.caster();
		if (caster == null) {
			return false;
		}
		if (caster.isCreative()) {
			return true;
		}
		for (ItemStack stack : caster.getInventory()) {
			if (stack.is(tag) && !stack.isEmpty()) {
				stack.shrink(1);
				return true;
			}
		}
		return false;
	}

	private static Optional<ItemStack> cooked(ServerLevel level, ItemStack stack) {
		if (stack.isEmpty()) {
			return Optional.empty();
		}
		SingleRecipeInput input = new SingleRecipeInput(stack);
		return level.recipeAccess().getRecipeFor(RecipeType.SMELTING, input, level)
				.map(holder -> holder.value().assemble(input))
				.filter(result -> !result.isEmpty());
	}

	/**
	 * Empile jusqu'à {@code maxHeight} blocs de l'élément à partir de {@code column}, dans la
	 * direction {@code up}. Ils viennent d'abord de la matière de l'étage précédent, puis des
	 * positions de {@code quarry}. Les créatures prises dans la colonne sont repoussées au bout et,
	 * si {@code damage} est positif, blessées.
	 *
	 * @return nombre de blocs déplacés
	 */
	private static int raise(EffectContext ctx, List<BlockPos> quarry, BlockPos column, Direction up,
			TagKey<Block> element, int maxHeight, float damage) {
		return raise(ctx, quarry, column, up, element, maxHeight, damage, UnaryOperator.identity());
	}

	/**
	 * Comme {@link #raise(EffectContext, List, BlockPos, Direction, TagKey, int, float)}, mais la
	 * matière est reformée par {@code recompose} : l'eau puisée autour devient de la glace.
	 */
	private static int raise(EffectContext ctx, List<BlockPos> quarry, BlockPos column, Direction up,
			TagKey<Block> element, int maxHeight, float damage, UnaryOperator<BlockState> recompose) {
		ServerLevel level = ctx.level();
		int height = 0;
		int placed = 0;
		Iterator<BlockPos> world = quarry.iterator();
		while (height < maxHeight) {
			BlockPos to = column.relative(up, height);
			if (!level.getBlockState(to).canBeReplaced()) {
				BlockState here = level.getBlockState(to);
				if (ctx.growth() > 0 && (here.is(element) || here.is(BlockTags.ICE))) {
					// L'ouvrage déjà élevé : on monte par-dessus.
					height++;
					continue;
				}
				break;
			}
			BlockState state = fromFlow(ctx, element);
			if (state == null) {
				BlockPos from = null;
				while (world.hasNext() && from == null) {
					BlockPos candidate = world.next();
					BlockState s = level.getBlockState(candidate);
					if (s.is(element) && !s.hasBlockEntity()) {
						from = candidate;
						state = s;
					}
				}
				if (from == null) {
					break;
				}
				level.setBlockAndUpdate(from, Blocks.AIR.defaultBlockState());
			}
			level.setBlockAndUpdate(to, recompose.apply(state));
			height++;
			placed++;
		}
		if (height > 0) {
			AABB space = new AABB(column).expandTowards(up.getStepX() * (height - 1), up.getStepY() * (height - 1),
					up.getStepZ() * (height - 1));
			Vec3 tip = Vec3.atBottomCenterOf(column.relative(up, height));
			for (Entity e : level.getEntities((Entity) null, space, Entity::isAlive)) {
				if (up == Direction.UP) {
					e.setPos(e.getX(), tip.y, e.getZ());
				}
				// L'ouvrage soulève tout le monde, mais ne blesse que ceux que l'alchimiste n'épargne pas.
				if (damage > 0 && e instanceof LivingEntity living && !ctx.spares(living)) {
					living.hurtServer(level, ctx.magic(), damage);
					living.setDeltaMovement(living.getDeltaMovement().add(up.getStepX() * 0.8,
							up == Direction.DOWN ? -0.4 : 0.8, up.getStepZ() * 0.8));
					EntityCompat.syncVelocity(living);
					ctx.afflict(living);
				}
			}
		}
		return placed;
	}

	/** Un bloc de l'élément pris dans la matière qui circule entre étages, ou null. */
	private static BlockState fromFlow(EffectContext ctx, TagKey<Block> element) {
		for (ItemStack stack : ctx.flow()) {
			if (!stack.isEmpty() && stack.getItem() instanceof BlockItem item) {
				BlockState state = item.getBlock().defaultBlockState();
				if (state.is(element)) {
					stack.shrink(1);
					return state;
				}
			}
		}
		return null;
	}

	/**
	 * Première position libre posée sur du solide, en cherchant deux blocs au-dessus et
	 * au-dessous : les effets suivent le relief.
	 */
	private static BlockPos surface(ServerLevel level, BlockPos around) {
		for (int dy = 2; dy >= -2; dy--) {
			BlockPos p = around.above(dy);
			BlockPos below = p.below();
			if (level.getBlockState(p).canBeReplaced()
					&& level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) {
				return p;
			}
		}
		return null;
	}

	static void drop(EffectContext ctx, ItemStack stack) {
		Vec3 c = Vec3.atCenterOf(ctx.circle());
		ItemEntity entity = new ItemEntity(ctx.level(), c.x, c.y, c.z, stack);
		entity.setDeltaMovement(0, 0.2, 0);
		ctx.level().addFreshEntity(entity);
	}
}
