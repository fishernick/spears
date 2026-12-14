package dev.spearsuite.gui;

import dev.spearsuite.chat.ChatCategory;
import dev.spearsuite.chat.ChatFilter;
import dev.spearsuite.config.SuiteConfig;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class ChatRulesScreen extends PagedScreen {
	private static final int INVALID = 0xFFFF5555;
	private static final int VALID = 0xFFE0E0E0;

	private final List<SuiteConfig.ChatRule> rules = SuiteConfig.get().chat.rules;
	private EditBox input;
	private ChatCategory.Action newAction = ChatCategory.Action.HIDE;
	private String draft = "";

	ChatRulesScreen(Screen parent) {
		super(parent, "Chat Filter: Custom Rules",
				"Regex (any case). Checked before categories; first match wins.");
	}

	@Override
	protected int count() {
		return rules.size();
	}

	@Override
	protected int perRow() {
		return 1;
	}

	@Override
	protected int initHeader(int left, int top) {
		input = new EditBox(font, left, top, 176, BUTTON_H, Component.literal("Pattern"));
		input.setMaxLength(256);
		input.setHint(Component.literal("Regex, e.g. queue \\w+"));
		input.setValue(draft);
		input.setResponder(value -> {
			draft = value;
			input.setTextColor(value.isEmpty() || ChatFilter.compile(value) != null ? VALID : INVALID);
		});
		addRenderableWidget(input);
		addRenderableWidget(CycleButton.builder((ChatCategory.Action a) -> Component.literal(a.label), newAction)
				.withValues(ChatCategory.Action.values()).displayOnlyValue()
				.create(left + 180, top, 86, BUTTON_H, Component.literal("Action"), (b, a) -> newAction = a));
		Button add = Button.builder(Component.literal("Add"), b -> {
			if (ChatFilter.compile(draft) != null) {
				rules.add(new SuiteConfig.ChatRule(draft, newAction));
				draft = "";
				SuiteConfig.get().save();
				rebuildWidgets();
			}
		}).bounds(left + 270, top, 40, BUTTON_H).tooltip(Tooltip.create(Component.literal("Add the pattern as a new rule"))).build();
		addRenderableWidget(add);
		return ROW + 6;
	}

	@Override
	protected void initEntry(int index, int x, int y, int width) {
		SuiteConfig.ChatRule rule = rules.get(index);
		Button text = Button.builder(Component.literal((rule.enabled ? "" : "(off) ") + ellipsize(rule.pattern, 140)), b -> {
			rule.enabled = !rule.enabled;
			rebuildWidgets();
		}).bounds(x, y, 156, BUTTON_H).tooltip(Tooltip.create(Component.literal(rule.pattern
				+ (ChatFilter.compile(rule.pattern) == null ? "\nNot a valid regex: ignored" : "")
				+ "\nClick to turn " + (rule.enabled ? "off" : "on")))).build();
		addRenderableWidget(text);
		addRenderableWidget(CycleButton.builder((ChatCategory.Action a) -> Component.literal(a.label), rule.action)
				.withValues(ChatCategory.Action.values()).displayOnlyValue()
				.create(x + 160, y, 86, BUTTON_H, Component.literal("Action"), (b, a) -> rule.action = a));
		Button up = Button.builder(Component.literal("↑"), b -> {
			rules.add(index - 1, rules.remove(index));
			rebuildWidgets();
		}).bounds(x + 250, y, 20, BUTTON_H).tooltip(Tooltip.create(Component.literal("Check this rule earlier"))).build();
		up.active = index > 0;
		addRenderableWidget(up);
		addRenderableWidget(Button.builder(Component.literal("✕"), b -> {
			rules.remove(index);
			rebuildWidgets();
		}).bounds(x + 274, y, 36, BUTTON_H).tooltip(Tooltip.create(Component.literal("Delete this rule"))).build());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		super.extractRenderState(graphics, mouseX, mouseY, a);
		if (rules.isEmpty()) {
			graphics.centeredText(font, "No rules yet. Type a pattern above and press Add.", width / 2, TOP + ROW + 16, 0xFFA0A0A0);
		}
	}

	private String ellipsize(String s, int maxWidth) {
		if (font.width(s) <= maxWidth) {
			return s;
		}
		while (!s.isEmpty() && font.width(s + "…") > maxWidth) {
			s = s.substring(0, s.length() - 1);
		}
		return s + "…";
	}
}
