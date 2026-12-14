package dev.spearsuite.speed;

import dev.spearsuite.config.SuiteConfig;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

public final class SpeedTracker {
	private static final int HISTORY = 100;

	private static final double TELEPORT_BLOCKS = 10.0;

	private static final double[] horizontal = new double[HISTORY];
	private static final double[] full = new double[HISTORY];
	private static int next;
	private static int filled;

	private static LocalPlayer lastPlayer;
	private static Vec3 lastPos;

	private SpeedTracker() {
	}

	public static void onEndTick(LocalPlayer player) {
		if (player == null || player != lastPlayer) {
			lastPlayer = player;
			lastPos = player == null ? null : player.position();
			reset();
			return;
		}
		Vec3 pos = player.position();
		double dx = pos.x - lastPos.x;
		double dy = pos.y - lastPos.y;
		double dz = pos.z - lastPos.z;
		lastPos = pos;
		double h = Math.sqrt(dx * dx + dz * dz);
		double f = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (f > TELEPORT_BLOCKS) {
			reset();
			return;
		}
		horizontal[next] = h * 20.0;
		full[next] = f * 20.0;
		next = (next + 1) % HISTORY;
		filled = Math.min(filled + 1, HISTORY);
	}

	public static void reset() {
		next = 0;
		filled = 0;
	}

	public static double current() {
		SuiteConfig.Speed config = SuiteConfig.get().speed;
		return average(samples(config), config.smoothing.ticks, 0);
	}

	public static double peak() {
		SuiteConfig.Speed config = SuiteConfig.get().speed;
		double[] samples = samples(config);
		int window = Math.min(SuiteConfig.Speed.PEAK_TICKS, filled);
		double best = 0;
		for (int age = 0; age < window; age++) {
			best = Math.max(best, average(samples, config.smoothing.ticks, age));
		}
		return best;
	}

	private static double[] samples(SuiteConfig.Speed config) {
		return config.vertical ? full : horizontal;
	}

	private static double average(double[] samples, int ticks, int age) {
		int count = Math.min(ticks, filled - age);
		if (count <= 0) {
			return 0;
		}
		double sum = 0;
		for (int i = 0; i < count; i++) {
			sum += samples[Math.floorMod(next - 1 - age - i, HISTORY)];
		}
		return sum / count;
	}
}
