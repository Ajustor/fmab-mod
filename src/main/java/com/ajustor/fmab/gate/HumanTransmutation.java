package com.ajustor.fmab.gate;

import net.minecraft.world.entity.animal.Animal;
import com.ajustor.fmab.block.BasinBlockEntity;
import com.ajustor.fmab.data.GateState;
import com.ajustor.fmab.entity.FailedTransmutationEntity;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.registry.FmabEntities;
import com.ajustor.fmab.registry.FmabItems;
import com.ajustor.fmab.item.PhilosopherStoneItem;
import com.ajustor.fmab.stone.Karma;
import com.ajustor.fmab.stone.LivingStone;
import com.ajustor.fmab.stone.PhilosopherStones;
import com.ajustor.fmab.transmutation.EffectContext;
import com.ajustor.fmab.transmutation.Effects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * La transmutation humaine : le glyphe Humain et Recomposer, sur les ingrédients d'un corps et le
 * sang de l'alchimiste. Elle échoue toujours. Ce qui naît du cercle n'est pas humain, et
 * l'alchimiste est happé vers sa Porte, où la Vérité prend son péage.
 *
 * <p>Sous une armure, un alchimiste qui a déjà vu sa Porte peut y payer d'un membre pour lier l'âme
 * d'un autre (voir {@link SoulOffering}) ; un allié debout dans le cercle, il peut payer d'une âme (la
 * sienne, ou celles de sa Pierre) pour lui rendre ce que la Porte lui a pris (voir {@link SoulGifts}).
 *
 * <p>Une Pierre philosophale en main change la donne : l'alchimiste choisit d'ouvrir sa Porte (et
 * d'y racheter ce qu'il a perdu avec les âmes de la Pierre, voir {@link StoneBargain}), ou de donner
 * une âme de la Pierre à l'être qui naît du cercle (voir {@link StoneChoice}).
 *
 * <p>C'est le seul tabou de la loi d'État, et l'armée ne traque que celui qu'on a vu (voir
 * {@link HumanTaboo}).
 */
public final class HumanTransmutation {
	/**
	 * Un ingrédient du corps humain, à poser sur le cercle.
	 *
	 * @param nameKey clé de traduction de ce qu'il représente (eau, carbone...)
	 */
	public record Ingredient(String nameKey, Predicate<ItemStack> matches, int count) {
		/** Le nom seul de l'élément : « carbone ». */
		public String elementKey() {
			return nameKey.replace(".ingredient.", ".element.");
		}
	}

	/** L'élément d'un corps qu'apporte cet objet, s'il en apporte un. */
	public static java.util.Optional<Ingredient> ingredientOf(ItemStack stack) {
		return INGREDIENTS.stream().filter(i -> i.matches().test(stack)).findFirst();
	}

	/**
	 * Eau, carbone, chaux, phosphore, salpêtre, fer et silicium : de quoi faire un adulte. Chaque
	 * élément se trouve à l'état pur, ou dans ce qui compose un corps : le lait pour l'eau, la chair
	 * pour le carbone, les os pour la chaux, le poisson pour le phosphore, l'oeil et l'oeuf pour
	 * l'azote, le sang pour le fer, les poils et les plumes pour le silicium. Un objet ne sert qu'à un
	 * seul élément.
	 */
	public static final List<Ingredient> INGREDIENTS = List.of(
			new Ingredient("gate.fmab.ingredient.water", s -> s.is(Items.WATER_BUCKET) || s.is(Items.MILK_BUCKET), 1),
			new Ingredient("gate.fmab.ingredient.carbon", s -> s.is(ItemTags.COALS) || s.is(ItemTags.MEAT), 8),
			new Ingredient("gate.fmab.ingredient.lime", s -> s.is(Items.BONE_MEAL) || s.is(Items.BONE), 4),
			new Ingredient("gate.fmab.ingredient.phosphorus", s -> s.is(Items.GLOWSTONE_DUST) || s.is(ItemTags.FISHES), 2),
			new Ingredient("gate.fmab.ingredient.saltpeter", s -> s.is(Items.GUNPOWDER) || s.is(Items.SPIDER_EYE)
					|| s.is(ItemTags.EGGS), 2),
			new Ingredient("gate.fmab.ingredient.iron", s -> s.is(Items.IRON_NUGGET) || s.is(FmabItems.BLOOD_VIAL), 1),
			new Ingredient("gate.fmab.ingredient.silicon", s -> s.is(Items.QUARTZ) || s.is(Items.STRING)
					|| s.is(Items.FEATHER), 1));
	/** Les Portes déjà ouvertes alourdissent le péage, mais pas sans fin. */
	public static final int MAX_OPENINGS_WEIGHT = 3;
	/** L'ambition qu'on porte avant même de tracer : les Portes déjà ouvertes, jusqu'à trois. */
	public static int baseAmbition(GateState gate) {
		return Math.min(gate.openings(), MAX_OPENINGS_WEIGHT);
	}

	/** Ce que coûte au karma une bête sacrifiée pour en faire un corps. */
	private static final int BEAST_KARMA = -5;

	/** Le sang de l'alchimiste : la part qu'il met de lui-même dans le cercle. */
	private static final float BLOOD = 4;
	/** Jusqu'où l'on cherche les ingrédients et les humains visés autour du cercle. */
	private static final double REACH = 2.5;
	/** L'âme que la Pierre donne à l'être créé. */
	private static final int BEING_SOUL = 1;
	/** Ce que coûte à la Pierre un corps qu'on ne lui fournit pas : moins qu'un humain, qui en vaut douze. */
	static final int BODY_SOULS = 10;
	private static final DustParticleOptions STONE_RED = new DustParticleOptions(0xD01020, 1.2f);

	private HumanTransmutation() {
	}

	public static void register() {
		Effects.register("fmab:human_transmutation", HumanTransmutation::apply);
	}

	private static Effects.Result apply(EffectContext ctx) {
		ServerPlayer caster = ctx.caster();
		ServerLevel level = ctx.level();
		BlockPos circle = ctx.circle();
		if (FmabAttachments.GATE.getOrCreate(caster).visit().isPresent()) {
			return Effects.Result.NO_TARGET;
		}
		if (LivingStone.tryRitual(caster, circle)) {
			return Effects.Result.DONE;
		}
		// Une armure sur le cercle, et la Porte déjà vue : on offre un morceau de soi pour y fixer une âme.
		if (SoulOffering.tryRitual(caster, circle)) {
			return Effects.Result.DONE;
		}
		// Un allié dans le cercle, et la Porte déjà vue : on offre une âme pour lui rendre ce qu'il a perdu.
		if (SoulGifts.tryRitual(caster, circle)) {
			return Effects.Result.DONE;
		}
		AABB area = new AABB(circle).inflate(REACH, 1, REACH);
		List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, area, ItemEntity::isAlive);
		if (items.stream().anyMatch(e -> e.getItem().is(FmabItems.CRYSTALLIZED_BLOOD))) {
			// Le sang cristallisé appelle une Pierre : ce n'est pas ce cercle-ci qui la fait.
			caster.sendSystemMessage(Component.translatable("stone.fmab.wrong_circle"));
			return Effects.Result.NO_TARGET;
		}
		if (PhilosopherStones.held(caster).isPresent() || LivingStone.is(caster)) {
			// La Pierre en main, ou dans le corps : l'alchimiste choisit d'ouvrir sa Porte ou de donner une âme à un être.
			StoneChoice.ask(caster, circle);
			return Effects.Result.DONE;
		}
		openGate(caster, level, circle);
		return Effects.Result.DONE;
	}

	/**
	 * La transmutation humaine ordinaire : les ingrédients se consument, l'alchimiste donne son sang,
	 * ce qui naît du cercle n'est pas humain, et la Porte l'appelle.
	 */
	static void openGate(ServerPlayer caster, ServerLevel level, BlockPos circle) {
		// Avant que rien ne se consume et que la Porte ne l'emporte : qui le regarde faire ?
		HumanTaboo.judge(caster, level);
		GateState gate = FmabAttachments.GATE.getOrCreate(caster);
		AABB area = new AABB(circle).inflate(REACH, 1, REACH);
		List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, area, ItemEntity::isAlive);
		List<BasinBlockEntity> basins = basins(level, circle);
		List<ItemStack> held = ingredients(items, basins, caster);
		// Les corps posés (au sol ou dans la bassine) disent l'ambition ; le sac n'en fournit qu'un,
		// au besoin : ce qu'on transporte ne rend pas la Vérité plus cruelle.
		List<ItemStack> placed = new ArrayList<>();
		items.forEach(e -> placed.add(e.getItem()));
		basins.forEach(b -> placed.addAll(b.contents()));
		int sets = Math.max(setsOf(placed), Math.min(1, setsOf(held)));
		boolean beast = false;
		if (sets == 0 && sacrificeBeast(caster, level, area)) {
			// Faute d'ingrédients, une bête du cercle donne son corps : la Vérité le sait.
			sets = 1;
			beast = true;
		} else if (sets == 0) {
			// Dire ce qui manquait : sans quoi, on croirait que la Vérité prend tout au hasard.
			caster.sendSystemMessage(Component.translatable("gate.fmab.missing", missing(held)));
			// La matière posée au sol se perd dans l'échec ; celle du sac et de la bassine reste.
			consume(level, items.stream().map(ItemEntity::getItem).toList(), 0, caster, Vec3.atCenterOf(circle));
		} else {
			consume(level, held, sets, caster, Vec3.atCenterOf(circle));
		}
		settle(items, basins);

		// Les « matériaux humains » : villageois et joueurs debout dans le cercle.
		int humans = level.getEntitiesOfClass(LivingEntity.class, area,
				e -> e != caster && e.isAlive() && (e instanceof AbstractVillager || e instanceof Player)).size();
		boolean severe = sets == 0;
		int ambition = Math.max(0, sets - 1) + 2 * humans + baseAmbition(gate)
				+ (beast ? 1 : 0);

		bleed(caster, level);
		level.sendParticles(ParticleTypes.SQUID_INK, circle.getX() + 0.5, circle.getY() + 0.2, circle.getZ() + 0.5,
				80, 1.5, 0.3, 1.5, 0.05);
		level.playSound(null, circle, SoundEvents.WARDEN_EMERGE, SoundSource.PLAYERS, 1.5f, 0.6f);
		if (!severe) {
			spawnCreature(level, circle);
		}
		caster.sendSystemMessage(Component.translatable(severe ? "gate.fmab.pulled_severe" : "gate.fmab.pulled"));
		// Des bras noirs jaillissent du cercle et agrippent l'alchimiste : la Porte l'appelle.
		GateOfTruth.pullFromCircle(level, circle, caster);
		FmabAttachments.GATE.set(caster, gate.withVisit(new GateState.Visit(
				level.dimension().identifier().toString(), circle, ambition, severe, -GateOfTruth.PULL)));
	}

	/**
	 * Avec la Pierre, l'être qui naît du cercle reçoit une âme : un corps complet d'ingrédients et une
	 * âme de la Pierre, et il vit, sous la forme que l'alchimiste a choisie. Une bête s'attache à
	 * lui. La Porte ne s'ouvre pas ; mais cette âme était celle de quelqu'un.
	 */
	public static void createBeing(ServerPlayer caster, ServerLevel level, BlockPos circle, BeingKind kind) {
		AABB area = new AABB(circle).inflate(REACH, 1, REACH);
		List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, area, ItemEntity::isAlive);
		List<BasinBlockEntity> basins = basins(level, circle);
		List<ItemStack> held = ingredients(items, basins, caster);
		boolean beast = setsOf(held) == 0 && beasts(level, area).findAny().isPresent();
		// Sans corps ni bête, la Pierre en paie un de ses âmes.
		boolean fromSouls = setsOf(held) == 0 && !beast;
		int cost = BEING_SOUL + (fromSouls ? BODY_SOULS : 0);
		if (!PhilosopherStones.held(caster).isPresent() && !LivingStone.is(caster)) {
			caster.sendSystemMessage(Component.translatable("gate.fmab.being.no_stone"));
			return;
		}
		if (stoneSouls(caster) < cost) {
			caster.sendSystemMessage(Component.translatable(fromSouls ? "gate.fmab.being.no_body" : "gate.fmab.being.too_few_souls",
					cost, stoneSouls(caster)));
			return;
		}
		Mob being = kind.type().create(level, EntitySpawnReason.MOB_SUMMONED);
		if (being == null) {
			return;
		}
		HumanTaboo.judge(caster, level);
		if (beast) {
			sacrificeBeast(caster, level, area);
		} else if (!fromSouls) {
			consume(level, held, 1, caster, Vec3.atCenterOf(circle));
		} else {
			caster.sendSystemMessage(Component.translatable("gate.fmab.being.body_from_souls", BODY_SOULS));
		}
		settle(items, basins);
		spendStone(caster, cost);
		bleed(caster, level);
		being.setPos(Vec3.atBottomCenterOf(circle));
		being.setCustomName(Component.translatable("entity.fmab.transmuted_being"));
		being.setPersistenceRequired();
		if (being instanceof TamableAnimal pet) {
			pet.tame(caster);
		} else if (being instanceof AbstractHorse horse) {
			horse.tameWithName(caster);
		}
		level.addFreshEntity(being);
		level.sendParticles(STONE_RED, circle.getX() + 0.5, circle.getY() + 0.5, circle.getZ() + 0.5,
				150, 1.2, 0.8, 1.2, 0);
		level.playSound(null, circle, SoundEvents.ZOMBIE_VILLAGER_CURE, SoundSource.PLAYERS, 1.2f, 0.8f);
		caster.sendSystemMessage(Component.translatable("gate.fmab.being.created"));
	}

	/**
	 * Les âmes que la Pierre peut donner : celle qu'on tient, sinon le corps d'une Pierre vivante, qui
	 * garde la dernière (la sienne).
	 */
	public static int stoneSouls(ServerPlayer caster) {
		return PhilosopherStones.held(caster).map(PhilosopherStoneItem::souls)
				.orElseGet(() -> Math.max(0, LivingStone.souls(caster) - 1));
	}

	/** Puise ces âmes dans la Pierre tenue, sinon dans le corps de la Pierre vivante. */
	private static void spendStone(ServerPlayer caster, int souls) {
		Optional<ItemStack> stone = PhilosopherStones.held(caster);
		if (stone.isPresent()) {
			PhilosopherStones.drain(caster, stone.get(), souls);
		} else {
			LivingStone.spend(caster, souls);
		}
	}

	/** Le sang qu'on donne : jamais jusqu'à la mort, la Porte veut son dû vivant. */
	private static void bleed(ServerPlayer caster, ServerLevel level) {
		caster.hurtServer(level, level.damageSources().magic(), Math.min(BLOOD, caster.getHealth() - 1));
		level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, caster.getX(), caster.getY(1), caster.getZ(), 8,
				0.3, 0.3, 0.3, 0.1);
	}

	/** Les objets posés, une fois servis : vides, ils disparaissent ; entamés, le client le voit. */
	private static void settle(List<ItemEntity> items, List<BasinBlockEntity> basins) {
		for (ItemEntity e : items) {
			if (e.getItem().isEmpty()) {
				e.discard();
			} else {
				e.setItem(e.getItem().copy());
			}
		}
		basins.forEach(BasinBlockEntity::settle);
	}

	/** Les bassines posées dans le cercle. */
	static List<BasinBlockEntity> basins(ServerLevel level, BlockPos circle) {
		List<BasinBlockEntity> out = new ArrayList<>();
		int reach = (int) Math.ceil(REACH);
		for (BlockPos pos : BlockPos.betweenClosed(circle.offset(-reach, -1, -reach), circle.offset(reach, 1, reach))) {
			if (level.getBlockEntity(pos) instanceof BasinBlockEntity basin) {
				out.add(basin);
			}
		}
		return out;
	}

	/** Les bêtes du cercle qui peuvent donner leur corps : pas celles qu'on a apprivoisées. */
	private static java.util.stream.Stream<Animal> beasts(ServerLevel level, AABB area) {
		return level.getEntitiesOfClass(Animal.class, area, a -> a.isAlive()
				&& !(a instanceof TamableAnimal pet && pet.isTame())
				&& !(a instanceof AbstractHorse horse && horse.isTamed())).stream();
	}

	/**
	 * Une bête du cercle se défait pour faire un corps : sa chair, ses os et son sang y passent. Le
	 * karma s'en souvient.
	 *
	 * @return faux s'il n'y avait pas de bête
	 */
	private static boolean sacrificeBeast(ServerPlayer caster, ServerLevel level, AABB area) {
		Optional<Animal> beast = beasts(level, area).findFirst();
		if (beast.isEmpty()) {
			return false;
		}
		Animal animal = beast.get();
		level.sendParticles(STONE_RED, animal.getX(), animal.getY(0.5), animal.getZ(), 60, 0.4, 0.4, 0.4, 0);
		level.playSound(null, animal.blockPosition(), SoundEvents.ZOMBIE_VILLAGER_CONVERTED, SoundSource.PLAYERS, 1, 0.5f);
		animal.discard();
		Karma.add(caster, BEAST_KARMA);
		caster.sendSystemMessage(Component.translatable("gate.fmab.beast_body"));
		return true;
	}

	/** Combien de corps complets les ingrédients posés permettent. */
	public static int sets(List<ItemEntity> items) {
		return setsOf(items.stream().map(ItemEntity::getItem).toList());
	}

	/** Combien de corps complets ces piles permettent. */
	public static int setsOf(List<ItemStack> stacks) {
		int sets = Integer.MAX_VALUE;
		for (Ingredient ingredient : INGREDIENTS) {
			sets = Math.min(sets, count(stacks, ingredient) / ingredient.count());
		}
		return sets;
	}

	/** Combien de ces piles servent à cet ingrédient. */
	public static int count(List<ItemStack> stacks, Ingredient ingredient) {
		int count = 0;
		for (ItemStack stack : stacks) {
			if (ingredient.matches().test(stack)) {
				count += stack.getCount();
			}
		}
		return count;
	}

	/**
	 * Les ingrédients à portée : ceux posés autour du cercle d'abord, puis ceux du sac de
	 * l'alchimiste, qui ramasse sans y penser ce qu'il vient de jeter s'il se tient sur son cercle.
	 */
	static List<ItemStack> ingredients(List<ItemEntity> items, List<BasinBlockEntity> basins, ServerPlayer caster) {
		List<ItemStack> out = new ArrayList<>();
		items.forEach(e -> out.add(e.getItem()));
		basins.forEach(b -> out.addAll(b.contents()));
		for (ItemStack stack : caster.getInventory()) {
			if (!stack.isEmpty() && INGREDIENTS.stream().anyMatch(i -> i.matches().test(stack))) {
				out.add(stack);
			}
		}
		return out;
	}

	/** Ce qui manque pour un corps : « 3 × charbon, 1 × seau d'eau ». */
	public static Component missing(List<ItemStack> stacks) {
		MutableComponent out = Component.empty();
		boolean first = true;
		for (Ingredient ingredient : INGREDIENTS) {
			int lacking = ingredient.count() - count(stacks, ingredient);
			if (lacking <= 0) {
				continue;
			}
			if (!first) {
				out.append(", ");
			}
			first = false;
			out.append(lacking + " × ").append(Component.translatable(ingredient.nameKey()));
		}
		return out;
	}

	/**
	 * Les ingrédients sont consommés : pour chaque corps tenté, ou tous si le compte n'y est pas (la
	 * matière se perd dans l'échec). Les seaux d'eau rendent leur seau.
	 */
	private static void consume(ServerLevel level, List<ItemStack> stacks, int sets, ServerPlayer caster, Vec3 at) {
		for (Ingredient ingredient : INGREDIENTS) {
			int left = sets == 0 ? Integer.MAX_VALUE : sets * ingredient.count();
			for (ItemStack stack : stacks) {
				if (left <= 0 || !ingredient.matches().test(stack)) {
					continue;
				}
				int taken = Math.min(left, stack.getCount());
				left -= taken;
				boolean bucket = stack.is(Items.WATER_BUCKET) || stack.is(Items.MILK_BUCKET);
				stack.shrink(taken);
				if (bucket) {
					ItemStack empty = new ItemStack(Items.BUCKET, taken);
					if (!caster.getInventory().add(empty)) {
						level.addFreshEntity(new ItemEntity(level, at.x, at.y, at.z, empty));
					}
				}
			}
		}
	}

	/**
	 * Ce qui naît du cercle n'a rien d'humain : une masse de chair sur six bras, qui respire mal et ne
	 * tient pas (voir
	 * {@link FailedTransmutationEntity}).
	 */
	private static void spawnCreature(ServerLevel level, BlockPos circle) {
		FailedTransmutationEntity creature = FmabEntities.FAILED_TRANSMUTATION.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (creature == null) {
			return;
		}
		creature.setPos(Vec3.atBottomCenterOf(circle));
		level.addFreshEntity(creature);
	}
}
