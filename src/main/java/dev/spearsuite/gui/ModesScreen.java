package dev.spearsuite.gui;

import dev.spearsuite.config.SuiteConfig;
import dev.spearsuite.stats.ModePages;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class ModesScreen extends PagedScreen {
	private final List<String> modes;

	ModesScreen(Screen parent) {
		super(parent, "Opponent Stats: Gamemodes", "Which modes get stats. New modes are added as they are found.");
		modes = new ArrayList<>(ModePages.all().keySet());
	}

	@Override
	protected int count() {
		return modes.size();
	}

	@Override
	protected void initEntry(int index, int x, int y, int width) {
		String mode = modes.get(index);
		SuiteConfig.Stats stats = SuiteConfig.get().stats;
		CycleButton<Boolean> button = CycleButton.onOffBuilder(!stats.disabledModes.contains(mode))
				.create(x, y, width, BUTTON_H, Component.literal(mode), (b, on) -> {
					if (on) {
						stats.disabledModes.remove(mode);
					} else {
						stats.disabledModes.add(mode);
					}
				});
		button.setTooltip(Tooltip.create(Component.literal("minemen.club page: " + ModePages.all().get(mode))));
		addRenderableWidget(button);
	}
}
