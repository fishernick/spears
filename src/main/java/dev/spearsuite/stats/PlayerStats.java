package dev.spearsuite.stats;

import dev.spearsuite.config.SuiteConfig;

public record PlayerStats(long wins, long bestStreak, long fetchedAt, boolean found) {
	public boolean isFresh() {
		return System.currentTimeMillis() - fetchedAt < SuiteConfig.get().stats.cacheHours * 3_600_000L;
	}

	public static PlayerStats notFound() {
		return new PlayerStats(-1, -1, System.currentTimeMillis(), false);
	}
}
