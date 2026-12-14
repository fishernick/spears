package dev.spearsuite.hud;

import dev.spearsuite.config.SuiteConfig;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

public abstract class HudElement {
	private static final int LINE_GAP = 1;

	public final String id;
	public final String name;
	private final float defaultX;
	private final float defaultY;

	protected HudElement(String id, String name, float defaultX, float defaultY) {
		this.id = id;
		this.name = name;
		this.defaultX = defaultX;
		this.defaultY = defaultY;
	}

	public abstract boolean visible();

	public abstract boolean enabled();

	public abstract List<String> lines(boolean preview);

	public SuiteConfig.HudPos pos() {
		return SuiteConfig.get().hudPos(id, defaultX, defaultY);
	}

	public void resetPosition() {
		SuiteConfig.HudPos pos = pos();
		pos.x = defaultX;
		pos.y = defaultY;
		pos.scale = 1.0F;
	}

	public int width(Font font, boolean preview) {
		return width(font, lines(preview));
	}

	public int height(Font font, boolean preview) {
		return height(font, lines(preview));
	}

	public int left(Font font, int screenWidth, boolean preview) {
		return left(font, screenWidth, lines(preview));
	}

	public int top(Font font, int screenHeight, boolean preview) {
		return top(font, screenHeight, lines(preview));
	}

	public void draw(GuiGraphicsExtractor graphics, Font font, int left, int top, boolean preview) {
		draw(graphics, font, left, top, lines(preview));
	}

	public int width(Font font, List<String> lines) {
		int widest = 0;
		for (String line : lines) {
			widest = Math.max(widest, font.width(line));
		}
		return Math.round(widest * pos().scale);
	}

	public int height(Font font, List<String> lines) {
		int count = lines.size();
		return count == 0 ? 0 : Math.round((count * (font.lineHeight + LINE_GAP) - LINE_GAP) * pos().scale);
	}

	public int left(Font font, int screenWidth, List<String> lines) {
		return Mth.clamp(Math.round(pos().x * screenWidth), 0, Math.max(0, screenWidth - width(font, lines)));
	}

	public int top(Font font, int screenHeight, List<String> lines) {
		return Mth.clamp(Math.round(pos().y * screenHeight), 0, Math.max(0, screenHeight - height(font, lines)));
	}

	public void draw(GuiGraphicsExtractor graphics, Font font, int left, int top, List<String> lines) {
		if (lines.isEmpty()) {
			return;
		}
		float scale = pos().scale;
		graphics.pose().pushMatrix();
		graphics.pose().translate(left, top);
		graphics.pose().scale(scale, scale);
		int y = 0;
		for (String line : lines) {
			graphics.text(font, line, 0, y, 0xFFFFFFFF, true);
			y += font.lineHeight + LINE_GAP;
		}
		graphics.pose().popMatrix();
	}
}
