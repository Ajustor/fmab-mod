package com.ajustor.fmab.compat;

import com.ajustor.fmab.platform.Platform;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * MineCities, le mod de villes : quand il est là, l'alchimie bâtit ses chantiers comme un schéma de
 * Create. On ne lit que son API publique ({@code com.ajustor.minecities.api.MineCitiesApi}), par
 * réflexion : le mod n'en dépend pas, et une version de MineCities sans cette API est ignorée.
 */
public final class MineCitiesCompat {
	public static final String MOD = "minecities";
	private static final String API = "com.ajustor.minecities.api.MineCitiesApi";
	/** Le plan de MineCities : tenu en main, les mains jointes bâtissent le chantier. */
	private static final Identifier PLAN = Identifier.fromNamespaceAndPath(MOD, "plan");
	private static final Logger LOGGER = LogUtils.getLogger();

	private static boolean looked;
	private static Method site;
	private static Method remaining;
	private static Method place;
	private static Method finish;

	private MineCitiesCompat() {
	}

	/** MineCities est là, avec l'API des chantiers. */
	public static boolean present() {
		if (!looked) {
			looked = true;
			if (Platform.get().isModLoaded(MOD)) {
				try {
					Class<?> api = Class.forName(API);
					site = api.getMethod("site", ServerPlayer.class);
					remaining = api.getMethod("remaining", ServerLevel.class, UUID.class);
					place = api.getMethod("place", ServerLevel.class, UUID.class, BlockPos.class, ServerPlayer.class);
					finish = api.getMethod("finish", ServerLevel.class, UUID.class, ServerPlayer.class);
				} catch (ReflectiveOperationException | LinkageError e) {
					LOGGER.warn("MineCities est là, mais sans l'API des chantiers : l'alchimie ne les bâtira pas", e);
					site = null;
				}
			}
		}
		return site != null;
	}

	/** Est-ce le plan de MineCities ? */
	public static boolean isPlan(ItemStack stack) {
		return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(PLAN);
	}

	/** Le chantier que ce joueur veut bâtir : sa proposition (alors commandée), sinon celui de sa ville. */
	@SuppressWarnings("unchecked")
	public static Optional<UUID> site(ServerPlayer player) {
		return present() ? (Optional<UUID>) call(site, Optional.empty(), player) : Optional.empty();
	}

	/** Ce qui reste à poser sur ce chantier, dans l'ordre des bâtisseurs. */
	@SuppressWarnings("unchecked")
	public static List<StructureBlockInfo> remaining(ServerLevel level, UUID id) {
		return present() ? (List<StructureBlockInfo>) call(remaining, List.of(), level, id) : List.of();
	}

	/** Pose ce bloc du plan, comme un bâtisseur ; faux si la ville ne le permet pas. */
	public static boolean place(ServerLevel level, UUID id, BlockPos pos, ServerPlayer by) {
		return present() && (Boolean) call(place, false, level, id, pos, by);
	}

	/** Termine le chantier s'il est tout posé : la maison est déclarée. */
	public static boolean finish(ServerLevel level, UUID id, ServerPlayer by) {
		return present() && (Boolean) call(finish, false, level, id, by);
	}

	private static Object call(Method method, Object fallback, Object... args) {
		try {
			return method.invoke(null, args);
		} catch (ReflectiveOperationException e) {
			LOGGER.warn("Appel à l'API de MineCities raté : {}", method.getName(), e);
			return fallback;
		}
	}
}
