package com.ajustor.fmab.client.render;

import com.ajustor.fmab.Fmab;
import com.ajustor.fmab.client.Cinematics;
import com.ajustor.fmab.client.compat.RenderCompat;
import com.ajustor.fmab.network.PromisedSkyPayload;
import com.ajustor.fmab.promised.PromisedAwakening;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

import java.util.Set;

/**
 * L'œil du Jour promis, dans le ciel : tant que dure l'éclipse et que le cercle national est éveillé (le
 * serveur le dit, voir {@link PromisedSkyPayload}), un œil immense est ouvert devant la lune, qui en est
 * la pupille. C'est un vrai modèle du monde, posé loin dans la direction de l'éclipse : les toits, les
 * montagnes et les grottes le cachent comme ils cachent le ciel. Pendant la cinématique du premier éveil,
 * il s'ouvre au rythme de celle-ci.
 */
public final class PromisedSky {
	private static final Identifier TEXTURE = Fmab.id("textures/gui/cinematic/promised_eye.png");
	/** À quelle distance l'œil est posé, en blocs, au plus : plus loin, le brouillard le mangerait. */
	private static final float DISTANCE = 64;
	/** Sa largeur, par rapport à sa distance : il couvre près de 80° du ciel. */
	private static final float WIDTH = 1.6f;
	private static final EntityRenderState STATE = new EntityRenderState();

	private static boolean active;
	private static Plate plate;
	/** L'ouverture dessinée : elle rejoint celle voulue en une seconde environ, sans à-coup. */
	private static float shown;
	private static long lastFrame;

	private PromisedSky() {
	}

	/** Une plaque sans épaisseur, d'une seule face, tournée vers -z : l'œil entier sur la texture. */
	static class Plate extends EntityModel<EntityRenderState> {
		Plate(ModelPart root) {
			super(root);
		}

		static LayerDefinition layer() {
			MeshDefinition mesh = new MeshDefinition();
			mesh.getRoot().addOrReplaceChild("eye", CubeListBuilder.create().texOffs(0, 0)
					.addBox(-128, -64, 0, 256, 128, 0, Set.of(Direction.NORTH)), PartPose.ZERO);
			return LayerDefinition.create(mesh, 256, 128);
		}
	}

	public static void receive(PromisedSkyPayload payload) {
		active = payload.active();
	}

	/** Le Jour promis a-t-il lieu, d'après le serveur ? */
	public static boolean active() {
		return active;
	}

	public static void forget() {
		active = false;
		shown = 0;
	}

	/** L'ouverture de cette image : elle va vers la voulue, d'une seconde au plus, sauf dans la cinématique. */
	private static float shown(float wanted) {
		long now = System.nanoTime();
		float seconds = lastFrame == 0 ? 0 : Math.min(0.25f, (now - lastFrame) / 1.0e9f);
		lastFrame = now;
		if (Cinematics.awakening(0) >= 0) {
			shown = wanted;
		} else {
			shown = wanted > shown ? Math.min(wanted, shown + seconds) : Math.max(wanted, shown - seconds);
		}
		return shown;
	}

	/** L'ouverture de l'œil, de 0 à 1 : celle de la cinématique en cours, sinon grand ouvert pendant le Jour promis. */
	public static float openness(float partialTicks) {
		float t = Cinematics.awakening(partialTicks);
		if (t >= 0) {
			float open = PromisedAwakening.eyeOpening(t);
			// Hors du Jour promis (la commande), il se referme à l'éclair.
			return active ? open : open * Mth.clamp((PromisedAwakening.FLASH - t) / 6, 0, 1);
		}
		return active ? 1 : 0;
	}

	public static void submit(PoseStack pose, SubmitNodeCollector collector) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.level.dimension() != Level.OVERWORLD) {
			return;
		}
		float open = shown(openness(mc.getDeltaTracker().getGameTimeDeltaPartialTick(false)));
		if (open <= 0.01f) {
			return;
		}
		if (plate == null) {
			plate = new Plate(Plate.layer().bakeRoot());
		}
		float distance = Math.min(DISTANCE, mc.options.renderDistance().get() * 16 * 0.5f);
		// Il suit la lune sur sa route, d'est en ouest.
		float angle = (float) Math.toRadians(PromisedAwakening.eclipseAngle(mc.level.getOverworldClockTime()));
		float scale = distance * WIDTH / 16;
		pose.pushPose();
		pose.translate(Mth.cos(angle) * distance, Mth.sin(angle) * distance, 0);
		// Son axe +z part vers la lune (un quart de tour vers l'est, puis le long de la route, autour de
		// l'axe nord-sud) : sa face, tournée vers -z, regarde le joueur, même au zénith.
		RenderCompat.rotate(pose, Axis.ZP.rotation(angle));
		RenderCompat.rotate(pose, Axis.YP.rotation(Mth.HALF_PI));
		pose.scale(scale, scale * open, scale);
		// Comme un modèle d'entité : le haut de la texture en haut.
		pose.scale(-1, -1, 1);
		RenderCompat.submitModel(collector, plate, STATE, pose, RenderTypes.entityTranslucent(TEXTURE), 0xF000F0,
				OverlayTexture.NO_OVERLAY, 0);
		pose.popPose();
	}
}
