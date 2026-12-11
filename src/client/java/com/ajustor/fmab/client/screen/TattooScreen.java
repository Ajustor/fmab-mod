package com.ajustor.fmab.client.screen;

import com.ajustor.fmab.client.render.CircleTextures;
import com.ajustor.fmab.network.OpenTattooPayload;
import com.ajustor.fmab.network.TattooPayload;
import com.ajustor.fmab.tattoo.BodyArt;
import com.ajustor.fmab.tattoo.BodyCircles;
import com.ajustor.fmab.tattoo.Canvas;
import com.ajustor.fmab.tattoo.TattooSlot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import com.ajustor.fmab.platform.client.ClientPlatform;

/**
 * Le rituel du tatouage : choisir où le cercle du sol passera dans la peau (ou se gravera dans
 * l'automail d'un bras perdu), ou effacer un tatouage existant.
 */
public class TattooScreen extends Screen {
	private static final int WIDTH = 320;
	private static final int ROW = 30;
	private static final int PAPER = 0xFFEDE3C8;
	private static final int EDGE = 0xFF6B2A2A;
	private static final int INK = 0xFF2B2B40;
	private static final int FADED = 0xFF8A7A60;
	private static final int THUMB = 24;

	private final OpenTattooPayload state;
	private int left;
	private int top;
	private int panelHeight;

	public TattooScreen(OpenTattooPayload state) {
		super(Component.translatable(state.engrave() ? "tattoo.fmab.engrave_title" : "tattoo.fmab.title"));
		this.state = state;
	}

	@Override
	protected void init() {
		panelHeight = 50 + TattooSlot.values().length * ROW;
		left = (width - WIDTH) / 2;
		top = (height - panelHeight) / 2;
		int y = top + 44;
		for (TattooSlot slot : TattooSlot.values()) {
			boolean taken = state.occupied().contains(slot.id());
			BodyCircles.Surface surface = surface(slot);
			// L'encre tatoue la peau, le burin grave l'acier : l'autre surface attend l'autre outil.
			boolean usable = surface == (state.engrave() ? BodyCircles.Surface.STEEL : BodyCircles.Surface.SKIN);
			String label = switch (surface) {
				case SKIN -> !usable ? "tattoo.fmab.slot_needs_ink" : taken ? "tattoo.fmab.erase" : "tattoo.fmab.here";
				case STEEL -> !usable ? "tattoo.fmab.slot_needs_chisel"
						: taken ? "tattoo.fmab.erase" : "tattoo.fmab.engrave_here";
				case BROKEN -> "tattoo.fmab.slot_broken";
				case NONE -> "tattoo.fmab.slot_lost";
			};
			Button b = addRenderableWidget(Button.builder(Component.translatable(label), btn -> {
						ClientPlatform.get().send(new TattooPayload(state.circle(), slot.id(), taken));
						onClose();
					}).bounds(left + WIDTH - 96, y + 4, 86, 18).build());
			b.active = usable;
			y += ROW;
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		graphics.fill(left - 3, top - 3, left + WIDTH + 3, top + panelHeight + 3, EDGE);
		graphics.fill(left, top, left + WIDTH, top + panelHeight, PAPER);
		Ink.centered(graphics, font, title, left + WIDTH / 2, top + 6, INK);
		int y = top + 20;
		Component intro = Component.translatable(state.engrave() ? "tattoo.fmab.engrave_intro" : "tattoo.fmab.intro");
		for (FormattedCharSequence line : font.split(intro, WIDTH - 20)) {
			graphics.text(font, line, left + 10, y, FADED, false);
			y += 10;
		}
		y = top + 44;
		for (TattooSlot slot : TattooSlot.values()) {
			BodyArt art = minecraft == null || minecraft.player == null ? null
					: BodyCircles.art(minecraft.player, slot).orElse(null);
			if (art != null) {
				// Le tour d'un bras, deux fois plus large que haut, se montre en bandeau dans la vignette.
				Canvas canvas = slot.canvas();
				int w = canvas.textureWidth(), h = canvas.textureHeight();
				int thumbH = THUMB * h / w;
				graphics.blit(RenderPipelines.GUI_TEXTURED, CircleTextures.get(art, canvas), left + 10,
						y + 2 + (THUMB - thumbH) / 2, 0, 0, THUMB, thumbH, w, h, w, h);
			} else {
				graphics.outline(left + 10, y + 2, THUMB, THUMB, FADED);
			}
			graphics.text(font, Component.translatable(slot.translationKey()), left + 42, y + 4, INK, false);
			Component kind = Component.translatable(slot.active() ? "tattoo.fmab.active" : "tattoo.fmab.passive",
					slot.stages());
			if (surface(slot) == BodyCircles.Surface.STEEL) {
				kind = Component.translatable("tattoo.fmab.on_automail", kind);
			}
			graphics.text(font, kind, left + 42, y + 15, FADED, false);
			y += ROW;
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}

	/** Ce qui porte cet emplacement chez le joueur : sa peau, son automail, ou rien. */
	private BodyCircles.Surface surface(TattooSlot slot) {
		return minecraft == null || minecraft.player == null ? BodyCircles.Surface.SKIN
				: BodyCircles.surface(minecraft.player, slot);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
