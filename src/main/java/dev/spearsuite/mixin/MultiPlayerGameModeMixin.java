package dev.spearsuite.mixin;

import dev.spearsuite.lunge.LungeTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MultiPlayerGameMode.class)
abstract class MultiPlayerGameModeMixin {
	@Inject(method = "piercingAttack", at = @At("HEAD"))
	private void spearsuite$onJab(CallbackInfo ci) {
		LungeTracker.onJab(Minecraft.getInstance().player);
	}
}
