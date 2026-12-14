package dev.spearsuite.hud;

import dev.spearsuite.Compat;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class SuiteHud {
	public static final List<HudElement> ELEMENTS = List.of(new LungeHudElement(), new MatchHudElement(), new SpeedHudElement());

	private SuiteHud() {
	}

	public static void extract(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
		Minecraft mc = Minecraft.getInstance();
		if (Compat.hudHidden(mc) || Compat.screen(mc) instanceof HudEditScreen) {
			return;
		}
		Font font = mc.font;
		for (HudElement element : ELEMENTS) {
			if (element.visible()) {
				List<String> lines = element.lines(false);
				element.draw(graphics, font, element.left(font, graphics.guiWidth(), lines), element.top(font, graphics.guiHeight(), lines), lines);
			}
		}
	}
}
