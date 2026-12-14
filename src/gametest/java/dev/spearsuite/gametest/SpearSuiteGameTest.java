package dev.spearsuite.gametest;

import dev.spearsuite.Compat;
import dev.spearsuite.SpearSuite;
import dev.spearsuite.arena.ArenaView;
import dev.spearsuite.chat.ChatCategory;
import dev.spearsuite.chat.ChatFilter;
import dev.spearsuite.config.SuiteConfig;
import dev.spearsuite.gui.SuiteConfigScreen;
import dev.spearsuite.hud.HudEditScreen;
import dev.spearsuite.hud.SuiteHud;
import dev.spearsuite.lunge.LungeStats;
import dev.spearsuite.mmc.HeadToHead;
import dev.spearsuite.mmc.MatchTracker;
import dev.spearsuite.rank.TierFetcher;
import dev.spearsuite.speed.SpeedTracker;
import dev.spearsuite.stats.MatchMessageHandler;
import dev.spearsuite.stats.ModePages;
import dev.spearsuite.stats.PlayerStats;
import java.lang.reflect.Method;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public class SpearSuiteGameTest implements FabricClientGameTest {
	private static final String SPEAR = "minecraft:iron_spear[minecraft:enchantments={\"minecraft:lunge\":3}]";
	private static final BlockPos TOWER = new BlockPos(25, -50, 0);
	private static final BlockPos INSIDE_GOLD = new BlockPos(5, -60, 5);

	@Override
	public void runTest(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			SuiteConfig config = SuiteConfig.get();
			config.arena.auto = SuiteConfig.ArenaAuto.OFF;
			config.stats.autoDetect = true;
			config.stats.enabled = true;
			config.lunge.autoDetect = false;
			config.speed.hud = true;
			config.speed.onlyInMatches = false;
			config.speed.unit = SuiteConfig.SpeedUnit.BLOCKS_PER_SECOND;
			config.speed.showPeak = true;
			LungeStats.resetAll();
			MatchTracker.resetSession();
			HeadToHead.clear();
			config.stats.headToHead = true;
		});

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			waitForChunksRender(world);
			lunges(context, server);
			chat(context);
			arena(context, server, world);
			screens(context);
		}
	}

	private static void lunges(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("gamemode survival @a");
		server.runCommand("item replace entity @a hotbar.0 with minecraft:iron_sword");
		server.runCommand("item replace entity @a hotbar.1 with " + SPEAR);
		TestInput input = context.getInput();

		chargeSword(context, input);
		Vec3 before = position(context);
		sameTickSwapAndClick(context, input);
		context.waitTicks(10);
		check(horizontal(position(context).subtract(before)) > 1.0, "same-tick swap should lunge");
		double peak = context.computeOnClient(mc -> SpeedTracker.peak());
		check(peak > 5.0, "the speedometer's peak should catch the lunge, got " + peak);
		String speedHud = context.computeOnClient(mc -> SuiteHud.ELEMENTS.get(2).lines(false).getFirst());
		check(speedHud.matches("\\d+\\.\\d b/s  peak \\d+\\.\\d"), "speedometer HUD: " + speedHud);
		expectLunges(context, 1, 0, "same-tick swap");

		chargeSword(context, input);
		input.pressKey(o -> o.keyHotbarSlots[1]);
		input.pressKey(o -> o.keyAttack);
		context.waitTicks(10);
		expectLunges(context, 1, 1, "1-tick-late swap");
		check(context.computeOnClient(mc -> LungeStats.allTime().tooLate()) == 1, "should be too late");
		String hud = context.computeOnClient(mc -> SuiteHud.ELEMENTS.getFirst().lines(false).getFirst());
		check(hud.startsWith("50.0%") && hud.contains("Too late (1t)"), "HUD should show the rate and the feedback, shows: " + hud);
		check(context.computeOnClient(mc -> LungeStats.session().total()) == 2, "session counts too");

		context.runOnClient(mc -> SuiteConfig.get().lunge.autoDetect = true);
		chargeSword(context, input);
		sameTickSwapAndClick(context, input);
		context.waitTicks(10);
		expectLunges(context, 1, 1, "outside a match with gamemode detection on");
		context.runOnClient(mc -> SuiteConfig.get().lunge.autoDetect = false);
		input.pressKey(o -> o.keyHotbarSlots[0]);
		context.waitTicks(45);
		context.takeScreenshot("1_lunge_hud");
	}

	private static void chat(ClientGameTestContext context) {
		String self = context.computeOnClient(mc -> mc.getUser().getName());
		context.runOnClient(mc -> {
			SpearSuite.cache().put(SuiteConfig.SPEAR_ELYTRA_PAGE, "SeededGuy", new PlayerStats(7737, 472, System.currentTimeMillis(), true));

			SpearSuite.cache().put("spear", "MaceGuy", new PlayerStats(1200, 31, System.currentTimeMillis(), true));
			SuiteConfig.get().chat.minemenOnly = false;

			TierFetcher.put("SeededGuy", "HT2");
			TierFetcher.put("NobodyGuy", TierFetcher.UNRANKED);
			SuiteConfig.get().rank.enabled = true;
			SuiteConfig.get().rank.showUnranked = true;
		});

		check(receive(context, "\nCasual Spear Mace\n ● Ping Range: [Unrestricted]\n   Searching for match...\n"), "queue message passes");
		check(!receive(context, "\nCasual Match\n ● Map: Cowboy\n ● Opponent: MaceGuy\n ● Ping: 20 ms\n"),
				"Spear Mace match message should get Spear Mace stats");
		check("Spear Mace".equals(context.computeOnClient(mc -> MatchTracker.mode())), "mode should be Spear Mace");
		check(context.computeOnClient(mc -> MatchTracker.opponentStats() != null && MatchTracker.opponentStats().wins() == 1200),
				"Spear Mace stats come from the Spear Mace page");
		check(context.computeOnClient(mc -> MatchTracker.inMatch()), "should be in a match");
		receive(context, "\nMatch Results (Click to view)\n 🏆 Winner: MaceGuy  ▏  ☠ Loser: " + self + "\n");
		check(!context.computeOnClient(mc -> MatchTracker.inMatch()), "results end the match");
		check(context.computeOnClient(mc -> MatchTracker.record().losses) == 1, "loss counted for Spear Mace");
		check("0W 1L".equals(context.computeOnClient(mc -> HeadToHead.describe("maceguy", "Spear Mace"))), "head-to-head loss, name case ignored");

		context.runOnClient(mc -> SuiteConfig.get().stats.disabledModes.add("Spear Mace"));
		receive(context, "\nCasual Spear Mace\n ● Ping Range: [Unrestricted]\n   Searching for match...\n");

		check(!receive(context, "\nCasual Match\n ● Map: Cowboy\n ● Opponent: MaceGuy\n ● Ping: 20 ms\n"), "disabled mode still gets head-to-head");
		receive(context, "MaceGuy forfeited.");
		check("1W 1L".equals(context.computeOnClient(mc -> HeadToHead.describe("MaceGuy", "Spear Mace"))), "forfeit win in head-to-head");

		context.runOnClient(mc -> SuiteConfig.get().stats.headToHead = false);
		receive(context, "\nCasual Spear Mace\n ● Ping Range: [Unrestricted]\n   Searching for match...\n");
		check(receive(context, "\nCasual Match\n ● Map: Cowboy\n ● Opponent: MaceGuy\n ● Ping: 20 ms\n"), "disabled mode passes through");
		receive(context, "MaceGuy forfeited.");
		check("1W 1L".equals(context.computeOnClient(mc -> HeadToHead.describe("MaceGuy", "Spear Mace"))), "head-to-head off records nothing");
		context.runOnClient(mc -> {
			SuiteConfig.get().stats.headToHead = true;
			SuiteConfig.get().stats.disabledModes.remove("Spear Mace");
		});
		String h2hLine = MatchMessageHandler.withLines(Component.literal("\nCasual Match\n ● Map: Cowboy\n ● Opponent: MaceGuy\n ● Ping: 20 ms\n"),
				List.<String[]>of(new String[] {"Head-to-Head", "1W 1L"})).getString();
		check(h2hLine.endsWith(" ● Ping: 20 ms\n ● Head-to-Head: 1W 1L\n"), "head-to-head line: " + h2hLine.replace("\n", "\\n"));

		receive(context, "\nCasual Cart\n ● Ping Range: [Unrestricted]\n   Searching for match...\n");
		receive(context, "\nCasual Match\n ● Map: Rails\n ● Opponent: CartGuy\n ● Ping: 20 ms\n");
		context.waitTicks(2);
		check(context.computeOnClient(mc -> ModePages.known("Cart") == null && MatchTracker.opponentStats() == null), "Cart has no stats page");
		receive(context, "CartGuy forfeited.");

		receive(context, "\nCasual Spear Elytra\n ● Ping Range: [0 » 74]\n   Searching for match...\n");
		check(!receive(context, "\nCasual Match\n ● Map: Meadows\n ● Opponent: SeededGuy\n ● Ping: 23 ms\n"),
				"Spear Elytra match message should be replaced");
		check("Spear Elytra".equals(context.computeOnClient(mc -> MatchTracker.mode())), "mode should be Spear Elytra");
		check(context.computeOnClient(mc -> MatchTracker.opponentStats() != null && MatchTracker.opponentStats().wins() == 7737),
				"match HUD should know the opponent's stats");
		check("HT2".equals(context.computeOnClient(mc -> MatchTracker.opponentTier())), "match HUD should know the opponent's tier");
		check(context.computeOnClient(mc -> SuiteHud.ELEMENTS.get(1).lines(false).getFirst()).equals("Spear Elytra vs SeededGuy [HT2]"),
				"match HUD title: " + context.computeOnClient(mc -> SuiteHud.ELEMENTS.get(1).lines(false).getFirst()));
		String tagged = MatchMessageHandler.withTier(Component.literal("\nCasual Match\n ● Map: Meadows\n ● Opponent: SeededGuy\n ● Ping: 23 ms\n"), "HT2")
				.getString();
		check(tagged.contains(" ● Opponent: SeededGuy - [HT2]\n ● Ping: 23 ms"), "tier tag: " + tagged.replace("\n", "\\n"));
		String unranked = "\nCasual Match\n ● Map: Meadows\n ● Opponent: NobodyGuy\n ● Ping: 23 ms\n";
		check(MatchMessageHandler.withTier(Component.literal(unranked), TierFetcher.UNRANKED).getString().contains("NobodyGuy - [Unranked]"),
				"unranked tag shown by default");
		context.runOnClient(mc -> SuiteConfig.get().rank.showUnranked = false);
		check(MatchMessageHandler.withTier(Component.literal(unranked), TierFetcher.UNRANKED).getString().equals(unranked),
				"unranked tag hidden when switched off");
		context.runOnClient(mc -> SuiteConfig.get().rank.showUnranked = true);
		check(MatchMessageHandler.withTier(Component.literal(unranked), TierFetcher.UNKNOWN).getString().equals(unranked),
				"site unreachable: no tag");
		String shown = MatchMessageHandler.withStats(Component.literal("\nCasual Match\n ● Map: Meadows\n ● Opponent: SeededGuy\n ● Ping: 23 ms\n"),
				new PlayerStats(7737, 472, 0, true)).getString();
		check(shown.endsWith(" ● Ping: 23 ms\n ● Wins: 7,737\n ● Highest Streak: 472\n"), "stats lines: " + shown.replace("\n", "\\n"));
		receive(context, "SeededGuy was killed by " + self + "!");
		receive(context, "\nMatch Results (Click to view)\n 🏆 Winner: " + self + "  ▏  ☠ Loser: SeededGuy\n");
		receive(context, "\nProgress\n ● Win Streak: 3 (Best: 415)\n ● Daily Streak: 1 (Best: 188)\n");
		check(context.computeOnClient(mc -> MatchTracker.record().wins) == 1, "win counted");
		check(context.computeOnClient(mc -> MatchTracker.winStreak()) == 3, "streak read from Progress");

		check(!receive(context, "\nSpear Elytra Duel\n ● Map: Cowboy\n ● Opponent: SeededGuy\n ● Ping: 5 ms\n"), "duel gets stats");
		receive(context, "SeededGuy forfeited.");
		receive(context, "\nProgress\n ● Win Streak: 4 (Best: 415)\n ● Daily Streak: 2 (Best: 188)\n");
		check(context.computeOnClient(mc -> MatchTracker.record().wins) == 2, "forfeit counts as a win");
		check("2W 0L".equals(context.computeOnClient(mc -> HeadToHead.describe("SeededGuy", "Spear Elytra"))), "head-to-head vs SeededGuy");
		check("1W 1L (all modes 2W 1L)".equals(context.computeOnClient(mc -> {
			HeadToHead.record("MaceGuy", "Sword", true);
			return HeadToHead.describe("MaceGuy", "Spear Mace");
		})), "head-to-head names the all-modes total when other modes were played");

		check(context.computeOnClient(mc -> MatchTracker.sessionRecords().keySet().toString()).equals("[Spear Mace, Cart, Spear Elytra]"),
				"session modes: " + context.computeOnClient(mc -> MatchTracker.sessionRecords().keySet().toString()));
		check(context.computeOnClient(mc -> MatchTracker.sessionTotal().describe()).equals("5W 1L (83%)"),
				"session total: " + context.computeOnClient(mc -> MatchTracker.sessionTotal().describe()));
		check(context.computeOnClient(mc -> MatchTracker.record().bestRun) == 2, "best run in Spear Elytra");
		context.runOnClient(mc -> SpearSuite.sessionSummary(line -> Compat.chat(mc).addClientSystemMessage(line)));

		receive(context, "\nCasual Spear Elytra\n ● Ping Range: [0 » 74]\n   Searching for match...\n");
		receive(context, "\nCasual Match\n ● Map: Meadows\n ● Opponent: SeededGuy\n ● Ping: 23 ms\n");
		context.waitTicks(2);
		List<String> hudLines = context.computeOnClient(mc -> SuiteHud.ELEMENTS.get(1).lines(false));
		check(hudLines.contains("Head-to-head 2W 0L") && hudLines.contains("All modes 5W 1L"), "match HUD: " + hudLines);
		context.takeScreenshot("2_match_chat_and_hud");

		context.runOnClient(mc -> SuiteConfig.get().stats.autoDetect = false);
		receive(context, "\nCasual Spear Mace\n ● Ping Range: [Unrestricted]\n   Searching for match...\n");
		check(!receive(context, "\nCasual Match\n ● Map: Cowboy\n ● Opponent: SeededGuy\n ● Ping: 20 ms\n"),
				"with auto-detect off every match gets stats");
		context.runOnClient(mc -> SuiteConfig.get().stats.autoDetect = true);
		receive(context, "SeededGuy forfeited.");

		chatFilter(context, self);
	}

	private static void chatFilter(ClientGameTestContext context, String self) {
		context.runOnClient(mc -> ChatFilter.clearHistory());

		for (String text : new String[] {"Bob: gg", "Bob: anyone want to duel", "\n✘ Cheater was banned by AntiGamingChair for Unfair Advantage.\n",
				"\n[MMC] NEW VIDEO: youtube.com/shorts/abc\n", "EU SG (1.8) » Someone wants you to play! (Join)", "Bob was killed by Alice!"}) {
			check(receive(context, text), "shown by default: " + text);
		}
		check(context.computeOnClient(mc -> ChatFilter.hiddenCount()) == 0, "nothing hidden by default");
		context.runOnClient(mc -> {
			ChatFilter.setAction(ChatCategory.GG_SPAM, ChatCategory.Action.HIDE);
			ChatFilter.setAction(ChatCategory.BANS, ChatCategory.Action.HIDE);
			ChatFilter.setAction(ChatCategory.SERVER_TIPS, ChatCategory.Action.HIDE);
			ChatFilter.setAction(ChatCategory.INVITES, ChatCategory.Action.HIDE);
			ChatFilter.setAction(ChatCategory.PLAYER_CHAT, ChatCategory.Action.HIDE_IN_MATCH);
			ChatFilter.setAction(ChatCategory.OTHER_DEATHS, ChatCategory.Action.HIDE_IN_MATCH);
		});
		check(!receive(context, "Bob: gg"), "gg spam is hidden");
		check(!receive(context, "[✷] Bob ✧AURA✧: ggs"), "gg with a rank and tag is hidden");
		check(receive(context, "Bob: anyone want to duel"), "lobby chat shows outside matches");
		check(!receive(context, "\n✘ Cheater was banned by AntiGamingChair for Unfair Advantage.\n"), "ban broadcasts are hidden");
		check(!receive(context, "\n[MMC] NEW VIDEO: youtube.com/shorts/abc\n"), "[MMC] tips are hidden");
		check(!receive(context, "EU SG (1.8) » Someone wants you to play! (Join)"), "invites are hidden");
		check(receive(context, "👁 Friend started spectating."), "spectator notices show by default");
		check(receive(context, "(From Friend) hi"), "private messages show");
		check(receive(context, "Bob: gg " + self), "messages mentioning you are kept");

		receive(context, "\nCasual Spear Elytra\n ● Ping Range: [0 » 74]\n   Searching for match...\n");
		receive(context, "\nCasual Match\n ● Map: Meadows\n ● Opponent: SeededGuy\n ● Ping: 23 ms\n");
		check(!receive(context, "Bob: anyone want to duel"), "lobby chat is hidden during a match");
		check(receive(context, "5..."), "countdowns show");
		check(receive(context, "SeededGuy was killed by " + self + "!"), "your own kills show");
		check(!receive(context, "Bob was killed by Alice!"), "other players' kills are hidden in a match");

		context.runOnClient(mc -> {
			ChatFilter.setAction(ChatCategory.SPECTATORS, ChatCategory.Action.HIDE);
			SuiteConfig.get().chat.rules.add(new SuiteConfig.ChatRule("^Bob: gg$", ChatCategory.Action.SHOW));
			SuiteConfig.get().chat.rules.add(new SuiteConfig.ChatRule("queue \\w+", ChatCategory.Action.HIDE));
			SuiteConfig.get().chat.rules.add(new SuiteConfig.ChatRule("[broken", ChatCategory.Action.HIDE));
		});
		check(!receive(context, "👁 Friend started spectating."), "category set to Hide hides");
		check(receive(context, "Bob: gg"), "a Show rule overrides the gg category");
		check(!receive(context, "(From Friend) queue sword"), "a Hide rule hides even private messages");
		check(receive(context, "[broken thing"), "an invalid regex is ignored");
		check(context.computeOnClient(mc -> ChatFilter.recent(50).stream().anyMatch(h -> h.reason().equals("Ban announcements"))),
				"hidden messages are kept in the history with their reason");
		receive(context, "SeededGuy forfeited.");
		context.waitTicks(2);
		context.takeScreenshot("2b_filtered_chat");
		context.runOnClient(mc -> SpearSuite.showHidden(line -> Compat.chat(mc).addClientSystemMessage(line), 6));
		context.waitTicks(2);
		context.takeScreenshot("2c_hidden_history");
		context.runOnClient(mc -> SuiteConfig.get().chat.rules.removeIf(r -> r.pattern.equals("[broken")));
	}

	private static boolean receive(ClientGameTestContext context, String text) {
		return context.computeOnClient(mc -> ClientReceiveMessageEvents.ALLOW_GAME.invoker().allowReceiveGameMessage(Component.literal(text), false));
	}

	private static void arena(ClientGameTestContext context, TestServerContext server, TestSingleplayerContext world) {
		server.runCommand("fill -16 -61 -16 16 -61 16 black_concrete");
		server.runCommand("fill -15 -61 -15 15 -61 15 grass_block");
		server.runCommand("fill -16 -60 -16 16 -45 -16 barrier");
		server.runCommand("fill -16 -60 16 16 -45 16 barrier");
		server.runCommand("fill -16 -60 -16 -16 -45 16 barrier");
		server.runCommand("fill 16 -60 -16 16 -45 16 barrier");
		server.runCommand("setblock 5 -60 5 gold_block");
		server.runCommand("fill 24 -60 -2 26 -45 2 stone");
		server.runCommand("summon armor_stand 21 -60 3");
		server.runCommand("tp @p 0 -60 0 -90 0");
		context.waitTicks(20);
		waitForChunksRender(world);
		expectClient(context, TOWER, Blocks.STONE, "tower visible before");

		context.getInput().pressKey(o -> SpearSuite.arenaKey());
		context.waitTicks(2);
		check(context.computeOnClient(mc -> ArenaView.isActive()), "toggle key inside the arena should turn the view on");
		expectClient(context, TOWER, Blocks.AIR, "tower outside should be hidden");
		expectClient(context, INSIDE_GOLD, Blocks.GOLD_BLOCK, "blocks inside stay");
		waitForChunksRender(world);
		context.takeScreenshot("3_arena_on");

		context.getInput().pressKey(o -> SpearSuite.arenaKey());
		context.waitTicks(2);
		check(!context.computeOnClient(mc -> ArenaView.isActive()), "toggle key again turns it off");
		expectClient(context, TOWER, Blocks.STONE, "tower comes back");

		server.runCommand("tp @p 40 -60 0");
		context.waitTicks(30);
		context.runOnClient(mc -> SuiteConfig.get().arena.auto = SuiteConfig.ArenaAuto.MATCHES);
		receive(context, "\nCasual Spear Elytra\n ● Ping Range: [0 » 74]\n   Searching for match...\n");
		receive(context, "\nCasual Match\n ● Map: Meadows\n ● Opponent: SeededGuy\n ● Ping: 23 ms\n");
		server.runCommand("tp @p 0 -60 0 -90 0");
		context.waitTicks(30);
		check(context.computeOnClient(mc -> ArenaView.isActive()), "auto (matches) should detect the arena during a match");

		receive(context, "SeededGuy forfeited.");
		context.waitTicks(30);
		check(!context.computeOnClient(mc -> ArenaView.isActive()), "auto (matches) should turn off when the match ends");
		context.runOnClient(mc -> SuiteConfig.get().arena.auto = SuiteConfig.ArenaAuto.OFF);
	}

	private static void screens(ClientGameTestContext context) {
		for (SuiteConfigScreen.Tab tab : SuiteConfigScreen.Tab.values()) {
			context.setScreen(() -> new SuiteConfigScreen(null, tab));
			context.waitTicks(2);
			context.takeScreenshot("4_config_" + tab.name().toLowerCase());
		}

		context.setScreen(() -> new SuiteConfigScreen(null, SuiteConfigScreen.Tab.CHAT));
		context.waitTicks(2);
		openSubScreen(context, "Categories...", "6_chat_categories");
		context.setScreen(() -> new SuiteConfigScreen(null, SuiteConfigScreen.Tab.CHAT));
		context.waitTicks(2);
		openSubScreen(context, "Custom Rules", "7_chat_rules");
		context.setScreen(() -> new SuiteConfigScreen(null, SuiteConfigScreen.Tab.STATS));
		context.waitTicks(2);
		openSubScreen(context, "Gamemodes", "8_gamemodes");

		context.setScreen(() -> new HudEditScreen(null));
		context.waitForScreen(HudEditScreen.class);
		context.runOnClient(mc -> {
			ScreenMouseEvents.allowMouseClick(Compat.screen(mc)).register((screen, event) -> false);
			ScreenMouseEvents.allowMouseDrag(Compat.screen(mc)).register((screen, event, dx, dy) -> false);
			ScreenMouseEvents.allowMouseRelease(Compat.screen(mc)).register((screen, event) -> false);
		});
		TestInput input = context.getInput();
		double guiScale = context.computeOnClient(mc -> (double) mc.getWindow().getGuiScale());
		int[] lunge = context.computeOnClient(mc -> new int[] {
				SuiteHud.ELEMENTS.getFirst().left(mc.font, Compat.screen(mc).width, true),
				SuiteHud.ELEMENTS.getFirst().top(mc.font, Compat.screen(mc).height, true)});
		input.setCursorPos((lunge[0] + 3) * guiScale, (lunge[1] + 3) * guiScale);
		input.scroll(5);
		context.waitTick();
		float scale = context.computeOnClient(mc -> SuiteHud.ELEMENTS.getFirst().pos().scale);
		check(Math.abs(scale - 1.5F) < 0.01F, "scrolling 5 notches should scale to 1.5x, got " + scale);
		input.holdMouse(HudEditScreen.LEFT_BUTTON);
		context.waitTick();
		for (int i = 0; i < 10; i++) {
			input.moveCursor(-lunge[0] / 10.0 * guiScale * 0.8, -lunge[1] / 10.0 * guiScale * 0.8);
			context.waitTick();
		}
		input.releaseMouse(HudEditScreen.LEFT_BUTTON);
		context.waitTick();
		float x = context.computeOnClient(mc -> SuiteHud.ELEMENTS.getFirst().pos().x);
		float y = context.computeOnClient(mc -> SuiteHud.ELEMENTS.getFirst().pos().y);
		check(x < 0.2F && y < 0.2F, "dragging toward the top-left should move the HUD there, now at " + x + ", " + y);
		context.takeScreenshot("5_hud_editor");
		context.runOnClient(mc -> SuiteHud.ELEMENTS.forEach(e -> e.resetPosition()));
		context.setScreen(() -> null);
	}

	private static void openSubScreen(ClientGameTestContext context, String label, String screenshot) {
		context.runOnClient(mc -> {
			for (var child : Compat.screen(mc).children()) {
				if (child instanceof Button b && b.getMessage().getString().startsWith(label)) {
					b.onPress(new KeyEvent(0, 0, 0));
					return;
				}
			}
			throw new AssertionError("no button " + label);
		});
		context.waitTicks(2);
		context.takeScreenshot(screenshot);
	}

	private static void sameTickSwapAndClick(ClientGameTestContext context, TestInput input) {
		input.holdKey(o -> o.keyHotbarSlots[1]);
		input.holdKey(o -> o.keyAttack);
		input.releaseKey(o -> o.keyHotbarSlots[1]);
		input.releaseKey(o -> o.keyAttack);
		context.waitTick();
	}

	private static void chargeSword(ClientGameTestContext context, TestInput input) {
		input.pressKey(o -> o.keyHotbarSlots[0]);
		context.waitTicks(30);
	}

	private static void expectLunges(ClientGameTestContext context, int successful, int unsuccessful, String step) {
		int s = context.computeOnClient(mc -> LungeStats.allTime().successful());
		int u = context.computeOnClient(mc -> LungeStats.allTime().unsuccessful());
		check(s == successful && u == unsuccessful,
				step + ": expected " + successful + " successful / " + unsuccessful + " unsuccessful, got " + s + " / " + u);
	}

	private static Vec3 position(ClientGameTestContext context) {
		return context.computeOnClient(mc -> mc.player.position());
	}

	private static double horizontal(Vec3 v) {
		return Math.sqrt(v.x * v.x + v.z * v.z);
	}

	private static void expectClient(ClientGameTestContext context, BlockPos pos, Block block, String message) {
		String actual = context.computeOnClient(mc -> mc.level.getBlockState(pos).getBlock().toString());
		check(actual.equals(block.toString()), message + " (" + pos.toShortString() + " is " + actual + ")");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}

	private static void waitForChunksRender(TestSingleplayerContext world) {
		for (String getter : new String[] {"getConnection", "getClientLevel"}) {
			try {
				Method get = TestSingleplayerContext.class.getMethod(getter);
				Object target = get.invoke(world);
				get.getReturnType().getMethod("waitForChunksRender").invoke(target);
				return;
			} catch (NoSuchMethodException e) {
			} catch (ReflectiveOperationException e) {
				throw new RuntimeException(e);
			}
		}
		throw new AssertionError("No waitForChunksRender in this Fabric API version");
	}
}
