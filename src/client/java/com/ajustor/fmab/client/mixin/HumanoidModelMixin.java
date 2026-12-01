package com.ajustor.fmab.client.mixin;

import com.ajustor.fmab.client.render.SeveredHolder;
import com.ajustor.fmab.gate.BodyPart;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Un zombie, un piglin... ne dessine plus les membres tranchés. Le même modèle sert à son armure :
 * la manche ou la jambière du membre disparaît avec lui.
 */
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin {
	@Shadow
	@Final
	public ModelPart rightArm;
	@Shadow
	@Final
	public ModelPart leftArm;
	@Shadow
	@Final
	public ModelPart rightLeg;
	@Shadow
	@Final
	public ModelPart leftLeg;

	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
	private void fmab$hideSevered(HumanoidRenderState state, CallbackInfo ci) {
		for (BodyPart part : ((SeveredHolder) state).fmab$severed()) {
			switch (part) {
				case RIGHT_ARM -> rightArm.visible = false;
				case LEFT_ARM -> leftArm.visible = false;
				case RIGHT_LEG -> rightLeg.visible = false;
				case LEFT_LEG -> leftLeg.visible = false;
				default -> {
				}
			}
		}
	}
}
