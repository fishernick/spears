package dev.spearsuite;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.spearsuite.arena.ArenaController;
import dev.spearsuite.arena.ArenaView;
import dev.spearsuite.chat.ChatFilter;
import dev.spearsuite.config.SuiteConfig;
import dev.spearsuite.gui.SuiteConfigScreen;
import dev.spearsuite.hud.HudEditScreen;
import dev.spearsuite.hud.SuiteHud;
import dev.spearsuite.lunge.LungeStats;
import dev.spearsuite.lunge.LungeTracker;
import dev.spearsuite.mmc.HeadToHead;
import dev.spearsuite.mmc.MatchTracker;
import dev.spearsuite.rank.TierFetcher;
import dev.spearsuite.speed.SpeedTracker;
import dev.spearsuite.stats.MatchMessageHandler;
import dev.spearsuite.stats.ModePages;
import dev.spearsuite.stats.PlayerStats;
import dev.spearsuite.stats.StatsCache;
import dev.spearsuite.stats.StatsFetcher;
import dev.spearsuite.util.AsyncSaver;
import dev.spearsuite.util.Http;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SpearSuite implements ClientModInitializer {
	public static final String MOD_ID = "spearsuite";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static StatsCache cache;
	private static KeyMapping arenaKey;
	private static KeyMapping configKey;

	private static Function<Screen, Screen> pendingScreen;

	@Override
	public void onInitializeClient() {
		SuiteConfig.load();
		LungeStats.load();
		HeadToHead.load();
		ModePages.load();
		cache = new StatsCache();
		cache.load();

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

		arenaKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.spearsuite.arena", InputConstants.KEY_K, category));
		configKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.spearsuite.config", InputConstants.KEY_RSHIFT, category));

		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath(MOD_ID, "hud"), SuiteHud::extract);

		MatchMessageHandler handler = new MatchMessageHandler(cache);
		ClientReceiveMessageEvents.ALLOW_GAME.register(handler::onGameMessage);

		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> overlay || ChatFilter.allow(message));
		ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, time) -> ChatFilter.allow(message));
		ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> MatchTracker.onDisconnect());
		MatchTracker.setListener(new MatchTracker.Listener() {
			@Override
			public void onQueue(String mode) {
				prefetch(mode);
			}

			@Override
			public void onMatchStart(String mode, String opponent) {
				ArenaController.onMatchStart();
			}
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> AsyncSaver.flush());

		ClientChunkEvents.CHUNK_LOAD.register(ArenaView::onChunkLoad);
		ClientChunkEvents.CHUNK_UNLOAD.register(ArenaView::onChunkUnload);

		ClientTickEvents.START_CLIENT_TICK.register(client -> LungeTracker.onStartTick());
		ClientTickEvents.END_CLIENT_TICK.register(SpearSuite::endTick);
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> registerCommands(dispatcher));
	}

	private static void prefetch(String mode) {
		SuiteConfig config = SuiteConfig.get();
		boolean statsWanted = !config.stats.autoDetect || config.modeEnabled(mode);
		if (statsWanted) {
			Http.warm(StatsFetcher.ORIGIN);
			if (config.stats.autoDetect && ModePages.known(mode) == null) {
				String self = Minecraft.getInstance().getUser().getName();
				if (self != null && self.matches("[A-Za-z0-9_]{1,16}")) {
					ModePages.resolve(mode, self);
				}
			}
		}
		if (config.rank.enabled && SuiteConfig.SPEAR_ELYTRA.equalsIgnoreCase(mode)) {
			Http.warm(TierFetcher.ORIGIN);
		}
	}

	public static StatsCache cache() {
		return cache;
	}

	public static KeyMapping arenaKey() {
		return arenaKey;
	}

	private static void endTick(Minecraft mc) {
		LungeTracker.onEndTick(mc.player);
		SpeedTracker.onEndTick(mc.player);
		ArenaController.tick(mc);
		while (arenaKey.consumeClick()) {
			ArenaController.toggle(mc);
		}
		while (configKey.consumeClick()) {
			if (Compat.screen(mc) == null) {
				Compat.setScreen(mc, new SuiteConfigScreen(null));
			}
		}
		if (pendingScreen != null) {
			Screen screen = pendingScreen.apply(null);
			pendingScreen = null;
			Compat.setScreen(mc, screen);
		}
	}

	private static void registerCommands(CommandDispatcher<FabricClientCommandSource> dispatcher) {
		dispatcher.register(ClientCommands.literal("spearsuite")
				.executes(ctx -> open(SuiteConfigScreen::new))
				.then(ClientCommands.literal("hud").executes(ctx -> open(HudEditScreen::new)))
				.then(ClientCommands.literal("speed").executes(ctx -> open(parent -> new SuiteConfigScreen(parent, SuiteConfigScreen.Tab.SPEED))))
				.then(ClientCommands.literal("lunge")
						.executes(SpearSuite::lungeSummary)
						.then(ClientCommands.literal("reset").executes(ctx -> {
							LungeStats.resetAll();
							ctx.getSource().sendFeedback(Component.literal("Lunge stats reset"));
							return 1;
						})))
				.then(ClientCommands.literal("lookup")
						.then(ClientCommands.argument("player", StringArgumentType.word()).executes(SpearSuite::lookup)))
				.then(ClientCommands.literal("mode").executes(SpearSuite::modeSummary))
				.then(ClientCommands.literal("tier")
						.executes(ctx -> tierSettings(ctx.getSource()))
						.then(tierSetting("on", c -> c.enabled = true))
						.then(tierSetting("off", c -> c.enabled = false))
						.then(ClientCommands.literal("unranked")
								.then(tierSetting("show", c -> c.showUnranked = true))
								.then(tierSetting("hide", c -> c.showUnranked = false))))
				.then(ClientCommands.literal("session").executes(ctx -> sessionSummary(ctx.getSource()::sendFeedback)))
				.then(ClientCommands.literal("h2h")
						.executes(ctx -> headToHead(ctx.getSource(), MatchTracker.opponent()))
						.then(ClientCommands.literal("clear")
								.executes(ctx -> {
									HeadToHead.clear();
									ctx.getSource().sendFeedback(Component.literal("Head-to-head records cleared"));
									return 1;
								})
								.then(ClientCommands.argument("player", StringArgumentType.word()).executes(ctx -> {
									String name = StringArgumentType.getString(ctx, "player");
									ctx.getSource().sendFeedback(Component.literal(HeadToHead.forget(name)
											? "Forgot your record against " + name : "No record against " + name));
									return 1;
								})))
						.then(ClientCommands.argument("player", StringArgumentType.word())
								.executes(ctx -> headToHead(ctx.getSource(), StringArgumentType.getString(ctx, "player")))))
				.then(ClientCommands.literal("chat")
						.executes(ctx -> open(parent -> new SuiteConfigScreen(parent, SuiteConfigScreen.Tab.CHAT)))
						.then(ClientCommands.literal("hidden")
								.executes(ctx -> showHidden(ctx.getSource()::sendFeedback, 20))
								.then(ClientCommands.argument("count", IntegerArgumentType.integer(1, ChatFilter.HISTORY_SIZE))
										.executes(ctx -> showHidden(ctx.getSource()::sendFeedback, IntegerArgumentType.getInteger(ctx, "count"))))))
				.then(ClientCommands.literal("arena")
						.executes(ctx -> open(parent -> new SuiteConfigScreen(parent, SuiteConfigScreen.Tab.ARENA)))
						.then(ClientCommands.literal("detect").executes(ctx -> {
							ctx.getSource().sendFeedback(ArenaController.detectNow(ctx.getSource().getLevel(), ctx.getSource().getPlayer()));
							return 1;
						}))
						.then(ClientCommands.literal("off").executes(ctx -> {
							ArenaController.turnOff(ctx.getSource().getLevel());
							ctx.getSource().sendFeedback(Component.literal("Arena view off; everything is shown again."));
							return 1;
						}))));
	}

	private static LiteralArgumentBuilder<FabricClientCommandSource> tierSetting(String name,
			Consumer<SuiteConfig.Rank> change) {
		return ClientCommands.literal(name).executes(ctx -> {
			change.accept(SuiteConfig.get().rank);
			SuiteConfig.get().save();
			return tierSettings(ctx.getSource());
		});
	}

	private static int tierSettings(FabricClientCommandSource source) {
		SuiteConfig.Rank rank = SuiteConfig.get().rank;
		source.sendFeedback(Component.literal("Spear Elytra tier tag: " + (rank.enabled ? "on" : "off")
				+ ", unranked players: " + (rank.showUnranked ? "shown as [Unranked]" : "no tag")).withStyle(ChatFormatting.GRAY));
		return 1;
	}

	private static int open(Function<Screen, Screen> screen) {
		pendingScreen = screen;
		return 1;
	}

	public static int showHidden(Consumer<Component> out, int count) {
		List<ChatFilter.Hidden> hidden = ChatFilter.recent(count);
		out.accept(Component.literal("Chat filter hid " + ChatFilter.hiddenCount() + " messages this session"
				+ (hidden.isEmpty() ? "." : "; the last " + hidden.size() + ":")).withStyle(ChatFormatting.GRAY));
		for (ChatFilter.Hidden h : hidden) {
			out.accept(Component.literal("[" + h.reason() + "] ").withStyle(ChatFormatting.DARK_GRAY)
					.append(Component.literal(h.message().getString().strip())));
		}
		return 1;
	}

	private static int lungeSummary(CommandContext<FabricClientCommandSource> ctx) {
		for (String period : new String[] {"All time", "Session"}) {
			LungeStats s = period.equals("Session") ? LungeStats.session() : LungeStats.allTime();
			ctx.getSource().sendFeedback(Component.literal(String.format(Locale.ROOT,
					"%s: %.1f%% (%d/%d) | too early %d | too late %d | not charged %d | blocked %d",
					period, s.successRate() * 100, s.successful(), s.total(), s.tooEarly(), s.tooLate(), s.notCharged(), s.lungeBlocked())));
		}
		return 1;
	}

	public static int sessionSummary(Consumer<Component> out) {
		Map<String, MatchTracker.Record> records = MatchTracker.sessionRecords();
		if (records.isEmpty()) {
			out.accept(Component.literal("No matches finished this session.").withStyle(ChatFormatting.GRAY));
			return 1;
		}
		out.accept(Component.literal("This session:").withStyle(ChatFormatting.GRAY));
		for (Map.Entry<String, MatchTracker.Record> e : records.entrySet()) {
			MatchTracker.Record r = e.getValue();
			out.accept(Component.literal(" " + e.getKey() + ": ").withStyle(ChatFormatting.GRAY)
					.append(Component.literal(r.describe()).withStyle(ChatFormatting.WHITE))
					.append(Component.literal(" · best run " + r.bestRun + (r.run > 0 ? " · on " + r.run : "")).withStyle(ChatFormatting.GRAY)));
		}
		if (records.size() > 1) {
			out.accept(Component.literal(" All modes: ").withStyle(ChatFormatting.GRAY)
					.append(Component.literal(MatchTracker.sessionTotal().describe()).withStyle(ChatFormatting.WHITE)));
		}
		return 1;
	}

	private static int headToHead(FabricClientCommandSource source, String name) {
		if (name == null) {
			source.sendError(Component.literal("No current opponent: /spearsuite h2h <player>"));
			return 0;
		}
		HeadToHead.Opponent o = HeadToHead.get(name);
		if (o == null) {
			source.sendFeedback(Component.literal("No finished matches against " + name + " yet.").withStyle(ChatFormatting.GRAY));
			return 1;
		}
		source.sendFeedback(Component.literal("You vs " + o.name + ": ").withStyle(ChatFormatting.GRAY)
				.append(Component.literal(o.all().toString()).withStyle(ChatFormatting.WHITE))
				.append(Component.literal(" · last played " + LocalDate.ofInstant(Instant.ofEpochMilli(o.lastPlayed),
						ZoneId.systemDefault())).withStyle(ChatFormatting.DARK_GRAY)));
		o.modes.forEach((mode, score) -> source.sendFeedback(Component.literal(" " + mode + ": ").withStyle(ChatFormatting.GRAY)
				.append(Component.literal(score.toString()).withStyle(ChatFormatting.WHITE))));
		return 1;
	}

	private static int modeSummary(CommandContext<FabricClientCommandSource> ctx) {
		String mode = MatchTracker.mode();
		MatchTracker.Record r = MatchTracker.record();
		ctx.getSource().sendFeedback(Component.literal("Detected gamemode: " + (mode == null ? "none yet" : mode)
				+ (MatchTracker.inMatch() ? " (in a match vs " + MatchTracker.opponent() + ")" : "")
				+ "\nSession: " + r.wins + " wins, " + r.losses + " losses"
				+ "\nStats page: " + (SuiteConfig.get().pageFor(mode) == null ? "none (yet)" : SuiteConfig.get().pageFor(mode))));
		return 1;
	}

	private static int lookup(CommandContext<FabricClientCommandSource> ctx) {
		String name = StringArgumentType.getString(ctx, "player");
		if (!name.matches("[A-Za-z0-9_]{1,16}")) {
			ctx.getSource().sendError(Component.literal("Not a Minecraft username: " + name));
			return 0;
		}
		String detected = MatchTracker.mode();
		String mode = SuiteConfig.get().stats.autoDetect && SuiteConfig.get().modeEnabled(detected) ? detected : SuiteConfig.SPEAR_ELYTRA;
		ctx.getSource().sendFeedback(Component.literal("Looking up " + name + " (" + mode + ")...").withStyle(ChatFormatting.GRAY));
		Minecraft mc = Minecraft.getInstance();
		ModePages.resolve(mode, name).thenCompose(page -> {
			if (page == null) {
				return CompletableFuture.completedFuture((Component) Component.literal("No minemen.club stats page for " + mode)
						.withStyle(ChatFormatting.RED));
			}
			PlayerStats fresh = cache.getFresh(page, name);
			CompletableFuture<String> tier = SuiteConfig.SPEAR_ELYTRA.equalsIgnoreCase(mode)
					? TierFetcher.fetch(name) : CompletableFuture.completedFuture(null);
			return (fresh != null ? CompletableFuture.completedFuture(fresh) : cache.refresh(page, name))
					.thenCombine(tier, (stats, t) -> stats == null
							? Component.literal("Could not reach minemen.club for " + name).withStyle(ChatFormatting.RED)
							: describe(name, mode, stats, t));
		}).whenComplete((reply, error) -> mc.execute(() -> {
			if (mc.player != null) {
				mc.player.sendSystemMessage(reply != null ? reply
						: Component.literal("Could not reach minemen.club for " + name).withStyle(ChatFormatting.RED));
			}
		}));
		return 1;
	}

	private static Component describe(String name, String mode, PlayerStats stats, String tier) {
		if (!stats.found()) {
			return Component.literal(name + " has no minemen.club profile").withStyle(ChatFormatting.GRAY);
		}
		NumberFormat f = NumberFormat.getIntegerInstance(Locale.US);
		boolean showTier = tier != null && !TierFetcher.UNKNOWN.equals(tier);
		return Component.literal(name).withStyle(ChatFormatting.WHITE)
				.append(Component.literal(showTier ? " [" + tier + "]" : "").withStyle(ChatFormatting.GOLD))
				.append(Component.literal(" · " + mode + " casual: ").withStyle(ChatFormatting.GRAY))
				.append(Component.literal((stats.wins() < 0 ? "?" : f.format(stats.wins())) + " wins").withStyle(ChatFormatting.AQUA))
				.append(Component.literal(", best streak ").withStyle(ChatFormatting.GRAY))
				.append(Component.literal(stats.bestStreak() < 0 ? "?" : f.format(stats.bestStreak())).withStyle(ChatFormatting.AQUA));
	}
}
