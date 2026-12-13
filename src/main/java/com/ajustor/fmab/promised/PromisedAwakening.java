package com.ajustor.fmab.promised;

import com.ajustor.fmab.entity.GateHandEntity;
import com.ajustor.fmab.network.CinematicPayload;
import com.ajustor.fmab.platform.event.ServerEvents;
import com.ajustor.fmab.stone.Eclipse;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Le premier éveil du cercle national, en grand, comme dans le manga : le cœur bat, le regard monte vers
 * l'éclipse, un œil immense s'ouvre autour d'elle (la lune noire en est la pupille), puis le regard
 * redescend et des bras noirs, ceux de la transmutation humaine, jaillissent du sol tout autour et se
 * dressent vers lui. Un éclair, et le titre.
 *
 * <p>Le client dessine l'œil et règle le regard (voir {@code Cinematics}) ; le serveur fait sortir les
 * bras et joue les sons. Les deux suivent le même minutage, en ticks depuis le début, défini ici.
 */
public final class PromisedAwakening {
	/**
	 * Où regarder hors du jour de l'éclipse (la commande) : là où elle commence, à 75° au-dessus de l'horizon
	 * à l'est (180° × 5000 / 12000).
	 */
	public static final float ECLIPSE_ELEVATION = 75;
	/** Le regard a fini de monter vers l'éclipse. */
	public static final int LOOK_UP = 40;
	/** L'œil s'ouvre de {@link #LOOK_UP} à ce moment. */
	public static final int EYE_OPEN = 75;
	/** Le regard quitte l'œil et redescend vers le sol. */
	public static final int DESCEND = 140;
	/** Les bras jaillissent, en {@link #WAVES} vagues de {@link #WAVE_GAP} ticks. */
	public static final int HANDS = 150;
	public static final int WAVES = 4;
	public static final int WAVE_GAP = 12;
	/** Le regard est rendu au joueur. */
	public static final int RELEASE = 230;
	/** L'éclair, puis le titre jusqu'à la fin. */
	public static final int FLASH = 250;
	public static final int LENGTH = 320;

	/** Bras par vague, autour de chaque joueur, entre ces deux distances. */
	static final int HANDS_PER_WAVE = 7;
	static final double NEAR = 3;
	static final double FAR = 14;
	/** Au-delà de ce nombre de bras autour d'un joueur (des joueurs proches les uns des autres), plus de nouveaux. */
	static final int MAX_HANDS_NEAR = 40;
	/** La hauteur des bras : ils se dressent vers l'œil. */
	static final float HEIGHT_MIN = 3.5f;
	static final float HEIGHT_MAX = 6.5f;
	/** Dans la première vague, ces bras-là viennent chercher le joueur, comme ceux de la transmutation humaine. */
	static final int GRABBING = 3;
	private static final int HEARTBEAT = 18;
	/** Le reste de l'éclipse : jusqu'à tant de bras autour de chaque joueur, entre ces deux distances. */
	static final int AMBIENT_HANDS = 14;
	static final int AMBIENT_PER_PASS = 3;
	static final double AMBIENT_NEAR = 6;
	static final double AMBIENT_FAR = 22;

	/** Le temps écoulé depuis le début de la cinématique en cours, ou -1. */
	private static int age = -1;
	private static MinecraftServer running;

	private PromisedAwakening() {
	}

	/** La cinématique est-elle en cours ? Les soldats immortels attendent qu'elle finisse. */
	public static boolean playing() {
		return age >= 0;
	}

	/** Lance la cinématique pour tous les joueurs du serveur. */
	public static void start(MinecraftServer server) {
		running = server;
		age = 0;
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			CinematicPayload.play(p, CinematicPayload.PROMISED_AWAKENING, LENGTH);
		}
	}

	/**
	 * Où est la lune de l'éclipse à cette heure, en degrés le long de sa route : 0 à l'horizon est, 90 au
	 * zénith, 180 à l'horizon ouest (sa direction est (cos, sin, 0)). L'œil la suit toute l'éclipse ;
	 * hors du jour de l'éclipse, il se pose là où elle commence.
	 */
	public static float eclipseAngle(long clock) {
		float separation = Eclipse.separation(clock);
		if (Float.isNaN(separation)) {
			return ECLIPSE_ELEVATION;
		}
		float sun = 180f * Math.floorMod(clock, 24000L) / 12000;
		return sun + (float) Math.toDegrees(separation);
	}

	/** Le regard tourné vers ce point de la route de la lune : {yaw, pitch}, à la façon de Minecraft. */
	public static float[] lookAt(float angle) {
		return angle <= 90 ? new float[] {-90, -angle} : new float[] {90, -(180 - angle)};
	}

	/** L'ouverture de l'œil, de 0 à 1 : il s'entrouvre, hésite, puis s'ouvre tout grand. */
	public static float eyeOpening(float t) {
		float p = Math.clamp((t - LOOK_UP) / (EYE_OPEN - LOOK_UP), 0, 1);
		if (p < 0.3f) {
			float a = p / 0.3f;
			return 0.25f * (1 - (1 - a) * (1 - a));
		}
		if (p < 0.5f) {
			return 0.25f;
		}
		float b = (p - 0.5f) / 0.5f;
		return 0.25f + 0.75f * (1 - (1 - b) * (1 - b) * (1 - b));
	}

	/** La vague de bras qui sort à cet instant, de 0 à {@link #WAVES} - 1, ou -1. */
	static int wave(int age) {
		if (age < HANDS || (age - HANDS) % WAVE_GAP != 0) {
			return -1;
		}
		int wave = (age - HANDS) / WAVE_GAP;
		return wave < WAVES ? wave : -1;
	}

	/**
	 * Où sort un bras de cette vague, autour du joueur (en x et z) : les vagues s'élargissent, et les bras
	 * d'une vague se répartissent sur tout le tour, avec un peu de hasard.
	 */
	static Vec3 spot(int wave, int index, RandomSource random) {
		double turn = (index + random.nextDouble() * 0.7) / HANDS_PER_WAVE + wave * 0.37;
		double angle = turn * Math.PI * 2;
		double ring = NEAR + (FAR - NEAR) * (wave + random.nextDouble()) / WAVES;
		return new Vec3(Math.cos(angle) * ring, 0, Math.sin(angle) * ring);
	}

	public static void register() {
		ServerEvents.STOPPED.register(server -> {
			age = -1;
			running = null;
		});
		ServerEvents.END_TICK.register(server -> {
			if (age < 0 || server != running) {
				return;
			}
			tick(server, age);
			if (++age > LENGTH) {
				age = -1;
				running = null;
			}
		});
	}

	private static void tick(MinecraftServer server, int age) {
		int wave = wave(age);
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (age < DESCEND && age % HEARTBEAT == 0) {
				sound(p, SoundEvents.WARDEN_HEARTBEAT, 1.0f, 0.5f);
			}
			if (age == LOOK_UP) {
				sound(p, SoundEvents.ELDER_GUARDIAN_CURSE, 0.8f, 0.5f);
			}
			if (age == HANDS) {
				sound(p, SoundEvents.WARDEN_EMERGE, 1.2f, 0.6f);
				sound(p, SoundEvents.SCULK_SHRIEKER_SHRIEK, 1.0f, 0.5f);
			}
			if (age == FLASH) {
				sound(p, SoundEvents.WITHER_SPAWN, 0.9f, 0.6f);
			}
			if (wave >= 0 && !p.isSpectator() && p.level().dimension() == Level.OVERWORLD) {
				hands((ServerLevel) p.level(), p, wave);
			}
		}
	}

	/** Le son, chez ce joueur seulement, où qu'il soit. */
	private static void sound(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.HOSTILE,
				volume, pitch);
	}

	/**
	 * Tant que dure l'éclipse du Jour promis, des bras sortent de terre autour de chaque joueur, se dressent
	 * un moment vers l'œil, et y retournent ; d'autres les remplacent.
	 */
	static void haunt(ServerLevel level, ServerPlayer player) {
		AABB around = player.getBoundingBox().inflate(AMBIENT_FAR + 4, 16, AMBIENT_FAR + 4);
		int near = level.getEntitiesOfClass(GateHandEntity.class, around).size();
		RandomSource random = level.getRandom();
		for (int i = 0; i < AMBIENT_PER_PASS && near < AMBIENT_HANDS; i++, near++) {
			double angle = random.nextDouble() * Math.PI * 2;
			double ring = AMBIENT_NEAR + random.nextDouble() * (AMBIENT_FAR - AMBIENT_NEAR);
			int lifetime = 120 + random.nextInt(140);
			raise(level, player, new Vec3(Math.cos(angle) * ring, 0, Math.sin(angle) * ring), null, lifetime, random);
		}
	}

	/** Un bras sort du sol, à cette distance du joueur, et se dresse vers l'œil (ou vers sa proie). */
	private static void raise(ServerLevel level, ServerPlayer player, Vec3 offset, ServerPlayer prey, int lifetime,
			RandomSource random) {
		BlockPos column = BlockPos.containing(player.getX() + offset.x, 0, player.getZ() + offset.z);
		BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
		// Sous un toit ou dans une grotte, ils sortent du sol à sa hauteur plutôt que du toit.
		double y = Math.abs(ground.getY() - player.getY()) > 6 ? player.getY() : ground.getY();
		float height = HEIGHT_MIN + random.nextFloat() * (HEIGHT_MAX - HEIGHT_MIN);
		GateHandEntity.reach(level, new Vec3(column.getX() + 0.5, y, column.getZ() + 0.5), prey, lifetime, 0, height);
	}

	/** Une vague de bras sort du sol autour du joueur. */
	private static void hands(ServerLevel level, ServerPlayer player, int wave) {
		AABB around = player.getBoundingBox().inflate(FAR + 4, 16, FAR + 4);
		int near = level.getEntitiesOfClass(GateHandEntity.class, around).size();
		RandomSource random = level.getRandom();
		for (int i = 0; i < HANDS_PER_WAVE && near < MAX_HANDS_NEAR; i++, near++) {
			// Ceux-là le saisissent sans le tirer : il ne perd pas pied, mais il les sent.
			boolean grabs = wave == 0 && i < GRABBING;
			raise(level, player, spot(wave, i, random), grabs ? player : null, RELEASE + 20 - age, random);
		}
	}
}
