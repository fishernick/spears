package dev.spearsuite.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.spearsuite.Compat;
import dev.spearsuite.hud.HudEditScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
	@Shadow
	@Final
	private Minecraft minecraft;

	@Inject(method = "onButton", at = @At("HEAD"))
	private void spearsuite$onButton(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
		if (info.button() == HudEditScreen.LEFT_BUTTON && Compat.screen(minecraft) instanceof HudEditScreen screen) {
			if (action == InputConstants.PRESS) {
				screen.pressAtCursor();
			} else if (action == InputConstants.RELEASE) {
				screen.releaseAtCursor();
			}
		}
	}
}
