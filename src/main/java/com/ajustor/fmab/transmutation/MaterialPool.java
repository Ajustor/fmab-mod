package com.ajustor.fmab.transmutation;

import com.ajustor.fmab.item.PhilosopherStoneItem;
import com.ajustor.fmab.stone.PhilosopherStones;
import net.minecraft.server.level.ServerPlayer;
import com.ajustor.fmab.alchemy.exchange.ExchangeValue;
import com.ajustor.fmab.alchemy.exchange.Family;
import com.ajustor.fmab.data.ExchangeGroup;
import com.ajustor.fmab.registry.FmabRegistries;
import com.ajustor.fmab.registry.FmabTags;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeManager;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Matière disponible pour l'étape de décomposition : ce qu'a produit l'étage précédent, puis les
 * objets posés sur le cercle, puis l'inventaire de l'alchimiste. Une Pierre philosophale en main
 * paie en âmes ce qui manque : elle se passe de l'échange équivalent.
 */
public final class MaterialPool {
	/** La masse qu'une âme de la Pierre remplace : celle d'une émeraude ou d'un diamant. */
	public static final int MASS_PER_SOUL = 64;

	private record Source(ItemStack stack, int unitMass) {
	}

	private final List<Source> sources;
	private final @Nullable ServerPlayer caster;
	private final @Nullable ItemStack stone;

	private MaterialPool(List<Source> sources, @Nullable ServerPlayer caster, @Nullable ItemStack stone) {
		this.sources = sources;
		this.caster = caster;
		this.stone = stone;
	}

	/**
	 * Les objets de l'élément donné (tag {@code fmab:element/<element>}), triés du plus léger au
	 * plus lourd pour gaspiller le moins de masse possible.
	 *
	 * @param family famille exigée ; {@code null} pour un combustible, qui brûle sans être
	 *               transmuté (il compte alors pour sa valeur d'échange, ou 1)
	 */
	public static MaterialPool collect(EffectContext ctx, String element, Family family) {
		return collect(ctx, element, family, true);
	}

	/**
	 * Comme {@link #collect(EffectContext, String, Family)}, en laissant de côté l'inventaire si
	 * {@code fromInventory} est faux : seulement ce qui vient de l'étage précédent ou du cercle.
	 */
	public static MaterialPool collect(EffectContext ctx, String element, Family family, boolean fromInventory) {
		return collect(ctx, element, family, fromInventory, null);
	}

	/**
	 * Comme {@link #collect(EffectContext, String, Family, boolean)}, sans compter {@code kept} : le
	 * modèle d'une copie, qui peut être lui-même de la matière (un diamant copié avec du charbon).
	 */
	public static MaterialPool collect(EffectContext ctx, String element, Family family, boolean fromInventory,
			@Nullable ItemEntity kept) {
		ServerLevel level = ctx.level();
		TagKey<Item> tag = FmabTags.elementItems(element);
		List<Source> sources = new ArrayList<>();
		for (ItemStack stack : ctx.flow()) {
			add(level, stack, tag, family, sources);
		}
		for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, ctx.onCircle(), e -> e != kept)) {
			add(level, entity.getItem(), tag, family, sources);
		}
		if (fromInventory) {
			for (ItemStack stack : ctx.caster().getInventory()) {
				add(level, stack, tag, family, sources);
			}
		}
		sources.sort(Comparator.comparingInt(Source::unitMass));
		ServerPlayer caster = ctx.caster();
		ItemStack stone = caster == null ? null : PhilosopherStones.held(caster).orElse(null);
		return new MaterialPool(sources, caster, stone);
	}

	private static void add(ServerLevel level, ItemStack stack, TagKey<Item> tag, Family family, List<Source> out) {
		if (stack.isEmpty() || !stack.is(tag)) {
			return;
		}
		Optional<ExchangeValue> value = valueOf(level, stack);
		if (family == null) {
			out.add(new Source(stack, value.map(ExchangeValue::mass).orElse(1)));
		} else {
			value.filter(v -> v.family() == family).ifPresent(v -> out.add(new Source(stack, v.mass())));
		}
	}

	/** La masse disponible, matière et âmes de la Pierre comprises. */
	public int available() {
		long total = (long) matter() + (long) souls() * MASS_PER_SOUL;
		return (int) Math.min(Integer.MAX_VALUE, total);
	}

	/** La masse de la seule matière, sans les âmes de la Pierre. */
	public int matter() {
		int total = 0;
		for (Source s : sources) {
			total += s.unitMass * s.stack.getCount();
		}
		return total;
	}

	private int souls() {
		return stone == null || stone.isEmpty() ? 0 : PhilosopherStoneItem.souls(stone);
	}

	/** Les âmes qu'il faut pour remplacer cette masse : une au moins. */
	public static int soulsFor(int mass) {
		return Math.max(1, (mass + MASS_PER_SOUL - 1) / MASS_PER_SOUL);
	}

	/**
	 * Consomme au moins {@code mass}. La masse rendue en trop est perdue : l'échange équivalent
	 * interdit d'en produire plus qu'on en donne, pas d'en donner plus qu'il n'en faut.
	 *
	 * @return faux, sans rien consommer, s'il n'y a pas assez de matière
	 */
	public boolean consume(int mass) {
		return take(mass) >= 0;
	}

	/**
	 * Comme {@link #consume(int)}, en disant combien de masse a été prise : un objet ne se coupe pas,
	 * une bûche prise pour une dalle donne toute sa masse.
	 *
	 * @return la masse prise (au moins {@code mass}), ou -1, sans rien consommer, s'il n'y a pas assez
	 */
	public int take(int mass) {
		int matter = matter();
		if (matter < mass) {
			// La matière d'abord ; la Pierre paie le reste en âmes.
			int souls = soulsFor(mass - matter);
			if (souls() < souls || caster == null) {
				return -1;
			}
			for (Source s : sources) {
				s.stack.setCount(0);
			}
			PhilosopherStones.drain(caster, stone, souls);
			return mass;
		}
		int taken = 0;
		for (Source s : sources) {
			while (taken < mass && !s.stack.isEmpty()) {
				s.stack.shrink(1);
				taken += s.unitMass;
			}
			if (taken >= mass) {
				break;
			}
		}
		return taken;
	}

	/** Les valeurs d'échange déjà lues, par objet : valables tant que les tags ne changent pas. */
	private static final Map<Item, Optional<ExchangeValue>> VALUES = new HashMap<>();
	private static @Nullable RecipeManager valuesFor;

	/** Valeur d'échange d'un objet : son identifiant d'abord, puis ses tags. */
	public static synchronized Optional<ExchangeValue> valueOf(ServerLevel level, ItemStack stack) {
		// Un /reload, comme un autre monde, recrée le gestionnaire de recettes : les tags ont pu changer.
		RecipeManager recipes = level.getServer().getRecipeManager();
		if (recipes != valuesFor) {
			VALUES.clear();
			valuesFor = recipes;
		}
		return VALUES.computeIfAbsent(stack.getItem(), item -> lookup(level, stack));
	}

	/** Le monde fermé, on ne garde rien de ses tags. */
	static synchronized void forget() {
		VALUES.clear();
		valuesFor = null;
	}

	private static Optional<ExchangeValue> lookup(ServerLevel level, ItemStack stack) {
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		for (ExchangeGroup group : level.registryAccess().lookupOrThrow(FmabRegistries.EXCHANGE)) {
			Integer direct = group.values().get(id.toString());
			if (direct != null) {
				return Optional.of(new ExchangeValue(group.family(), direct));
			}
		}
		for (ExchangeGroup group : level.registryAccess().lookupOrThrow(FmabRegistries.EXCHANGE)) {
			for (var entry : group.values().entrySet()) {
				if (entry.getKey().startsWith("#")) {
					TagKey<Item> tag = TagKey.create(Registries.ITEM,
							Identifier.parse(entry.getKey().substring(1)));
					if (stack.is(tag)) {
						return Optional.of(new ExchangeValue(group.family(), entry.getValue()));
					}
				}
			}
		}
		return Optional.empty();
	}
}
