package dev.spearsuite.hud;

import dev.spearsuite.config.SuiteConfig;
import dev.spearsuite.mmc.HeadToHead;
import dev.spearsuite.mmc.MatchTracker;
import dev.spearsuite.rank.TierFetcher;
import dev.spearsuite.stats.PlayerStats;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class MatchHudElement extends HudElement {
	public MatchHudElement() {
		super("match", "Match info", 0.005F, 0.01F);
	}

	@Override
	public boolean enabled() {
		return SuiteConfig.get().stats.matchHud;
	}

	@Override
	public boolean visible() {
		return enabled() && MatchTracker.mode() != null;
	}

	@Override
	public List<String> lines(boolean preview) {
		if (MatchTracker.mode() == null) {
			return preview ? List.of("Spear Elytra vs Opponent [HT3]", "1,234 wins · best streak 56", "Head-to-head 3W 1L",
					"Session 5W 2L · streak 3", "All modes 9W 4L") : List.of();
		}
		List<String> lines = new ArrayList<>();
		String opponent = MatchTracker.opponent();
		String tier = MatchTracker.opponentTier();
		boolean showTier = tier != null && !TierFetcher.UNKNOWN.equals(tier)
				&& (SuiteConfig.get().rank.showUnranked || !TierFetcher.UNRANKED.equals(tier));
		lines.add(MatchTracker.mode() + (opponent == null ? "" : " vs " + opponent) + (showTier && opponent != null ? " [" + tier + "]" : ""));

		PlayerStats stats = MatchTracker.opponentStats();
		if (opponent != null && MatchTracker.inMatch()) {
			if (stats == null) {
				if (SuiteConfig.get().modeEnabled(MatchTracker.mode())) {
					lines.add("Looking up stats…");
				}
			} else if (!stats.found()) {
				lines.add("No profile found");
			} else {
				lines.add(format(stats.wins()) + " wins · best streak " + format(stats.bestStreak()));
			}
		}

		if (opponent != null && SuiteConfig.get().stats.headToHead) {
			String h2h = HeadToHead.describe(opponent, MatchTracker.modeKey());
			if (h2h != null) {
				lines.add("Head-to-head " + h2h);
			}
		}

		MatchTracker.Record record = MatchTracker.record();
		String session = "Session " + record.wins + "W " + record.losses + "L";
		if (MatchTracker.winStreak() >= 0) {
			session += " · streak " + MatchTracker.winStreak();
		}
		lines.add(session);
		if (MatchTracker.sessionRecords().size() > 1) {
			MatchTracker.Record total = MatchTracker.sessionTotal();
			lines.add("All modes " + total.wins + "W " + total.losses + "L");
		}
		return lines;
	}

	private static String format(long n) {
		return n < 0 ? "?" : String.format(Locale.US, "%,d", n);
	}
}
