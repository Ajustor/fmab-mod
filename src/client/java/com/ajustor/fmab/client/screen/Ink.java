package com.ajustor.fmab.client.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** L'écriture à l'encre sur le papier des écrans du mod. */
final class Ink {
	private Ink() {
	}

	/**
	 * Un texte centré, sans l'ombre portée de {@code centeredText} : sous une encre foncée, sur le
	 * papier clair, elle bave et rend le texte flou.
	 */
	static void centered(GuiGraphicsExtractor graphics, Font font, Component text, int centerX, int y, int color) {
		graphics.text(font, text, centerX - font.width(text) / 2, y, color, false);
	}
}
