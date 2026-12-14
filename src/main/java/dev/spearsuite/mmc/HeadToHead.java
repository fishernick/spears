package dev.spearsuite.mmc;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dev.spearsuite.SpearSuite;
import dev.spearsuite.config.SuiteConfig;
import dev.spearsuite.util.AsyncSaver;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

public final class HeadToHead {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = SuiteConfig.DIR.resolve("head_to_head.json");

	public static final class Score {
		public int wins;
		public int losses;

		public int total() {
			return wins + losses;
		}

		@Override
		public String toString() {
			return wins + "W " + losses + "L";
		}
	}

	public static final class Opponent {
		public String name;

		public long lastPlayed;

		public Map<String, Score> modes = new LinkedHashMap<>();

		public Score all() {
			Score sum = new Score();
			for (Score s : modes.values()) {
				sum.wins += s.wins;
				sum.losses += s.losses;
			}
			return sum;
		}
	}

	private static Map<String, Opponent> opponents = new LinkedHashMap<>();

	private HeadToHead() {
	}

	private static String key(String name) {
		return name.toLowerCase(Locale.ROOT);
	}

	public static Opponent get(String name) {
		return name == null ? null : opponents.get(key(name));
	}

	public static Map<String, Opponent> all() {
		return opponents;
	}

	public static void record(String name, String mode, boolean won) {
		Opponent o = opponents.computeIfAbsent(key(name), k -> new Opponent());
		o.name = name;
		o.lastPlayed = System.currentTimeMillis();
		Score s = o.modes.computeIfAbsent(mode, k -> new Score());
		if (won) {
			s.wins++;
		} else {
			s.losses++;
		}
		save();
	}

	public static String describe(String name, String mode) {
		Opponent o = get(name);
		if (o == null) {
			return null;
		}
		Score inMode = o.modes.get(mode);
		Score all = o.all();
		String text = inMode == null ? "0W 0L" : inMode.toString();
		if (inMode == null || inMode.total() != all.total()) {
			text += " (all modes " + all + ")";
		}
		return text;
	}

	public static boolean forget(String name) {
		boolean removed = opponents.remove(key(name)) != null;
		if (removed) {
			save();
		}
		return removed;
	}

	public static void clear() {
		opponents.clear();
		save();
	}

	public static void load() {
		if (!Files.exists(FILE)) {
			return;
		}
		try (Reader reader = Files.newBufferedReader(FILE)) {
			Map<String, Opponent> loaded = GSON.fromJson(reader, new TypeToken<LinkedHashMap<String, Opponent>>() { }.getType());
			if (loaded != null) {
				loaded.values().removeIf(o -> o == null || o.name == null);
				loaded.values().forEach(o -> {
					if (o.modes == null) {
						o.modes = new LinkedHashMap<>();
					}
					o.modes.values().removeIf(s -> s == null);
				});
				opponents = loaded;
			}
		} catch (IOException | RuntimeException e) {
			SpearSuite.LOGGER.warn("Could not read {}, starting from zero", FILE, e);
		}
	}

	private static void save() {
		AsyncSaver.save(FILE, GSON.toJson(opponents));
	}
}
