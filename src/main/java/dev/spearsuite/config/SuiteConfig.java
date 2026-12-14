package dev.spearsuite.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.spearsuite.SpearSuite;
import dev.spearsuite.arena.ArenaDetector;
import dev.spearsuite.chat.ChatCategory;
import dev.spearsuite.stats.ModePages;
import dev.spearsuite.util.AsyncSaver;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Mth;

public final class SuiteConfig {
	public static final Path DIR = FabricLoader.getInstance().getConfigDir().resolve("spearsuite");
	private static final Path FILE = DIR.resolve("config.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static SuiteConfig instance = new SuiteConfig();

	public Lunge lunge = new Lunge();
	public Speed speed = new Speed();
	public Stats stats = new Stats();
	public Rank rank = new Rank();
	public Arena arena = new Arena();
	public Chat chat = new Chat();

	public Map<String, HudPos> hud = new LinkedHashMap<>();

	public enum StatsPeriod {
		ALL_TIME, SESSION
	}

	public enum ArenaAuto {
		OFF,

		ALWAYS,

		MATCHES
	}

	public static final class Lunge {
		public boolean hud = true;
		public StatsPeriod period = StatsPeriod.ALL_TIME;

		public boolean showCounts = false;

		public boolean feedback = true;

		public boolean autoDetect = false;
	}

	public enum SpeedUnit {
		BLOCKS_PER_SECOND("b/s", 1.0), KMH("km/h", 3.6), MPH("mph", 2.236936);

		public final String label;

		public final double factor;

		SpeedUnit(String label, double factor) {
			this.label = label;
			this.factor = factor;
		}
	}

	public enum SpeedSmoothing {
		OFF("Off", 1), LOW("Low", 5), HIGH("High", 20);

		public final String label;

		public final int ticks;

		SpeedSmoothing(String label, int ticks) {
			this.label = label;
			this.ticks = ticks;
		}
	}

	public static final class Speed {
		public static final int PEAK_TICKS = 60;

		public boolean hud = true;
		public SpeedUnit unit = SpeedUnit.BLOCKS_PER_SECOND;

		public boolean vertical = false;
		public SpeedSmoothing smoothing = SpeedSmoothing.LOW;

		public boolean showPeak = true;

		public boolean onlyInMatches = false;
	}

	public static final class Stats {
		public boolean enabled = true;

		public boolean autoDetect = true;

		public Map<String, String> modes = new LinkedHashMap<>();

		public Set<String> disabledModes = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

		public int cacheHours = 24;

		public boolean matchHud = true;

		public boolean headToHead = true;
	}

	public static final class Rank {
		public boolean enabled = true;

		public boolean showUnranked = true;
	}

	public static final class Arena {
		public ArenaAuto auto = ArenaAuto.ALWAYS;
		public ArenaDetector.WallMode walls = ArenaDetector.WallMode.BOTH;

		public boolean hideEntities = true;
	}

	public static final class Chat {
		public boolean enabled = true;

		public boolean minemenOnly = true;

		public boolean keepMentions = true;

		public Map<String, ChatCategory.Action> categories = new LinkedHashMap<>();

		public List<ChatRule> rules = new ArrayList<>();
	}

	public static final class ChatRule {
		public String pattern = "";
		public ChatCategory.Action action = ChatCategory.Action.HIDE;
		public boolean enabled = true;

		public ChatRule() {
		}

		public ChatRule(String pattern, ChatCategory.Action action) {
			this.pattern = pattern;
			this.action = action;
		}
	}

	public static final class HudPos {
		public static final float MIN_SCALE = 0.5F;
		public static final float MAX_SCALE = 4.0F;

		public float x;
		public float y;
		public float scale = 1.0F;

		public HudPos() {
		}

		public HudPos(float x, float y) {
			this.x = x;
			this.y = y;
		}

		public void setScale(float newScale) {
			scale = Mth.clamp(Math.round(newScale * 10.0F) / 10.0F, MIN_SCALE, MAX_SCALE);
		}
	}

	public static final String SPEAR_ELYTRA = "Spear Elytra";
	public static final String SPEAR_ELYTRA_PAGE = "spear2";

	public static SuiteConfig get() {
		return instance;
	}

	public String pageFor(String mode) {
		if (!stats.autoDetect) {
			return SPEAR_ELYTRA_PAGE;
		}
		return modeEnabled(mode) ? ModePages.known(mode) : null;
	}

	public boolean modeEnabled(String mode) {
		return mode != null && !stats.disabledModes.contains(mode.strip());
	}

	public HudPos hudPos(String id, float defaultX, float defaultY) {
		return hud.computeIfAbsent(id, k -> new HudPos(defaultX, defaultY));
	}

	public static void load() {
		if (!Files.exists(FILE)) {
			instance = importOldConfigs();
			instance.save();
			return;
		}
		try (Reader reader = Files.newBufferedReader(FILE)) {
			SuiteConfig loaded = GSON.fromJson(reader, SuiteConfig.class);
			if (loaded != null) {
				boolean imported = loaded.rank == null;
				loaded.fillMissing();
				instance = loaded;
				if (imported) {
					loaded.save();
				}
			}
		} catch (IOException | RuntimeException e) {
			SpearSuite.LOGGER.warn("Could not read {}, using defaults", FILE, e);
		}
	}

	public void save() {
		AsyncSaver.save(FILE, GSON.toJson(this));
	}

	private void fillMissing() {
		if (lunge == null) {
			lunge = new Lunge();
		}
		if (lunge.period == null) {
			lunge.period = StatsPeriod.ALL_TIME;
		}
		if (speed == null) {
			speed = new Speed();
		}
		if (speed.unit == null) {
			speed.unit = SpeedUnit.BLOCKS_PER_SECOND;
		}
		if (speed.smoothing == null) {
			speed.smoothing = SpeedSmoothing.LOW;
		}
		if (stats == null) {
			stats = new Stats();
		}
		if (stats.modes == null) {
			stats.modes = new LinkedHashMap<>();
		}

		stats.modes.remove(SPEAR_ELYTRA, SPEAR_ELYTRA_PAGE);
		TreeSet<String> disabled = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
		if (stats.disabledModes != null) {
			disabled.addAll(stats.disabledModes);
		}
		stats.disabledModes = disabled;
		stats.cacheHours = Mth.clamp(stats.cacheHours, 1, 168);
		if (rank == null) {
			rank = importRankConfig();
		}
		if (arena == null) {
			arena = new Arena();
		}
		if (arena.auto == null) {
			arena.auto = ArenaAuto.ALWAYS;
		}
		if (arena.walls == null) {
			arena.walls = ArenaDetector.WallMode.BOTH;
		}
		if (chat == null) {
			chat = new Chat();
		}
		if (chat.categories == null) {
			chat.categories = new LinkedHashMap<>();
		}
		chat.categories.values().removeIf(action -> action == null);
		if (chat.rules == null) {
			chat.rules = new ArrayList<>();
		}
		chat.rules.removeIf(rule -> rule == null || rule.pattern == null);
		chat.rules.forEach(rule -> {
			if (rule.action == null) {
				rule.action = ChatCategory.Action.HIDE;
			}
		});
		if (hud == null) {
			hud = new LinkedHashMap<>();
		}
		hud.values().removeIf(pos -> pos == null);
		hud.values().forEach(pos -> pos.setScale(pos.scale));
	}

	private static SuiteConfig importOldConfigs() {
		SuiteConfig config = new SuiteConfig();
		Path dir = FabricLoader.getInstance().getConfigDir();

		Path lungeHud = dir.resolve("lungestats-hud.json");
		if (Files.exists(lungeHud)) {
			try {
				JsonObject o = JsonParser.parseString(Files.readString(lungeHud)).getAsJsonObject();
				HudPos pos = new HudPos(o.get("x").getAsFloat(), o.get("y").getAsFloat());
				pos.setScale(o.get("scale").getAsFloat());
				config.hud.put("lunge", pos);
				config.lunge.hud = o.get("enabled").getAsBoolean();
				SpearSuite.LOGGER.info("Imported Lunge Stats HUD settings");
			} catch (IOException | RuntimeException e) {
				SpearSuite.LOGGER.warn("Could not import {}", lungeHud, e);
			}
		}

		Path arena = dir.resolve("arenaview.properties");
		if (Files.exists(arena)) {
			Properties props = new Properties();
			try (Reader reader = Files.newBufferedReader(arena)) {
				props.load(reader);
				config.arena.auto = Boolean.parseBoolean(props.getProperty("auto", "true")) ? ArenaAuto.ALWAYS : ArenaAuto.OFF;
				config.arena.walls = ArenaDetector.WallMode.valueOf(props.getProperty("walls", "both").toUpperCase(Locale.ROOT));
				SpearSuite.LOGGER.info("Imported Arena View settings");
			} catch (IOException | RuntimeException e) {
				SpearSuite.LOGGER.warn("Could not import {}", arena, e);
			}
		}

		config.rank = importRankConfig();

		Path request = dir.resolve("request").resolve("config.json");
		if (Files.exists(request)) {
			try {
				JsonObject o = JsonParser.parseString(Files.readString(request)).getAsJsonObject();
				if (o.has("autoDetect")) {
					config.stats.autoDetect = o.get("autoDetect").getAsBoolean();
				}
				if (o.has("modes")) {
					Map<String, String> modes = new LinkedHashMap<>();
					o.getAsJsonObject("modes").entrySet().forEach(e -> modes.put(e.getKey(), e.getValue().getAsString()));
					if (!modes.isEmpty()) {
						config.stats.modes = modes;
					}
				}
			} catch (IOException | RuntimeException e) {
				SpearSuite.LOGGER.warn("Could not import {}", request, e);
			}
		}
		return config;
	}

	private static Rank importRankConfig() {
		Rank rank = new Rank();
		Path file = FabricLoader.getInstance().getConfigDir().resolve("spearrank.json");
		if (Files.exists(file)) {
			try {
				JsonObject o = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
				if (o.has("enabled")) {
					rank.enabled = o.get("enabled").getAsBoolean();
				}
				if (o.has("showUnranked")) {
					rank.showUnranked = o.get("showUnranked").getAsBoolean();
				}
				SpearSuite.LOGGER.info("Imported Spear Elytra Rank settings");
			} catch (IOException | RuntimeException e) {
				SpearSuite.LOGGER.warn("Could not import {}", file, e);
			}
		}
		return rank;
	}
}
