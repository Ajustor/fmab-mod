package com.ajustor.fmab.gametest;

import com.ajustor.fmab.alchemy.ForbiddenCircles;
import com.ajustor.fmab.alchemy.drawing.Drawing;
import com.ajustor.fmab.alchemy.drawing.SimpleCircles;
import com.ajustor.fmab.alchemy.glyph.Glyph;
import com.ajustor.fmab.alchemy.glyph.Rank;
import com.ajustor.fmab.block.CircleMedium;
import com.ajustor.fmab.block.CircleSize;
import com.ajustor.fmab.block.TransmutationCircleBlock;
import com.ajustor.fmab.block.TransmutationCircleBlockEntity;
import com.ajustor.fmab.data.AlchemistData;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.registry.FmabBlocks;
import com.ajustor.fmab.registry.FmabItems;
import com.ajustor.fmab.client.screen.DesignScreen;
import com.ajustor.fmab.network.ChooseDesignPayload;
import com.ajustor.fmab.network.RequestDesignsPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.world.InteractionHand;
import com.ajustor.fmab.transmutation.AlchemyRules;
import com.ajustor.fmab.transmutation.Concentration;
import com.ajustor.fmab.transmutation.Transmutation;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.List;

import static com.ajustor.fmab.gametest.GametestAsserts.check;
import com.ajustor.fmab.platform.client.ClientPlatform;

/**
 * Fabriquer un objet par l'alchimie, en jeu : on décompose une pioche pour la comprendre (elle rend
 * sa matière), puis on en recompose une d'après modèle avec du fer et du bois. Fabriquer un objet
 * de ses mains suffit aussi à le comprendre. Sans l'avoir comprise, sans la bonne matière ou avec le mauvais élément, rien ne se fait. Chaque étape est
 * vérifiée et capturée.
 */
public class RecompositionScenes implements FabricClientGameTest {
	/** Les objets d'administration, introuvables en survie : rien à comprendre ni à recopier. */
	private static final net.minecraft.tags.TagKey<Item> NO_COMPOSITION = net.minecraft.tags.TagKey.create(
			net.minecraft.core.registries.Registries.ITEM, com.ajustor.fmab.Fmab.id("no_composition"));

	private static final BlockPos CIRCLE = new BlockPos(0, -60, 2);

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!RenderShowcase.selected("recomposition")) {
			return;
		}
		try (TestSingleplayerContext sp = context.worldBuilder()
				.adjustSettings(c -> c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL)).create()) {
			sp.getServer().runCommand("time set 6000");
			sp.getServer().runCommand("weather clear");
			sp.getServer().runCommand("difficulty peaceful");
			sp.getServer().runCommand("tp @p 0.5 -60 -1.0 0 30");
			sp.getConnection().waitForChunksRender();
			server(context, sp, (level, p) -> {
				AlchemistData data = FmabAttachments.ALCHEMIST.getOrCreate(p).withRank(Rank.ALCHEMIST);
				for (Glyph g : AlchemyRules.of(level.registryAccess()).glyphs()) {
					data = data.learn(g.id());
				}
				FmabAttachments.ALCHEMIST.set(p, data);
				p.getInventory().clearContent();
				return null;
			});

			// 0. Tout objet qu'on peut avoir en survie a une composition : on peut le comprendre et le
			// recopier. Seuls les objets d'administration (tag fmab:no_composition) et les œufs n'en ont pas.
			List<String> uncomposed = server(context, sp, (level, p) -> net.minecraft.core.registries.BuiltInRegistries.ITEM
					.stream()
					.filter(i -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i).getNamespace().equals("minecraft"))
					.filter(i -> i != Items.AIR && !(i instanceof net.minecraft.world.item.SpawnEggItem)
							&& !new ItemStack(i).is(NO_COMPOSITION))
					.filter(i -> com.ajustor.fmab.transmutation.ItemCompositions.of(level, i).isEmpty())
					.map(i -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i).toString())
					.toList());
			check(uncomposed.isEmpty(), "ces objets n'ont aucune composition : " + uncomposed);
			// Le gâteau rend ses seaux : il ne contient que le lait. Le cuivre oxydé vaut le cuivre neuf.
			String worlds = server(context, sp, (level, p) -> {
				var cake = com.ajustor.fmab.transmutation.ItemCompositions.of(level, Items.CAKE).orElseThrow();
				var exposed = com.ajustor.fmab.transmutation.ItemCompositions.of(level, item("minecraft:weathered_copper")).orElseThrow();
				var fresh = com.ajustor.fmab.transmutation.ItemCompositions.of(level, item("minecraft:copper_block")).orElseThrow();
				return cake.masses().containsKey("iron") + " " + exposed.equals(fresh);
			});
			check(worlds.equals("false true"),
					"le gâteau sans le fer des seaux, le cuivre oxydé au prix du neuf (fer dans le gâteau, même cuivre) : " + worlds);
			// Les objets ordinaires du mod se comprennent comme les autres : la table d'alchimiste
			// fabriquée paraît dans la conception (J). La Pierre philosophale, elle, ne se recopie pas.
			String ours = server(context, sp, (level, p) -> {
				com.ajustor.fmab.transmutation.Recomposition.crafted(p, new ItemStack(item("fmab:alchemist_table")));
				com.ajustor.fmab.transmutation.Recomposition.crafted(p, new ItemStack(item("fmab:amestrian_bricks")));
				com.ajustor.fmab.transmutation.Recomposition.crafted(p, new ItemStack(FmabItems.PHILOSOPHER_STONE));
				List<String> designs = com.ajustor.fmab.transmutation.Recomposition.designs(p).entries().stream()
						.map(com.ajustor.fmab.network.OpenDesignsPayload.Entry::item).toList();
				return designs.contains("fmab:alchemist_table") + " " + designs.contains("fmab:amestrian_bricks") + " "
						+ com.ajustor.fmab.transmutation.Recomposition.composition(level, FmabItems.PHILOSOPHER_STONE).isPresent();
			});
			check(ours.equals("true true false"),
					"table et briques dans la conception, pas de composition pour la Pierre : " + ours);
			context.runOnClient(mc -> {
				RenderShowcase.hideGui(mc, false);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
			});

			// 1. Comprendre : Fer + Décomposer défait une pioche de fer en sa matière.
			drop(context, sp, new ItemStack(Items.IRON_PICKAXE));
			context.takeScreenshot("recomposition_00_pickaxe_on_iron_decompose");
			cast(context, sp, "fmab:fer", "fmab:decomposer");
			check(count(context, sp, Items.IRON_PICKAXE) == 0, "la pioche devrait s'être défaite");
			check(count(context, sp, Items.IRON_INGOT) == 3, "la pioche devrait rendre trois lingots : "
					+ count(context, sp, Items.IRON_INGOT));
			check(count(context, sp, Items.OAK_PLANKS) == 1, "et une planche (deux bâtons)");
			check(server(context, sp, (level, p) -> FmabAttachments.UNDERSTOOD.getOrCreate(p)
					.contains("minecraft:iron_pickaxe")), "l'alchimiste devrait avoir compris la pioche");
			context.takeScreenshot("recomposition_01_pickaxe_broken_down");

			// 2. Recomposer : la pioche en modèle, la matière rendue autour, Fer + Recomposer.
			drop(context, sp, new ItemStack(Items.IRON_PICKAXE));
			cast(context, sp, "fmab:fer", "fmab:recomposer");
			check(count(context, sp, Items.IRON_PICKAXE) == 2, "le modèle et sa copie : "
					+ count(context, sp, Items.IRON_PICKAXE));
			check(count(context, sp, Items.IRON_INGOT) == 0 && count(context, sp, Items.OAK_PLANKS) == 0,
					"la matière devrait être consommée");
			context.takeScreenshot("recomposition_02_pickaxe_copied");

			// 3. Sans assez de matière, rien ne se fait.
			cast(context, sp, "fmab:fer", "fmab:recomposer");
			check(count(context, sp, Items.IRON_PICKAXE) == 2, "sans fer, pas de copie");
			context.takeScreenshot("recomposition_03_not_enough_matter");
			clear(context, sp);

			// 4. Un objet jamais décomposé ne se copie pas.
			drop(context, sp, new ItemStack(Items.IRON_SHOVEL));
			drop(context, sp, new ItemStack(Items.IRON_INGOT, 2));
			drop(context, sp, new ItemStack(Items.OAK_PLANKS, 2));
			cast(context, sp, "fmab:fer", "fmab:recomposer");
			check(count(context, sp, Items.IRON_SHOVEL) == 1, "une pelle jamais comprise ne se copie pas");
			context.takeScreenshot("recomposition_04_not_understood");
			clear(context, sp);

			// 4 bis. Une pelle qu'on a fabriquée soi-même, on sait comment elle est faite.
			server(context, sp, (level, p) -> {
				new ItemStack(Items.IRON_SHOVEL).onCraftedBy(p, 1);
				return null;
			});
			drop(context, sp, new ItemStack(Items.IRON_SHOVEL));
			drop(context, sp, new ItemStack(Items.IRON_INGOT, 2));
			drop(context, sp, new ItemStack(Items.OAK_PLANKS, 2));
			cast(context, sp, "fmab:fer", "fmab:recomposer");
			check(count(context, sp, Items.IRON_SHOVEL) == 2, "une pelle fabriquée de ses mains se copie");
			context.takeScreenshot("recomposition_04b_crafted_understood");
			clear(context, sp);

			// 5. Une pioche de pierre est surtout de terre : le cercle de fer ne la vise pas.
			drop(context, sp, new ItemStack(Items.STONE_PICKAXE));
			cast(context, sp, "fmab:fer", "fmab:decomposer");
			check(count(context, sp, Items.STONE_PICKAXE) == 1, "le fer ne défait pas une pioche de pierre");
			// Un bloc d'herbe à côté : depuis la 26.2, il n'est plus dans #minecraft:dirt.
			drop(context, sp, new ItemStack(Items.GRASS_BLOCK));
			cast(context, sp, "fmab:terre", "fmab:decomposer");
			check(count(context, sp, Items.STONE_PICKAXE) == 0 && count(context, sp, Items.GRASS_BLOCK) == 0
					&& count(context, sp, Items.COBBLESTONE) == 4,
					"la terre défait la pioche en trois pierres et l'herbe en une : "
							+ count(context, sp, Items.COBBLESTONE));
			check(server(context, sp, (level, p) -> FmabAttachments.UNDERSTOOD.getOrCreate(p)
					.contains("minecraft:grass_block")), "l'alchimiste devrait avoir compris le bloc d'herbe");
			// La terre a aussi emporté le sol sous le cercle, son support compris : on rebouche, et ce
			// que la pioche a rendu, tombé au fond, remonte sur le cercle.
			sp.getServer().runCommand("fill -5 -63 -3 5 -62 7 dirt");
			sp.getServer().runCommand("fill -5 -61 -3 5 -61 7 grass_block");
			server(context, sp, (level, p) -> {
				List<ItemEntity> fallen = level.getEntitiesOfClass(ItemEntity.class, around());
				fallen.forEach(e -> {
					e.setPos(CIRCLE.getX() + 0.5, CIRCLE.getY() + 0.1, CIRCLE.getZ() + 0.5);
					e.setDeltaMovement(0, 0, 0);
				});
				return null;
			});
			context.waitTicks(5);
			drop(context, sp, new ItemStack(Items.STONE_PICKAXE));
			cast(context, sp, "fmab:terre", "fmab:recomposer");
			check(count(context, sp, Items.STONE_PICKAXE) == 2, "et la recompose d'après modèle");
			context.takeScreenshot("recomposition_05_stone_pickaxe");
			clear(context, sp);

			// 5 bis. La sculk est de la chaux ; le ghast séché, organique, de la chair (pas le cristal
			// de ses larmes) ; le trident, du cristal.
			drop(context, sp, new ItemStack(Items.SCULK));
			drop(context, sp, new ItemStack(Items.DRIED_GHAST));
			drop(context, sp, new ItemStack(Items.TRIDENT));
			cast(context, sp, "fmab:cristal", "fmab:decomposer");
			check(count(context, sp, Items.DRIED_GHAST) == 1, "le cristal ne défait pas un ghast séché");
			check(count(context, sp, Items.TRIDENT) == 0, "le cristal défait le trident");
			cast(context, sp, "fmab:chair", "fmab:decomposer");
			check(count(context, sp, Items.DRIED_GHAST) == 0 && count(context, sp, Items.ROTTEN_FLESH) > 0,
					"la chair défait le ghast séché en chair : " + count(context, sp, Items.ROTTEN_FLESH));
			check(count(context, sp, Items.SCULK) == 1, "la chair ne touche pas la sculk");
			cast(context, sp, "fmab:chaux", "fmab:decomposer");
			check(count(context, sp, Items.SCULK) == 0, "la chaux défait la sculk");
			check(server(context, sp, (level, p) -> FmabAttachments.UNDERSTOOD.getOrCreate(p)
					.containsAll(List.of("minecraft:sculk", "minecraft:dried_ghast", "minecraft:trident"))),
					"l'alchimiste devrait avoir compris la sculk, le ghast séché et le trident");
			context.takeScreenshot("recomposition_05b_sculk_dried_ghast");
			clear(context, sp);

			// 6. La page de conception : on pense à la pioche de fer.
			context.runOnClient(mc -> ClientPlatform.get().send(RequestDesignsPayload.INSTANCE));
			context.waitForScreen(DesignScreen.class);
			context.takeScreenshot("recomposition_06_design_page");
			// La recherche suit les règles de JEI : $tag, @mod, -exclure.
			String found = context.computeOnClient(mc -> {
				DesignScreen page = (DesignScreen) mc.gui.screen();
				page.search("$pickaxes");
				List<String> tagged = page.shownIds();
				page.search("@minecraft -$pickaxes");
				List<String> others = page.shownIds();
				page.search("@fmab");
				List<String> mod = page.shownIds();
				page.search("$pickaxes");
				return tagged.contains("minecraft:iron_pickaxe") + " " + tagged.contains("minecraft:trident") + " "
						+ others.contains("minecraft:trident") + " " + others.contains("minecraft:iron_pickaxe") + " "
						+ mod.stream().allMatch(id -> id.startsWith("fmab:"));
			});
			check(found.equals("true false true false true"),
					"$pickaxes trouve la pioche, -$pickaxes le trident, @fmab rien de vanilla : " + found);
			// Refermée puis rouverte, la page garde la recherche (le serveur n'ouvre la page qu'une fois par seconde).
			context.setScreen(() -> null);
			context.waitTicks(25);
			context.runOnClient(mc -> ClientPlatform.get().send(RequestDesignsPayload.INSTANCE));
			context.waitForScreen(DesignScreen.class);
			List<String> kept = context.computeOnClient(mc -> ((DesignScreen) mc.gui.screen()).shownIds());
			check(kept.contains("minecraft:iron_pickaxe") && !kept.contains("minecraft:trident"),
					"la recherche $pickaxes devrait rester à la réouverture : " + kept);
			context.runOnClient(mc -> ((DesignScreen) mc.gui.screen()).search(""));
			context.runOnClient(mc -> ClientPlatform.get().send(new ChooseDesignPayload("minecraft:iron_pickaxe")));
			sp.getConnection().waitForServerboundPackets();
			context.waitTicks(25);
			context.runOnClient(mc -> ClientPlatform.get().send(RequestDesignsPayload.INSTANCE));
			context.waitTicks(5);
			context.takeScreenshot("recomposition_07_design_chosen");
			context.setScreen(() -> null);
			check(server(context, sp, (level, p) -> "minecraft:iron_pickaxe".equals(FmabAttachments.DESIGN.get(p))),
					"la conception devrait être la pioche de fer");

			// 7. Sans modèle : le cercle crée l'objet auquel on pense ; un lingot de plus le rend plus solide.
			drop(context, sp, new ItemStack(Items.IRON_INGOT, 4));
			drop(context, sp, new ItemStack(Items.OAK_PLANKS, 1));
			server(context, sp, (level, p) -> {
				p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FmabItems.CHALK));
				return null;
			});
			cast(context, sp, "fmab:fer", "fmab:recomposer");
			check(count(context, sp, Items.IRON_PICKAXE) == 1, "la pioche pensée devrait être créée");
			check(count(context, sp, Items.IRON_INGOT) == 0, "le lingot en plus devrait entrer dans la pioche");
			int max = server(context, sp, (level, p) -> level.getEntitiesOfClass(ItemEntity.class, around(),
					e -> e.getItem().is(Items.IRON_PICKAXE)).getFirst().getItem().getMaxDamage());
			check(max == 250 + 83, "un tiers de fer en plus, un tiers de durabilité en plus : " + max);
			context.takeScreenshot("recomposition_08_created_from_design_sturdier");
			clear(context, sp);

			// 8. Avec une Pierre philosophale en main : créée de toutes pièces, sans matière.
			server(context, sp, (level, p) -> {
				p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(FmabItems.PHILOSOPHER_STONE));
				return null;
			});
			cast(context, sp, "fmab:fer", "fmab:recomposer");
			check(count(context, sp, Items.IRON_PICKAXE) == 1, "la Pierre crée la pioche sans matière");
			context.takeScreenshot("recomposition_09_from_nothing_with_the_stone");
			clear(context, sp);
			server(context, sp, (level, p) -> {
				p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
				FmabAttachments.DESIGN.remove(p);
				return null;
			});

			// 9. Bois : un coffre (huit planches) se défait en deux bûches et se recompose.
			drop(context, sp, new ItemStack(Items.CHEST));
			cast(context, sp, "fmab:bois", "fmab:decomposer");
			check(count(context, sp, Items.CHEST) == 0 && count(context, sp, Items.OAK_LOG) == 2,
					"le coffre devrait rendre deux bûches : " + count(context, sp, Items.OAK_LOG));
			drop(context, sp, new ItemStack(Items.CHEST));
			cast(context, sp, "fmab:bois", "fmab:recomposer");
			check(count(context, sp, Items.CHEST) == 2 && count(context, sp, Items.OAK_LOG) == 0,
					"le bois devrait recomposer le coffre");
			context.takeScreenshot("recomposition_10_wood_chest");
			clear(context, sp);

			// 9 bis. Une bûche (8 de bois) pour une dalle (1 de bois) : la matière en trop fait huit dalles.
			server(context, sp, (level, p) -> {
				new ItemStack(Items.OAK_SLAB).onCraftedBy(p, 1);
				return null;
			});
			drop(context, sp, new ItemStack(Items.OAK_SLAB));
			drop(context, sp, new ItemStack(Items.OAK_LOG));
			cast(context, sp, "fmab:bois", "fmab:recomposer");
			check(count(context, sp, Items.OAK_SLAB) == 1 + 8 && count(context, sp, Items.OAK_LOG) == 0,
					"une bûche devrait donner huit dalles : " + count(context, sp, Items.OAK_SLAB) + " dalles");
			context.takeScreenshot("recomposition_10b_log_into_slabs");
			clear(context, sp);

			// 9 ter. L'ampleur : qui a vu la Porte et l'a réglée à ×16 fait seize dalles d'un coup, de
			// deux bûches ; la troisième reste sur le cercle.
			server(context, sp, (level, p) -> {
				FmabAttachments.ALCHEMIST.set(p, FmabAttachments.ALCHEMIST.getOrCreate(p).withRank(Rank.GATE));
				com.ajustor.fmab.transmutation.Scale.choose(p, 16);
				return null;
			});
			drop(context, sp, new ItemStack(Items.OAK_SLAB));
			drop(context, sp, new ItemStack(Items.OAK_LOG, 3));
			cast(context, sp, "fmab:bois", "fmab:recomposer");
			check(count(context, sp, Items.OAK_SLAB) == 1 + 16 && count(context, sp, Items.OAK_LOG) == 1,
					"à l'ampleur ×16, deux bûches devraient faire seize dalles : " + count(context, sp, Items.OAK_SLAB)
							+ " dalles, " + count(context, sp, Items.OAK_LOG) + " bûches");
			context.takeScreenshot("recomposition_10c_scale_sixteen");
			clear(context, sp);

			// 9 quater. Sans matière, une Pierre en main paie toutes les copies en âmes : seize dalles.
			server(context, sp, (level, p) -> {
				p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(FmabItems.PHILOSOPHER_STONE));
				return null;
			});
			drop(context, sp, new ItemStack(Items.OAK_SLAB));
			cast(context, sp, "fmab:bois", "fmab:recomposer");
			check(count(context, sp, Items.OAK_SLAB) == 1 + 16,
					"la Pierre devrait payer les seize dalles en âmes : " + count(context, sp, Items.OAK_SLAB) + " dalles");
			context.takeScreenshot("recomposition_10d_scale_from_the_stone");
			clear(context, sp);

			// 9 quinquies. L'or : la Pierre en main crée le casque d'or pensé, sans fer ni matière. La loi
			// ne l'interdit pas : l'armée ne recherche personne.
			server(context, sp, (level, p) -> {
				new ItemStack(Items.GOLDEN_HELMET).onCraftedBy(p, 1);
				FmabAttachments.DESIGN.set(p, "minecraft:golden_helmet");
				FmabAttachments.WANTED.remove(p);
				return null;
			});
			cast(context, sp, "fmab:or", "fmab:recomposer");
			check(count(context, sp, Items.GOLDEN_HELMET) == 1,
					"la Pierre devrait créer le casque d'or pensé : " + count(context, sp, Items.GOLDEN_HELMET));
			check(server(context, sp, (level, p) -> !p.isCreative() && FmabAttachments.WANTED.get(p) == null),
					"créer de l'or ne devrait pas rendre recherché par l'armée");
			context.takeScreenshot("recomposition_10e_gold_from_the_stone");
			clear(context, sp);
			server(context, sp, (level, p) -> {
				p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
				FmabAttachments.SCALE.remove(p);
				return null;
			});

			// 9 sexies. Sans Pierre, le même casque se paie de son or : quatre lingots ne suffisent pas et
			// restent là, le cinquième fait le compte.
			drop(context, sp, new ItemStack(Items.GOLD_INGOT, 4));
			cast(context, sp, "fmab:or", "fmab:recomposer");
			check(count(context, sp, Items.GOLDEN_HELMET) == 0 && count(context, sp, Items.GOLD_INGOT) == 4,
					"quatre lingots ne devraient pas faire un casque d'or : " + count(context, sp, Items.GOLDEN_HELMET)
							+ " casque, " + count(context, sp, Items.GOLD_INGOT) + " lingots");
			drop(context, sp, new ItemStack(Items.GOLD_INGOT));
			cast(context, sp, "fmab:or", "fmab:recomposer");
			check(count(context, sp, Items.GOLDEN_HELMET) == 1 && count(context, sp, Items.GOLD_INGOT) == 0,
					"cinq lingots devraient faire un casque d'or : " + count(context, sp, Items.GOLDEN_HELMET)
							+ " casque, " + count(context, sp, Items.GOLD_INGOT) + " lingots");
			check(server(context, sp, (level, p) -> FmabAttachments.WANTED.get(p) == null),
					"recomposer un objet d'or ne devrait pas rendre recherché par l'armée");
			context.takeScreenshot("recomposition_10f_gold_paid_in_gold");
			clear(context, sp);
			server(context, sp, (level, p) -> {
				FmabAttachments.DESIGN.remove(p);
				FmabAttachments.ALCHEMIST.set(p, FmabAttachments.ALCHEMIST.getOrCreate(p).withRank(Rank.ALCHEMIST));
				return null;
			});

			// 10. Fibre : un lit est surtout de laine ; le bois de son cadre vient avec.
			drop(context, sp, new ItemStack(Items.BED.white()));
			cast(context, sp, "fmab:bois", "fmab:decomposer");
			check(count(context, sp, Items.BED.white()) == 1, "le bois ne vise pas un lit, surtout fait de laine");
			cast(context, sp, "fmab:fibre", "fmab:decomposer");
			check(count(context, sp, Items.BED.white()) == 0 && count(context, sp, Items.WOOL.white()) == 3
					&& count(context, sp, Items.OAK_PLANKS) == 3, "le lit devrait rendre trois laines et trois planches");
			drop(context, sp, new ItemStack(Items.BED.white()));
			cast(context, sp, "fmab:fibre", "fmab:recomposer");
			check(count(context, sp, Items.BED.white()) == 2, "la fibre devrait recomposer le lit");
			context.takeScreenshot("recomposition_11_fiber_bed");
			clear(context, sp);

			// 11. Carbone : le diamant se comprend sans se défaire, puis se recompose avec du charbon.
			drop(context, sp, new ItemStack(Items.DIAMOND));
			cast(context, sp, "fmab:carbone", "fmab:decomposer");
			check(count(context, sp, Items.DIAMOND) == 1, "le diamant reste un diamant");
			check(server(context, sp, (level, p) -> FmabAttachments.UNDERSTOOD.getOrCreate(p)
					.contains("minecraft:diamond")), "l'alchimiste devrait avoir compris le diamant");
			drop(context, sp, new ItemStack(Items.COAL, 64));
			cast(context, sp, "fmab:carbone", "fmab:recomposer");
			check(count(context, sp, Items.DIAMOND) == 2 && count(context, sp, Items.COAL) == 0,
					"64 charbons devraient faire un diamant : " + count(context, sp, Items.DIAMOND) + " diamants, "
							+ count(context, sp, Items.COAL) + " charbons");
			context.takeScreenshot("recomposition_12_carbon_diamond");
			clear(context, sp);

			// 11 bis. Le modèle donne son contenu : un livre de Raccommodage se recopie en livre de
			// Raccommodage, et l'enchantement se paie en cristal (9 pour le livre, 48 pour le trésor).
			ItemStack book = server(context, sp, (level, p) -> {
				var understood = new java.util.HashSet<>(FmabAttachments.UNDERSTOOD.getOrCreate(p));
				understood.add("minecraft:enchanted_book");
				FmabAttachments.UNDERSTOOD.set(p, java.util.Set.copyOf(understood));
				var mending = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
						.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.MENDING);
				return net.minecraft.world.item.enchantment.EnchantmentHelper.createBook(
						new net.minecraft.world.item.enchantment.EnchantmentInstance(mending, 1));
			});
			drop(context, sp, book);
			drop(context, sp, new ItemStack(Items.AMETHYST_SHARD, 64));
			drop(context, sp, new ItemStack(Items.STRING, 4));
			drop(context, sp, new ItemStack(Items.WHEAT, 3));
			cast(context, sp, "fmab:cristal", "fmab:recomposer");
			String mended = server(context, sp, (level, p) -> {
				long books = level.getEntitiesOfClass(ItemEntity.class, around(), e -> e.getItem().is(Items.ENCHANTED_BOOK)
						&& e.getItem().getOrDefault(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS,
								net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY).keySet().stream()
						.anyMatch(h -> h.is(net.minecraft.world.item.enchantment.Enchantments.MENDING))).size();
				return books + " " + count(level, Items.AMETHYST_SHARD);
			});
			check(mended.equals("2 7"), "le livre de Raccommodage devrait se recopier pour 57 cristaux (livres, éclats restants) : " + mended);
			context.takeScreenshot("recomposition_12b_enchanted_book_copied");
			clear(context, sp);

			// 12. Le fer brut est du fer sous une autre forme : le cercle de Fer en fait des lingots.
			drop(context, sp, new ItemStack(Items.RAW_IRON, 3));
			cast(context, sp, "fmab:fer", "fmab:decomposer");
			check(count(context, sp, Items.RAW_IRON) == 0 && count(context, sp, Items.IRON_INGOT) == 3,
					"trois fers bruts devraient rendre trois lingots");
			context.takeScreenshot("recomposition_13_raw_iron_refined");
			clear(context, sp);

			// 12 bis. Un lingot de netherite, c'est quatre débris (et quatre lingots d'or perdus) : il en
			// rend quatre, pas huit.
			drop(context, sp, new ItemStack(Items.NETHERITE_INGOT));
			cast(context, sp, "fmab:netherite", "fmab:decomposer");
			check(count(context, sp, Items.NETHERITE_INGOT) == 0 && count(context, sp, Items.NETHERITE_SCRAP) == 4,
					"un lingot de netherite devrait rendre quatre débris : " + count(context, sp, Items.NETHERITE_SCRAP));
			clear(context, sp);

			// 12 ter. Une pomme dorée est surtout de l'or : le blé ne la recompose pas.
			server(context, sp, (level, p) -> {
				new ItemStack(Items.GOLDEN_APPLE).onCraftedBy(p, 1);
				return null;
			});
			drop(context, sp, new ItemStack(Items.GOLDEN_APPLE));
			drop(context, sp, new ItemStack(Items.WHEAT, 2));
			cast(context, sp, "fmab:plante", "fmab:recomposer");
			check(count(context, sp, Items.GOLDEN_APPLE) == 1 && count(context, sp, Items.WHEAT) == 2,
					"du blé ne devrait pas faire une pomme dorée : " + count(context, sp, Items.GOLDEN_APPLE));
			context.takeScreenshot("recomposition_13b_golden_apple_refused");
			clear(context, sp);

			// 13. Une pioche en diamant : surtout du carbone, et le bois de son manche.
			drop(context, sp, new ItemStack(Items.DIAMOND_PICKAXE));
			cast(context, sp, "fmab:carbone", "fmab:decomposer");
			check(count(context, sp, Items.DIAMOND) == 3 && count(context, sp, Items.OAK_PLANKS) == 1,
					"la pioche en diamant devrait rendre trois diamants et une planche");
			context.takeScreenshot("recomposition_14_diamond_pickaxe");
			clear(context, sp);

			// 14. Cristal, Plante, Chair : l'améthyste, le pain, le gâteau…
			drop(context, sp, new ItemStack(Items.SPYGLASS));
			cast(context, sp, "fmab:cuivre", "fmab:decomposer");
			check(count(context, sp, Items.SPYGLASS) == 0, "la longue-vue est surtout de cuivre");
			clear(context, sp);
			drop(context, sp, new ItemStack(Items.BREAD));
			cast(context, sp, "fmab:plante", "fmab:decomposer");
			check(count(context, sp, Items.BREAD) == 0 && count(context, sp, Items.WHEAT) == 3,
					"le pain devrait rendre trois blés");
			context.takeScreenshot("recomposition_15_plant_bread");
			clear(context, sp);

			// 14 bis. Eau : la glace bleue se défait en neuf glaces compactées, et se recompose de neuf glaces compactées.
			drop(context, sp, new ItemStack(Items.BLUE_ICE));
			cast(context, sp, "fmab:eau", "fmab:decomposer");
			check(count(context, sp, Items.BLUE_ICE) == 0 && count(context, sp, Items.PACKED_ICE) == 9,
					"la glace bleue devrait rendre neuf glaces compactées : " + count(context, sp, Items.PACKED_ICE));
			drop(context, sp, new ItemStack(Items.BLUE_ICE));
			cast(context, sp, "fmab:eau", "fmab:recomposer");
			check(count(context, sp, Items.BLUE_ICE) == 2 && count(context, sp, Items.PACKED_ICE) == 0,
					"neuf glaces compactées devraient refaire une glace bleue : " + count(context, sp, Items.BLUE_ICE));
			context.takeScreenshot("recomposition_15b_water_packed_ice");
			clear(context, sp);

			// 14 ter. La commande fait comprendre tous les objets d'un mod, sans les défaire.
			sp.getServer().runCommand("fmab understand @a mod minecraft");
			check(server(context, sp, (level, p) -> FmabAttachments.UNDERSTOOD.getOrCreate(p)
					.containsAll(List.of("minecraft:golden_apple", "minecraft:podzol"))),
					"/fmab understand devrait faire comprendre les objets du jeu");

			// 15. Le nouveau cercle de transmutation humaine, vu d'en haut (tracé, pas activé).
			server(context, sp, (level, p) -> {
				BlockState state = ((TransmutationCircleBlock) FmabBlocks.TRANSMUTATION_CIRCLE)
						.stateFor(Direction.UP, Direction.SOUTH, CircleMedium.CHALK);
				level.setBlockAndUpdate(CIRCLE, state);
				if (level.getBlockEntity(CIRCLE) instanceof TransmutationCircleBlockEntity be) {
					be.setSize(CircleSize.LARGE);
					be.setDrawing(ForbiddenCircles.HUMAN_TRANSMUTATION);
				}
				return null;
			});
			sp.getServer().runCommand("gamemode spectator @p");
			sp.getServer().runCommand("tp @p 0.5 -57.2 2.5 0 90");
			context.runOnClient(mc -> RenderShowcase.hideGui(mc, true));
			context.waitTicks(60);
			context.takeScreenshot("recomposition_16_human_transmutation_circle");
		}
	}

	@FunctionalInterface
	private interface OnServer<T> {
		T run(ServerLevel level, ServerPlayer player);
	}

	private static Item item(String id) {
		return net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(id));
	}

	private static <T> T server(ClientGameTestContext context, TestSingleplayerContext sp, OnServer<T> action) {
		T result = sp.getServer().computeOnServer(server -> {
			ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
			return action.run(player.level(), player);
		});
		sp.getConnection().waitForClientboundPackets();
		context.waitTicks(2);
		return result;
	}

	/** Pose un objet au centre du cercle, sans qu'on puisse le ramasser. */
	private static void drop(ClientGameTestContext context, TestSingleplayerContext sp, ItemStack stack) {
		server(context, sp, (level, p) -> {
			ItemEntity entity = new ItemEntity(level, CIRCLE.getX() + 0.5, CIRCLE.getY() + 0.1, CIRCLE.getZ() + 0.5, stack);
			entity.setDeltaMovement(0, 0, 0);
			entity.setNeverPickUp();
			level.addFreshEntity(entity);
			return null;
		});
		context.waitTicks(5);
	}

	/** Trace le cercle (élément + action) à la craie et pose la paume dessus. */
	private static void cast(ClientGameTestContext context, TestSingleplayerContext sp, String element, String action) {
		server(context, sp, (level, p) -> {
			AlchemyRules rules = AlchemyRules.of(level.registryAccess());
			Glyph e = rules.glyph(element).orElseThrow();
			Glyph a = rules.glyph(action).orElseThrow();
			Drawing drawing = SimpleCircles.of(e, a, SimpleCircles.sidesFor(e, a));
			BlockState state = ((TransmutationCircleBlock) FmabBlocks.TRANSMUTATION_CIRCLE)
					.stateFor(Direction.UP, Direction.SOUTH, CircleMedium.CHALK);
			level.setBlockAndUpdate(CIRCLE, state);
			if (level.getBlockEntity(CIRCLE) instanceof TransmutationCircleBlockEntity be) {
				be.setDrawing(drawing);
			}
			AlchemistData data = FmabAttachments.ALCHEMIST.getOrCreate(p);
			FmabAttachments.ALCHEMIST.set(p, data);
			Concentration.set(p, Concentration.max(p));
			return Transmutation.activate(level, CIRCLE, state, drawing, p, CircleSize.NORMAL);
		});
		context.waitTicks(20);
	}

	private static int count(ClientGameTestContext context, TestSingleplayerContext sp, Item item) {
		return server(context, sp, (level, p) -> level.getEntitiesOfClass(ItemEntity.class, around(),
				e -> e.getItem().is(item)).stream().mapToInt(e -> e.getItem().getCount()).sum());
	}

	private static int count(ServerLevel level, Item item) {
		return level.getEntitiesOfClass(ItemEntity.class, around(), e -> e.getItem().is(item)).stream()
				.mapToInt(e -> e.getItem().getCount()).sum();
	}

	private static void clear(ClientGameTestContext context, TestSingleplayerContext sp) {
		server(context, sp, (level, p) -> {
			level.getEntitiesOfClass(ItemEntity.class, around()).forEach(ItemEntity::discard);
			return null;
		});
	}

	private static AABB around() {
		// Jusqu'au fond d'un puits creusé sous le cercle.
		return new AABB(CIRCLE).inflate(2.5, 1.5, 2.5).expandTowards(0, -3, 0);
	}
}
