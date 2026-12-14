package dev.spearsuite.util;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class Http {
	public static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(4);
	public static final String BROWSER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
			+ "(KHTML, like Gecko) Chrome/158.0.0.0 Safari/537.36 Edg/158.0.0.0";

	public static final HttpClient CLIENT = HttpClient.newBuilder()
			.version(HttpClient.Version.HTTP_2)
			.connectTimeout(CONNECT_TIMEOUT)
			.followRedirects(HttpClient.Redirect.NORMAL)
			.build();

	private static final long WARM_INTERVAL_MS = 20_000;
	private static final Map<String, Long> lastWarm = new ConcurrentHashMap<>();

	private Http() {
	}

	public static void warm(String origin) {
		long now = System.currentTimeMillis();
		Long last = lastWarm.get(origin);
		if (last != null && now - last < WARM_INTERVAL_MS) {
			return;
		}
		lastWarm.put(origin, now);
		try {
			HttpRequest request = HttpRequest.newBuilder(URI.create(origin + "/"))
					.timeout(Duration.ofSeconds(5))
					.header("User-Agent", BROWSER_AGENT)
					.method("HEAD", HttpRequest.BodyPublishers.noBody())
					.build();
			CLIENT.sendAsync(request, HttpResponse.BodyHandlers.discarding()).exceptionally(e -> null);
		} catch (RuntimeException ignored) {
		}
	}
}
