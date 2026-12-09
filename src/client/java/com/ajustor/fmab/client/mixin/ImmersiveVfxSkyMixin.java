package com.ajustor.fmab.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

//? if >=26.3 {
/*import com.ajustor.fmab.client.render.EclipseSky;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
*///?}

/**
 * L'éclipse sous le ciel d'ImmersiveVFX. Ce mod dessine lui-même le soleil et la lune (VanillaCelestials)
 * sans passer par le SkyRenderer de Minecraft : la lune y suit bien le soleil (SkyRendererMixin la place
 * dans l'état du ciel), mais pâle, petite et ajoutée au ciel, elle ne cache rien. On rejoue ici ce que
 * SkyRendererMixin fait au ciel de Minecraft : la lune agrandie, la couronne derrière elle et la
 * silhouette opaque qui mord le soleil (voir {@link com.ajustor.fmab.client.render.EclipseSky}).
 *
 * <p>Sans ImmersiveVFX, la classe visée manque et le mixin est ignoré ({@link Pseudo}). Ses injections ne
 * sont pas requises : si ImmersiveVFX change, on retombe sur son ciel à lui, sans planter.
 */
@Pseudo
@Mixin(targets = "com.shinyflvres.immersivevfx.sky.VanillaCelestials")
abstract class ImmersiveVfxSkyMixin {
	//? if >=26.3 {
	/*private static final String BODY = "Lcom/shinyflvres/immersivevfx/sky/VanillaCelestials;body(Lcom/mojang/renderpearl/api/commands/RenderPass;Lorg/joml/Matrix4fc;Lcom/mojang/blaze3d/vertex/PoseStack;FLcom/mojang/renderpearl/api/buffers/GpuBuffer;IFLjava/lang/Float;)V";
	// La taille du soleil d'ImmersiveVFX, celle du soleil de Minecraft.
	private static final float SUN_SIZE = 30;

	@Shadow
	private GpuBuffer sun;

	@Shadow
	private GpuBuffer moon;

	// La lune d'ImmersiveVFX est en train de se dessiner.
	@Unique
	private static boolean fmab$moon;

	@Shadow
	private void body(RenderPass pass, Matrix4fc matrix, PoseStack pose, float size, GpuBuffer buffer, int first,
			float alpha, Float sunset) {
	}

	// --- la couronne : le soleil redessiné plus grand, juste après lui ---------------------------------
	@Inject(method = "draw", require = 0, at = @At(value = "INVOKE", target = BODY, ordinal = 0, shift = At.Shift.AFTER))
	private void fmab$corona(RenderPass pass, Matrix4fc matrix, SkyRenderState state, CallbackInfo ci,
			@Local PoseStack pose) {
		if (EclipseSky.corona() > 0) {
			EclipseSky.drawing(EclipseSky.Drawing.CORONA);
			body(pass, matrix, pose, SUN_SIZE * EclipseSky.CORONA_SCALE, sun, 0,
					state.rainBrightness * EclipseSky.corona(), null);
			EclipseSky.drawing(EclipseSky.Drawing.NONE);
		}
	}

	// --- la lune agrandie et pâlie, puis sa silhouette -----------------------------------------------
	@Inject(method = "draw", require = 0, at = @At(value = "INVOKE", target = BODY, ordinal = 1))
	private void fmab$moonStarts(RenderPass pass, Matrix4fc matrix, SkyRenderState state, CallbackInfo ci) {
		fmab$moon = true;
	}

	@ModifyArg(method = "draw", require = 0, index = 3, at = @At(value = "INVOKE", target = BODY, ordinal = 1))
	private float fmab$moonSize(float size) {
		return EclipseSky.moonSize(size);
	}

	@Inject(method = "draw", require = 0, at = @At(value = "INVOKE", target = BODY, ordinal = 1, shift = At.Shift.AFTER))
	private void fmab$silhouette(RenderPass pass, Matrix4fc matrix, SkyRenderState state, CallbackInfo ci,
			@Local PoseStack pose) {
		fmab$moon = false;
		if (EclipseSky.mask() > 0) {
			EclipseSky.drawing(EclipseSky.Drawing.MASK);
			body(pass, matrix, pose, EclipseSky.SILHOUETTE_SIZE, moon, state.moonPhase.index() * 4,
					state.rainBrightness, null);
			EclipseSky.drawing(EclipseSky.Drawing.NONE);
		}
	}

	@ModifyArg(method = "body", require = 0, index = 1, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/DynamicGpuData;writeTransform(Lorg/joml/Matrix4f;Lorg/joml/Vector4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"))
	private Vector4f fmab$color(Vector4f color) {
		return switch (EclipseSky.drawing()) {
			case CORONA -> EclipseSky.coronaColor(color);
			case MASK -> EclipseSky.moonColor(color);
			case NONE -> fmab$moon && EclipseSky.active() ? EclipseSky.moonColor(color) : color;
		};
	}

	@ModifyArg(method = "body", require = 0, at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/systems/RenderSystem;getCompiledPipeline(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;)Lcom/mojang/renderpearl/api/pipeline/CompiledRenderPipeline;"))
	private RenderPipeline fmab$pipeline(RenderPipeline pipeline) {
		return EclipseSky.drawing() == EclipseSky.Drawing.MASK ? EclipseSky.MASK : pipeline;
	}
	*///?}
}
