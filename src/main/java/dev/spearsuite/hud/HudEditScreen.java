package dev.spearsuite.hud;

import com.mojang.blaze3d.platform.InputConstants;
import dev.spearsuite.Compat;
import dev.spearsuite.config.SuiteConfig;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

public final class HudEditScreen extends Screen {
	public static final int LEFT_BUTTON = InputConstants.MOUSE_BUTTON_LEFT;

	private static final int SHADE = 0x60000000;
	private static final int OUTLINE = 0x80FFFFFF;
	private static final int OUTLINE_ACTIVE = 0xFFFFFFFF;
	private static final int OUTLINE_SELECTED = 0xFFFFD040;
	private static final int HINT_COLOR = 0xFFA0A0A0;
	private static final float SCROLL_STEP = 0.1F;

	private final Screen parent;
	private HudElement selected;
	private HudElement dragging;
	private double grabX;
	private double grabY;
	private ScaleSlider scaleSlider;

	public HudEditScreen(Screen parent) {
		super(Component.literal("Spear Suite HUD layout"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		if (selected == null) {
			selected = SuiteHud.ELEMENTS.stream().filter(HudElement::enabled).findFirst().orElse(SuiteHud.ELEMENTS.getFirst());
		}
		int center = width / 2;
		scaleSlider = addRenderableWidget(new ScaleSlider(center - 155, height - 52, 150, 20));
		addRenderableWidget(Button.builder(Component.literal("Reset Selected"), button -> {
			selected.resetPosition();
			scaleSlider.sync();
		}).bounds(center + 5, height - 52, 150, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Done"), button -> onClose())
				.bounds(center - 100, height - 28, 200, 20).build());
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		graphics.fill(0, 0, width, height, SHADE);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		super.extractRenderState(graphics, mouseX, mouseY, a);
		graphics.centeredText(font, title, width / 2, 15, 0xFFFFFFFF);
		graphics.centeredText(font, "Drag to move, scroll to scale. Selected: " + selected.name, width / 2, 27, HINT_COLOR);

		double cursorX = cursorX();
		double cursorY = cursorY();
		if (dragging != null) {
			moveTo(cursorX, cursorY);
		}
		HudElement hovered = elementAt(cursorX, cursorY);
		for (HudElement element : SuiteHud.ELEMENTS) {
			if (!element.enabled()) {
				continue;
			}
			int left = element.left(font, width, true);
			int top = element.top(font, height, true);
			int color = element == selected ? OUTLINE_SELECTED : element == dragging || element == hovered ? OUTLINE_ACTIVE : OUTLINE;
			graphics.outline(left - 2, top - 2, element.width(font, true) + 4, element.height(font, true) + 3, color);
			element.draw(graphics, font, left, top, true);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == LEFT_BUTTON && (dragging != null || beginDrag(event.x(), event.y()))) {
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	public void pressAtCursor() {
		if (dragging == null) {
			beginDrag(cursorX(), cursorY());
		}
	}

	public void releaseAtCursor() {
		if (dragging != null) {
			moveTo(cursorX(), cursorY());
			dragging = null;
		}
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (dragging == null) {
			return super.mouseDragged(event, dx, dy);
		}
		moveTo(event.x(), event.y());
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (event.button() == LEFT_BUTTON && dragging != null) {
			releaseAtCursor();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (scrollY == 0) {
			return super.mouseScrolled(x, y, scrollX, scrollY);
		}
		HudElement target = elementAt(x, y);
		if (target != null) {
			select(target);
		}
		selected.pos().setScale(selected.pos().scale + (float) scrollY * SCROLL_STEP);
		scaleSlider.sync();
		return true;
	}

	@Override
	public void removed() {
		SuiteConfig.get().save();
	}

	@Override
	public void onClose() {
		Compat.setScreen(minecraft, parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private boolean beginDrag(double mouseX, double mouseY) {
		HudElement element = elementAt(mouseX, mouseY);
		if (element == null) {
			return false;
		}
		select(element);
		dragging = element;
		grabX = mouseX - element.left(font, width, true);
		grabY = mouseY - element.top(font, height, true);
		return true;
	}

	private void select(HudElement element) {
		selected = element;
		if (scaleSlider != null) {
			scaleSlider.sync();
		}
	}

	private void moveTo(double mouseX, double mouseY) {
		double left = Mth.clamp(mouseX - grabX, 0, Math.max(0, width - dragging.width(font, true)));
		double top = Mth.clamp(mouseY - grabY, 0, Math.max(0, height - dragging.height(font, true)));
		dragging.pos().x = (float) (left / width);
		dragging.pos().y = (float) (top / height);
	}

	private HudElement elementAt(double mouseX, double mouseY) {
		HudElement found = null;
		for (HudElement element : SuiteHud.ELEMENTS) {
			if (!element.enabled()) {
				continue;
			}
			int left = element.left(font, width, true);
			int top = element.top(font, height, true);
			if (mouseX >= left - 2 && mouseX < left + element.width(font, true) + 2
					&& mouseY >= top - 2 && mouseY < top + element.height(font, true) + 1) {
				found = element;
			}
		}
		return found;
	}

	private static double cursorX() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.mouseHandler.getScaledXPos(minecraft.getWindow());
	}

	private static double cursorY() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.mouseHandler.getScaledYPos(minecraft.getWindow());
	}

	private final class ScaleSlider extends AbstractSliderButton {
		ScaleSlider(int x, int y, int width, int height) {
			super(x, y, width, height, Component.empty(), toSlider(selected.pos().scale));
			updateMessage();
		}

		void sync() {
			value = toSlider(selected.pos().scale);
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.literal(String.format(Locale.ROOT, "%s scale: %.1fx", selected.name, selected.pos().scale)));
		}

		@Override
		protected void applyValue() {
			selected.pos().setScale(SuiteConfig.HudPos.MIN_SCALE
					+ (float) value * (SuiteConfig.HudPos.MAX_SCALE - SuiteConfig.HudPos.MIN_SCALE));
		}

		private static double toSlider(float scale) {
			return (scale - SuiteConfig.HudPos.MIN_SCALE) / (SuiteConfig.HudPos.MAX_SCALE - SuiteConfig.HudPos.MIN_SCALE);
		}
	}
}
