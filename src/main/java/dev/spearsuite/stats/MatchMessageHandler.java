package dev.spearsuite.stats;

import dev.spearsuite.Compat;
import dev.spearsuite.config.SuiteConfig;
import dev.spearsuite.mmc.HeadToHead;
import dev.spearsuite.mmc.MatchTracker;
import dev.spearsuite.rank.TierFetcher;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MatchMessageHandler {
	private static final Pattern OPPONENT = Pattern.compile("●\\s*Opponent:\\s*([A-Za-z0-9_]{1,16})\\b");
	private static final String BULLET = "●";

	public static final long HOLD_MS = 2000;

	private static final PlayerStats NO_STATS = new PlayerStats(-1, -1, 0, true);

	private final StatsCache cache;

	public MatchMessageHandler(StatsCache cache) {
		this.cache = cache;
	}

	public boolean onGameMessage(Component message, boolean overlay) {
		if (overlay) {
			return true;
		}
		String text = message.getString();
		if (MatchTracker.accept(text) != MatchTracker.Event.MATCH_START) {
			return true;
		}
		Matcher m = OPPONENT.matcher(text);
		if (!m.find()) {
			return true;
		}
		String opponent = m.group(1);
		String mode = MatchTracker.mode();
		SuiteConfig config = SuiteConfig.get();
		Minecraft mc = Minecraft.getInstance();

		List<String[]> h2h = headToHeadLines(opponent);

		boolean tierWanted = config.rank.enabled && (mode == null || mode.equalsIgnoreCase(SuiteConfig.SPEAR_ELYTRA));
		CompletableFuture<String> tier = tierWanted ? TierFetcher.fetch(opponent) : CompletableFuture.completedFuture(null);
		tier.thenAccept(t -> {
			if (t != null) {
				mc.execute(() -> MatchTracker.setOpponentTier(opponent, t));
			}
		});

		boolean statsWanted = !config.stats.autoDetect || config.modeEnabled(mode);
		CompletableFuture<PlayerStats> stats = statsWanted ? lookup(config.pageFor(mode), mode, opponent) : CompletableFuture.completedFuture(null);
		stats.thenAccept(s -> mc.execute(() -> MatchTracker.setOpponentStats(opponent, s)));

		boolean statsInChat = statsWanted && config.stats.enabled;

		if (tier.isDone() && (!statsInChat || stats.isDone())) {
			if (stats.isDone()) {
				MatchTracker.setOpponentStats(opponent, stats.getNow(null));
			}
			if (tier.getNow(null) != null) {
				MatchTracker.setOpponentTier(opponent, tier.getNow(null));
			}
			Component shown = compose(message, tier.getNow(null), statsInChat ? stats.getNow(null) : null, h2h);
			if (shown == message) {
				return true;
			}
			show(shown);
			return false;
		}

		boolean[] done = {false};
		Runnable finish = () -> {
			if (!done[0]) {
				done[0] = true;
				show(compose(message, tier.getNow(null), statsInChat ? stats.getNow(null) : null, h2h));
			}
		};
		CompletableFuture.allOf(tier, statsInChat ? stats : CompletableFuture.completedFuture(null))
				.whenComplete((v, error) -> mc.execute(finish));
		CompletableFuture.delayedExecutor(HOLD_MS, TimeUnit.MILLISECONDS).execute(() -> mc.execute(finish));
		return false;
	}

	private CompletableFuture<PlayerStats> lookup(String page, String mode, String opponent) {
		if (page != null) {
			PlayerStats cached = cache.getFresh(page, opponent);
			if (cached != null) {
				return CompletableFuture.completedFuture(cached);
			}
		}
		CompletableFuture<String> pageLookup = page != null ? CompletableFuture.completedFuture(page) : ModePages.resolve(mode, opponent);
		return pageLookup
				.thenCompose(found -> found == null ? CompletableFuture.completedFuture((PlayerStats) null)
						: cache.refresh(found, opponent).thenApply(s -> s == null ? NO_STATS : s))
				.exceptionally(error -> null);
	}

	private static Component compose(Component message, String tier, PlayerStats stats, List<String[]> h2h) {
		Component result = tier == null ? message : withTier(message, tier);
		List<String[]> lines = new ArrayList<>();
		if (stats != null) {
			lines.addAll(statsLines(stats));
		}
		lines.addAll(h2h);
		return lines.isEmpty() ? result : withLines(result, lines);
	}

	public static Component withTier(Component original, String tier) {
		if (TierFetcher.UNKNOWN.equals(tier) || (TierFetcher.UNRANKED.equals(tier) && !SuiteConfig.get().rank.showUnranked)) {
			return original;
		}
		StyledText styled = StyledText.of(original);
		String text = styled.text();
		Matcher m = OPPONENT.matcher(text);
		if (!m.find()) {
			return original;
		}
		int nameEnd = m.end(1);
		return Component.empty()
				.append(styled.slice(0, nameEnd))
				.append(Component.literal(" - [" + tier + "]").withStyle(styled.styleAt(m.start(1))))
				.append(styled.slice(nameEnd, text.length()));
	}

	private static List<String[]> headToHeadLines(String opponent) {
		String record = SuiteConfig.get().stats.headToHead ? HeadToHead.describe(opponent, MatchTracker.modeKey()) : null;
		return record == null ? List.of() : List.<String[]>of(new String[] {"Head-to-Head", record});
	}

	private static void show(Component message) {
		Compat.chat(Minecraft.getInstance()).addServerSystemMessage(message);
	}

	private static List<String[]> statsLines(PlayerStats stats) {
		return List.of(new String[] {"Wins", format(stats == null ? -1 : stats.wins())},
				new String[] {"Highest Streak", format(stats == null ? -1 : stats.bestStreak())});
	}

	public static Component withStats(Component original, PlayerStats stats) {
		return withLines(original, statsLines(stats));
	}

	public static Component withLines(Component original, List<String[]> lines) {
		StyledText styled = StyledText.of(original);
		String text = styled.text();

		Component prefix = Component.literal(" " + BULLET + " ");
		Component separator = Component.literal(": ");
		Style labelStyle = Style.EMPTY;
		Style valueStyle = Style.EMPTY;
		int bullet = text.lastIndexOf(BULLET);
		if (bullet >= 0) {
			int lineStart = text.lastIndexOf('\n', bullet) + 1;
			int label = skipSpaces(text, bullet + BULLET.length());
			prefix = styled.slice(lineStart, label);
			labelStyle = styled.styleAt(label);
			int colon = text.indexOf(':', label);
			int lineEnd = text.indexOf('\n', bullet);
			if (colon >= 0 && (lineEnd < 0 || colon < lineEnd)) {
				int value = skipSpaces(text, colon + 1);
				separator = styled.slice(colon, value);
				valueStyle = styled.styleAt(value);
			}
		}

		MutableComponent result = Component.empty().append(original);
		if (!text.endsWith("\n")) {
			result.append("\n");
		}
		for (String[] line : lines) {
			appendLine(result, prefix, line[0], separator, line[1], labelStyle, valueStyle);
		}
		return result;
	}

	private static void appendLine(MutableComponent to, Component prefix, String label, Component separator, String value,
			Style labelStyle, Style valueStyle) {
		to.append(prefix.copy());
		to.append(Component.literal(label).withStyle(labelStyle));
		to.append(separator.copy());
		to.append(Component.literal(value).withStyle(valueStyle));
		to.append(Component.literal("\n"));
	}

	private static String format(long n) {
		return n < 0 ? "?" : String.format(Locale.US, "%,d", n);
	}

	private static int skipSpaces(String s, int i) {
		while (i < s.length() && s.charAt(i) == ' ') {
			i++;
		}
		return i;
	}

	private record StyledText(String text, List<Integer> starts, List<Style> styles) {
		static StyledText of(Component component) {
			StringBuilder sb = new StringBuilder();
			List<Integer> starts = new ArrayList<>();
			List<Style> styles = new ArrayList<>();
			component.visit((style, part) -> {
				starts.add(sb.length());
				styles.add(style);
				sb.append(part);
				return Optional.empty();
			}, Style.EMPTY);
			return new StyledText(sb.toString(), starts, styles);
		}

		MutableComponent slice(int from, int to) {
			MutableComponent out = Component.empty();
			for (int i = 0; i < starts.size(); i++) {
				int segStart = starts.get(i);
				int segEnd = i + 1 < starts.size() ? starts.get(i + 1) : text.length();
				int a = Math.max(from, segStart);
				int b = Math.min(to, segEnd);
				if (a < b) {
					out.append(Component.literal(text.substring(a, b)).withStyle(styles.get(i)));
				}
			}
			return out;
		}

		Style styleAt(int index) {
			Style found = Style.EMPTY;
			for (int i = 0; i < starts.size() && starts.get(i) <= index; i++) {
				found = styles.get(i);
			}
			return found;
		}
	}
}
