package dev.spearsuite.rank;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.spearsuite.SpearSuite;
import dev.spearsuite.util.Http;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public final class TierFetcher {
	public static final String ORIGIN = "https://spearelytra.club";
	public static final String API = ORIGIN + "/api/players/";

	public static final String UNRANKED = "Unranked";

	public static final String UNKNOWN = "?";

	private static final Duration TIMEOUT = Duration.ofSeconds(4);
	private static final long CACHE_MS = 30L * 60 * 1000;
	private static final long FAILURE_COOLDOWN_MS = 60L * 1000;

	private record Entry(String tier, long at) {
	}

	private static final Map<String, Entry> cache = new ConcurrentHashMap<>();
	private static final Map<String, CompletableFuture<String>> inFlight = new ConcurrentHashMap<>();

	private TierFetcher() {
	}

	public static String cached(String username) {
		Entry e = cache.get(key(username));
		if (e == null) {
			return null;
		}
		long age = System.currentTimeMillis() - e.at;
		return age < (UNKNOWN.equals(e.tier) ? FAILURE_COOLDOWN_MS : CACHE_MS) ? e.tier : null;
	}

	public static CompletableFuture<String> fetch(String username) {
		String cachedTier = cached(username);
		if (cachedTier != null) {
			return CompletableFuture.completedFuture(cachedTier);
		}
		String key = key(username);
		CompletableFuture<String> result = new CompletableFuture<>();
		CompletableFuture<String> running = inFlight.putIfAbsent(key, result);
		if (running != null) {
			return running;
		}

		CompletableFuture<HttpResponse<String>> request;
		try {
			request = Http.CLIENT.sendAsync(HttpRequest.newBuilder(URI.create(API + URLEncoder.encode(username, StandardCharsets.UTF_8)))
					.timeout(TIMEOUT)
					.header("User-Agent", "SpearSuite/1.0")
					.header("Accept", "application/json")
					.GET()
					.build(), HttpResponse.BodyHandlers.ofString());
		} catch (RuntimeException e) {
			request = CompletableFuture.failedFuture(e);
		}
		request.handle((response, error) -> {
			String tier;
			if (error != null) {
				SpearSuite.LOGGER.warn("Could not fetch the tier of {}: {}", username, error.toString());
				tier = UNKNOWN;
			} else {
				tier = switch (response.statusCode()) {
					case 200 -> parse(response.body());
					case 404 -> UNRANKED;
					default -> {
						SpearSuite.LOGGER.warn("Could not fetch the tier of {}: HTTP {}", username, response.statusCode());
						yield UNKNOWN;
					}
				};
			}
			cache.put(key, new Entry(tier, System.currentTimeMillis()));
			inFlight.remove(key);
			result.complete(tier);
			return null;
		});
		return result;
	}

	static String parse(String body) {
		try {
			JsonObject o = JsonParser.parseString(body).getAsJsonObject();
			JsonElement tier = o.get("tier");
			return tier != null && !tier.isJsonNull() && !tier.getAsString().isBlank() ? tier.getAsString() : UNRANKED;
		} catch (RuntimeException e) {
			SpearSuite.LOGGER.warn("Unexpected answer from spearelytra.club: {}", e.toString());
			return UNKNOWN;
		}
	}

	public static void put(String username, String tier) {
		cache.put(key(username), new Entry(tier, System.currentTimeMillis()));
	}

	public static void clear() {
		cache.clear();
	}

	public static int size() {
		return cache.size();
	}

	private static String key(String username) {
		return username.toLowerCase(Locale.ROOT);
	}
}
