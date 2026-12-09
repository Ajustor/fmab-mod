package com.ajustor.fmab.transmutation;

import com.ajustor.fmab.alchemy.exchange.Composition;
import com.ajustor.fmab.alchemy.rules.Combination;
import com.ajustor.fmab.platform.Platform;
import com.ajustor.fmab.platform.event.ServerEvents;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.particles.ParticleTypes;
import com.ajustor.fmab.entity.DischargeEntity;
import com.ajustor.fmab.registry.FmabSounds;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import com.ajustor.fmab.alchemy.circle.LinkKind;
import com.ajustor.fmab.compat.MineCitiesCompat;
import java.util.UUID;
import com.ajustor.fmab.alchemy.drawing.Vec2;
import com.ajustor.fmab.alchemy.rules.Analysis;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Bâtir d'après un schéma de Create. Le glyphe Schéma (sur l'anneau, n'existe que si Create est là)
 * change ce que fait Recomposer : au lieu d'un objet, le cercle recompose la structure du schéma
 * placé dans le monde (avec le Schéma et plume ou la table à schémas), à l'endroit et dans le sens
 * où on l'a posé.
 *
 * <p>Le chantier avance couche par couche, du bas vers le haut, {@link #PER_TICK} blocs par tick. Il
 * ne remplit que l'air et les liquides : ce qui est déjà bâti reste. Chaque bloc se paie comme une
 * Recomposition, par la matière de ses éléments : celle de l'étage précédent, du cercle, du sac,
 * puis les âmes de la Pierre qu'on tient ou qu'on est, pour ce qui manque. Un bloc sans
 * matière connue n'est pas bâti ; le chantier s'arrête quand une matière manque. L'or se bâtit de
 * l'or qu'on a ; une Pierre peut en faire de ses âmes, et la loi d'État la punit à la fin.
 *
 * <p>Tout du long, des éclairs alchimiques courent sur les blocs qui se recomposent et le cercle
 * crépite : bleus, ou rouges quand une Pierre nourrit le chantier.
 *
 * <p>Avec MineCities, le même procédé bâtit les chantiers de la ville : la proposition du joueur (le
 * fantôme posé avec le plan), alors commandée, sinon le chantier pas fini où il se tient. La ville
 * dit ce qui reste à poser, l'alchimie le paie et le pose, et le chantier fini déclare la maison
 * (voir {@link MineCitiesCompat}).
 *
 * <p>On ne lit Create que par ses données (les composants {@code create:schematic_*} de l'objet et
 * le fichier {@code schematics/uploaded/<joueur>/<fichier>.nbt}, au format des structures) : le mod
 * ne dépend d'aucune de ses classes.
 */
public final class Schematics {
	public static final String MOD = "create";
	/** Le rôle du glyphe Schéma, sans son préfixe {@code aim_}. */
	public static final String AIM = "schema";
	static final int PER_TICK = 32;
	/** Un éclair claque sur un bloc bâti sur tant. */
	static final int ARC_EVERY = 4;
	/** Tous les tant de ticks, le cercle et le front du chantier crépitent, avec le son de la transmutation. */
	static final int CRACKLE_EVERY = 10;
	/** Au-delà, le schéma est trop grand pour un cercle. */
	static final int MAX_BLOCKS = 32_768;
	/** Le plus gros fichier qu'on accepte de lire, décompressé. */
	private static final long MAX_BYTES = 64L * 1024 * 1024;
	/** Combien de ticks un chantier attend qu'une partie déchargée du monde revienne. */
	private static final int MAX_WAIT = 20 * 60;
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final List<Job> JOBS = new ArrayList<>();

	/** Un bloc à bâtir, à sa place dans le monde. */
	public record Piece(BlockPos pos, BlockState state) {
	}

	private Schematics() {
	}

	public static void register() {
		ServerEvents.STOPPED.register(server -> JOBS.clear());
		ServerEvents.END_TICK.register(server -> JOBS.removeIf(job -> job.tick(server)));
	}

	/** Recomposer avec le glyphe Schéma : le cercle bâtit le schéma au lieu de recomposer un objet. */
	public static boolean aimed(Combination combination, Set<String> aims) {
		return combination.action().equals("recompose") && aims.contains(AIM)
				&& !combination.elements().contains("gold") && !combination.elements().contains("human");
	}

	public static Effects.Result build(EffectContext ctx) {
		ServerPlayer caster = ctx.caster();
		Optional<ItemStack> found = schematic(ctx);
		if (found.isEmpty()) {
			if (MineCitiesCompat.present()) {
				return town(ctx);
			}
			caster.sendSystemMessage(Component.translatable("transmutation.fmab.schematic.none"));
			return Effects.Result.NO_TARGET;
		}
		ItemStack stack = found.get();
		Optional<BlockPos> anchor = value(stack, "schematic_anchor", BlockPos.class);
		if (anchor.isEmpty() || value(stack, "schematic_deployed", Boolean.class).isEmpty()) {
			caster.sendSystemMessage(Component.translatable("transmutation.fmab.schematic.not_deployed"));
			return Effects.Result.NO_TARGET;
		}
		if (JOBS.stream().anyMatch(j -> j.caster == caster)) {
			caster.sendSystemMessage(Component.translatable("transmutation.fmab.schematic.busy"));
			return Effects.Result.NO_TARGET;
		}
		String name = value(stack, "schematic_file", String.class).orElse("");
		Optional<CompoundTag> structure = value(stack, "schematic_owner", String.class)
				.flatMap(owner -> file(Platform.get().gameDir(), owner, name))
				.flatMap(path -> load(ctx.level().getServer(), path));
		if (structure.isEmpty()) {
			caster.sendSystemMessage(Component.translatable("transmutation.fmab.schematic.unreadable", name));
			return Effects.Result.NO_TARGET;
		}
		Optional<List<Piece>> pieces = pieces(structure.get(), ctx.level().holderLookup(Registries.BLOCK),
				anchor.get(), value(stack, "schematic_rotation", Rotation.class).orElse(Rotation.NONE),
				value(stack, "schematic_mirror", Mirror.class).orElse(Mirror.NONE));
		if (pieces.isEmpty()) {
			caster.sendSystemMessage(Component.translatable("transmutation.fmab.schematic.too_big", MAX_BLOCKS));
			return Effects.Result.NO_TARGET;
		}
		start(ctx, pieces.get());
		return Effects.Result.DONE;
	}

	/**
	 * Un chantier de MineCities : la proposition du joueur, sinon celui de sa ville. Ce qu'elle dit
	 * rester à poser se bâtit comme un schéma ; tout posé, la ville le termine.
	 */
	private static Effects.Result town(EffectContext ctx) {
		ServerPlayer caster = ctx.caster();
		if (JOBS.stream().anyMatch(j -> j.caster == caster)) {
			caster.sendSystemMessage(Component.translatable("transmutation.fmab.schematic.busy"));
			return Effects.Result.NO_TARGET;
		}
		Optional<UUID> id = MineCitiesCompat.site(caster);
		if (id.isEmpty()) {
			caster.sendSystemMessage(Component.translatable("transmutation.fmab.schematic.none_town"));
			return Effects.Result.NO_TARGET;
		}
		List<Piece> pieces = MineCitiesCompat.remaining(ctx.level(), id.get()).stream()
				.map(info -> new Piece(info.pos(), info.state())).toList();
		if (pieces.size() > MAX_BLOCKS) {
			caster.sendSystemMessage(Component.translatable("transmutation.fmab.schematic.too_big", MAX_BLOCKS));
			return Effects.Result.NO_TARGET;
		}
		Site site = new TownSite(id.get(), caster);
		if (pieces.isEmpty()) {
			site.finished(ctx.level(), true);
			return Effects.Result.DONE;
		}
		start(ctx, pieces, site);
		return Effects.Result.DONE;
	}

	/** Où se pose un chantier : dans le monde (un schéma de Create), ou dans une ville de MineCities. */
	public interface Site {
		/** Ce bloc est-il à bâtir ? */
		boolean accepts(ServerLevel level, Piece piece);

		/** Le pose ; faux s'il n'a pas pu l'être. */
		boolean place(ServerLevel level, Piece piece);

		/** Le chantier s'arrête : fini ({@code complete}), ou abandonné en route. */
		void finished(ServerLevel level, boolean complete);
	}

	/** Un schéma de Create : seuls l'air et les liquides cèdent la place. */
	static final Site WORLD = new Site() {
		@Override
		public boolean accepts(ServerLevel level, Piece piece) {
			return free(level.getBlockState(piece.pos()));
		}

		@Override
		public boolean place(ServerLevel level, Piece piece) {
			level.setBlock(piece.pos(), piece.state(), Block.UPDATE_CLIENTS);
			return true;
		}

		@Override
		public void finished(ServerLevel level, boolean complete) {
		}
	};

	/** Un chantier de MineCities : la ville pose chaque bloc comme un bâtisseur, et termine le chantier. */
	record TownSite(UUID id, ServerPlayer by) implements Site {
		@Override
		public boolean accepts(ServerLevel level, Piece piece) {
			return true;
		}

		@Override
		public boolean place(ServerLevel level, Piece piece) {
			return MineCitiesCompat.place(level, id, piece.pos(), by);
		}

		@Override
		public void finished(ServerLevel level, boolean complete) {
			if (complete) {
				MineCitiesCompat.finish(level, id, by);
			}
		}
	}

	/** Lance un chantier : les blocs se poseront au fil des ticks. */
	public static void start(EffectContext ctx, List<Piece> pieces) {
		start(ctx, pieces, WORLD);
	}

	public static void start(EffectContext ctx, List<Piece> pieces, Site site) {
		JOBS.add(new Job(ctx, pieces, site));
		ctx.caster().sendSystemMessage(Component.translatable("transmutation.fmab.schematic.start", pieces.size()));
	}

	/** Le schéma (de Create) ou le plan (de MineCities) tenu dans l'une ou l'autre main. */
	public static Optional<ItemStack> held(ServerPlayer player) {
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack stack = player.getItemInHand(hand);
			if (value(stack, "schematic_file", String.class).isPresent()
					|| MineCitiesCompat.present() && MineCitiesCompat.isPlan(stack)) {
				return Optional.of(stack);
			}
		}
		return Optional.empty();
	}

	/** L'étage d'un chantier lancé sans cercle : Recomposer, visant le schéma. */
	public static Analysis.StageEffect clapStage() {
		return new Analysis.StageEffect(0, -1, null, 1, 0, Vec2.ZERO, Double.NaN, Set.of(), LinkKind.NONE, "line",
				0, 0, Set.of(AIM));
	}

	/**
	 * Qui a vu la Porte joint les mains, un schéma placé en main : pas besoin de cercle, l'alchimiste
	 * en est un. Le chantier part de lui, et ses éclairs aussi.
	 *
	 * @return le résultat du chantier ({@link Effects.Result#DONE} s'il commence)
	 */
	public static Effects.Result clap(ServerPlayer player) {
		ServerLevel level = player.level();
		EffectContext ctx = new EffectContext(level, player.blockPosition(),
				CircleFrame.forFace(Direction.UP, player.getDirection()), player, clapStage(), new ArrayList<>(), null,
				0, 1, 0);
		Effects.Result result = build(ctx);
		if (result == Effects.Result.DONE) {
			TransmutationLightning.discharge(level, player.blockPosition(), 2, 1, Recomposition.fromNothing(player));
		}
		return result;
	}

	/** Un chantier est en cours pour ce joueur. */
	public static boolean building(ServerPlayer player) {
		return JOBS.stream().anyMatch(j -> j.caster == player);
	}

	/** Le schéma tenu en main, ou à défaut posé sur le cercle. */
	private static Optional<ItemStack> schematic(EffectContext ctx) {
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack held = ctx.caster().getItemInHand(hand);
			if (value(held, "schematic_file", String.class).isPresent()) {
				return Optional.of(held);
			}
		}
		return ctx.level().getEntitiesOfClass(ItemEntity.class, ctx.onCircle()).stream()
				.map(ItemEntity::getItem)
				.filter(s -> value(s, "schematic_file", String.class).isPresent())
				.findFirst();
	}

	/** Un composant de Create, lu par son nom : rien si Create n'est pas là. */
	static <T> Optional<T> value(ItemStack stack, String component, Class<T> type) {
		if (stack.isEmpty()) {
			return Optional.empty();
		}
		DataComponentType<?> t = BuiltInRegistries.DATA_COMPONENT_TYPE
				.getValue(Identifier.fromNamespaceAndPath(MOD, component));
		if (t == null) {
			return Optional.empty();
		}
		Object v = stack.get(t);
		return type.isInstance(v) ? Optional.of(type.cast(v)) : Optional.empty();
	}

	/**
	 * Le fichier d'un schéma envoyé au serveur, comme Create le range. Le nom vient d'un objet, qu'on
	 * peut forger : il doit rester dans le dossier des schémas envoyés.
	 */
	static Optional<Path> file(Path gameDir, String owner, String name) {
		if (owner.isEmpty() || !name.endsWith(".nbt")) {
			return Optional.empty();
		}
		try {
			Path base = gameDir.resolve("schematics").resolve("uploaded").toAbsolutePath().normalize();
			Path folder = base.resolve(owner).normalize();
			Path path = folder.resolve(name).normalize();
			boolean inside = folder.startsWith(base) && !folder.equals(base) && path.startsWith(folder)
					&& !path.equals(folder);
			return inside ? Optional.of(path) : Optional.empty();
		} catch (InvalidPathException e) {
			return Optional.empty();
		}
	}

	private static Optional<CompoundTag> load(MinecraftServer server, Path path) {
		try {
			CompoundTag tag = NbtIo.readCompressed(path, NbtAccounter.create(MAX_BYTES));
			int version = NbtUtils.getDataVersion(tag, 500);
			return Optional.of(DataFixTypes.STRUCTURE.updateToCurrentVersion(server.getFixerUpper(), tag, version));
		} catch (IOException | RuntimeException e) {
			LOGGER.warn("Schéma illisible : {}", path, e);
			return Optional.empty();
		}
	}

	/**
	 * Les blocs d'une structure, placés et tournés comme le schéma : ni l'air, ni le vide de structure,
	 * ni les blocs techniques, ni ce qui n'a pas d'objet (l'eau, le feu). Rangés du bas vers le haut,
	 * les blocs pleins d'une couche avant ce qu'ils portent.
	 *
	 * @return vide si la structure compte plus de {@link #MAX_BLOCKS} blocs
	 */
	public static Optional<List<Piece>> pieces(CompoundTag structure, HolderGetter<Block> blocks, BlockPos anchor,
			Rotation rotation, Mirror mirror) {
		ListTag palette = structure.getList("palette")
				.orElseGet(() -> structure.getListOrEmpty("palettes").getListOrEmpty(0));
		List<BlockState> states = new ArrayList<>(palette.size());
		for (int i = 0; i < palette.size(); i++) {
			states.add(NbtUtils.readBlockState(blocks, palette.getCompoundOrEmpty(i)));
		}
		StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(rotation).setMirror(mirror);
		ListTag entries = structure.getListOrEmpty("blocks");
		List<Piece> out = new ArrayList<>();
		for (int i = 0; i < entries.size(); i++) {
			CompoundTag entry = entries.getCompoundOrEmpty(i);
			int index = entry.getIntOr("state", -1);
			if (index < 0 || index >= states.size()) {
				continue;
			}
			BlockState state = states.get(index);
			if (!buildable(state)) {
				continue;
			}
			if (out.size() >= MAX_BLOCKS) {
				return Optional.empty();
			}
			ListTag at = entry.getListOrEmpty("pos");
			BlockPos local = new BlockPos(at.getIntOr(0, 0), at.getIntOr(1, 0), at.getIntOr(2, 0));
			out.add(new Piece(anchor.offset(StructureTemplate.calculateRelativePosition(settings, local)),
					state.mirror(mirror).rotate(rotation)));
		}
		out.sort(Comparator.comparingInt((Piece p) -> p.pos().getY())
				.thenComparingInt(p -> p.state().canOcclude() ? 0 : 1)
				.thenComparingInt(p -> p.pos().getX())
				.thenComparingInt(p -> p.pos().getZ()));
		return Optional.of(out);
	}

	static boolean buildable(BlockState state) {
		return !state.isAir() && !state.is(Blocks.STRUCTURE_VOID) && !state.is(Blocks.JIGSAW)
				&& !state.is(Blocks.STRUCTURE_BLOCK) && state.getBlock().asItem() != Items.AIR;
	}

	/**
	 * Combien d'objets coûte ce bloc. Une moitié seule paie celle qui rend l'objet quand on la casse :
	 * le bas d'une porte ou d'une plante haute, la tête d'un lit ; l'autre est gratuite (seule, elle
	 * ne rend rien). Une double dalle en coûte deux, quatre bougies quatre.
	 */
	static int units(BlockState state) {
		if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
				&& state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
			return 0;
		}
		if (state.hasProperty(BlockStateProperties.BED_PART)
				&& state.getValue(BlockStateProperties.BED_PART) == BedPart.FOOT) {
			return 0;
		}
		if (state.hasProperty(BlockStateProperties.SLAB_TYPE)
				&& state.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE) {
			return 2;
		}
		// Les blocs qui en comptent plusieurs : chaque bougie, cornichon, pétale ou couche de neige se paie.
		// (Une liste locale : la classe se charge aussi sans Minecraft, dans les tests du cercle.)
		for (IntegerProperty count : List.of(BlockStateProperties.CANDLES, BlockStateProperties.PICKLES,
				BlockStateProperties.FLOWER_AMOUNT, BlockStateProperties.LAYERS)) {
			if (state.hasProperty(count)) {
				return state.getValue(count);
			}
		}
		return 1;
	}

	/** Seuls l'air et les liquides cèdent la place. */
	static boolean free(BlockState here) {
		return here.isAir() || here.getBlock() instanceof LiquidBlock;
	}

	private static final class Job {
		final EffectContext ctx;
		final ServerPlayer caster;
		final List<Piece> pieces;
		/** La masse déjà prise en trop, par élément : un bloc de pierre paie plusieurs dalles. */
		final Map<String, Integer> bank = new HashMap<>();
		final Map<Item, Optional<Composition>> compositions = new HashMap<>();
		final boolean red;
		final Site site;
		int next;
		int built;
		int waited;
		int ticks;
		/** L'or fait d'âmes, en pépites : la loi punit la Pierre à la fin du chantier. */
		int gold;

		Job(EffectContext ctx, List<Piece> pieces, Site site) {
			this.ctx = ctx;
			this.site = site;
			this.caster = ctx.caster();
			this.pieces = pieces;
			this.red = Recomposition.fromNothing(caster);
		}

		/** @return vrai quand le chantier est fini ou abandonné */
		boolean tick(MinecraftServer server) {
			ServerLevel level = ctx.level();
			if (level.getServer() != server || caster.isRemoved() || caster.hasDisconnected()) {
				return true;
			}
			if (caster.level() != level) {
				stop(Component.translatable("transmutation.fmab.schematic.left", built, pieces.size()));
				return true;
			}
			Map<String, MaterialPool> pools = new HashMap<>();
			int budget = PER_TICK;
			BlockPos front = null;
			while (budget > 0 && next < pieces.size()) {
				Piece piece = pieces.get(next);
				if (level.isOutsideBuildHeight(piece.pos())) {
					next++;
					continue;
				}
				if (!level.isLoaded(piece.pos())) {
					if (++waited > MAX_WAIT) {
						stop(Component.translatable("transmutation.fmab.schematic.left", built, pieces.size()));
						return true;
					}
					return false;
				}
				waited = 0;
				if (!site.accepts(level, piece)) {
					next++;
					continue;
				}
				if (piece.state().isAir()) {
					// De l'air à faire : ce qui est là se défait, sans rien coûter.
					site.place(level, piece);
					next++;
					continue;
				}
				String verdict = pay(piece.state(), pools);
				if (verdict.equals(SKIP)) {
					next++;
					continue;
				}
				if (!verdict.equals(PAID)) {
					stop(Component.translatable("transmutation.fmab.schematic.missing",
							Recomposition.element(verdict), built, pieces.size()));
					return true;
				}
				if (!site.place(level, piece)) {
					next++;
					continue;
				}
				Vec3 at = Vec3.atCenterOf(piece.pos());
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 4, 0.3, 0.3, 0.3, 0.05);
				if (built % ARC_EVERY == 0) {
					TransmutationLightning.arc(level, at, red);
				}
				front = piece.pos();
				built++;
				next++;
				budget--;
			}
			if (front != null && ticks++ % CRACKLE_EVERY == 0) {
				crackle(level, front);
			}
			if (next >= pieces.size()) {
				stop(Component.translatable("transmutation.fmab.schematic.done", built));
				site.finished(level, true);
				return true;
			}
			return false;
		}

		/** Le cercle et le front du chantier crépitent ensemble : l'alchimie à l'œuvre, de l'un à l'autre. */
		private void crackle(ServerLevel level, BlockPos front) {
			TransmutationLightning.discharge(level, ctx.circle(), 1.5, 0.6, red);
			DischargeEntity.spawn(level, Vec3.atCenterOf(front), 2, 3, 8, red);
			level.playSound(null, front, FmabSounds.TRANSMUTE, SoundSource.BLOCKS, 0.5f,
					0.9f + level.getRandom().nextFloat() * 0.2f);
		}

		private static final String PAID = "";
		private static final String SKIP = "-";

		/**
		 * Paie un bloc, élément par élément, tout ou rien : la matière d'abord, puis les âmes de la
		 * Pierre tenue ou du corps d'une Pierre vivante, pour ce qui manque.
		 *
		 * @return {@link #PAID} ; {@link #SKIP} si ce bloc ne se recompose pas (sans matière connue, ou
		 *         d'or) ; sinon l'élément qui manque
		 */
		private String pay(BlockState state, Map<String, MaterialPool> pools) {
			Item item = state.getBlock().asItem();
			Optional<Composition> composition = compositions.computeIfAbsent(item,
					i -> Recomposition.composition(ctx.level(), i));
			if (composition.isEmpty()) {
				return SKIP;
			}
			int units = units(state);
			if (units == 0) {
				return PAID;
			}
			Map<String, Integer> need = new LinkedHashMap<>();
			composition.get().cost().forEach((element, mass) -> need.put(element, mass * units));
			for (var entry : need.entrySet()) {
				int shortfall = entry.getValue() - bank.getOrDefault(entry.getKey(), 0);
				if (shortfall > 0 && pools.computeIfAbsent(entry.getKey(),
						e -> MaterialPool.collect(ctx, e, null, true, null)).available() < shortfall) {
					return entry.getKey();
				}
			}
			for (var entry : need.entrySet()) {
				String element = entry.getKey();
				int banked = bank.getOrDefault(element, 0);
				int shortfall = entry.getValue() - banked;
				if (shortfall <= 0) {
					bank.put(element, -shortfall);
					continue;
				}
				if (element.equals("gold")) {
					// L'or qui manque, payé d'âmes : de l'or fait, que la loi punit.
					gold += Math.max(0, shortfall - pools.get(element).matter());
				}
				int taken = pools.get(element).take(shortfall);
				if (taken < 0) {
					return element;
				}
				bank.put(element, taken - shortfall);
			}
			return PAID;
		}

		private void stop(Component message) {
			caster.sendSystemMessage(message);
			ctx.level().sendParticles(ParticleTypes.ELECTRIC_SPARK, ctx.circle().getX() + 0.5,
					ctx.circle().getY() + 0.3, ctx.circle().getZ() + 0.5, 40, 1, 0.3, 1, 0.1);
			// L'or bâti de l'or qu'on avait n'est pas de l'or fait ; celui payé d'âmes l'est.
			GoldTransmutation.made(ctx, gold,
					Component.translatable("transmutation.fmab.schematic.gold_wanted", Math.max(1, gold / 9)));
		}
	}
}
