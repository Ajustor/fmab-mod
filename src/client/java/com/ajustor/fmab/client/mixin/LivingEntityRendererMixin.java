package com.ajustor.fmab.client.mixin;

import com.ajustor.fmab.client.render.SeveredHolder;
import com.ajustor.fmab.gate.BodyPart;
import com.ajustor.fmab.registry.FmabAttachments;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;

/** Recopie dans l'état de rendu les membres tranchés d'un mob, que le serveur lui a donnés. */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;"
			+ "Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V", at = @At("TAIL"))
	private void fmab$extractSevered(LivingEntity entity, LivingEntityRenderState state, float partialTicks,
			CallbackInfo ci) {
		Set<BodyPart> severed = FmabAttachments.SEVERED.get(entity);
		((SeveredHolder) state).fmab$setSevered(severed == null ? Set.of() : severed);
	}
}
