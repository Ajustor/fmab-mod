package com.ajustor.fmab.client.render;

import com.ajustor.fmab.Fmab;
import com.ajustor.fmab.entity.ChimeraBeastEntity;
import com.ajustor.fmab.entity.ChimeraKind;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;

import java.util.EnumMap;
import java.util.Map;

/**
 * Une chimère, sous la forme de ce qu'on a fondu : le lion-loup des laboratoires, le griffon, la bête
 * cornue, la salamandre, la chimère humaine, ou ce qui a été cousu tant bien que mal.
 */
public class ChimeraBeastRenderer extends MobRenderer<ChimeraBeastEntity, ChimeraModels.BeastState,
		EntityModel<ChimeraModels.BeastState>> {
	private final Map<ChimeraKind, EntityModel<ChimeraModels.BeastState>> models = new EnumMap<>(ChimeraKind.class);
	private final Map<ChimeraKind, Identifier> textures = new EnumMap<>(ChimeraKind.class);

	@SuppressWarnings("unchecked")
	public ChimeraBeastRenderer(EntityRendererProvider.Context context) {
		super(context, new ChimeraModels.Beast(ChimeraModels.Beast.bake()), 0.9f);
		models.put(ChimeraKind.LION, model);
		models.put(ChimeraKind.GRIFFON, new ChimeraForms.Griffon(ChimeraForms.Griffon.bake()));
		models.put(ChimeraKind.HORNED, new ChimeraForms.Horned(ChimeraForms.Horned.bake()));
		models.put(ChimeraKind.SALAMANDER, new ChimeraForms.Salamander(ChimeraForms.Salamander.bake()));
		models.put(ChimeraKind.HUMAN, new ChimeraForms.Human(ChimeraForms.Human.bake()));
		// Ce qui est cousu emprunte le corps de la chimère rampante des laboratoires.
		models.put(ChimeraKind.STITCHED, (EntityModel<ChimeraModels.BeastState>) (EntityModel<?>)
				new ChimeraModels.Crawler(ChimeraModels.Crawler.bake()));
		textures.put(ChimeraKind.LION, Fmab.id("textures/entity/chimera_beast.png"));
		textures.put(ChimeraKind.GRIFFON, Fmab.id("textures/entity/chimera_griffon.png"));
		textures.put(ChimeraKind.HORNED, Fmab.id("textures/entity/chimera_horned.png"));
		textures.put(ChimeraKind.SALAMANDER, Fmab.id("textures/entity/chimera_salamander.png"));
		textures.put(ChimeraKind.HUMAN, Fmab.id("textures/entity/chimera_human.png"));
		textures.put(ChimeraKind.STITCHED, Fmab.id("textures/entity/chimera_crawler.png"));
	}

	@Override
	public ChimeraModels.BeastState createRenderState() {
		return new ChimeraModels.BeastState();
	}

	@Override
	public void extractRenderState(ChimeraBeastEntity entity, ChimeraModels.BeastState state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.rear = entity.rearAmount(partialTicks);
		state.kind = entity.kind();
		state.airborne = entity.airborne();
	}

	/** Chaque forme a son modèle : on prend le sien avant de la dessiner. */
	@Override
	public void submit(ChimeraModels.BeastState state, PoseStack poseStack, SubmitNodeCollector collector,
			CameraRenderState camera) {
		model = models.getOrDefault(state.kind, models.get(ChimeraKind.LION));
		super.submit(state, poseStack, collector, camera);
	}

	@Override
	public Identifier getTextureLocation(ChimeraModels.BeastState state) {
		return textures.getOrDefault(state.kind, textures.get(ChimeraKind.LION));
	}
}
