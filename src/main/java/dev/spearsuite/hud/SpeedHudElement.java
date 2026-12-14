package dev.spearsuite.hud;

import dev.spearsuite.config.SuiteConfig;
import dev.spearsuite.mmc.MatchTracker;
import dev.spearsuite.speed.SpeedTracker;
import java.util.List;
import java.util.Locale;

public final class SpeedHudElement extends HudElement {
	public SpeedHudElement() {
		super("speed", "Speedometer", 0.53F, 0.52F);
	}

	@Override
	public boolean enabled() {
		return SuiteConfig.get().speed.hud;
	}

	@Override
	public boolean visible() {
		return enabled() && (!SuiteConfig.get().speed.onlyInMatches || MatchTracker.inMatch());
	}

	@Override
	public List<String> lines(boolean preview) {
		SuiteConfig.Speed config = SuiteConfig.get().speed;
		StringBuilder line = new StringBuilder(format(SpeedTracker.current(), config.unit));
		if (config.showPeak) {
			line.append(String.format(Locale.ROOT, "  peak %.1f", SpeedTracker.peak() * config.unit.factor));
		}
		return List.of(line.toString());
	}

	public static String format(double blocksPerSecond, SuiteConfig.SpeedUnit unit) {
		return String.format(Locale.ROOT, "%.1f %s", blocksPerSecond * unit.factor, unit.label);
	}
}
