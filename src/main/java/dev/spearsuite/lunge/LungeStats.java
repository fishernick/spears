package dev.spearsuite.lunge;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.spearsuite.SpearSuite;
import dev.spearsuite.config.SuiteConfig;
import dev.spearsuite.util.AsyncSaver;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class LungeStats {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = SuiteConfig.DIR.resolve("lunge_stats.json");

	private static final Path OLD_FILE = FabricLoader.getInstance().getConfigDir().resolve("lungestats.json");

	private static LungeStats allTime = new LungeStats();
	private static final LungeStats session = new LungeStats();

	public enum Outcome {
		SUCCESS("Lunged"),
		TOO_EARLY("Too early"),
		TOO_LATE("Too late"),
		NOT_CHARGED("Not charged"),
		LUNGE_BLOCKED("Can't lunge now");

		public final String label;

		Outcome(String label) {
			this.label = label;
		}
	}

	private int successful;
	private int tooEarly;
	private int tooLate;
	private int notCharged;
	private int lungeBlocked;

	public static LungeStats allTime() {
		return allTime;
	}

	public static LungeStats session() {
		return session;
	}

	public static LungeStats shown() {
		return SuiteConfig.get().lunge.period == SuiteConfig.StatsPeriod.SESSION ? session : allTime;
	}

	public static void record(Outcome outcome) {
		allTime.add(outcome);
		session.add(outcome);
		save();
	}

	private void add(Outcome outcome) {
		switch (outcome) {
			case SUCCESS -> successful++;
			case TOO_EARLY -> tooEarly++;
			case TOO_LATE -> tooLate++;
			case NOT_CHARGED -> notCharged++;
			case LUNGE_BLOCKED -> lungeBlocked++;
		}
	}

	public static void resetAll() {
		allTime.clear();
		session.clear();
		save();
	}

	public static void resetSession() {
		session.clear();
	}

	private void clear() {
		successful = 0;
		tooEarly = 0;
		tooLate = 0;
		notCharged = 0;
		lungeBlocked = 0;
	}

	public int successful() {
		return successful;
	}

	public int unsuccessful() {
		return tooEarly + tooLate + notCharged + lungeBlocked;
	}

	public int tooEarly() {
		return tooEarly;
	}

	public int tooLate() {
		return tooLate;
	}

	public int notCharged() {
		return notCharged;
	}

	public int lungeBlocked() {
		return lungeBlocked;
	}

	public int total() {
		return successful + unsuccessful();
	}

	public double successRate() {
		int total = total();
		return total == 0 ? 0.0 : (double) successful / total;
	}

	public static void load() {
		Path source = Files.exists(FILE) ? FILE : OLD_FILE;
		if (!Files.exists(source)) {
			return;
		}
		try (Reader reader = Files.newBufferedReader(source)) {
			LungeStats loaded = GSON.fromJson(reader, LungeStats.class);
			if (loaded != null) {
				allTime = loaded;
			}
		} catch (IOException | RuntimeException e) {
			SpearSuite.LOGGER.warn("Could not read {}, starting from zero", source, e);
		}
	}

	private static void save() {
		AsyncSaver.save(FILE, GSON.toJson(allTime));
	}
}
