package com.ajustor.fmab.client.render;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/**
 * Les formes que prend une chimère selon ce qu'on a fondu (voir {@code ChimeraKind}) : le griffon, la
 * bête cornue, la salamandre et la chimère humaine. Le lion-loup est {@link ChimeraModels.Beast}, la
 * chimère cousue {@link ChimeraModels.Crawler}. Leurs peaux sont peintes par
 * {@code tools/skins/creatures.py}, boîte pour boîte.
 */
public final class ChimeraForms {
	private static final float STRIDE = 0.6662f;

	private ChimeraForms() {
	}

	/** Quatre pattes, en diagonale, comme un quadrupède qui trotte. */
	private static void trot(ModelPart[] legs, ChimeraModels.BeastState state, float amplitude) {
		float pos = state.walkAnimationPos * STRIDE, speed = Math.min(1, state.walkAnimationSpeed);
		legs[0].xRot = Mth.cos(pos) * amplitude * speed;
		legs[3].xRot = Mth.cos(pos) * amplitude * speed;
		legs[1].xRot = Mth.cos(pos + Mth.PI) * amplitude * speed;
		legs[2].xRot = Mth.cos(pos + Mth.PI) * amplitude * speed;
	}

	private static ModelPart[] legs(ModelPart root) {
		return new ModelPart[]{root.getChild("fore_right"), root.getChild("fore_left"), root.getChild("hind_right"),
				root.getChild("hind_left")};
	}

	/** Quatre pattes à la racine : celles de devant à {@code foreUv}, celles de derrière à {@code hindUv}. */
	private static void addLegs(PartDefinition root, int[] foreUv, int[] hindUv, float w, float h, float x, float y,
			float zFore, float zHind) {
		for (int i = 0; i < 4; i++) {
			boolean fore = i < 2, right = i % 2 == 0;
			int[] uv = fore ? foreUv : hindUv;
			root.addOrReplaceChild((fore ? "fore_" : "hind_") + (right ? "right" : "left"), CubeListBuilder.create()
							.texOffs(uv[0], uv[1]).addBox(-w / 2, 0, -w / 2, w, h, w, !right),
					PartPose.offset(right ? -x : x, y, fore ? zFore : zHind));
		}
	}

	/**
	 * Le griffon : un corps de fauve, une tête d'oiseau au bec crochu et à la huppe, des serres devant,
	 * et deux grandes ailes repliées sur les flancs, qui battent quand il tombe.
	 */
	public static class Griffon extends EntityModel<ChimeraModels.BeastState> {
		private final ModelPart body;
		private final ModelPart head;
		private final ModelPart rightWing;
		private final ModelPart leftWing;
		private final ModelPart[] legs;

		public Griffon(ModelPart root) {
			super(root);
			body = root.getChild("body");
			head = body.getChild("head");
			rightWing = body.getChild("right_wing");
			leftWing = body.getChild("left_wing");
			legs = legs(root);
		}

		public static ModelPart bake() {
			MeshDefinition mesh = new MeshDefinition();
			PartDefinition root = mesh.getRoot();
			PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create()
					.texOffs(0, 0).addBox(-5, -5, -9, 10, 10, 18), PartPose.offset(0, 9, 0));
			body.addOrReplaceChild("head", CubeListBuilder.create()
					.texOffs(56, 0).addBox(-3.5f, -4, -6, 7, 7, 6)
					.texOffs(56, 13).addBox(-1.5f, -1, -9, 3, 3, 3)
					.texOffs(68, 13).addBox(-1, -7, -3, 2, 3, 5), PartPose.offset(0, -4, -9));
			body.addOrReplaceChild("right_wing", CubeListBuilder.create()
					.texOffs(82, 0).addBox(-1, 0, 0, 1, 9, 16), PartPose.offsetAndRotation(-5, -5, -6, 0, 0, 0.2f));
			body.addOrReplaceChild("left_wing", CubeListBuilder.create()
					.texOffs(82, 0).mirror().addBox(0, 0, 0, 1, 9, 16), PartPose.offsetAndRotation(5, -5, -6, 0, 0, -0.2f));
			body.addOrReplaceChild("tail", CubeListBuilder.create()
					.texOffs(32, 28).addBox(-1.5f, -1.5f, 0, 3, 3, 8), PartPose.offsetAndRotation(0, -3, 9, 0.6f, 0, 0));
			addLegs(root, new int[]{0, 28}, new int[]{16, 28}, 4, 10, 3.5f, 14, -6, 7);
			return LayerDefinition.create(mesh, 128, 64).bakeRoot();
		}

		@Override
		public void setupAnim(ChimeraModels.BeastState state) {
			super.setupAnim(state);
			head.yRot = state.yRot * Mth.DEG_TO_RAD;
			head.xRot = state.xRot * Mth.DEG_TO_RAD;
			trot(legs, state, 1.1f);
			// En l'air, les ailes s'ouvrent et battent ; au sol, elles restent pliées, frémissantes.
			float open = state.airborne ? 1.2f + Mth.sin(state.ageInTicks * 0.9f) * 0.5f
					: 0.2f + Mth.sin(state.ageInTicks * 0.1f) * 0.03f;
			rightWing.zRot = open;
			leftWing.zRot = -open;
			body.xRot = -state.rear * 0.6f;
		}
	}

	/**
	 * La bête cornue : un corps massif de bovin, de courtes pattes épaisses, une tête de bélier aux
	 * cornes enroulées et une barbe de bouc. Elle baisse la tête pour charger.
	 */
	public static class Horned extends EntityModel<ChimeraModels.BeastState> {
		private final ModelPart head;
		private final ModelPart[] legs;

		public Horned(ModelPart root) {
			super(root);
			head = root.getChild("body").getChild("head");
			legs = legs(root);
		}

		public static ModelPart bake() {
			MeshDefinition mesh = new MeshDefinition();
			PartDefinition root = mesh.getRoot();
			PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create()
					.texOffs(0, 0).addBox(-6, -6, -10, 12, 12, 20), PartPose.offset(0, 8, 0));
			body.addOrReplaceChild("head", CubeListBuilder.create()
					.texOffs(64, 0).addBox(-4, -4, -7, 8, 8, 7)
					.texOffs(94, 0).addBox(-8, -6, -5, 4, 3, 3)
					.texOffs(94, 6).addBox(-9, -3, -5, 2, 4, 3)
					.texOffs(94, 0).mirror().addBox(4, -6, -5, 4, 3, 3)
					.texOffs(94, 6).mirror().addBox(7, -3, -5, 2, 4, 3)
					.texOffs(108, 0).addBox(-1, 4, -6, 2, 3, 1), PartPose.offset(0, -2, -10));
			body.addOrReplaceChild("tail", CubeListBuilder.create()
					.texOffs(40, 32).addBox(-1, 0, 0, 2, 7, 1), PartPose.offsetAndRotation(0, -4, 10, 0.25f, 0, 0));
			addLegs(root, new int[]{0, 32}, new int[]{20, 32}, 5, 10, 4, 14, -7, 7);
			return LayerDefinition.create(mesh, 128, 64).bakeRoot();
		}

		@Override
		public void setupAnim(ChimeraModels.BeastState state) {
			super.setupAnim(state);
			head.yRot = state.yRot * Mth.DEG_TO_RAD;
			// Pour charger, la tête s'abaisse, cornes en avant.
			head.xRot = state.xRot * Mth.DEG_TO_RAD + state.rear * 0.8f;
			trot(legs, state, 0.9f);
		}
	}

	/**
	 * La salamandre : un corps long et bas, quatre pattes courtes écartées, une large tête de
	 * grenouille aux yeux saillants, une langue qui jaillit quand elle frappe, et une queue qui ondule.
	 */
	public static class Salamander extends EntityModel<ChimeraModels.BeastState> {
		private final ModelPart body;
		private final ModelPart head;
		private final ModelPart tongue;
		private final ModelPart tail;
		private final ModelPart tailTip;
		private final ModelPart[] legs;

		public Salamander(ModelPart root) {
			super(root);
			body = root.getChild("body");
			head = body.getChild("head");
			tongue = head.getChild("tongue");
			tail = body.getChild("tail");
			tailTip = tail.getChild("tail_tip");
			legs = legs(root);
		}

		public static ModelPart bake() {
			MeshDefinition mesh = new MeshDefinition();
			PartDefinition root = mesh.getRoot();
			PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create()
					.texOffs(0, 0).addBox(-5, -3, -10, 10, 6, 20), PartPose.offset(0, 17, 0));
			PartDefinition head = body.addOrReplaceChild("head", CubeListBuilder.create()
					.texOffs(60, 0).addBox(-5, -3, -6, 10, 5, 6)
					.texOffs(92, 0).addBox(-4.5f, -5, -4, 3, 2, 3)
					.texOffs(92, 0).mirror().addBox(1.5f, -5, -4, 3, 2, 3), PartPose.offset(0, -1, -10));
			head.addOrReplaceChild("tongue", CubeListBuilder.create()
					.texOffs(60, 12).addBox(-1, 0, -10, 2, 1, 10), PartPose.offset(0, 1, -5));
			PartDefinition tail = body.addOrReplaceChild("tail", CubeListBuilder.create()
					.texOffs(0, 30).addBox(-3, -2, 0, 6, 4, 8), PartPose.offset(0, 0, 10));
			tail.addOrReplaceChild("tail_tip", CubeListBuilder.create()
					.texOffs(28, 30).addBox(-2, -1.5f, 0, 4, 3, 8), PartPose.offset(0, 0, 8));
			addLegs(root, new int[]{0, 44}, new int[]{0, 44}, 3, 4, 5.5f, 20, -7, 7);
			return LayerDefinition.create(mesh, 128, 64).bakeRoot();
		}

		@Override
		public void setupAnim(ChimeraModels.BeastState state) {
			super.setupAnim(state);
			head.yRot = state.yRot * Mth.DEG_TO_RAD;
			head.xRot = state.xRot * Mth.DEG_TO_RAD;
			trot(legs, state, 1.3f);
			float pos = state.walkAnimationPos * STRIDE, speed = Math.min(1, state.walkAnimationSpeed);
			// Le corps ondule d'un flanc à l'autre, la queue suit en retard.
			body.yRot = Mth.sin(pos) * 0.12f * speed;
			tail.yRot = Mth.sin(state.ageInTicks * 0.12f) * 0.25f - body.yRot * 2;
			tailTip.yRot = Mth.sin(state.ageInTicks * 0.12f - 1) * 0.35f;
			// La langue jaillit quand elle frappe.
			tongue.visible = state.rear > 0.05f;
			tongue.zScale = Math.max(0.05f, state.rear);
		}
	}

	/**
	 * La chimère humaine : un chien au poil long et clair, de longues mèches qui tombent de la tête et
	 * des oreilles pendantes. Elle incline la tête, comme si elle cherchait à comprendre.
	 */
	public static class Human extends EntityModel<ChimeraModels.BeastState> {
		private final ModelPart head;
		private final ModelPart tail;
		private final ModelPart[] legs;

		public Human(ModelPart root) {
			super(root);
			head = root.getChild("head");
			tail = root.getChild("body").getChild("tail");
			legs = legs(root);
		}

		public static ModelPart bake() {
			MeshDefinition mesh = new MeshDefinition();
			PartDefinition root = mesh.getRoot();
			PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create()
					.texOffs(0, 16).addBox(-3, -3, -6, 6, 6, 12)
					.texOffs(0, 46).addBox(-3.5f, -3.5f, -6, 7, 3, 12), PartPose.offset(0, 14, 0));
			body.addOrReplaceChild("tail", CubeListBuilder.create()
					.texOffs(24, 36).addBox(-1, 0, 0, 2, 2, 7), PartPose.offsetAndRotation(0, -2, 6, 0.5f, 0, 0));
			root.addOrReplaceChild("head", CubeListBuilder.create()
					.texOffs(0, 0).addBox(-3, -3, -5, 6, 6, 5)
					.texOffs(22, 0).addBox(-3.5f, -3.5f, -2.5f, 7, 9, 4)
					.texOffs(44, 0).addBox(-4.5f, -2, -3, 1, 5, 2)
					.texOffs(44, 0).mirror().addBox(3.5f, -2, -3, 1, 5, 2), PartPose.offset(0, 11.5f, -7));
			addLegs(root, new int[]{0, 36}, new int[]{0, 36}, 2, 7, 2, 17, -4, 4);
			return LayerDefinition.create(mesh, 64, 64).bakeRoot();
		}

		@Override
		public void setupAnim(ChimeraModels.BeastState state) {
			super.setupAnim(state);
			head.yRot = state.yRot * Mth.DEG_TO_RAD;
			head.xRot = state.xRot * Mth.DEG_TO_RAD;
			head.zRot = Mth.sin(state.ageInTicks * 0.04f) * 0.25f;
			trot(legs, state, 1.0f);
			tail.yRot = Mth.sin(state.ageInTicks * 0.2f) * 0.2f;
		}
	}
}
