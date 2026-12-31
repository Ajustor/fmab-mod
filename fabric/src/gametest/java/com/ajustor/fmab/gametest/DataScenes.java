package com.ajustor.fmab.gametest;

import com.ajustor.fmab.Fmab;
import com.ajustor.fmab.item.Tomes;
import com.ajustor.fmab.registry.FmabItems;
import com.ajustor.fmab.registry.FmabRegistries;
import com.ajustor.fmab.registry.FmabTags;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.ajustor.fmab.gametest.GametestAsserts.check;

/**
 * Les données du mod, toutes chargées par le jeu : chaque progrès, recette, table de butin et échange
 * de villageois écrit dans {@code data/fmab/} doit exister une fois le monde ouvert. Le jeu ne fait
 * qu'écrire dans son journal un fichier qu'il ne sait pas lire ; ici, il fait échouer la scène. C'est le
 * garde-fou des formats de données qui changent d'une version de Minecraft à l'autre (voir
 * tools/data/migrate.py). Lancer avec {@code ./gradlew :fabric:<minecraft>:runClientGameTest -PfmabGametest=data}.
 */
public class DataScenes implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!RenderShowcase.selected("data")) {
			return;
		}
		try (TestSingleplayerContext sp = context.worldBuilder().create()) {
			expect(sp, "advancement", server -> server.getAdvancements().getAllAdvancements().stream()
					.map(holder -> holder.id()).collect(Collectors.toSet()));
			expect(sp, "recipe", server -> server.getRecipeManager().getRecipes().stream()
					.map(holder -> holder.id().identifier()).collect(Collectors.toSet()));
			expect(sp, "loot_table", server -> server.reloadableRegistries().lookup().lookupOrThrow(Registries.LOOT_TABLE)
					.listElementIds().map(key -> key.identifier()).collect(Collectors.toSet()));
			expect(sp, "villager_trade", server -> server.registryAccess().lookupOrThrow(Registries.VILLAGER_TRADE)
					.listElementIds().map(key -> key.identifier()).collect(Collectors.toSet()));
			// L'arbre chargé (overlays compris) suit l'ordre du jeu : le Labo 5 après l'examen d'État, etc.
			parent(sp, "visit_laboratory_5", "rank_state");
			parent(sp, "slain_barry", "visit_laboratory_5");
			parent(sp, "philosopher_stone", "visit_blood_crest");
			parent(sp, "rank_gate", "transmuted");
			parent(sp, "visit_central", "root");
			if (!FabricLoader.getInstance().isModLoaded("mcu")) {
				withoutMcu(sp);
			}
		}
	}

	/** Sans le mod MCU, ses métaux ne se voient nulle part, et ce qui les cite n'empêche rien de se charger. */
	private static void withoutMcu(TestSingleplayerContext sp) {
		List<String> wrong = sp.getServer().computeOnServer(server -> {
			List<String> out = new ArrayList<>();
			var access = server.registryAccess();
			for (String glyph : Tomes.OTHER_WORLD_METALS.glyphs()) {
				if (access.lookupOrThrow(FmabRegistries.GLYPH).containsKey(Identifier.parse(glyph))) {
					out.add("glyphe " + glyph);
				}
			}
			for (String element : List.of("titanium", "palladium", "vibranium", "uru")) {
				for (String circle : List.of("_dismantling", "_recomposition")) {
					if (access.lookupOrThrow(FmabRegistries.COMBINATION).containsKey(Fmab.id(element + circle))) {
						out.add("combinaison " + element + circle);
					}
				}
				if (access.lookupOrThrow(FmabRegistries.EXCHANGE).containsKey(Fmab.id(element))) {
					out.add("table d'échange " + element);
				}
			}
			if (Tomes.available().contains(Tomes.OTHER_WORLD_METALS)) {
				out.add("tome");
			}
			var sold = access.lookupOrThrow(Registries.VILLAGER_TRADE)
					.get(TagKey.create(Registries.VILLAGER_TRADE, Identifier.withDefaultNamespace("librarian/level_4")))
					.stream().flatMap(set -> set.stream()).flatMap(holder -> holder.unwrapKey().stream())
					.map(key -> key.identifier()).collect(Collectors.toSet());
			if (sold.contains(Fmab.id("librarian/tome_other_world_metals"))) {
				out.add("échange du bibliothécaire");
			}
			// Un tag dont une entrée obligatoire manque ne se charge pas : ceux-ci doivent tenir sans MCU.
			if (!sold.contains(Fmab.id("librarian/tome_deep_metals"))) {
				out.add("les autres échanges du bibliothécaire manquent");
			}
			if (!Blocks.IRON_ORE.defaultBlockState().is(FmabTags.ORES)) {
				out.add("fmab:ores ne connaît plus le minerai de fer");
			}
			if (!new ItemStack(FmabItems.PHILOSOPHER_STONE).is(FmabTags.NOT_RECOMPOSABLE)) {
				out.add("la Pierre philosophale se recopierait");
			}
			return out;
		});
		check(wrong.isEmpty(), "sans MCU : " + wrong);
	}

	/** Le progrès {@code name} a {@code parent} pour parent, une fois chargé par le jeu. */
	private static void parent(TestSingleplayerContext sp, String name, String parent) {
		String loaded = sp.getServer().computeOnServer(server -> {
			var holder = server.getAdvancements().get(Identifier.fromNamespaceAndPath("fmab", "alchemist/" + name));
			return holder == null ? "absent" : holder.value().parent().map(Identifier::toString).orElse("aucun");
		});
		check(loaded.equals("fmab:alchemist/" + parent), name + " devrait suivre " + parent + ", pas " + loaded);
	}

	/** Tous les fichiers de {@code data/fmab/<dossier>} sont chargés. */
	private static void expect(TestSingleplayerContext sp, String folder, Function<MinecraftServer, Set<Identifier>> loaded) {
		Set<Identifier> written = written(folder);
		check(!written.isEmpty(), "le mod devrait avoir des " + folder);
		Set<Identifier> present = sp.getServer().computeOnServer(loaded::apply);
		Set<Identifier> missing = new TreeSet<>(written);
		missing.removeAll(present);
		check(missing.isEmpty(), folder + " écrits mais pas chargés par le jeu : " + missing);
	}

	/**
	 * Les identifiants des fichiers JSON de {@code data/fmab/<dossier>}, dans les ressources du mod, sauf
	 * ceux qu'une condition de chargement réserve à un mod absent.
	 */
	private static Set<Identifier> written(String folder) {
		Set<Identifier> ids = new TreeSet<>();
		for (Path root : FabricLoader.getInstance().getModContainer("fmab").orElseThrow().getRootPaths()) {
			Path dir = root.resolve("data").resolve("fmab").resolve(folder);
			if (!Files.isDirectory(dir)) {
				continue;
			}
			try (Stream<Path> files = Files.walk(dir)) {
				files.filter(p -> p.toString().endsWith(".json")).filter(DataScenes::meantToLoad).forEach(p -> {
					String rel = dir.relativize(p).toString().replace('\\', '/');
					ids.add(Identifier.fromNamespaceAndPath("fmab", rel.substring(0, rel.length() - ".json".length())));
				});
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}
		return ids;
	}

	/** Faux si le fichier ne se charge qu'avec un mod ({@code fabric:any_mods_loaded}) qui n'est pas là. */
	private static boolean meantToLoad(Path file) {
		JsonObject json;
		try {
			json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		if (!json.has("fabric:load_conditions")) {
			return true;
		}
		for (JsonElement condition : json.getAsJsonArray("fabric:load_conditions")) {
			JsonObject c = condition.getAsJsonObject();
			if (c.get("condition").getAsString().equals("fabric:any_mods_loaded") && c.getAsJsonArray("values").asList()
					.stream().noneMatch(mod -> FabricLoader.getInstance().isModLoaded(mod.getAsString()))) {
				return false;
			}
		}
		return true;
	}
}
