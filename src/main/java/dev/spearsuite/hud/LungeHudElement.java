package dev.spearsuite.hud;

import dev.spearsuite.config.SuiteConfig;
import dev.spearsuite.lunge.LungeStats;
import dev.spearsuite.lunge.LungeTracker;
import java.util.List;
import java.util.Locale;

public final class LungeHudElement extends HudElement {
	private static final int FEEDBACK_TICKS = 40;

	public LungeHudElement() {
		super("lunge", "Lunge rate", 0.53F, 0.48F);
	}

	@Override
	public boolean enabled() {
		return SuiteConfig.get().lunge.hud;
	}

	@Override
	public boolean visible() {
		return enabled();
	}

	@Override
	public List<String> lines(boolean preview) {
		SuiteConfig.Lunge config = SuiteConfig.get().lunge;
		LungeStats stats = LungeStats.shown();
		StringBuilder line = new StringBuilder();
		if (stats.total() == 0) {
			line.append("--%");
		} else {
			line.append(String.format(Locale.ROOT, "%.1f%%", stats.successRate() * 100.0));
			if (config.showCounts) {
				line.append(" (").append(stats.successful()).append('/').append(stats.total()).append(')');
			}
		}
		if (config.feedback) {
			LungeStats.Outcome outcome = LungeTracker.recentOutcome(FEEDBACK_TICKS);
			if (outcome != null) {
				line.append("  ").append(outcome.label);
				long delay = LungeTracker.lastDelay();
				if (delay >= 0 && outcome != LungeStats.Outcome.TOO_EARLY) {
					line.append(" (").append(delay).append("t)");
				}
			}
		}
		return List.of(line.toString());
	}
}
