package dev.spearsuite.chat;

import dev.spearsuite.config.SuiteConfig;
import dev.spearsuite.mmc.MatchTracker;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;

public final class ChatFilter {
	public static final int HISTORY_SIZE = 200;

	public record Hidden(Component message, String reason, long time) {
	}

	private static final Deque<Hidden> history = new ArrayDeque<>();
	private static int hiddenCount;

	private static final Map<String, Optional<Pattern>> patterns = new ConcurrentHashMap<>();

	private ChatFilter() {
	}

	public static boolean allow(Component message) {
		SuiteConfig.Chat config = SuiteConfig.get().chat;
		if (!config.enabled || (config.minemenOnly && !onMinemen())) {
			return true;
		}
		String text = ChatFormatting.stripFormatting(message.getString());
		text = text == null ? "" : text.strip();
		if (text.isEmpty()) {
			return true;
		}
		String self = Minecraft.getInstance().getUser().getName();
		if (config.keepMentions && mentions(text, self)) {
			return true;
		}

		for (SuiteConfig.ChatRule rule : config.rules) {
			Pattern pattern = rule.enabled ? compile(rule.pattern) : null;
			if (pattern != null && pattern.matcher(text).find()) {
				return decide(message, rule.action, "Rule: " + rule.pattern);
			}
		}
		ChatCategory category = ChatCategory.classify(text, self);
		return category == null || decide(message, action(category), category.label);
	}

	private static boolean decide(Component message, ChatCategory.Action action, String reason) {
		boolean hide = action == ChatCategory.Action.HIDE || (action == ChatCategory.Action.HIDE_IN_MATCH && MatchTracker.inMatch());
		if (hide) {
			synchronized (history) {
				history.addLast(new Hidden(message, reason, System.currentTimeMillis()));
				while (history.size() > HISTORY_SIZE) {
					history.removeFirst();
				}
				hiddenCount++;
			}
		}
		return !hide;
	}

	public static ChatCategory.Action action(ChatCategory category) {
		ChatCategory.Action action = SuiteConfig.get().chat.categories.get(category.name());
		return action == null ? category.defaultAction : action;
	}

	public static void setAction(ChatCategory category, ChatCategory.Action action) {
		SuiteConfig.get().chat.categories.put(category.name(), action);
	}

	public static Pattern compile(String regex) {
		if (regex == null || regex.isBlank()) {
			return null;
		}
		return patterns.computeIfAbsent(regex, r -> {
			try {
				return Optional.of(Pattern.compile(r, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
			} catch (PatternSyntaxException e) {
				return Optional.empty();
			}
		}).orElse(null);
	}

	public static List<Hidden> recent(int count) {
		synchronized (history) {
			List<Hidden> all = new ArrayList<>(history);
			return all.subList(Math.max(0, all.size() - count), all.size());
		}
	}

	public static int hiddenCount() {
		return hiddenCount;
	}

	public static void clearHistory() {
		synchronized (history) {
			history.clear();
			hiddenCount = 0;
		}
	}

	private static boolean mentions(String text, String self) {
		return self != null && !self.isEmpty()
				&& MatchTracker.namePattern(self).matcher(text).find();
	}

	private static boolean onMinemen() {
		ServerData server = Minecraft.getInstance().getCurrentServer();
		return server != null && server.ip != null && server.ip.toLowerCase(Locale.ROOT).contains("minemen");
	}
}
