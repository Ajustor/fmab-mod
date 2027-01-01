package com.ajustor.fmab.client.mixin;

import com.ajustor.fmab.client.render.BodyHolder;
import com.ajustor.fmab.client.render.PoseHolder;
import com.ajustor.fmab.client.render.WheelchairPose;
import com.ajustor.fmab.data.TransmutationPose;
import com.ajustor.fmab.gate.BodyPart;
import com.ajustor.fmab.item.AutomailItem;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * L'état de rendu du joueur retient son geste de transmutation, ses membres perdus, ses automails et
 * la pose de ses membres.
 *
 * <p>Ces champs n'ont pas de valeur de départ, et chaque lecture se garde du {@code null} : Mixin ne
 * reprenait pas celles qu'on leur donnait ici. Un joueur n'en souffrait pas, {@code AvatarRendererMixin}
 * les remplit toujours ; mais un PNJ d'un autre mod dessiné avec le modèle du joueur (l'enfant de
 * Hearthborn) n'y passe pas, et faisait planter le jeu.
 */
@Mixin(AvatarRenderState.class)
public abstract class AvatarRenderStateMixin implements PoseHolder, BodyHolder {
	@Unique
	private TransmutationPose.@Nullable Kind fmab$pose;
	@Unique
	private float fmab$remaining;
	@Unique
	private float fmab$elapsed;
	@Unique
	private @Nullable Set<BodyPart> fmab$lostLimbs;
	@Unique
	private @Nullable Map<BodyPart, AutomailItem.Model> fmab$automails;
	@Unique
	private @Nullable Set<BodyPart> fmab$blades;
	@Unique
	private @Nullable Map<BodyPart, PartPose> fmab$skeleton;
	@Unique
	private @Nullable WheelchairPose fmab$wheelchair;
	@Unique
	private @Nullable List<Worn> fmab$worn;

	@Override
	public List<Worn> fmab$worn() {
		return fmab$worn == null ? List.of() : fmab$worn;
	}

	@Override
	public void fmab$setWorn(List<Worn> worn) {
		fmab$worn = worn;
	}

	@Override
	public TransmutationPose.Kind fmab$pose() {
		return fmab$pose == null ? TransmutationPose.Kind.NONE : fmab$pose;
	}

	@Override
	public float fmab$remaining() {
		return fmab$remaining;
	}

	@Override
	public float fmab$elapsed() {
		return fmab$elapsed;
	}

	@Override
	public void fmab$setPose(TransmutationPose.Kind pose, float remaining, float elapsed) {
		fmab$pose = pose;
		fmab$remaining = remaining;
		fmab$elapsed = elapsed;
	}

	@Override
	public Set<BodyPart> fmab$lostLimbs() {
		return fmab$lostLimbs == null ? Set.of() : fmab$lostLimbs;
	}

	@Override
	public Map<BodyPart, AutomailItem.Model> fmab$automails() {
		return fmab$automails == null ? Map.of() : fmab$automails;
	}

	@Override
	public void fmab$setBody(Set<BodyPart> lostLimbs, Map<BodyPart, AutomailItem.Model> automails) {
		fmab$lostLimbs = lostLimbs;
		fmab$automails = automails;
	}

	@Override
	public Set<BodyPart> fmab$blades() {
		return fmab$blades == null ? Set.of() : fmab$blades;
	}

	@Override
	public void fmab$setBlades(Set<BodyPart> blades) {
		fmab$blades = blades;
	}

	@Override
	public Map<BodyPart, PartPose> fmab$skeleton() {
		return fmab$skeleton == null ? Map.of() : fmab$skeleton;
	}

	@Override
	public void fmab$setSkeleton(Map<BodyPart, PartPose> skeleton) {
		fmab$skeleton = skeleton;
	}

	@Override
	public WheelchairPose fmab$wheelchair() {
		return fmab$wheelchair == null ? WheelchairPose.NONE : fmab$wheelchair;
	}

	@Override
	public void fmab$setWheelchair(WheelchairPose pose) {
		fmab$wheelchair = pose;
	}
}
