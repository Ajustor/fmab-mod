package com.ajustor.fmab.client.mixin;

import com.ajustor.fmab.client.render.SeveredHolder;
import com.ajustor.fmab.gate.BodyPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.Set;

/** L'état de rendu d'un être vivant retient les membres qu'une lame de démembrement lui a tranchés. */
@Mixin(LivingEntityRenderState.class)
public abstract class LivingEntityRenderStateMixin implements SeveredHolder {
	@Unique
	private Set<BodyPart> fmab$severed = Set.of();

	@Override
	public Set<BodyPart> fmab$severed() {
		return fmab$severed;
	}

	@Override
	public void fmab$setSevered(Set<BodyPart> severed) {
		fmab$severed = severed;
	}
}
