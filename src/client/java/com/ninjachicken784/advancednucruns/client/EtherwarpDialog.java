package com.ninjachicken784.advancednucruns.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import com.ninjachicken784.advancednucruns.EtherwarpRoute;

/**
 * The window that opens when the Etherwarp route does not fit: it says why, and one click changes
 * the Start Y to the height that makes it fit.
 */
final class EtherwarpDialog extends Screen {
	private static final int DIM = 0xB0000000;
	private static final int PANEL = 0xFF1B1B1B;
	private static final int EDGE = 0xFF555555;
	private static final int BUTTON_BG = 0xFF3A3A3A;
	private static final int BUTTON_HOVER = 0xFF5A5A5A;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int RED = 0xFFFF5555;
	private static final int GREEN = 0xFF55FF55;

	private final String message;
	private final int suggestedY;
	private int fixX;
	private int fixY;
	private int fixWidth;
	private int cancelX;
	private int cancelWidth;
	private int buttonTop;

	EtherwarpDialog(String message, int suggestedY) {
		super(Component.literal("Etherwarp route"));
		this.message = message;
		this.suggestedY = suggestedY;
	}

	private List<String> wrap(String text, int maxWidth) {
		List<String> lines = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String next = line.length() == 0 ? word : line + " " + word;
			if (line.length() > 0 && this.font.width(next) > maxWidth) {
				lines.add(line.toString());
				line = new StringBuilder(word);
			} else {
				line = new StringBuilder(next);
			}
		}
		if (line.length() > 0) {
			lines.add(line.toString());
		}
		return lines;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		int guiWidth = graphics.guiWidth();
		int guiHeight = graphics.guiHeight();
		graphics.fill(0, 0, guiWidth, guiHeight, DIM);

		int width = Math.min(guiWidth - 16, 320);
		List<String> lines = wrap(message, width - 24);
		int height = 40 + lines.size() * (this.font.lineHeight + 2) + 40;
		int left = (guiWidth - width) / 2;
		int top = (guiHeight - height) / 2;
		graphics.fill(left - 1, top - 1, left + width + 1, top + height + 1, EDGE);
		graphics.fill(left, top, left + width, top + height, PANEL);

		graphics.centeredText(this.font, "Etherwarp route does not fit", guiWidth / 2, top + 10, RED);
		int y = top + 28;
		for (String line : lines) {
			graphics.text(this.font, line, left + 12, y, WHITE);
			y += this.font.lineHeight + 2;
		}

		String fix = "Change Start Y to " + suggestedY;
		String cancel = "Cancel";
		fixWidth = this.font.width(fix) + 16;
		cancelWidth = this.font.width(cancel) + 16;
		fixX = left + 12;
		cancelX = left + width - 12 - cancelWidth;
		fixY = y + 8;
		buttonTop = fixY;
		button(graphics, mouseX, mouseY, fixX, fixWidth, fix, GREEN);
		button(graphics, mouseX, mouseY, cancelX, cancelWidth, cancel, WHITE);
	}

	private void button(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int x, int width, String text, int color) {
		boolean hover = mouseX >= x && mouseX < x + width && mouseY >= buttonTop && mouseY < buttonTop + 18;
		graphics.fill(x, buttonTop, x + width, buttonTop + 18, hover ? BUTTON_HOVER : BUTTON_BG);
		graphics.centeredText(this.font, text, x + width / 2, buttonTop + 5, color);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double x = event.x();
		double y = event.y();
		if (y >= buttonTop && y < buttonTop + 18) {
			if (x >= fixX && x < fixX + fixWidth) {
				EtherwarpRoute route = AdvancedNucRunsClient.ETHERWARP;
				route.setStartY(suggestedY);
				EtherwarpRoute.Plan plan = route.recompute();
				onClose();
				if (plan.ok()) {
					AdvancedNucRunsClient.chatNotice("Etherwarp route: " + (plan.points().size() - 1)
						+ " warps. The red boxes are where you stand. Blocks in the way show as orange boxes.");
				}
				return true;
			}
			if (x >= cancelX && x < cancelX + cancelWidth) {
				onClose();
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(null);
	}
}
