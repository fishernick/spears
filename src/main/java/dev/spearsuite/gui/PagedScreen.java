package dev.spearsuite.gui;

import dev.spearsuite.Compat;
import dev.spearsuite.config.SuiteConfig;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

abstract class PagedScreen extends Screen {
	protected static final int BUTTON_H = 20;
	protected static final int ROW = 24;
	protected static final int TOP = 40;

	private final Screen parent;
	private final String hint;
	protected int page;

	PagedScreen(Screen parent, String title, String hint) {
		super(Component.literal(title));
		this.parent = parent;
		this.hint = hint;
	}

	protected abstract int count();

	protected int perRow() {
		return 2;
	}

	protected int initHeader(int left, int top) {
		return 0;
	}

	protected abstract void initEntry(int index, int x, int y, int width);

	@Override
	protected void init() {
		int left = width / 2 - 155;
		int listTop = TOP + initHeader(left, TOP);
		int rows = Math.max(1, (height - 56 - listTop) / ROW);
		int perPage = rows * perRow();
		int pages = Math.max(1, (count() + perPage - 1) / perPage);
		page = Math.min(page, pages - 1);
		int cellW = perRow() == 1 ? 310 : 150;
		for (int i = page * perPage; i < Math.min(count(), (page + 1) * perPage); i++) {
			int slot = i - page * perPage;
			initEntry(i, left + (slot % perRow()) * (cellW + 10), listTop + (slot / perRow()) * ROW, cellW);
		}
		int center = width / 2;
		Button prev = addRenderableWidget(Button.builder(Component.literal("< Previous"), b -> {
			page--;
			rebuildWidgets();
		}).bounds(center - 155, height - 28, 100, BUTTON_H).build());
		prev.active = page > 0;
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(center - 50, height - 28, 100, BUTTON_H).build());
		Button next = addRenderableWidget(Button.builder(Component.literal("Next >"), b -> {
			page++;
			rebuildWidgets();
		}).bounds(center + 55, height - 28, 100, BUTTON_H).build());
		next.active = page < pages - 1;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		super.extractRenderState(graphics, mouseX, mouseY, a);
		graphics.centeredText(font, title, width / 2, 12, 0xFFFFFFFF);
		graphics.centeredText(font, hint, width / 2, 24, 0xFFA0A0A0);
	}

	@Override
	public void removed() {
		SuiteConfig.get().save();
	}

	@Override
	public void onClose() {
		Compat.setScreen(minecraft, parent);
	}
}
