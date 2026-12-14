package dev.spearsuite.mmc;

import dev.spearsuite.stats.PlayerStats;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;

public final class MatchTracker {
	public enum Event {
		NONE, QUEUE, MATCH_START, MATCH_END
	}

	private static final Pattern QUEUE = Pattern.compile("^(\\S+)\\s+(.+?)\\n\\s*●\\s*Ping Range:.*Searching for match", Pattern.DOTALL);
	private static final Pattern DUEL_START = Pattern.compile("^(.+?) Duel\\n\\s*●\\s*Map:");
	private static final Pattern MATCH_START = Pattern.compile("^(\\S+) Match\\n\\s*●\\s*Map:");
	private static final Pattern MAP = Pattern.compile("●\\s*Map:\\s*([^\\n]+)");
	private static final Pattern OPPONENT = Pattern.compile("●\\s*Opponent:\\s*([A-Za-z0-9_]{1,16})\\b");
	private static final Pattern INVITE_MODE = Pattern.compile("^Duel (?:Sent|Request)\\n.*?●\\s*Mode:\\s*([^\\n]+)", Pattern.DOTALL);
	private static final Pattern RESULTS = Pattern.compile("^Match Results.*?Winner:([^▏\\n]*).*?Loser:([^\\n]*)", Pattern.DOTALL);
	private static final Pattern FORFEIT = Pattern.compile("^([A-Za-z0-9_]{1,16}) forfeited\\.$");
	private static final Pattern PROGRESS = Pattern.compile("^Progress\\n\\s*●\\s*Win Streak:\\s*(\\d+)\\s*\\(([^)]*)\\)");
	private static final Pattern BEST = Pattern.compile("Best:\\s*([\\d,]+)");

	public static final class Record {
		public int wins;
		public int losses;

		public int run;
		public int bestRun;

		public int total() {
			return wins + losses;
		}

		public String describe() {
			return wins + "W " + losses + "L" + (total() == 0 ? "" : " (" + Math.round(100.0 * wins / total()) + "%)");
		}
	}

	private static final String UNKNOWN = "Unknown";

	private static String mode;
	private static String queuedMode;
	private static String inviteMode;
	private static String opponent;
	private static String map;
	private static boolean inMatch;
	private static PlayerStats opponentStats;
	private static String opponentTier;
	private static int winStreak = -1;
	private static int bestStreak = -1;
	private static final Map<String, Record> session = new LinkedHashMap<>();

	private MatchTracker() {
	}

	public interface Listener {
		void onQueue(String mode);

		void onMatchStart(String mode, String opponent);
	}

	private static Listener listener;

	public static void setListener(Listener l) {
		listener = l;
	}

	public static Event accept(String rawText) {
		String text = rawText.strip();
		if (text.isEmpty()) {
			return Event.NONE;
		}
		boolean multiLine = text.indexOf('\n') >= 0;
		Matcher m;
		if (multiLine && text.contains("Searching for match")) {
			m = QUEUE.matcher(text);
			if (m.find()) {
				queuedMode = m.group(2).strip();
				if (listener != null) {
					listener.onQueue(queuedMode);
				}
				return Event.QUEUE;
			}
		}
		if (multiLine && text.startsWith("Duel ")) {
			m = INVITE_MODE.matcher(text);
			if (m.find()) {
				inviteMode = m.group(1).strip();
				return Event.NONE;
			}
		}
		if (multiLine && text.contains("Map:")) {
			m = DUEL_START.matcher(text);
			if (m.find()) {
				startMatch(m.group(1).strip(), text);
				return Event.MATCH_START;
			}
			m = MATCH_START.matcher(text);
			if (m.find()) {
				boolean party = m.group(1).toLowerCase(Locale.ROOT).equals("party");
				startMatch(party && inviteMode != null ? inviteMode : queuedMode, text);
				return Event.MATCH_START;
			}
		}
		if (inMatch) {
			m = text.startsWith("Match Results") ? RESULTS.matcher(text) : null;
			if (m != null && m.find()) {
				String self = selfName();
				boolean won = containsName(m.group(1), self);
				boolean lost = containsName(m.group(2), self);
				if (won != lost) {
					endMatch(won);
				} else {
					inMatch = false;
				}
				return Event.MATCH_END;
			}
			m = text.endsWith(" forfeited.") ? FORFEIT.matcher(text) : null;
			if (m != null && m.find()) {
				endMatch(!m.group(1).equalsIgnoreCase(selfName()));
				return Event.MATCH_END;
			}
		}
		m = text.startsWith("Progress") ? PROGRESS.matcher(text) : null;
		if (m != null && m.find()) {
			winStreak = Integer.parseInt(m.group(1));
			Matcher best = BEST.matcher(m.group(2));
			bestStreak = best.find() ? Integer.parseInt(best.group(1).replace(",", "")) : Math.max(bestStreak, winStreak);
		}
		return Event.NONE;
	}

	private static void startMatch(String newMode, String text) {
		if (newMode == null || !newMode.equalsIgnoreCase(mode)) {
			winStreak = -1;
			bestStreak = -1;
		}
		mode = newMode;
		Matcher m = OPPONENT.matcher(text);
		opponent = m.find() ? m.group(1) : null;
		m = MAP.matcher(text);
		map = m.find() ? m.group(1).strip() : null;
		opponentStats = null;
		opponentTier = null;
		inMatch = true;
		if (listener != null) {
			listener.onMatchStart(mode, opponent);
		}
	}

	private static void endMatch(boolean won) {
		inMatch = false;
		String key = mode == null ? UNKNOWN : mode;
		Record record = session.computeIfAbsent(key, k -> new Record());
		if (won) {
			record.wins++;
			record.run++;
			record.bestRun = Math.max(record.bestRun, record.run);
		} else {
			record.losses++;
			record.run = 0;
			winStreak = 0;
		}
		if (opponent != null && dev.spearsuite.config.SuiteConfig.get().stats.headToHead) {
			HeadToHead.record(opponent, key, won);
		}
	}

	private static boolean containsName(String names, String self) {
		return self != null && namePattern(self).matcher(names).find();
	}

	private static String cachedSelf;
	private static Pattern cachedSelfPattern;

	public static Pattern namePattern(String self) {
		Pattern p = cachedSelfPattern;
		if (p == null || !self.equals(cachedSelf)) {
			p = Pattern.compile("(?<![A-Za-z0-9_])" + Pattern.quote(self) + "(?![A-Za-z0-9_])", Pattern.CASE_INSENSITIVE);
			cachedSelfPattern = p;
			cachedSelf = self;
		}
		return p;
	}

	private static String selfName() {
		return Minecraft.getInstance().getUser().getName();
	}

	public static void onDisconnect() {
		mode = null;
		queuedMode = null;
		inviteMode = null;
		opponent = null;
		map = null;
		inMatch = false;
		opponentStats = null;
		opponentTier = null;
	}

	public static void resetSession() {
		session.clear();
		winStreak = -1;
		bestStreak = -1;
	}

	public static String mode() {
		return mode;
	}

	public static boolean isMode(String expected) {
		return mode != null && mode.equalsIgnoreCase(expected);
	}

	public static boolean inMatch() {
		return inMatch;
	}

	public static String opponent() {
		return opponent;
	}

	public static String map() {
		return map;
	}

	public static PlayerStats opponentStats() {
		return opponentStats;
	}

	public static String opponentTier() {
		return opponentTier;
	}

	public static void setOpponentTier(String name, String tier) {
		if (name.equalsIgnoreCase(opponent)) {
			opponentTier = tier;
		}
	}

	public static void setOpponentStats(String name, PlayerStats stats) {
		if (name.equalsIgnoreCase(opponent)) {
			opponentStats = stats;
		}
	}

	public static int winStreak() {
		return winStreak;
	}

	public static int bestStreak() {
		return bestStreak;
	}

	public static Record record() {
		Record r = session.get(modeKey());
		return r == null ? new Record() : r;
	}

	public static String modeKey() {
		return mode == null ? UNKNOWN : mode;
	}

	public static Map<String, Record> sessionRecords() {
		return Collections.unmodifiableMap(session);
	}

	public static Record sessionTotal() {
		Record sum = new Record();
		for (Record r : session.values()) {
			sum.wins += r.wins;
			sum.losses += r.losses;
		}
		return sum;
	}
}
