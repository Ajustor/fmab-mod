package com.ajustor.fmab.client.mixin;

import com.ajustor.fmab.client.render.SeveredHolder;
import com.ajustor.fmab.gate.BodyPart;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.monster.illager.IllagerModel;
import net.minecraft.client.renderer.entity.state.IllagerRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;

/**
 * Un illageois ne dessine plus ses membres tranchés. Bras croisés, ses deux bras ne font qu'un : s'il
 * en a perdu un, il ne les croise plus, et l'on voit celui qui lui reste.
 */
@Mixin(IllagerModel.class)
public abstract class IllagerModelMixin {
	@Shadow
	@Final
	private ModelPart arms;
	@Shadow
	@Final
	private ModelPart rightArm;
	@Shadow
	@Final
	private ModelPart leftArm;
	@Shadow
	@Final
	private ModelPart rightLeg;
	@Shadow
	@Final
	private ModelPart leftLeg;

	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/IllagerRenderState;)V", at = @At("TAIL"))
	private void fmab$hideSevered(IllagerRenderState state, CallbackInfo ci) {
		Set<BodyPart> severed = ((SeveredHolder) state).fmab$severed();
		if (severed.isEmpty()) {
			return;
		}
		boolean right = severed.contains(BodyPart.RIGHT_ARM);
		boolean left = severed.contains(BodyPart.LEFT_ARM);
		if (right || left) {
			arms.visible = false;
			rightArm.visible = !right;
			leftArm.visible = !left;
		}
		if (severed.contains(BodyPart.RIGHT_LEG)) {
			rightLeg.visible = false;
		}
		if (severed.contains(BodyPart.LEFT_LEG)) {
			leftLeg.visible = false;
		}
	}
}
