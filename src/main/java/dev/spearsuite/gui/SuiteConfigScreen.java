package dev.spearsuite.gui;

import dev.spearsuite.Compat;
import dev.spearsuite.SpearSuite;
import dev.spearsuite.arena.ArenaController;
import dev.spearsuite.arena.ArenaDetector;
import dev.spearsuite.arena.ArenaRegion;
import dev.spearsuite.arena.ArenaView;
import dev.spearsuite.chat.ChatFilter;
import dev.spearsuite.config.SuiteConfig;
import dev.spearsuite.stats.ModePages;
import dev.spearsuite.hud.HudEditScreen;
import dev.spearsuite.hud.SpeedHudElement;
import dev.spearsuite.speed.SpeedTracker;
import dev.spearsuite.lunge.LungeStats;
import dev.spearsuite.mmc.MatchTracker;
import dev.spearsuite.rank.TierFetcher;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

public final class SuiteConfigScreen extends Screen {
	public enum Tab {
		LUNGE("Lunge Stats"), SPEED("Speed"), STATS("Opponents"), ARENA("Arena View"), CHAT("Chat Filter");

		final String label;

		Tab(String label) {
			this.label = label;
		}
	}

	private static final int BUTTON_W = 150;
	private static final int BUTTON_H = 20;
	private static final int ROW = 24;
	private static final int TEXT = 0xFFFFFFFF;
	private static final int MUTED = 0xFFA0A0A0;

	private static Tab lastTab = Tab.LUNGE;

	private final Screen parent;
	private final SuiteConfig config = SuiteConfig.get();
	private Tab tab;
	private int rows;

	private final List<Component> info = new ArrayList<>();
	private boolean confirmReset;

	public SuiteConfigScreen(Screen parent) {
		this(parent, lastTab);
	}

	public SuiteConfigScreen(Screen parent, Tab tab) {
		super(Component.literal("Spear Suite"));
		this.parent = parent;
		this.tab = tab;
	}

	@Override
	protected void init() {
		rows = 0;
		confirmReset = false;
		int tabW = 72;
		int tabsLeft = width / 2 - (Tab.values().length * (tabW + 4) - 4) / 2;
		for (Tab t : Tab.values()) {
			Button button = addRenderableWidget(Button.builder(Component.literal(t.label), b -> switchTo(t))
					.bounds(tabsLeft + t.ordinal() * (tabW + 4), 32, tabW, BUTTON_H).build());
			button.active = t != tab;
		}
		switch (tab) {
			case LUNGE -> initLunge();
			case SPEED -> initSpeed();
			case STATS -> initStats();
			case ARENA -> initArena();
			case CHAT -> initChat();
		}
		int center = width / 2;
		addRenderableWidget(Button.builder(Component.literal("Edit HUD Layout..."),
				b -> Compat.setScreen(minecraft, new HudEditScreen(this))).bounds(center - 155, height - 28, BUTTON_W, BUTTON_H).build());
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
				.bounds(center + 5, height - 28, BUTTON_W, BUTTON_H).build());
	}

	private void initLunge() {
		SuiteConfig.Lunge c = config.lunge;
		toggle("Rate HUD", c.hud, v -> c.hud = v, "Show the swap-lunge success rate on screen.");
		cycle("Shown stats", c.period, v -> c.period = v, p -> p == SuiteConfig.StatsPeriod.SESSION ? "This session" : "All time",
				"Which attempts the HUD rate is worked out from.", SuiteConfig.StatsPeriod.values());
		toggle("Show counts", c.showCounts, v -> c.showCounts = v, "Add (lunged/attempts) after the rate.");
		toggle("Attempt feedback", c.feedback, v -> c.feedback = v,
				"Briefly show the last attempt's result next to the rate: Too early, Too late (3t), Not charged...");
		toggle("Detect gamemode", c.autoDetect, v -> c.autoDetect = v,
				"On: only count attempts during Spear Elytra matches on Minemen Club, detected from chat. "
						+ "Off: count every attempt, practice worlds included.");
		action("Reset Session", b -> LungeStats.resetSession(), "Start this session's count from zero.");

		action("Reset All-Time...", button -> {
			if (confirmReset) {
				LungeStats.resetAll();
				button.setMessage(Component.literal("All-time stats reset"));
				confirmReset = false;
			} else {
				confirmReset = true;
				button.setMessage(Component.literal("Click again to confirm").withStyle(ChatFormatting.RED));
			}
		}, "Erase every recorded attempt.");
	}

	private void initSpeed() {
		SuiteConfig.Speed c = config.speed;
		toggle("Speedometer", c.hud, v -> c.hud = v, "Show your speed on screen. Move or resize it with Edit HUD Layout.");
		cycle("Unit", c.unit, v -> c.unit = v, u -> switch (u) {
					case BLOCKS_PER_SECOND -> "Blocks/s";
					case KMH -> "km/h";
					case MPH -> "mph";
				}, "Blocks per second (= metres per second), kilometres or miles per hour.", SuiteConfig.SpeedUnit.values());
		toggle("Count vertical", c.vertical, v -> c.vertical = v,
				"On: full 3D speed, so dives and falls count. Off: ground speed only (horizontal).");
		cycle("Smoothing", c.smoothing, v -> c.smoothing = v, s -> s.label,
				"Off: the speed of the last tick (jumpy). Low: averaged over 1/4 s. High: averaged over 1 s.",
				SuiteConfig.SpeedSmoothing.values());
		toggle("Show peak", c.showPeak, v -> c.showPeak = v, "Add the highest speed of the last 3 seconds, e.g. after a lunge.");
		toggle("Only in matches", c.onlyInMatches, v -> c.onlyInMatches = v,
				"On: only show it during Minemen Club matches, detected from chat. Off: always.");
	}

	private void initStats() {
		SuiteConfig.Stats c = config.stats;
		toggle("Stats in chat", c.enabled, v -> c.enabled = v,
				"Add Wins and Highest Streak lines to the match-start message, from the opponent's minemen.club profile.");
		toggle("Auto-detect gamemode", c.autoDetect, v -> c.autoDetect = v,
				"On: read the mode from the queue / duel messages and show that mode's stats (pick modes under Gamemodes). "
						+ "Off: treat every match as Spear Elytra.");
		SuiteConfig.Rank rank = config.rank;
		toggle("Tier tag", rank.enabled, v -> rank.enabled = v,
				"Spear Elytra matches: add the opponent's tier from spearelytra.club after their name (\"Opponent: Name - [HT2]\").");
		toggle("Unranked tag", rank.showUnranked, v -> rank.showUnranked = v,
				"On: opponents who aren't on the tier list get [Unranked]. Off: no tag for them.");
		toggle("Match HUD", c.matchHud, v -> c.matchHud = v, "Show mode, opponent, their stats and your session record on screen.");
		toggle("Head-to-head", c.headToHead, v -> c.headToHead = v,
				"Remember your wins and losses against each opponent and show them in the match message and HUD. "
						+ "/spearsuite h2h <player> lists them.");
		addRow(new IntSlider("Remember players", "h", 1, 168, c.cacheHours, v -> c.cacheHours = v,
				"How long a looked-up player is kept before minemen.club is asked again (tiers: 30 minutes)."));
		action("Clear Cache (" + (SpearSuite.cache().size() + TierFetcher.size()) + ")", b -> {
			SpearSuite.cache().clear();
			TierFetcher.clear();
			b.setMessage(Component.literal("Cache cleared"));
		}, "Forget every looked-up player.");
		action("Reset Session Record", b -> MatchTracker.resetSession(), "Start this session's wins and losses from zero.");
		action("Gamemodes (" + (ModePages.all().size() - c.disabledModes.size()) + " on)...",
				b -> Compat.setScreen(minecraft, new ModesScreen(this)), "Turn opponent stats on or off per gamemode.");
	}

	private void initArena() {
		SuiteConfig.Arena c = config.arena;
		cycle("Auto-detect", c.auto, v -> c.auto = v, a -> switch (a) {
					case OFF -> "Off";
					case ALWAYS -> "Always";
					case MATCHES -> "During matches";
				}, "Turn the view on by itself when standing inside a closed border. During matches: only while a "
						+ "Minemen Club match is running.", SuiteConfig.ArenaAuto.values());
		cycle("Border", c.walls, v -> {
					c.walls = v;
					ArenaController.redetect(minecraft);
				}, ArenaController::describe, "Which blocks count as the arena border: barrier, black concrete, or either.", ArenaDetector.WallMode.values());
		toggle("Hide entities", c.hideEntities, v -> c.hideEntities = v,
				"Also hide armor stands, item frames and mobs outside the arena. Players and projectiles always show.");
		action(ArenaView.isActive() ? "Turn View Off" : "Detect Now", b -> {
			if (minecraft.level == null || minecraft.player == null) {
				return;
			}
			if (ArenaView.isActive()) {
				ArenaController.turnOff(minecraft.level);
			} else {
				minecraft.player.sendOverlayMessage(ArenaController.detectNow(minecraft.level, minecraft.player));
			}
			rebuildWidgets();
		}, "Look for an arena around you now, or show everything again.");
	}

	private void initChat() {
		SuiteConfig.Chat c = config.chat;
		toggle("Chat filter", c.enabled, v -> c.enabled = v, "Hide noisy Minemen Club chat, per category and custom rules.");
		toggle("Only on Minemen", c.minemenOnly, v -> c.minemenOnly = v,
				"Only filter while connected to Minemen Club; the categories are built for its messages.");
		toggle("Keep mentions", c.keepMentions, v -> c.keepMentions = v, "Never hide a message containing your name.");
		action("Categories...", b -> Compat.setScreen(minecraft, new ChatCategoriesScreen(this)),
				"Show, hide in matches, or hide each kind of message: lobby chat, gg spam, ban broadcasts, [MMC] tips...");
		action("Custom Rules (" + c.rules.size() + ")...", b -> Compat.setScreen(minecraft, new ChatRulesScreen(this)),
				"Your own regex rules, checked before the categories.");
		action("Show Hidden (" + ChatFilter.hiddenCount() + ")", b -> {
			onClose();
			SpearSuite.showHidden(line -> Compat.chat(minecraft).addClientSystemMessage(line), 20);
		}, "Print the last 20 hidden messages to chat (/spearsuite chat hidden [count] for more).");
		action("Reset Categories", b -> {
			c.categories.clear();
			config.save();
		}, "Put every category back to its default.");
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		super.extractRenderState(graphics, mouseX, mouseY, a);
		graphics.centeredText(font, title, width / 2, 15, TEXT);
		info.clear();
		switch (tab) {
			case SPEED -> {
				info.add(Component.literal("Now: ").withStyle(ChatFormatting.GRAY)
						.append(Component.literal(SpeedHudElement.format(SpeedTracker.current(), config.speed.unit)).withStyle(ChatFormatting.WHITE))
						.append(Component.literal(" · peak " + SpeedHudElement.format(SpeedTracker.peak(), config.speed.unit)).withStyle(ChatFormatting.GRAY)));
				info.add(Component.literal("Sprinting ≈ 5.6 b/s · walking ≈ 4.3 b/s").withStyle(ChatFormatting.DARK_GRAY));
			}
			case LUNGE -> {
				info.add(lungeLine("All time", LungeStats.allTime()));
				info.add(lungeLine("Session", LungeStats.session()));
			}
			case STATS -> {
				String mode = MatchTracker.mode();
				info.add(Component.literal("Detected gamemode: ").withStyle(ChatFormatting.GRAY)
						.append(Component.literal(mode == null ? "none yet (queue for a match)" : mode).withStyle(ChatFormatting.WHITE)));
				MatchTracker.Record r = MatchTracker.record();
				String session = "Session: " + r.wins + " wins, " + r.losses + " losses"
						+ (MatchTracker.winStreak() >= 0 ? ", streak " + MatchTracker.winStreak() : "");
				if (MatchTracker.sessionRecords().size() > 1) {
					MatchTracker.Record total = MatchTracker.sessionTotal();
					session += " · all modes " + total.wins + "W " + total.losses + "L";
				}
				info.add(Component.literal(session).withStyle(ChatFormatting.GRAY));
				info.add(Component.literal("/spearsuite lookup | h2h <player> · /spearsuite session").withStyle(ChatFormatting.DARK_GRAY));
			}
			case CHAT -> {
				info.add(Component.literal("Hidden this session: " + ChatFilter.hiddenCount()).withStyle(ChatFormatting.GRAY));
				info.add(Component.literal("Match messages (queue, match start, results, progress) are never hidden.")
						.withStyle(ChatFormatting.DARK_GRAY));
			}
			case ARENA -> {
				ArenaRegion region = ArenaView.region();
				info.add(Component.literal("View: " + (region == null ? "off" : "on, " + region.sizeX() + " x " + region.sizeZ() + " blocks"))
						.withStyle(ChatFormatting.GRAY));
				info.add(Component.literal("Toggle key: ").withStyle(ChatFormatting.GRAY)
						.append(SpearSuite.arenaKey().getTranslatedKeyMessage().copy().withStyle(ChatFormatting.WHITE))
						.append(Component.literal(" (change it in Controls)").withStyle(ChatFormatting.DARK_GRAY)));
			}
		}
		int y = 64 + ((rows + 1) / 2) * ROW + 6;
		for (Component line : info) {
			graphics.centeredText(font, line, width / 2, y, MUTED);
			y += font.lineHeight + 3;
		}
	}

	private Component lungeLine(String label, LungeStats s) {
		if (s.total() == 0) {
			return Component.literal(label + ": no attempts yet").withStyle(ChatFormatting.GRAY);
		}
		return Component.literal(label + ": ").withStyle(ChatFormatting.GRAY)
				.append(Component.literal(String.format(Locale.ROOT, "%.1f%%", s.successRate() * 100)).withStyle(ChatFormatting.WHITE))
				.append(Component.literal(String.format(Locale.ROOT, " (%d/%d) · early %d · late %d · uncharged %d · blocked %d",
						s.successful(), s.total(), s.tooEarly(), s.tooLate(), s.notCharged(), s.lungeBlocked())).withStyle(ChatFormatting.GRAY));
	}

	@Override
	public void removed() {
		config.save();
	}

	@Override
	public void onClose() {
		Compat.setScreen(minecraft, parent);
	}

	private void switchTo(Tab t) {
		tab = t;
		lastTab = t;
		rebuildWidgets();
	}

	private <T extends AbstractWidget> T addRow(T widget) {
		int column = rows % 2;
		int row = rows / 2;
		widget.setX(width / 2 - 155 + column * (BUTTON_W + 10));
		widget.setY(64 + row * ROW);
		rows++;
		return addRenderableWidget(widget);
	}

	private void toggle(String label, boolean value, Consumer<Boolean> setter, String tooltip) {
		CycleButton<Boolean> button = CycleButton.onOffBuilder(value).create(0, 0, BUTTON_W, BUTTON_H, Component.literal(label), (b, v) -> {
			setter.accept(v);
			config.save();
		});
		button.setTooltip(Tooltip.create(Component.literal(tooltip)));
		addRow(button);
	}

	@SafeVarargs
	private <E> void cycle(String label, E value, Consumer<E> setter, Function<E, String> names, String tooltip, E... values) {
		CycleButton<E> button = CycleButton.builder((E v) -> Component.literal(names.apply(v)), value).withValues(values)
				.create(0, 0, BUTTON_W, BUTTON_H, Component.literal(label), (b, v) -> {
					setter.accept(v);
					config.save();
				});
		button.setTooltip(Tooltip.create(Component.literal(tooltip)));
		addRow(button);
	}

	private Button action(String label, Button.OnPress onPress, String tooltip) {
		Button button = Button.builder(Component.literal(label), onPress)
				.bounds(0, 0, BUTTON_W, BUTTON_H).tooltip(Tooltip.create(Component.literal(tooltip))).build();
		return addRow(button);
	}

	private final class IntSlider extends AbstractSliderButton {
		private final String label;
		private final String unit;
		private final int min;
		private final int max;
		private final Consumer<Integer> setter;
		private int current;

		IntSlider(String label, String unit, int min, int max, int value, Consumer<Integer> setter, String tooltip) {
			super(0, 0, BUTTON_W, BUTTON_H, Component.empty(), (double) (Mth.clamp(value, min, max) - min) / (max - min));
			this.label = label;
			this.unit = unit;
			this.min = min;
			this.max = max;
			this.setter = setter;
			this.current = Mth.clamp(value, min, max);
			setTooltip(Tooltip.create(Component.literal(tooltip)));
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.literal(label + ": " + current + unit));
		}

		@Override
		protected void applyValue() {
			current = min + (int) Math.round(value * (max - min));
			setter.accept(current);
		}
	}
}
