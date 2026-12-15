package com.ajustor.fmab.client.screen;

import com.ajustor.fmab.network.HomunculusAnswerPayload;
import com.ajustor.fmab.network.HomunculusMenuPayload;
import com.ajustor.fmab.platform.client.ClientPlatform;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Le choix d'une Pierre vivante : le péché de l'homonculus qui naît de son cercle, ou l'ordre qu'elle
 * donne à l'un des siens (rallier, traquer, revenir). Deux colonnes de boutons ; fermer l'écran, c'est
 * ne rien choisir.
 */
public class HomunculusScreen extends Screen {
	private static final int WIDTH = 300;
	private static final int PAPER = 0xFF1E1012;
	private static final int EDGE = 0xFFB0201A;
	private static final int INK = 0xFFF0D8D8;
	private static final int FADED = 0xFFB89090;
	private static final int ROW = 22;
	private static final int TEXT = 56;

	private final HomunculusMenuPayload state;
	private boolean answered;
	private int left;
	private int top;
	private int height;

	public HomunculusScreen(HomunculusMenuPayload state) {
		super(Component.translatable(HomunculusMenuPayload.CREATE.equals(state.menu())
				? "homunculus.fmab.create.title" : "homunculus.fmab.orders.title"));
		this.state = state;
	}

	/** Le texte d'un bouton : une clé de traduction, et après {@code |} son argument. */
	static Component label(String raw) {
		int bar = raw.indexOf('|');
		String key = bar < 0 ? raw : raw.substring(0, bar);
		String arg = bar < 0 ? "" : raw.substring(bar + 1);
		return arg.isEmpty() ? Component.translatable(key) : Component.translatable(key, arg);
	}

	@Override
	protected void init() {
		int count = state.choices().size();
		int rows = (count + 1) / 2;
		height = TEXT + rows * ROW + 10;
		left = (width - WIDTH) / 2;
		top = Math.max(4, (super.height - height) / 2);
		for (int i = 0; i < count; i++) {
			String choice = state.choices().get(i);
			int bx = left + 10 + (i % 2) * 145;
			int by = top + TEXT + (i / 2) * ROW;
			addRenderableWidget(Button.builder(label(state.labels().get(i)), b -> answer(choice))
					.bounds(bx, by, 135, 20).build());
		}
	}

	private void answer(String choice) {
		answered = true;
		ClientPlatform.get().send(new HomunculusAnswerPayload(state.menu(), state.entity(), choice));
		onClose();
	}

	@Override
	public void removed() {
		if (!answered) {
			ClientPlatform.get().send(new HomunculusAnswerPayload(state.menu(), state.entity(), ""));
		}
		super.removed();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		graphics.fill(left - 2, top - 2, left + WIDTH + 2, top + height + 2, EDGE);
		graphics.fill(left, top, left + WIDTH, top + height, PAPER);
		graphics.centeredText(font, title, left + WIDTH / 2, top + 8, INK);
		int y = top + 24;
		Component text = Component.translatable(HomunculusMenuPayload.CREATE.equals(state.menu())
				? "homunculus.fmab.create.text" : "homunculus.fmab.orders.text");
		for (FormattedCharSequence line : font.split(text, WIDTH - 24)) {
			graphics.text(font, line, left + 12, y, FADED, false);
			y += 10;
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
