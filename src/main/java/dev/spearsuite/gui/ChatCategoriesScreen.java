package dev.spearsuite.gui;

import dev.spearsuite.chat.ChatCategory;
import dev.spearsuite.chat.ChatFilter;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class ChatCategoriesScreen extends PagedScreen {
	private static final ChatCategory[] CATEGORIES = ChatCategory.values();

	ChatCategoriesScreen(Screen parent) {
		super(parent, "Chat Filter: Categories", "Hover a button for examples. Custom rules are checked first.");
	}

	@Override
	protected int count() {
		return CATEGORIES.length;
	}

	@Override
	protected int perRow() {
		return 1;
	}

	@Override
	protected void initEntry(int index, int x, int y, int width) {
		ChatCategory category = CATEGORIES[index];
		CycleButton<ChatCategory.Action> button = CycleButton
				.builder((ChatCategory.Action a) -> Component.literal(a.label), ChatFilter.action(category))
				.withValues(ChatCategory.Action.values())
				.create(x, y, width, BUTTON_H, Component.literal(category.label), (b, action) -> ChatFilter.setAction(category, action));
		button.setTooltip(Tooltip.create(Component.literal(category.description
				+ "\nDefault: " + category.defaultAction.label)));
		addRenderableWidget(button);
	}
}
