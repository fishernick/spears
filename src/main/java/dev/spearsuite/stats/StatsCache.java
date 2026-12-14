package dev.spearsuite.stats;

import dev.spearsuite.SpearSuite;
import dev.spearsuite.config.SuiteConfig;
import dev.spearsuite.util.AsyncSaver;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public final class StatsCache {
	private static final long FAILURE_COOLDOWN_MS = 5L * 60 * 1000;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private final Path file = SuiteConfig.DIR.resolve("player_stats.json");

	private final Path oldFile = FabricLoader.getInstance().getConfigDir().resolve("request").resolve("player_stats.json");
	private final Map<String, PlayerStats> entries = new ConcurrentHashMap<>();
	private final Map<String, CompletableFuture<PlayerStats>> inFlight = new ConcurrentHashMap<>();
	private final Map<String, Long> lastFailure = new ConcurrentHashMap<>();

	public PlayerStats getFresh(String slug, String username) {
		PlayerStats stats = entries.get(key(slug, username));
		return stats != null && stats.isFresh() ? stats : null;
	}

	public CompletableFuture<PlayerStats> refresh(String slug, String username) {
		String key = key(slug, username);
		PlayerStats old = entries.get(key);

		Long failedAt = lastFailure.get(key);
		if (failedAt != null && System.currentTimeMillis() - failedAt < FAILURE_COOLDOWN_MS) {
			return CompletableFuture.completedFuture(old);
		}

		CompletableFuture<PlayerStats> result = new CompletableFuture<>();
		CompletableFuture<PlayerStats> running = inFlight.putIfAbsent(key, result);
		if (running != null) {
			return running;
		}

		CompletableFuture<PlayerStats> request;
		try {
			request = StatsFetcher.fetch(slug, username);
		} catch (RuntimeException e) {
			request = CompletableFuture.failedFuture(e);
		}
		request.whenComplete((stats, error) -> {
			PlayerStats value;
			if (error != null) {
				SpearSuite.LOGGER.warn("Could not fetch stats for {}: {}", username, error.toString());
				lastFailure.put(key, System.currentTimeMillis());
				value = old;
			} else {
				lastFailure.remove(key);
				entries.put(key, stats);
				save();
				value = stats;
			}
			inFlight.remove(key);
			result.complete(value);
		});
		return result;
	}

	public void load() {
		Path source = Files.exists(file) ? file : oldFile;
		if (!Files.exists(source)) {
			return;
		}
		try {
			JsonObject root = JsonParser.parseString(Files.readString(source, StandardCharsets.UTF_8)).getAsJsonObject();
			for (Map.Entry<String, JsonElement> e : root.entrySet()) {
				JsonObject o = e.getValue().getAsJsonObject();

				String key = e.getKey().contains(":") ? e.getKey() : SuiteConfig.SPEAR_ELYTRA_PAGE + ":" + e.getKey();
				entries.put(key, new PlayerStats(
						o.get("wins").getAsLong(),
						o.get("bestStreak").getAsLong(),
						o.get("fetchedAt").getAsLong(),
						o.get("found").getAsBoolean()));
			}
			SpearSuite.LOGGER.info("Loaded {} cached player stats", entries.size());
		} catch (Exception e) {
			SpearSuite.LOGGER.warn("Could not read {}, starting with an empty cache", source, e);
		}
	}

	private static final long MAX_AGE_MS = 30L * 24 * 3_600_000;

	private synchronized void save() {
		long cutoff = System.currentTimeMillis() - MAX_AGE_MS;
		entries.values().removeIf(s -> s.fetchedAt() < cutoff);
		JsonObject root = new JsonObject();
		entries.forEach((name, s) -> {
			JsonObject o = new JsonObject();
			o.addProperty("wins", s.wins());
			o.addProperty("bestStreak", s.bestStreak());
			o.addProperty("fetchedAt", s.fetchedAt());
			o.addProperty("found", s.found());
			root.add(name, o);
		});
		AsyncSaver.save(file, GSON.toJson(root));
	}

	public void put(String slug, String username, PlayerStats stats) {
		entries.put(key(slug, username), stats);
	}

	public int size() {
		return entries.size();
	}

	public void clear() {
		entries.clear();
		lastFailure.clear();
		save();
	}

	private static String key(String slug, String username) {
		return slug + ":" + username.toLowerCase(Locale.ROOT);
	}
}
