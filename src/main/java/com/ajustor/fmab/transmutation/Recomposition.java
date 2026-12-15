package com.ajustor.fmab.transmutation;

import com.ajustor.fmab.alchemy.exchange.Composition;
import com.ajustor.fmab.alchemy.exchange.ContentCost;
import com.ajustor.fmab.network.OpenDesignsPayload;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.stone.LivingStone;
import com.ajustor.fmab.stone.PhilosopherStones;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * Fabriquer un objet par l'alchimie, en trois temps comme toute transmutation.
 *
 * <ol>
 *   <li><b>Comprendre</b> : on décompose l'objet sur un cercle (son élément principal + Décomposer).
 *   Il se défait en sa matière, et l'alchimiste en retient la structure. Celui qui l'a fabriqué de
 *   ses mains (établi, four, tailleur de pierre…) la connaît déjà.</li>
 *   <li><b>Décomposer</b> la matière : celle qu'on pose sur le cercle ou qu'on porte, de chaque
 *   élément dont l'objet est fait, à hauteur de sa masse.</li>
 *   <li><b>Recomposer</b> : posé sur le cercle, un exemplaire de l'objet sert de modèle, et le cercle
 *   (son élément principal + Recomposer) en fait une copie, neuve et sans enchantement. Sans
 *   modèle, le cercle crée l'objet auquel l'alchimiste pense, choisi sur sa page de conception.</li>
 * </ol>
 *
 * <p>L'échange est équivalent, à la masse près : une pioche de fer coûte trois lingots et deux
 * bâtons de bois. On ne fabrique pas d'or (la loi l'interdit), ni les objets du mod, qui ont leurs
 * propres façons d'être faits.
 */
public final class Recomposition {
	/** Les minerais, de tous les mods. */
	private static final TagKey<Block> ORES = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("c", "ores"));

	private Recomposition() {
	}

	// --- Comprendre (décomposer un objet) ----------------------------------------------------------

	/**
	 * Élément + Décomposer : les objets posés sur le cercle se défont en leur matière, et les minerais
	 * de cet élément autour du cercle se brisent.
	 */
	public static Effects.Result dismantleEffect(EffectContext ctx) {
		return dismantle(ctx) + mine(ctx) > 0 ? Effects.Result.DONE : Effects.Result.NO_TARGET;
	}

	/**
	 * Brise les minerais (tag {@code c:ores}) dont l'élément principal, d'après les tables d'échange,
	 * est visé par l'étage : un cercle qui sait défaire le zinc défait aussi le minerai de zinc, de
	 * quelque mod qu'il vienne. Leurs drops passent à l'étage suivant (ou retombent sur le cercle).
	 * Avec le glyphe Objet seul, aucun.
	 *
	 * @return combien de blocs se sont brisés
	 */
	public static int mine(EffectContext ctx) {
		if (!ctx.stage().aimsBlocks()) {
			return 0;
		}
		ServerLevel level = ctx.level();
		Set<String> aimed = ctx.stage().combination().elements();
		BlockPos o = ctx.origin();
		int r = ctx.range();
		// Un cercle géant mine jusqu'à ses relais, aussi profond qu'un cercle ordinaire.
		int reach = ctx.reach();
		int broken = 0;
		for (BlockPos p : BlockPos.betweenClosed(o.offset(-reach, -r, -reach), o.offset(reach, r, reach))) {
			if (!ctx.within(p)) {
				continue;
			}
			BlockState state = level.getBlockState(p);
			if (!state.is(ORES) || state.hasBlockEntity() || state.getDestroySpeed(level, p) < 0
					|| !minable(composition(level, state.getBlock().asItem()).map(Composition::principal), aimed)) {
				continue;
			}
			BlockPos at = p.immutable();
			ctx.flow().addAll(Block.getDrops(state, level, at, null));
			level.destroyBlock(at, false, ctx.caster());
			broken++;
		}
		return broken;
	}

	/** Un minerai de cet élément principal se brise-t-il sous un cercle qui vise ces éléments ? */
	public static boolean minable(Optional<String> principal, Set<String> aimed) {
		return principal.isPresent() && aimed.contains(principal.get());
	}

	/**
	 * Défait les objets posés sur le cercle (avec le glyphe Objet, aussi ceux au sol à portée ; avec
	 * Bloc seul, aucun) dont l'élément principal est visé par l'étage. Leur
	 * matière passe à l'étage suivant (ou retombe sur le cercle) ; l'alchimiste en retient la
	 * structure.
	 *
	 * @return combien d'objets se sont défaits
	 */
	public static int dismantle(EffectContext ctx) {
		if (!ctx.stage().aimsItems()) {
			// Le glyphe Bloc seul : les objets posés ne bougent pas.
			return 0;
		}
		ServerLevel level = ctx.level();
		Set<String> aimed = ctx.stage().combination().elements();
		int count = 0;
		for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, ctx.items())) {
			ItemStack stack = entity.getItem();
			Optional<Composition> composition = composition(level, stack.getItem());
			if (composition.isEmpty() || !aimed.contains(composition.get().principal())) {
				continue;
			}
			if (ItemCompositions.isUnit(level, stack.getItem())) {
				// Un lingot défait redonnerait un lingot : on en comprend la matière, sans la toucher.
				understand(ctx.caster(), stack);
				continue;
			}
			Map<String, Integer> yield = new LinkedHashMap<>();
			composition.get().masses().forEach((element, mass) ->
					yield.put(element, (int) Math.floor(mass * stack.getCount() + 1e-9)));
			yield.forEach((element, mass) -> ctx.flow().addAll(ItemCompositions.units(level, element, mass)));
			understand(ctx.caster(), stack);
			count += stack.getCount();
			entity.discard();
		}
		return count;
	}

	/** L'alchimiste retient comment cet objet est fait. */
	private static void understand(ServerPlayer caster, ItemStack stack) {
		String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
		Set<String> known = FmabAttachments.UNDERSTOOD.getOrCreate(caster);
		if (known.contains(id)) {
			return;
		}
		Set<String> more = new HashSet<>(known);
		more.add(id);
		FmabAttachments.UNDERSTOOD.set(caster, Set.copyOf(more));
		caster.sendSystemMessage(Component.translatable("transmutation.fmab.understood", stack.getHoverName())
				.withStyle(ChatFormatting.DARK_AQUA));
	}

	/** Qui fabrique un objet de ses mains sait comment il est fait. */
	public static void crafted(ServerPlayer crafter, ItemStack stack) {
		if (!stack.isEmpty() && composition(crafter.level(), stack.getItem()).isPresent()) {
			understand(crafter, stack);
		}
	}

	public static boolean understands(ServerPlayer caster, Item item) {
		return FmabAttachments.UNDERSTOOD.getOrCreate(caster)
				.contains(BuiltInRegistries.ITEM.getKey(item).toString());
	}

	// --- Recomposer d'après modèle, ou d'après conception ----------------------------------------

	/** Élément + Recomposer, sans autre usage : il faut un modèle sur le cercle, ou une conception. */
	public static Effects.Result recompose(EffectContext ctx) {
		return copy(ctx).orElseGet(() -> {
			ctx.caster().sendSystemMessage(Component.translatable("transmutation.fmab.copy.no_model"));
			return Effects.Result.NO_TARGET;
		});
	}

	/**
	 * Crée l'objet posé en modèle sur le cercle, ou, à défaut, celui auquel l'alchimiste pense (sa
	 * conception). La matière qu'il contient est consommée, élément par élément ; celle prise en trop
	 * (un objet ne se coupe pas) donne d'autres copies, jusqu'à une pile ; ce qu'on pose en
	 * plus de l'élément principal sur le cercle (la moitié de sa masse au plus) rend l'objet plus
	 * solide. Avec une Pierre philosophale en main ou dans le corps, plus besoin de matière : l'objet
	 * est créé de toutes pièces. Qui a vu la Porte en fait plusieurs d'un coup, selon son ampleur
	 * ({@link Scale}).
	 *
	 * @return vide s'il n'y a ni modèle ni conception : l'étage fait alors ce qu'il fait d'ordinaire
	 */
	public static Optional<Effects.Result> copy(EffectContext ctx) {
		ServerLevel level = ctx.level();
		ServerPlayer caster = ctx.caster();
		// Un objet fabriqué posé sur le cercle passe avant la conception ; la conception passe avant
		// la matière posée, qui sert d'ordinaire à payer.
		Optional<ItemEntity> crafted = model(ctx, false);
		Optional<Item> designed = crafted.isPresent() ? Optional.empty() : design(caster);
		Optional<ItemEntity> model = crafted.isPresent() || designed.isPresent() ? crafted : model(ctx, true);
		Optional<Item> target = model.map(e -> e.getItem().getItem()).or(() -> designed);
		if (target.isEmpty()) {
			return Optional.empty();
		}
		Item item = target.get();
		// Le modèle donne aussi son contenu : les enchantements du livre, la mélodie de la corne, la potion.
		ItemStack shown = withContents(new ItemStack(item), model.map(ItemEntity::getItem).orElse(null));
		Optional<Composition> found = composition(level, item);
		if (found.isEmpty()) {
			return Optional.empty();
		}
		Composition composition = found.get();
		// L'or est interdit par la loi d'État ; une Pierre philosophale passe outre, et l'armée la recherche.
		boolean gold = composition.masses().containsKey("gold");
		if (gold && !fromNothing(caster)) {
			caster.sendSystemMessage(Component.translatable("transmutation.fmab.copy.gold", shown.getHoverName()));
			return Optional.of(Effects.Result.NO_TARGET);
		}
		if (!understands(caster, item)) {
			caster.sendSystemMessage(Component.translatable("transmutation.fmab.copy.not_understood",
					shown.getHoverName()));
			return Optional.of(Effects.Result.NO_TARGET);
		}
		String principal = composition.principal();
		if (!ctx.stage().combination().elements().contains(principal)) {
			caster.sendSystemMessage(Component.translatable("transmutation.fmab.copy.wrong_element",
					shown.getHoverName(), element(principal)));
			return Optional.of(Effects.Result.NO_TARGET);
		}
		int wanted = Scale.of(caster);
		if (PhilosopherStones.held(caster).isPresent() && wanted == 1) {
			// La Pierre en main ignore l'échange équivalent : rien n'est pris, l'objet sort tel quel. Une
			// Pierre vivante, elle, paie la matière, et ses âmes ce qui manque (voir MaterialPool). Pour
			// plusieurs copies, la Pierre en main fait comme elle : la matière d'abord.
			Effects.drop(ctx, shown);
			if (gold) {
				GoldTransmutation.copied(ctx, composition, shown, 1);
			}
			return Optional.of(Effects.Result.DONE);
		}
		Map<String, Integer> cost = new LinkedHashMap<>(composition.cost());
		int contents = contentCost(shown);
		if (contents > 0) {
			cost.merge(CONTENT_ELEMENT, contents, Integer::sum);
		}
		Map<String, MaterialPool> pools = new LinkedHashMap<>();
		MutableComponent missing = Component.empty();
		boolean enough = true;
		for (var entry : cost.entrySet()) {
			MaterialPool pool = MaterialPool.collect(ctx, entry.getKey(), null, true, model.orElse(null));
			pools.put(entry.getKey(), pool);
			if (pool.available() < entry.getValue()) {
				enough = false;
				if (!missing.getSiblings().isEmpty()) {
					missing.append(", ");
				}
				missing.append(Component.translatable("transmutation.fmab.copy.amount", element(entry.getKey()),
						pool.available(), entry.getValue()));
			}
		}
		if (!enough) {
			caster.sendSystemMessage(Component.translatable("transmutation.fmab.copy.missing",
					shown.getHoverName(), missing));
			return Optional.of(Effects.Result.NO_MATERIAL);
		}
		// La matière prise en trop (une bûche entière pour une dalle) fait d'autres copies.
		Map<String, Integer> paid = new LinkedHashMap<>();
		cost.forEach((element, mass) -> paid.put(element, pools.get(element).take(mass)));
		int stack = shown.getMaxStackSize();
		int first = composition.copies(paid, stack);
		// L'ampleur : d'autres copies, tant que la matière posée ou portée les paie, puis les âmes de la Pierre.
		boolean tireless = fromNothing(caster);
		int goal = Math.min(stack, Scale.target(wanted, first, Concentration.of(caster), tireless));
		int copies = first;
		while (copies < goal && cost.entrySet().stream()
				.allMatch(e -> pools.get(e.getKey()).available() >= e.getValue())) {
			Map<String, Integer> more = new LinkedHashMap<>();
			cost.forEach((element, mass) -> more.put(element, pools.get(element).take(mass)));
			copies += composition.copies(more, goal - copies);
		}
		if (!tireless && copies > first) {
			Concentration.set(caster, Concentration.of(caster) - (copies - first) * Scale.CONCENTRATION_PER_COPY);
		}
		ItemStack made = shown.copyWithCount(copies);
		reinforce(ctx, made, principal, cost.get(principal), model.orElse(null));
		Effects.drop(ctx, made);
		if (gold) {
			GoldTransmutation.copied(ctx, composition, shown, copies);
		}
		return Optional.of(Effects.Result.DONE);
	}

	/** La matière de ce qu'on recopie dans un objet (enchantements, effets) : le cristal. */
	private static final String CONTENT_ELEMENT = "crystal";

	/**
	 * Ce que la copie reprend du modèle : enchantements, enchantements d'un livre, mélodie d'une corne,
	 * potion, feu d'artifice. Jamais une carte ni un livre écrit (on ne copie pas ce qu'un autre a
	 * tracé), ni un nom, ni l'usure.
	 */
	static ItemStack withContents(ItemStack made, @Nullable ItemStack model) {
		if (model == null || model.getItem() != made.getItem()) {
			return made;
		}
		keep(made, model, DataComponents.ENCHANTMENTS);
		keep(made, model, DataComponents.STORED_ENCHANTMENTS);
		keep(made, model, DataComponents.INSTRUMENT);
		keep(made, model, DataComponents.POTION_CONTENTS);
		keep(made, model, DataComponents.FIREWORKS);
		keep(made, model, DataComponents.FIREWORK_EXPLOSION);
		return made;
	}

	private static <T> void keep(ItemStack made, ItemStack model, net.minecraft.core.component.DataComponentType<T> type) {
		T value = model.get(type);
		if (value != null) {
			made.set(type, value);
		}
	}

	/** Le cristal que coûte, en plus de l'objet, ce qu'on y recopie (voir {@link ContentCost}). */
	static int contentCost(ItemStack made) {
		int cost = 0;
		for (var type : List.of(DataComponents.ENCHANTMENTS, DataComponents.STORED_ENCHANTMENTS)) {
			var enchantments = made.get(type);
			if (enchantments == null) {
				continue;
			}
			for (var entry : enchantments.entrySet()) {
				var holder = entry.getKey();
				cost += ContentCost.enchantment(entry.getIntValue(), holder.value().getAnvilCost(),
						holder.is(net.minecraft.tags.EnchantmentTags.TREASURE));
			}
		}
		var potion = made.get(DataComponents.POTION_CONTENTS);
		if (potion != null) {
			for (var effect : potion.getAllEffects()) {
				cost += ContentCost.effect(effect.getAmplifier(), effect.getDuration(), effect.isInfiniteDuration());
			}
		}
		return cost;
	}

	/** On porte ou l'on est une Pierre philosophale : la matière se crée de toutes pièces. */
	public static boolean fromNothing(ServerPlayer caster) {
		return PhilosopherStones.held(caster).isPresent() || LivingStone.fuels(caster);
	}

	/**
	 * La matière de l'élément principal posée sur le cercle en plus du prix entre dans l'objet : sa
	 * durabilité grandit d'autant, jusqu'à moitié en plus.
	 */
	private static void reinforce(EffectContext ctx, ItemStack made, String principal, int paid,
			@Nullable ItemEntity model) {
		if (!made.isDamageableItem() || paid <= 0) {
			return;
		}
		MaterialPool extra = MaterialPool.collect(ctx, principal, null, false, model);
		// Un renfort, pas un dû : la Pierre n'y met pas d'âmes.
		int added = Math.min(extra.matter(), paid / 2);
		if (added <= 0 || !extra.consume(added)) {
			return;
		}
		int max = made.getMaxDamage();
		made.set(DataComponents.MAX_DAMAGE, max + (int) Math.round(max * (double) added / paid));
	}

	/** Un objet à recomposer, et ce dont il est fait. */
	public record Blueprint(Item item, Composition composition) {
	}

	/**
	 * L'objet auquel l'alchimiste pense (sa conception), s'il peut le recomposer : il l'a compris, il
	 * n'est pas d'or. Sinon il le lui est dit, et rien. Sert au bras de Scar, qui recompose sans cercle.
	 */
	public static Optional<Blueprint> blueprint(ServerPlayer caster) {
		Optional<Item> designed = design(caster);
		Optional<Composition> found = designed.flatMap(item -> composition(caster.level(), item));
		if (designed.isEmpty() || found.isEmpty()) {
			caster.sendOverlayMessage(Component.translatable("scar_arm.fmab.no_design"));
			return Optional.empty();
		}
		ItemStack shown = new ItemStack(designed.get());
		if (found.get().masses().containsKey("gold")) {
			caster.sendSystemMessage(Component.translatable("transmutation.fmab.copy.gold", shown.getHoverName()));
			return Optional.empty();
		}
		if (!understands(caster, designed.get())) {
			caster.sendSystemMessage(Component.translatable("transmutation.fmab.copy.not_understood",
					shown.getHoverName()));
			return Optional.empty();
		}
		return Optional.of(new Blueprint(designed.get(), found.get()));
	}

	/** L'objet auquel l'alchimiste pense, s'il en a choisi un. */
	private static Optional<Item> design(ServerPlayer caster) {
		String id = FmabAttachments.DESIGN.get(caster);
		if (id == null || id.isEmpty()) {
			return Optional.empty();
		}
		return BuiltInRegistries.ITEM.getOptional(Identifier.parse(id));
	}

	// --- La page de conception --------------------------------------------------------------------

	/** Ce que l'alchimiste sait recomposer, avec le prix de chaque objet, pour sa page de conception. */
	public static OpenDesignsPayload designs(ServerPlayer player) {
		ServerLevel level = player.level();
		List<OpenDesignsPayload.Entry> entries = new ArrayList<>();
		for (String id : new TreeSet<>(FmabAttachments.UNDERSTOOD.getOrCreate(player))) {
			BuiltInRegistries.ITEM.getOptional(Identifier.parse(id))
					.flatMap(item -> composition(level, item))
					.ifPresent(c -> entries.add(new OpenDesignsPayload.Entry(id, c.cost())));
		}
		String current = FmabAttachments.DESIGN.get(player);
		return new OpenDesignsPayload(entries, current == null ? "" : current);
	}

	/** L'alchimiste pense désormais à cet objet (ou à rien, si l'identifiant est vide). */
	public static void choose(ServerPlayer player, String id) {
		if (id.isEmpty()) {
			FmabAttachments.DESIGN.remove(player);
			player.sendOverlayMessage(Component.translatable("transmutation.fmab.design.cleared"));
			return;
		}
		Optional<Item> item = BuiltInRegistries.ITEM.getOptional(Identifier.tryParse(id));
		if (item.isEmpty() || !understands(player, item.get()) || composition(player.level(), item.get()).isEmpty()) {
			return;
		}
		FmabAttachments.DESIGN.set(player, id);
		player.sendOverlayMessage(Component.translatable("transmutation.fmab.design.chosen",
				new ItemStack(item.get()).getHoverName()));
	}

	/**
	 * Le modèle : l'objet posé sur le cercle, le plus près du centre. Sans {@code matter}, seulement
	 * un objet fabriqué ; avec, une matière de l'élément visé, la plus lourde (entre un diamant et du
	 * charbon, le modèle est le diamant, le charbon le paie).
	 */
	private static Optional<ItemEntity> model(EffectContext ctx, boolean matter) {
		ServerLevel level = ctx.level();
		Vec3 center = Vec3.atCenterOf(ctx.circle());
		Set<String> aimed = ctx.stage().combination().elements();
		List<ItemEntity> candidates = level.getEntitiesOfClass(ItemEntity.class, ctx.onCircle(), e -> {
			Item item = e.getItem().getItem();
			Optional<Composition> c = composition(level, item);
			return c.isPresent() && ItemCompositions.isBase(level, item) == matter
					&& (!matter || aimed.contains(c.get().principal()));
		});
		Comparator<ItemEntity> nearest = Comparator.comparingDouble(e -> e.distanceToSqr(center));
		Comparator<ItemEntity> heaviest = Comparator.comparingDouble(
				e -> -composition(level, e.getItem().getItem()).map(Composition::total).orElse(0.0));
		return candidates.stream().min(matter ? heaviest.thenComparing(nearest) : nearest);
	}

	/**
	 * La composition d'un objet qu'on peut défaire ou recomposer : tout ce qui a une matière, objets du
	 * mod compris (la table d'alchimiste, la brique amestrienne…), sauf ceux du tag
	 * {@code fmab:not_recomposable}. Une matière de base se recompose aussi (un diamant à partir de charbon).
	 */
	public static Optional<Composition> composition(ServerLevel level, Item item) {
		if (item.builtInRegistryHolder().is(com.ajustor.fmab.registry.FmabTags.NOT_RECOMPOSABLE)) {
			return Optional.empty();
		}
		return ItemCompositions.of(level, item);
	}

	public static Component element(String element) {
		return Component.translatable("material.fmab." + element);
	}
}
