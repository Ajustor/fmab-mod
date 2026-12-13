package com.ajustor.fmab.client;

import com.ajustor.fmab.Fmab;
import com.ajustor.fmab.alchemy.ForbiddenCircles;
import com.ajustor.fmab.alchemy.drawing.Drawing;
import com.ajustor.fmab.alchemy.drawing.Vec2;
import com.ajustor.fmab.alchemy.glyph.Glyph;
import com.ajustor.fmab.client.render.CircleTextures;
import com.ajustor.fmab.network.CinematicPayload;
import com.ajustor.fmab.promised.PromisedAwakening;
import com.ajustor.fmab.stone.StoneRite;
import com.ajustor.fmab.transmutation.AlchemyRules;
import com.ajustor.fmab.util.ScreenProjection;
import net.minecraft.client.DeltaTracker;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.List;

/**
 * Les cinématiques, jouées à l'écran par-dessus le monde et l'interface (voir {@code HudMixin}) :
 * bandes noires de cinéma, fondus, et des images dessinées à la main (l'œil de la Vérité, le torrent du savoir, le titre du Jour promis,
 * les âmes du rite de la Pierre).
 * Le serveur met en scène le reste (bras noirs, sons, mouvements).
 */
public final class Cinematics {
	/** Les symboles qui déferlent quand on voit ce qu'il y a derrière la Porte. */
	private static final String SYMBOLS = "☉☽♂♀☿♃♄△▽✡⚗∞Ω∴⊕⊗☯✶";
	private static final int BAR = 28;
	/** L'œil de la Porte (128x64, la pupille au centre) et un bras d'ombre (32x128, la main en haut). */
	private static final Identifier EYE = Fmab.id("textures/gui/cinematic/eye.png");
	private static final Identifier ARM = Fmab.id("textures/gui/cinematic/arm.png");
	/**
	 * L'œil du Jour promis (256x128) : la pupille, noire comme la lune, au centre exact, d'un rayon de
	 * {@link #PROMISED_PUPIL} pixels (celui de tools/skins/cinematic.py).
	 */
	private static final Identifier PROMISED_EYE = Fmab.id("textures/gui/cinematic/promised_eye.png");
	static final int PROMISED_PUPIL = 13;
	private static final int CIRCLE_SIZE = CircleTextures.SIZE;
	/** Les glyphes qu'on voit défiler derrière la Porte : tous ceux du monde, tracés comme dans le Traité. */
	private static List<Identifier> glyphs = List.of();
	/** Les tracés épinglés dans le cache pendant la cinématique : ils ne seront pas libérés en route. */
	private static final List<Drawing> PINNED = new ArrayList<>();
	private static final int GLYPH_INK = 0xFFF2F0EA;
	private static final int TUNNEL_INK = 0xFFD8D4CC;
	/** Le voile noir : un dégradé radial calculé une fois, qu'on étire à l'écran (voir {@link #vignette}). */
	private static final int VIGNETTE_SIZE = 128;
	private static Identifier vignette;
	/** Ce que dit la Vérité, en sous-titre, et depuis combien de temps c'est affiché. */
	private static Component subtitle;
	private static int subtitleAge;
	private static int subtitleLength;

	/** Le plan en cours (l'aspiration, le savoir, un titre), ou null. */
	private static String kind;
	private static int length;
	private static int age;
	/** Le fond : les bandes noires de la visite de la Porte, sous les autres plans. */
	private static int backgroundLength;
	private static int backgroundAge;

	private Cinematics() {
	}

	public static void start(CinematicPayload payload) {
		if (CinematicPayload.GATE.equals(payload.kind())) {
			backgroundLength = payload.ticks();
			backgroundAge = 0;
			// Les glyphes du savoir se tracent maintenant, devant la Porte encore fermée, plutôt qu'au
			// moment où ils doivent défiler.
			glyphs = glyphTextures();
			pin(ForbiddenCircles.HUMAN_TRANSMUTATION);
			return;
		}
		kind = payload.kind();
		length = payload.ticks();
		age = 0;
		if (CinematicPayload.GATE_KNOWLEDGE.equals(kind) && glyphs.isEmpty()) {
			glyphs = glyphTextures();
		}
	}

	private static List<Identifier> glyphTextures() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return List.of();
		}
		List<Identifier> out = new ArrayList<>();
		for (Glyph g : AlchemyRules.of(mc.level.registryAccess()).glyphs()) {
			Drawing d = new Drawing(g.primitives().stream()
					.map(p -> p.map(v -> v.scale(13).add(new Vec2(Drawing.CENTER, Drawing.CENTER))))
					.toList());
			out.add(CircleTextures.pin(d, GLYPH_INK));
			PINNED.add(d);
		}
		return out;
	}

	/**
	 * Une réplique de la Vérité (une clé de traduction {@code truth.fmab.*}) : on la sous-titre si une
	 * cinématique est en cours, le temps de la lire.
	 */
	public static void subtitle(Component message) {
		if (!active() || !(message.getContents() instanceof TranslatableContents t) || !t.getKey().startsWith("truth.fmab.")) {
			return;
		}
		subtitle = message;
		subtitleAge = 0;
		subtitleLength = 50 + message.getString().length();
	}

	/** Le temps écoulé dans la cinématique du premier éveil du cercle national, ou -1 hors d'elle. */
	public static float awakening(float partialTicks) {
		return CinematicPayload.PROMISED_AWAKENING.equals(kind) ? age + partialTicks : -1;
	}

	/** Le plan en cours (voir {@link CinematicPayload}), ou null. */
	public static String kind() {
		return kind;
	}

	public static boolean active() {
		return kind != null || backgroundAge < backgroundLength;
	}

	/** Le temps des cinématiques s'arrête avec le jeu : la pause ne les fait pas filer. */
	public static void tick() {
		if (Minecraft.getInstance().isPaused()) {
			return;
		}
		if (backgroundAge < backgroundLength) {
			backgroundAge++;
		}
		if (subtitle != null && ++subtitleAge > subtitleLength) {
			subtitle = null;
		}
		if (CinematicPayload.PROMISED_AWAKENING.equals(kind)) {
			steer(age);
		}
		if (kind != null && ++age > length) {
			kind = null;
		}
		if (!active()) {
			unpinAll();
		}
	}

	/** Le cercle du tunnel, épinglé pour toute la cinématique. */
	private static void pin(Drawing drawing) {
		CircleTextures.pin(drawing, TUNNEL_INK);
		PINNED.add(drawing);
	}

	/** La cinématique est finie : ses textures redeviennent des textures comme les autres. */
	private static void unpinAll() {
		if (PINNED.isEmpty()) {
			return;
		}
		for (Drawing d : PINNED) {
			CircleTextures.unpin(d, d == ForbiddenCircles.HUMAN_TRANSMUTATION ? TUNNEL_INK : GLYPH_INK);
		}
		PINNED.clear();
		glyphs = List.of();
	}

	public static void stop() {
		subtitle = null;
		kind = null;
		backgroundLength = 0;
		backgroundAge = 0;
		unpinAll();
	}

	/** Le dessin d'une image de la cinématique en cours. */
	public static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		float partial = delta.getGameTimeDeltaPartialTick(false);
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		if (kind != null) {
			float t = age + partial;
			switch (kind) {
				case CinematicPayload.GATE_PULL -> pull(graphics, w, h, t);
				case CinematicPayload.GATE_KNOWLEDGE -> knowledge(graphics, w, h, t);
				case CinematicPayload.PROMISED_DAY -> {
					fade(graphics, w, h, 0xFF600008, 0.35f * pulse(t));
					title(graphics, w, h, t, length, Component.translatable("cinematic.fmab.promised_day"),
							Component.translatable("cinematic.fmab.promised_day.sub"), 0xFFE02030);
				}
				case CinematicPayload.PROMISED_AWAKENING -> awakening(graphics, w, h, t);
				case CinematicPayload.STONE_RITE -> rite(graphics, w, h, t, false);
				case CinematicPayload.STONE_VESSEL -> rite(graphics, w, h, t, true);
				case CinematicPayload.EPILOGUE -> pages(graphics, w, h, t, "epilogue", CinematicPayload.EPILOGUE_PAGES);
				case CinematicPayload.NINA -> pages(graphics, w, h, t, "nina", CinematicPayload.NINA_PAGES);
				case CinematicPayload.FATHER_FALL -> {
					fade(graphics, w, h, 0xFFFFFFFF, Mth.clamp(1 - Math.abs(t - 20) / 20, 0, 1));
					title(graphics, w, h, t, length, Component.translatable("cinematic.fmab.father_fall"),
							Component.translatable("cinematic.fmab.father_fall.sub"), 0xFFF0E0B0);
				}
				default -> {
				}
			}
		}
		// Les bandes suivent le fond s'il y en a un, sinon le plan en cours.
		if (backgroundAge < backgroundLength) {
			bars(graphics, w, h, backgroundAge + partial, backgroundLength);
		} else if (kind != null) {
			bars(graphics, w, h, age + partial, length);
		}
		if (subtitle != null) {
			subtitles(graphics, w, h, subtitleAge + partial);
		}
	}

	/** La réplique, centrée dans la bande du bas (au-dessus si elle tient sur plusieurs lignes). */
	private static void subtitles(GuiGraphicsExtractor graphics, int w, int h, float t) {
		float alpha = Mth.clamp(t / 6, 0, 1) * Mth.clamp((subtitleLength - t) / 10, 0, 1);
		if (alpha <= 0.03f) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		List<FormattedCharSequence> lines = font.split(subtitle, (int) (w * 0.8f));
		int lineHeight = font.lineHeight + 2;
		int block = lines.size() * lineHeight - 2;
		// Centré dans la bande du bas ; s'il déborde, il remonte d'autant.
		int y = Math.min(h - BAR / 2 - block / 2, h - block - 4);
		int a = (int) (alpha * 255) << 24;
		for (FormattedCharSequence line : lines) {
			int x = (w - font.width(line)) / 2;
			// Une ombre noire épaisse : lisible sur le blanc de l'Espace comme sur le noir des bandes.
			graphics.fill(x - 3, y - 1, x + font.width(line) + 3, y + font.lineHeight, (int) (alpha * 150) << 24);
			graphics.text(font, line, x, y, a | 0xECE8DE, false);
			y += lineHeight;
		}
	}

	/** Les bandes noires, qui glissent en entrant et en sortant. */
	private static void bars(GuiGraphicsExtractor graphics, int w, int h, float t, int span) {
		float in = Mth.clamp(t / 10, 0, 1) * Mth.clamp((span - t) / 10, 0, 1);
		int bar = (int) (BAR * in);
		graphics.fill(0, 0, w, bar, 0xFF000000);
		graphics.fill(0, h - bar, w, h, 0xFF000000);
	}

	private static void fade(GuiGraphicsExtractor graphics, int w, int h, int color, float amount) {
		int alpha = (int) (Mth.clamp(amount, 0, 1) * ((color >>> 24) & 0xFF));
		if (alpha > 0) {
			graphics.fill(0, 0, w, h, alpha << 24 | color & 0xFFFFFF);
		}
	}

	/**
	 * Un voile noir qui gagne depuis les bords : la texture du dégradé, centrée, de plus en plus petite
	 * (le cercle encore clair se resserre), et du noir tout autour d'elle.
	 */
	private static void vignette(GuiGraphicsExtractor graphics, int w, int h, float amount) {
		if (amount <= 0) {
			return;
		}
		float diagonal = (float) Math.hypot(w, h);
		int size = (int) (diagonal * Mth.lerp(amount, 2.4f, 0.45f));
		int alpha = (int) (Math.min(1, amount * 1.6f) * 245);
		int x0 = (w - size) / 2, y0 = (h - size) / 2;
		graphics.blit(RenderPipelines.GUI_TEXTURED, vignetteTexture(), x0, y0, 0, 0, size, size, VIGNETTE_SIZE,
				VIGNETTE_SIZE, VIGNETTE_SIZE, VIGNETTE_SIZE, alpha << 24 | 0xFFFFFF);
		int black = alpha << 24;
		if (y0 > 0) {
			graphics.fill(0, 0, w, y0, black);
			graphics.fill(0, y0 + size, w, h, black);
		}
		if (x0 > 0) {
			graphics.fill(0, Math.max(0, y0), x0, Math.min(h, y0 + size), black);
			graphics.fill(x0 + size, Math.max(0, y0), w, Math.min(h, y0 + size), black);
		}
	}

	private static Identifier vignetteTexture() {
		if (vignette == null) {
			NativeImage image = new NativeImage(VIGNETTE_SIZE, VIGNETTE_SIZE, true);
			float c = (VIGNETTE_SIZE - 1) / 2f;
			for (int y = 0; y < VIGNETTE_SIZE; y++) {
				for (int x = 0; x < VIGNETTE_SIZE; x++) {
					float d = (float) Math.hypot(x - c, y - c) / c;
					float k = Mth.clamp((d - 0.3f) / 0.65f, 0, 1);
					image.setPixel(x, y, (int) (k * k * (3 - 2 * k) * 255) << 24);
				}
			}
			vignette = Fmab.id("dynamic/vignette");
			Minecraft.getInstance().getTextureManager().register(vignette, new DynamicTexture(vignette::toString, image));
		}
		return vignette;
	}

	/**
	 * Le cercle happe l'alchimiste : le voile noir se resserre au rythme d'un cœur qui s'emballe, des
	 * bras d'ombre rampent depuis les bords de l'écran jusqu'à lui, puis tout devient noir.
	 */
	private static void pull(GuiGraphicsExtractor graphics, int w, int h, float t) {
		float p = Mth.clamp(t / length, 0, 1);
		// Le cœur : un battement double, de plus en plus rapproché.
		float period = Mth.lerp(p, 18, 9);
		float beat = t % period;
		float thump = (float) (Math.exp(-beat * 0.6) + 0.6 * Math.exp(-(beat - 4) * (beat - 4) * 0.4));
		vignette(graphics, w, h, Mth.clamp(p * 0.9f + thump * 0.08f, 0, 1));
		shadowArms(graphics, w, h, t, length, 0.92f, 1);
		fade(graphics, w, h, 0xFF000000, Mth.clamp((t - (length - 12)) / 12, 0, 1));
	}

	/**
	 * Des bras d'ombre qui rampent du bas et des flancs de l'écran vers son centre, chacun avec son retard
	 * et son ondulation.
	 *
	 * @param span     le temps qu'ils mettent à s'étirer
	 * @param maxReach jusqu'où ils vont, en part de la distance au centre
	 * @param opacity  leur opacité, de 0 à 1
	 */
	private static void shadowArms(GuiGraphicsExtractor graphics, int w, int h, float t, float span, float maxReach,
			float opacity) {
		if (opacity <= 0) {
			return;
		}
		RandomSource random = RandomSource.create(13);
		int arms = 9;
		float cx = w / 2f, cy = h / 2f;
		for (int i = 0; i < arms; i++) {
			// Répartis sur le bas et les flancs de l'écran (pas le haut : ils sortent du sol).
			double angle = Math.PI * (0.05 + 0.9 * (i + random.nextFloat() * 0.6) / arms);
			float ax = cx - (float) Math.cos(angle) * w * 0.62f;
			float ay = cy + (float) Math.sin(angle) * h * 0.75f;
			float delay = random.nextFloat() * 14;
			float e = Mth.clamp((t - delay) / (span * 0.75f), 0, 1);
			e = e * e * (3 - 2 * e);
			if (e <= 0) {
				continue;
			}
			float dx = cx - ax, dy = cy - ay;
			float dist = (float) Math.sqrt(dx * dx + dy * dy);
			float reach = dist * Mth.lerp(e, 0.15f, maxReach);
			float width = h * 0.16f;
			float wobble = Mth.sin(t * 0.25f + i * 1.7f) * 0.12f * (1 - e * 0.5f);
			graphics.pose().pushMatrix();
			graphics.pose().translate(ax, ay);
			// La texture a la main en haut (-y) : on la tourne vers le centre de l'écran.
			graphics.pose().rotate((float) Math.atan2(dx, -dy) + wobble);
			graphics.pose().scale(width / 32f, reach / 128f);
			graphics.blit(RenderPipelines.GUI_TEXTURED, ARM, -16, -128, 0, 0, 32, 128, 32, 128, 32, 128,
					(int) (Mth.clamp(e * 3, 0, 1) * opacity * 255) << 24 | 0xFFFFFF);
			graphics.pose().popMatrix();
		}
	}

	/**
	 * Le rite de la Pierre, comme à Xerxès (voir {@link StoneRite}) : l'écran rougit au rythme du cœur qui bat
	 * sous le cercle, puis les âmes affluent des bords vers le centre en traînées de lumière, et tout
	 * s'embrase quand elles se condensent. Pour celui qui se tient au centre, des yeux s'ouvrent partout
	 * autour de lui, comme sur le corps de Hohenheim : ce sont les âmes qui entrent en lui.
	 */
	private static void rite(GuiGraphicsExtractor graphics, int w, int h, float t, boolean vessel) {
		float cx = w / 2f, cy = h / 2f;
		float diagonal = (float) Math.hypot(w, h);
		float awake = Mth.clamp(t / StoneRite.AWAKENING, 0, 1);
		float out = Mth.clamp((length - t) / 12, 0, 1);
		// Le battement du cœur, calé sur celui que joue le serveur.
		float beat = (t - 1) % 15;
		float thump = beat < 0 ? 0 : (float) (Math.exp(-beat * 0.5) + 0.5 * Math.exp(-(beat - 4) * (beat - 4) * 0.5));
		fade(graphics, w, h, 0xFF8A0010, (0.12f + 0.16f * awake + 0.08f * thump) * out);
		float harvest = Mth.clamp((t - StoneRite.AWAKENING) / (StoneRite.HARVEST_END - StoneRite.AWAKENING), 0, 1);
		if (t > StoneRite.AWAKENING - 4 && t < StoneRite.HARVEST_END + 8) {
			souls(graphics, cx, cy, diagonal, t, harvest);
		}
		if (vessel) {
			eyes(graphics, w, h, t);
		}
		// L'éclat : les âmes se condensent, la colonne de lumière jaillit.
		float flash = t - StoneRite.HARVEST_END;
		if (flash > -2) {
			float peak = (float) Math.exp(-Math.max(0, flash) * 0.12) * Mth.clamp((flash + 2) / 3, 0, 1);
			fade(graphics, w, h, vessel ? 0xFFFFE8E8 : 0xFFFF5060, peak * (vessel ? 0.9f : 0.6f));
		}
	}

	/** Les âmes arrachées : des traînées rouges et pâles qui filent des bords de l'écran vers son centre. */
	private static void souls(GuiGraphicsExtractor graphics, float cx, float cy, float diagonal, float t, float harvest) {
		RandomSource random = RandomSource.create(41);
		int count = (int) (12 + harvest * 70);
		for (int i = 0; i < count; i++) {
			float angle = random.nextFloat() * Mth.TWO_PI;
			float speed = 0.025f + random.nextFloat() * 0.03f;
			// d va de 1 (au bord) à 0 (au centre) : elles convergent.
			float d = 1 - (float) ((random.nextFloat() + t * speed * (1 + harvest)) % 1.0);
			float r0 = diagonal * 0.55f * d;
			float len = diagonal * (0.03f + 0.08f * d) * (0.6f + harvest);
			int alpha = (int) (Mth.clamp((1 - d) * 4, 0, 1) * Mth.clamp(d * 5, 0, 1) * (0.35f + harvest * 0.5f) * 255);
			int color = random.nextInt(4) == 0 ? 0xF4ECE4 : 0xE02838;
			graphics.pose().pushMatrix();
			graphics.pose().translate(cx, cy);
			// Elles tournent un peu en approchant : le tourbillon au-dessus du centre.
			graphics.pose().rotate(angle + (1 - d) * 0.8f);
			graphics.fill((int) r0, 0, (int) (r0 + len), random.nextInt(3) == 0 ? 2 : 1, alpha << 24 | color);
			graphics.pose().popMatrix();
		}
	}

	/** Des yeux qui s'ouvrent un à un sur l'écran, rouges, et regardent : les âmes qui entrent en lui. */
	private static void eyes(GuiGraphicsExtractor graphics, int w, int h, float t) {
		RandomSource random = RandomSource.create(17);
		int count = 22;
		float first = StoneRite.AWAKENING + 6;
		for (int i = 0; i < count; i++) {
			float x = (0.08f + random.nextFloat() * 0.84f) * w;
			float y = (0.12f + random.nextFloat() * 0.76f) * h;
			float size = w * (0.07f + random.nextFloat() * 0.1f);
			float born = first + (StoneRite.HARVEST_END - first) * i / count + random.nextFloat() * 4;
			float tilt = (random.nextFloat() - 0.5f) * 0.5f;
			float open = Mth.clamp((t - born) / 6, 0, 1);
			open = 1 - (1 - open) * (1 - open);
			// Ils se ferment ensemble dans l'éclat final.
			float close = Mth.clamp((length - 6 - t) / 8, 0, 1);
			float k = open * close;
			if (k <= 0.02f) {
				continue;
			}
			float look = Mth.sin(t * 0.3f + i * 2.1f) * 2;
			float scale = size / 128;
			graphics.pose().pushMatrix();
			graphics.pose().translate(x + look * scale * 6, y);
			graphics.pose().rotate(tilt);
			graphics.pose().scale(scale, scale * k);
			graphics.blit(RenderPipelines.GUI_TEXTURED, EYE, -64, -32, 0, 0, 128, 64, 128, 64, 128, 64,
					(int) (Mth.clamp(k * 2, 0, 1) * 230) << 24 | 0xFFC0C0);
			graphics.pose().popMatrix();
		}
	}

	/**
	 * Le regard pendant le premier éveil du cercle national : il monte vers l'éclipse, s'y tient pendant
	 * que l'œil s'ouvre, puis redescend vers le sol d'où sortent les bras (la terre tremble), et il est
	 * rendu au joueur. Réglé au tick : le jeu interpole d'une image à l'autre.
	 */
	private static void steer(int age) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		// Sans ciel (le Nether, l'End), rien à regarder : l'œil se dessine au milieu de l'écran.
		if (player == null || age >= PromisedAwakening.RELEASE || !overworld()) {
			return;
		}
		float yaw = player.getYRot(), pitch = player.getXRot();
		float[] eclipse = PromisedAwakening.lookAt(PromisedAwakening.eclipseAngle(mc.level.getOverworldClockTime()));
		float targetPitch, k;
		if (age < PromisedAwakening.DESCEND) {
			targetPitch = eclipse[1];
			k = age < PromisedAwakening.LOOK_UP ? 0.07f + 0.1f * age / PromisedAwakening.LOOK_UP : 0.35f;
		} else {
			targetPitch = -4;
			k = 0.08f;
		}
		float nextYaw = yaw + Mth.wrapDegrees(eclipse[0] - yaw) * k;
		float nextPitch = pitch + (targetPitch - pitch) * k;
		if (age >= PromisedAwakening.HANDS) {
			// La terre tremble quand les bras sortent, de moins en moins.
			float quake = 1.6f * Mth.clamp(1 - (age - PromisedAwakening.HANDS) / 60f, 0, 1);
			nextYaw += (player.getRandom().nextFloat() - 0.5f) * quake;
			nextPitch += (player.getRandom().nextFloat() - 0.5f) * quake;
		}
		player.yRotO = yaw;
		player.xRotO = pitch;
		player.setYRot(nextYaw);
		player.setXRot(Mth.clamp(nextPitch, -90, 90));
	}

	/**
	 * Le premier éveil du cercle national (voir {@link PromisedAwakening}) : le ciel rougit au rythme du
	 * cœur ; un œil immense s'ouvre autour de l'éclipse, qui en devient la pupille, et des veines de sang
	 * gagnent le ciel ; le regard redescend, des bras d'ombre montent du bas de l'écran pendant que les
	 * vrais sortent de terre ; un éclair, et le titre.
	 */
	private static void awakening(GuiGraphicsExtractor graphics, int w, int h, float t) {
		float out = Mth.clamp((length - t) / 20, 0, 1);
		float beat = t % 18;
		float thump = (float) (Math.exp(-beat * 0.5) + 0.5 * Math.exp(-(beat - 4) * (beat - 4) * 0.5));
		float rising = Mth.clamp(t / PromisedAwakening.EYE_OPEN, 0, 1);
		// Le voile rouge s'éclaircit quand l'œil du ciel est grand ouvert : on le voit net.
		float clear = overworld() ? 1 - 0.6f * PromisedAwakening.eyeOpening(t) * Mth.clamp((PromisedAwakening.DESCEND - t) / 10, 0, 1) : 1;
		fade(graphics, w, h, 0xFF5A0008, (0.1f + 0.22f * rising + 0.08f * thump) * out * clear);
		vignette(graphics, w, h, (0.2f + 0.15f * rising) * clear * Mth.clamp((PromisedAwakening.FLASH - t) / 20, 0, 1));
		eclipseEye(graphics, w, h, t);
		// Les bras d'ombre, du bas de l'écran, pendant que les vrais sortent de terre.
		float arms = t - PromisedAwakening.HANDS;
		if (arms > 0 && t < PromisedAwakening.FLASH) {
			shadowArms(graphics, w, h, arms, PromisedAwakening.FLASH - PromisedAwakening.HANDS, 0.55f,
					0.85f * Mth.clamp((PromisedAwakening.FLASH - t) / 15, 0, 1));
			// Le sol pulse de rouge, comme le cercle sous Amestris.
			fade(graphics, w, h, 0xFFB01020, 0.12f * thump);
		}
		float flash = t - PromisedAwakening.FLASH;
		if (flash > -2) {
			float peak = (float) Math.exp(-Math.max(0, flash) * 0.1) * Mth.clamp((flash + 2) / 3, 0, 1);
			fade(graphics, w, h, 0xFFFFE6E0, peak * 0.95f);
			title(graphics, w, h, flash, length - PromisedAwakening.FLASH,
					Component.translatable("cinematic.fmab.promised_day"),
					Component.translatable("cinematic.fmab.promised_day.sub"), 0xFFE02030);
		}
	}

	/**
	 * Les veines qui gagnent le ciel autour de l'œil, là où est l'éclipse à l'écran. Dans l'Overworld,
	 * l'œil lui-même est dans le ciel (voir PromisedSky) ; ailleurs (sous terre dans le Nether, dans
	 * l'End), on le dessine à l'écran, pour que personne ne manque son ouverture.
	 */
	private static void eclipseEye(GuiGraphicsExtractor graphics, int w, int h, float t) {
		float open = PromisedAwakening.eyeOpening(t) * Mth.clamp((PromisedAwakening.FLASH - t) / 6, 0, 1);
		boolean sky = overworld();
		if (open <= 0.01f) {
			return;
		}
		float[] at = onScreen(w, h);
		if (at == null) {
			return;
		}
		float cx = at[0], cy = at[1];
		float beat = t % 18;
		float thump = (float) Math.exp(-beat * 0.4);
		float width = w * 0.82f * (1 + 0.015f * thump);
		float scale = width / 256;
		veins(graphics, cx, cy, width, t);
		if (sky) {
			return;
		}
		graphics.pose().pushMatrix();
		graphics.pose().translate(cx, cy);
		graphics.pose().scale(scale, scale * open);
		graphics.blit(RenderPipelines.GUI_TEXTURED, PROMISED_EYE, -128, -64, 0, 0, 256, 128, 256, 128, 256, 128,
				(int) (Mth.clamp(open * 3, 0, 1) * 255) << 24 | 0xFFFFFF);
		graphics.pose().popMatrix();
	}

	/** Des veines de sang qui partent de l'œil et gagnent le ciel, de plus en plus loin. */
	private static void veins(GuiGraphicsExtractor graphics, float cx, float cy, float width, float t) {
		float grow = Mth.clamp((t - PromisedAwakening.EYE_OPEN + 10) / 50, 0, 1);
		if (grow <= 0) {
			return;
		}
		RandomSource random = RandomSource.create(61);
		for (int i = 0; i < 26; i++) {
			float angle = random.nextFloat() * Mth.TWO_PI;
			float from = width * 0.32f;
			float length = width * (0.25f + random.nextFloat() * 0.5f) * grow;
			float x = cx, y = cy;
			float dx = Mth.cos(angle), dy = Mth.sin(angle) * 0.6f;
			x += dx * from;
			y += dy * from;
			float thick = 2.5f + random.nextFloat() * 2;
			int steps = 14;
			for (int k = 0; k < steps; k++) {
				float bend = (random.nextFloat() - 0.5f) * 0.6f;
				float ndx = dx * Mth.cos(bend) - dy * Mth.sin(bend), ndy = dx * Mth.sin(bend) + dy * Mth.cos(bend);
				dx = ndx;
				dy = ndy;
				float seg = length / steps;
				float r = Math.max(1, thick * (1 - (float) k / steps));
				graphics.pose().pushMatrix();
				graphics.pose().translate(x, y);
				graphics.pose().rotate((float) Math.atan2(dy, dx));
				graphics.fill(0, (int) -r / 2, (int) Math.ceil(seg) + 1, (int) Math.ceil(r / 2), 0xD0700810);
				graphics.pose().popMatrix();
				x += dx * seg;
				y += dy * seg;
			}
		}
	}

	private static boolean overworld() {
		Minecraft mc = Minecraft.getInstance();
		return mc.level != null && mc.level.dimension() == net.minecraft.world.level.Level.OVERWORLD;
	}

	/**
	 * Où est l'éclipse à l'écran, en coordonnées de l'interface, ou null si elle est derrière le regard. Elle
	 * suit la lune ({@link PromisedAwakening#eclipseAngle}) ; sans ciel, au milieu de l'écran.
	 */
	private static float[] onScreen(int w, int h) {
		Minecraft mc = Minecraft.getInstance();
		if (!overworld()) {
			return new float[] {w / 2f, h / 2f};
		}
		var camera = mc.gameRenderer.mainCamera();
		double elevation = Math.toRadians(PromisedAwakening.eclipseAngle(mc.level.getOverworldClockTime()));
		double fov = camera.getFov() > 1 ? camera.getFov() : mc.options.fov().get();
		return ScreenProjection.project(Math.cos(elevation), Math.sin(elevation), 0, camera.yRot(), camera.xRot(), fov,
				w, h);
	}

	private static float pulse(float t) {
		return 0.6f + 0.4f * Mth.sin(t * 0.15f);
	}

	/**
	 * Derrière la Porte : le noir, un œil immense qui s'ouvre et dans lequel on plonge ; au fond de la
	 * pupille, un tunnel de cercles de transmutation qui fonce vers vous, et tous les glyphes du monde
	 * qui jaillissent l'un après l'autre (c'est à ce moment qu'on les comprend), jusqu'au blanc.
	 */
	private static void knowledge(GuiGraphicsExtractor graphics, int w, int h, float t) {
		fade(graphics, w, h, 0xFF000000, Mth.clamp(t / 4, 0, 1));
		float cx = w / 2f, cy = h / 2f;
		float diagonal = (float) Math.hypot(w, h);
		float tunnelStart = length * 0.42f;
		float flood = length - 14;
		// Le tunnel et le torrent, sous l'œil : on les découvre quand la pupille avale l'écran.
		float rush = Mth.clamp((t - tunnelStart) / (flood - tunnelStart), 0, 1);
		if (t > tunnelStart - 4) {
			tunnel(graphics, cx, cy, diagonal, t, rush);
			streaks(graphics, cx, cy, diagonal, t, rush);
			glyphRush(graphics, cx, cy, diagonal, t, tunnelStart, flood);
			symbols(graphics, cx, cy, w, h, t, rush);
			// Des éclairs blancs, au rythme du savoir qui entre.
			if (rush > 0.15f && ((int) t) % 9 == 0) {
				fade(graphics, w, h, 0xFFFFFFFF, 0.22f);
			}
		}
		// L'œil : il s'ouvre, regarde, puis on plonge dans sa pupille.
		float open = Mth.clamp((t - 3) / 14, 0, 1);
		open = 1 - (1 - open) * (1 - open);
		float dive = Mth.clamp((t - (tunnelStart - 10)) / 14, 0, 1);
		float zoom = 1 + dive * dive * dive * 40;
		if (open > 0 && dive < 1) {
			float scale = w * 0.62f / 128 * zoom;
			// Il regarde un peu autour de lui avant de vous fixer.
			float look = Mth.sin(t * 0.35f) * 3 * (1 - dive) * Mth.clamp((t - 8) / 6, 0, 1);
			graphics.pose().pushMatrix();
			graphics.pose().translate(cx + look * scale * 0.2f, cy);
			graphics.pose().scale(scale, scale * open);
			graphics.blit(RenderPipelines.GUI_TEXTURED, EYE, -64, -32, 0, 0, 128, 64, 128, 64, 128, 64,
					(int) (Mth.clamp(open * 2, 0, 1) * 255) << 24 | 0xFFFFFF);
			graphics.pose().popMatrix();
		}
		fade(graphics, w, h, 0xFFFFFFFF, Mth.clamp((t - flood) / 10, 0, 1));
	}

	/** Le cercle qui l'a amené ici, répété en anneaux qui foncent vers lui en tournant. */
	private static void tunnel(GuiGraphicsExtractor graphics, float cx, float cy, float diagonal, float t, float rush) {
		Identifier circle = CircleTextures.get(ForbiddenCircles.HUMAN_TRANSMUTATION, TUNNEL_INK);
		int rings = 5;
		float speed = 0.016f + rush * 0.04f;
		for (int i = 0; i < rings; i++) {
			float d = (float) ((i / (double) rings + t * speed) % 1.0);
			// La profondeur : petit et pâle au fond, immense en passant.
			float size = diagonal * 0.04f * (float) Math.exp(d * 4.2);
			// Les anneaux du fond restent sombres : le tunnel garde sa profondeur.
			float alpha = d * Mth.clamp((1 - d) * 4, 0, 1) * 0.55f;
			if (alpha <= 0.02f) {
				continue;
			}
			graphics.pose().pushMatrix();
			graphics.pose().translate(cx, cy);
			graphics.pose().rotate((i % 2 == 0 ? 1 : -1) * t * 0.03f + i);
			graphics.pose().scale(size / CIRCLE_SIZE, size / CIRCLE_SIZE);
			graphics.blit(RenderPipelines.GUI_TEXTURED, circle, -CIRCLE_SIZE / 2, -CIRCLE_SIZE / 2, 0, 0, CIRCLE_SIZE,
					CIRCLE_SIZE, CIRCLE_SIZE, CIRCLE_SIZE, CIRCLE_SIZE, CIRCLE_SIZE, (int) (alpha * 255) << 24 | 0xFFFFFF);
			graphics.pose().popMatrix();
		}
	}

	/** Des traînées de vitesse qui filent du centre vers les bords. */
	private static void streaks(GuiGraphicsExtractor graphics, float cx, float cy, float diagonal, float t, float rush) {
		RandomSource random = RandomSource.create(29);
		int count = (int) (20 + rush * 50);
		for (int i = 0; i < count; i++) {
			float angle = random.nextFloat() * Mth.TWO_PI;
			float speed = 0.02f + random.nextFloat() * 0.03f;
			float d = (float) ((random.nextFloat() + t * speed * (1 + rush * 2)) % 1.0);
			float r0 = diagonal * 0.5f * d * d;
			float len = diagonal * (0.02f + 0.12f * d * d) * (0.5f + rush);
			int alpha = (int) (Mth.clamp(d * 3, 0, 1) * (0.25f + rush * 0.45f) * 255);
			int color = random.nextInt(6) == 0 ? 0xC02030 : 0xEDEAE2;
			graphics.pose().pushMatrix();
			graphics.pose().translate(cx, cy);
			graphics.pose().rotate(angle);
			graphics.fill((int) r0, 0, (int) (r0 + len), 1, alpha << 24 | color);
			graphics.pose().popMatrix();
		}
	}

	/** Les glyphes du monde, un à un, qui jaillissent du fond en tournoyant et grandissent en passant. */
	private static void glyphRush(GuiGraphicsExtractor graphics, float cx, float cy, float diagonal, float t,
			float start, float end) {
		int n = glyphs.size();
		if (n == 0) {
			return;
		}
		// Deux passages : chaque glyphe revient une seconde fois, plus vite.
		float span = (end - start) / (n * 1.6f);
		float life = 16;
		for (int k = 0; k < n * 2; k++) {
			float born = k < n ? start + k * span : start + n * span + (k - n) * span * 0.6f;
			float p = (t - born) / life;
			if (p <= 0 || p >= 1) {
				continue;
			}
			double angle = k * 2.39996 + 0.4;
			float dist = diagonal * 0.48f * p * p;
			float size = diagonal * (0.05f + 0.22f * p * p);
			float alpha = Mth.sin(p * Mth.PI);
			graphics.pose().pushMatrix();
			graphics.pose().translate(cx + (float) Math.cos(angle) * dist, cy + (float) Math.sin(angle) * dist);
			graphics.pose().rotate((k % 2 == 0 ? 1 : -1) * p * 1.2f);
			graphics.pose().scale(size / CIRCLE_SIZE, size / CIRCLE_SIZE);
			graphics.blit(RenderPipelines.GUI_TEXTURED, glyphs.get(k % n), -CIRCLE_SIZE / 2, -CIRCLE_SIZE / 2, 0, 0,
					CIRCLE_SIZE, CIRCLE_SIZE, CIRCLE_SIZE, CIRCLE_SIZE, CIRCLE_SIZE, CIRCLE_SIZE,
					(int) (alpha * 255) << 24 | (k % 5 == 3 ? 0xFF6070 : 0xFFFFFF));
			graphics.pose().popMatrix();
		}
	}

	/** La poussière de symboles : de petits signes alchimiques qui accompagnent le torrent. */
	private static void symbols(GuiGraphicsExtractor graphics, float cx, float cy, int w, int h, float t, float rush) {
		Font font = Minecraft.getInstance().font;
		int count = (int) (rush * 70);
		RandomSource random = RandomSource.create(7);
		for (int i = 0; i < count; i++) {
			double angle = random.nextDouble() * Math.PI * 2;
			double speed = 0.6 + random.nextDouble() * 1.6;
			double phase = random.nextDouble();
			double d = ((t * 0.04 * speed + phase) % 1.0);
			double dist = d * d * Math.hypot(w, h) * 0.6;
			int alpha = (int) (Mth.clamp(d * 3, 0, 1) * 200);
			char c = SYMBOLS.charAt(random.nextInt(SYMBOLS.length()));
			int color = random.nextInt(5) == 0 ? 0xC02030 : 0xF0F0F0;
			float scale = (float) (0.8 + d * 2);
			graphics.pose().pushMatrix();
			graphics.pose().translate(cx + (float) (Math.cos(angle) * dist), cy + (float) (Math.sin(angle) * dist));
			graphics.pose().scale(scale, scale);
			graphics.text(font, String.valueOf(c), -3, -4, alpha << 24 | color, false);
			graphics.pose().popMatrix();
		}
	}

	/**
	 * Un récit en pages : un fond qui fonce, puis une page de texte après l'autre
	 * ({@code cinematic.fmab.<name>.N}), et le mot de la fin ({@code cinematic.fmab.<name>.end}). L'épilogue
	 * (ce que deviennent les personnages) et Nina.
	 */
	private static void pages(GuiGraphicsExtractor graphics, int w, int h, float t, String name, int pages) {
		fade(graphics, w, h, 0xF0100808, Mth.clamp(t / 30, 0, 1) * Mth.clamp((length - t) / 30, 0, 1));
		int span = CinematicPayload.EPILOGUE_PAGE_TICKS;
		int page = (int) (t / span);
		float local = t - page * span;
		float alpha = Mth.clamp(local / 15, 0, 1) * Mth.clamp((span - local) / 15, 0, 1);
		if (alpha <= 0.02f || page > pages) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		int a = (int) (alpha * 255) << 24;
		if (page == pages) {
			graphics.pose().pushMatrix();
			graphics.pose().translate(w / 2f, h / 2f - 10);
			graphics.pose().scale(3, 3);
			graphics.centeredText(font, Component.translatable("cinematic.fmab." + name + ".end"), 0, -4, a | 0xF0E0B0);
			graphics.pose().popMatrix();
			return;
		}
		List<FormattedCharSequence> lines = font.split(
				Component.translatable("cinematic.fmab." + name + "." + (page + 1)), (int) (w * 0.6f));
		int y = h / 2 - lines.size() * (font.lineHeight + 2) / 2;
		for (FormattedCharSequence line : lines) {
			graphics.text(font, line, (w - font.width(line)) / 2, y, a | 0xECE8DE, false);
			y += font.lineHeight + 2;
		}
	}

	/** Un titre centré, grand, qui apparaît et s'efface, et une ligne en dessous. */
	private static void title(GuiGraphicsExtractor graphics, int w, int h, float t, int span, Component title,
			Component sub, int color) {
		float alpha = Mth.clamp((t - 10) / 15, 0, 1) * Mth.clamp((span - 10 - t) / 15, 0, 1);
		if (alpha <= 0.02f) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		int a = (int) (alpha * 255) << 24;
		graphics.pose().pushMatrix();
		graphics.pose().translate(w / 2f, h / 2f - 20);
		graphics.pose().scale(3, 3);
		graphics.centeredText(font, title, 0, -4, a | color & 0xFFFFFF);
		graphics.pose().popMatrix();
		graphics.centeredText(font, sub, w / 2, h / 2 + 4, a | 0xE0E0E0);
	}
}
