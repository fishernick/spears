package dev.spearsuite.stats;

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
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;

public final class ModePages {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = SuiteConfig.DIR.resolve("mode_pages.json");

	private static final Map<String, String> BUILT_IN = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

	private static final Set<String> AMBIGUOUS = Collections.synchronizedSet(new TreeSet<>(String.CASE_INSENSITIVE_ORDER));

	static {
		String[][] pages = {
				{"Axe", "axe"}, {"Bed Fight", "bedfight"}, {"Bridge", "bridges"}, {"Crystal", "crystal_netherrite"},
				{"Diamond Potion", "potion_diamond"}, {"Diamond SMP", "diamond_smp"}, {"Fireball Fight", "fireballfight"},
				{"Fireball Mace", "fireball_macefight"}, {"Mace", "macefight"}, {"Pearl Fight", "pearlfight"},
				{"Shieldless UHC", "shieldless_uhc"}, {"Sky Wars", "skywars"}, {"SMP", "smp"}, {"Spear Elytra", "spear2"},
				{"Spear Mace", "spear"}, {"Sumo", "sumo"}, {"Sword", "sword"}, {"UHC", "uhc"},
		};
		for (String[] p : pages) {
			BUILT_IN.put(p[0], p[1]);
		}
		AMBIGUOUS.add("Cart");
	}

	private static final Map<String, String> learned = Collections.synchronizedMap(new TreeMap<>(String.CASE_INSENSITIVE_ORDER));

	private static final Set<String> searched = Collections.synchronizedSet(new TreeSet<>(String.CASE_INSENSITIVE_ORDER));

	private ModePages() {
	}

	public static String known(String mode) {
		if (mode == null) {
			return null;
		}
		String name = mode.strip();
		for (Map.Entry<String, String> e : SuiteConfig.get().stats.modes.entrySet()) {
			if (e.getKey().strip().equalsIgnoreCase(name)) {
				return e.getValue();
			}
		}
		if (AMBIGUOUS.contains(name)) {
			return null;
		}
		String page = learned.get(name);
		return page != null ? page : BUILT_IN.get(name);
	}

	public static CompletableFuture<String> resolve(String mode, String player) {
		String page = known(mode);
		if (page != null || mode == null || AMBIGUOUS.contains(mode.strip()) || !searched.add(mode.strip())) {
			return CompletableFuture.completedFuture(page);
		}
		return StatsFetcher.fetchModePages(player).handle((pages, error) -> {
			if (error != null) {
				SpearSuite.LOGGER.warn("Could not read {}'s mode list: {}", player, error.toString());
				searched.remove(mode.strip());
				return null;
			}
			learn(pages);
			return known(mode);
		});
	}

	public static Map<String, String> all() {
		Map<String, String> names = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		names.putAll(BUILT_IN);
		synchronized (learned) {
			names.putAll(learned);
		}
		names.putAll(SuiteConfig.get().stats.modes);
		return names;
	}

	private static synchronized void learn(List<Map.Entry<String, String>> pages) {
		Map<String, Integer> counts = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		pages.forEach(e -> counts.merge(e.getKey(), 1, Integer::sum));
		boolean changed = false;
		for (Map.Entry<String, String> e : pages) {
			String name = e.getKey();
			if (counts.get(name) > 1 || AMBIGUOUS.contains(name)) {
				AMBIGUOUS.add(name);
				continue;
			}
			if (!e.getValue().equals(BUILT_IN.get(name)) && !e.getValue().equals(learned.get(name))) {
				learned.put(name, e.getValue());
				changed = true;
			}
		}
		if (changed) {
			save();
		}
	}

	public static void load() {
		if (!Files.exists(FILE)) {
			return;
		}
		try (Reader reader = Files.newBufferedReader(FILE)) {
			Map<String, String> saved = GSON.fromJson(reader, new TypeToken<Map<String, String>>() { }.getType());
			if (saved != null) {
				learned.putAll(saved);
			}
		} catch (IOException | RuntimeException e) {
			SpearSuite.LOGGER.warn("Could not read {}", FILE, e);
		}
	}

	private static void save() {
		Map<String, String> out;
		synchronized (learned) {
			out = new TreeMap<>(learned);
		}
		AsyncSaver.save(FILE, GSON.toJson(out));
	}
}
