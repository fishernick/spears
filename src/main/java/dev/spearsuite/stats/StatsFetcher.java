package dev.spearsuite.stats;

import dev.spearsuite.SpearSuite;
import dev.spearsuite.util.Http;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class StatsFetcher {
	public static final String ORIGIN = "https://minemen.club";
	private static final String USER_AGENT = Http.BROWSER_AGENT;
	private static final Duration TIMEOUT = Duration.ofSeconds(5);

	private static final Pattern WINS = Pattern.compile("<span>\\s*Wins\\s*</span>\\s*<strong>\\s*([\\d,]+)\\s*</strong>");
	private static final Pattern BEST_STREAK = Pattern.compile("<span>\\s*Best Streak\\s*</span>\\s*<strong>\\s*([\\d,]+)\\s*</strong>");

	private static final HttpClient CLIENT = Http.CLIENT;

	private StatsFetcher() {
	}

	public static CompletableFuture<PlayerStats> fetch(String slug, String username) {
		String url = "https://minemen.club/player/" + username + "/practice/modern/" + slug + "?returnUrl=/player/" + username;
		HttpRequest request = HttpRequest.newBuilder(URI.create(url))
				.timeout(TIMEOUT)
				.header("User-Agent", USER_AGENT)
				.header("Accept", "text/html")
				.GET()
				.build();

		return CLIENT.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenApply(response -> {
			if (response.statusCode() == 404) {
				return PlayerStats.notFound();
			}
			if (response.statusCode() != 200) {
				throw new IllegalStateException("HTTP " + response.statusCode() + " for " + username);
			}
			return parse(response.body(), username);
		});
	}

	private static final Pattern KIT_CARD = Pattern.compile(
			"<a class=\"practice-kit-card\" href=\"/player/[^/\"]+/practice/modern/([A-Za-z0-9_-]+)[^\"]*\"[^>]*>\\s*"
					+ "<div class=\"practice-kit-top\">\\s*<img[^>]*>\\s*<h3>\\s*([^<]+?)\\s*</h3>");

	public static CompletableFuture<List<Map.Entry<String, String>>> fetchModePages(String username) {
		HttpRequest request = HttpRequest.newBuilder(URI.create("https://minemen.club/player/" + username + "/practice/modern"))
				.timeout(TIMEOUT)
				.header("User-Agent", USER_AGENT)
				.header("Accept", "text/html")
				.GET()
				.build();
		return CLIENT.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenApply(response -> {
			if (response.statusCode() != 200) {
				throw new IllegalStateException("HTTP " + response.statusCode() + " for " + username + "'s mode list");
			}
			return parseModePages(response.body());
		});
	}

	static List<Map.Entry<String, String>> parseModePages(String html) {
		List<Map.Entry<String, String>> pages = new ArrayList<>();
		Matcher m = KIT_CARD.matcher(html);
		while (m.find()) {
			pages.add(Map.entry(m.group(2).replace("&amp;", "&").replace("&#39;", "'"), m.group(1)));
		}
		return pages;
	}

	static PlayerStats parse(String html, String username) {
		int start = html.indexOf("practice-mode-casual");
		if (start < 0) {
			SpearSuite.LOGGER.warn("No casual stats card on {}'s page", username);
			return PlayerStats.notFound();
		}
		int end = html.indexOf("</article>", start);
		String card = end < 0 ? html.substring(start) : html.substring(start, end);

		long wins = readNumber(WINS.matcher(card));
		long streak = readNumber(BEST_STREAK.matcher(card));
		return new PlayerStats(wins, streak, System.currentTimeMillis(), true);
	}

	private static long readNumber(Matcher matcher) {
		if (!matcher.find()) {
			return -1;
		}
		return Long.parseLong(matcher.group(1).replace(",", ""));
	}
}
