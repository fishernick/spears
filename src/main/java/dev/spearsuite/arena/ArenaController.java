package dev.spearsuite.arena;

import dev.spearsuite.config.SuiteConfig;
import dev.spearsuite.mmc.MatchTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public final class ArenaController {
	private static final int CHECK_INTERVAL = 10;

	private static final int MATCH_START_BURST = 100;

	private static final int RETRY_DISTANCE = 24;

	private static ClientLevel lastLevel;

	private static ArenaRegion suppressedRegion;

	private static BlockPos failedAt;

	private static boolean autoActivated;
	private static int ticks;
	private static int burstTicks;

	private ArenaController() {
	}

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		LocalPlayer player = mc.player;
		if (level != lastLevel) {
			lastLevel = level;
			suppressedRegion = null;
			failedAt = null;
			autoActivated = false;
			ArenaView.syncLevel(level);
		}
		ticks++;
		if (burstTicks > 0) {
			burstTicks--;
		}
		if (level == null || player == null || (burstTicks == 0 && ticks % CHECK_INTERVAL != 0)) {
			return;
		}
		SuiteConfig.Arena config = SuiteConfig.get().arena;
		int px = player.getBlockX();
		int pz = player.getBlockZ();

		ArenaRegion region = ArenaView.region();
		if (region != null) {
			if (!region.contains(px, pz)) {
				ArenaView.setRegion(level, null);
				overlay(Component.literal("Left the arena: showing everything again").withStyle(ChatFormatting.GRAY));
			} else if (autoActivated && config.auto == SuiteConfig.ArenaAuto.MATCHES && !MatchTracker.inMatch()) {
				ArenaView.setRegion(level, null);
			}
			return;
		}

		if (suppressedRegion != null) {
			if (suppressedRegion.contains(px, pz)) {
				return;
			}
			suppressedRegion = null;
		}
		if (failedAt != null) {
			int dx = px - failedAt.getX();
			int dz = pz - failedAt.getZ();
			if (dx * dx + dz * dz < RETRY_DISTANCE * RETRY_DISTANCE) {
				return;
			}
			failedAt = null;
		}
		boolean wanted = switch (config.auto) {
			case OFF -> false;
			case ALWAYS -> true;
			case MATCHES -> MatchTracker.inMatch();
		};

		boolean settled = player.onGround() || (burstTicks > 0 && !player.isFallFlying() && !player.getAbilities().flying);
		if (!wanted || !settled || player.isSpectator()) {
			return;
		}

		ArenaDetector.Result result = ArenaDetector.detect(level, player.blockPosition(), config.walls);
		if (result.success()) {
			ArenaView.setRegion(level, result.region());
			autoActivated = true;
			overlay(foundMessage(result.region()));
		} else if (result.failure() == ArenaDetector.Failure.NOT_CLOSED) {
			failedAt = player.blockPosition();
		}
	}

	public static void onMatchStart() {
		if (SuiteConfig.get().arena.auto == SuiteConfig.ArenaAuto.OFF) {
			return;
		}
		failedAt = null;
		burstTicks = MATCH_START_BURST;
	}

	public static void toggle(Minecraft mc) {
		if (mc.level == null || mc.player == null) {
			return;
		}
		if (ArenaView.isActive()) {
			turnOff(mc.level);
			overlay(Component.literal("Arena view off").withStyle(ChatFormatting.GRAY));
		} else {
			overlay(detectNow(mc.level, mc.player));
		}
	}

	public static Component detectNow(ClientLevel level, LocalPlayer player) {
		suppressedRegion = null;
		failedAt = null;
		autoActivated = false;
		ArenaView.setRegion(level, null);
		ArenaDetector.Result result = ArenaDetector.detect(level, player.blockPosition(), SuiteConfig.get().arena.walls);
		if (!result.success()) {
			return Component.literal("No arena found: " + result.failure().message).withStyle(ChatFormatting.RED);
		}
		ArenaView.setRegion(level, result.region());
		return foundMessage(result.region());
	}

	public static void turnOff(ClientLevel level) {
		suppressedRegion = ArenaView.region();
		autoActivated = false;
		ArenaView.setRegion(level, null);
	}

	public static void redetect(Minecraft mc) {
		if (ArenaView.isActive() && mc.level != null && mc.player != null) {
			overlay(detectNow(mc.level, mc.player));
		}
	}

	private static Component foundMessage(ArenaRegion region) {
		return Component.literal("Arena view on (" + region.sizeX() + " x " + region.sizeZ() + "): hiding everything outside the border")
				.withStyle(ChatFormatting.GREEN);
	}

	private static void overlay(Component message) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null) {
			player.sendOverlayMessage(message);
		}
	}

	public static String describe(ArenaDetector.WallMode mode) {
		return switch (mode) {
			case BOTH -> "Barrier + concrete";
			case BARRIER -> "Barrier";
			case CONCRETE -> "Black concrete";
		};
	}
}
