package dev.spearsuite.mixin;

import dev.spearsuite.lunge.LungeTracker;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
	@Inject(method = "startAttack", at = @At("HEAD"))
	private void spearsuite$beforeAttack(CallbackInfoReturnable<Boolean> cir) {
		LungeTracker.onAttackStart(((Minecraft) (Object) this).player);
	}

	@Inject(method = "startAttack", at = @At("RETURN"))
	private void spearsuite$afterAttack(CallbackInfoReturnable<Boolean> cir) {
		LungeTracker.onAttackEnd();
	}
}
