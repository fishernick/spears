package dev.spearsuite.lunge;

import dev.spearsuite.config.SuiteConfig;
import dev.spearsuite.mmc.MatchTracker;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

public final class LungeTracker {
	public static final int WINDOW_TICKS = 4;
	private static final int MIN_FOOD_LEVEL = 7;

	private static long tick;
	private static ItemStack lastMainHand = ItemStack.EMPTY;
	private static long swapTick = -1;
	private static long lastClickTick = -1;

	private static boolean attemptInProgress;
	private static long attemptDelay;
	private static boolean jabSent;
	private static boolean lungeAllowed;

	private static LungeStats.Outcome lastOutcome;
	private static long lastOutcomeTick = Long.MIN_VALUE;
	private static long lastDelay = -1;

	private LungeTracker() {
	}

	public static LungeStats.Outcome recentOutcome(int ticks) {
		return tick - lastOutcomeTick <= ticks ? lastOutcome : null;
	}

	public static long lastDelay() {
		return lastDelay;
	}

	private static void record(LungeStats.Outcome outcome) {
		if (SuiteConfig.get().lunge.autoDetect
				&& !(MatchTracker.inMatch() && MatchTracker.isMode(SuiteConfig.SPEAR_ELYTRA))) {
			return;
		}
		lastOutcome = outcome;
		lastOutcomeTick = tick;
		lastDelay = outcome == LungeStats.Outcome.TOO_EARLY ? -1 : attemptDelay;
		LungeStats.record(outcome);
	}

	public static void onStartTick() {
		tick++;
	}

	public static void onEndTick(LocalPlayer player) {
		observeMainHand(player);
		if (swapTick >= 0 && tick - swapTick > WINDOW_TICKS) {
			swapTick = -1;
		}
	}

	public static void onAttackStart(LocalPlayer player) {
		observeMainHand(player);
		if (player == null) {
			return;
		}
		if (swapTick < 0) {
			if (!isLungeSpear(player, player.getMainHandItem())) {
				lastClickTick = tick;
			}
			return;
		}
		long delay = tick - swapTick;
		swapTick = -1;
		if (delay > WINDOW_TICKS) {
			return;
		}
		attemptInProgress = true;
		attemptDelay = delay;
		jabSent = false;
		lungeAllowed = false;
	}

	public static void onJab(LocalPlayer player) {
		if (attemptInProgress && player != null) {
			jabSent = true;
			lungeAllowed = canLunge(player);
		}
	}

	public static void onAttackEnd() {
		if (!attemptInProgress) {
			return;
		}
		attemptInProgress = false;
		LungeStats.Outcome outcome;
		if (jabSent) {
			outcome = lungeAllowed ? LungeStats.Outcome.SUCCESS : LungeStats.Outcome.LUNGE_BLOCKED;
		} else {
			outcome = attemptDelay == 0 ? LungeStats.Outcome.NOT_CHARGED : LungeStats.Outcome.TOO_LATE;
		}
		record(outcome);
	}

	private static void observeMainHand(LocalPlayer player) {
		if (player == null) {
			lastMainHand = ItemStack.EMPTY;
			swapTick = -1;
			lastClickTick = -1;
			return;
		}
		ItemStack current = player.getMainHandItem();
		if (ItemStack.isSameItem(current, lastMainHand)) {
			return;
		}
		lastMainHand = current.copy();
		swapTick = -1;
		if (!isLungeSpear(player, current)) {
			return;
		}
		if (lastClickTick >= 0 && tick - lastClickTick <= WINDOW_TICKS) {
			lastClickTick = -1;
			record(LungeStats.Outcome.TOO_EARLY);
		} else {
			swapTick = tick;
		}
	}

	private static boolean isLungeSpear(LocalPlayer player, ItemStack stack) {
		if (!stack.has(DataComponents.PIERCING_WEAPON)) {
			return false;
		}
		return player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(Enchantments.LUNGE)
				.map(lunge -> EnchantmentHelper.getItemEnchantmentLevel(lunge, stack) > 0)
				.orElse(false);
	}

	private static boolean canLunge(LocalPlayer player) {
		return !player.isPassenger()
				&& !player.isFallFlying()
				&& !player.isInWater()
				&& (player.isCreative() || player.getFoodData().getFoodLevel() >= MIN_FOOD_LEVEL);
	}
}
