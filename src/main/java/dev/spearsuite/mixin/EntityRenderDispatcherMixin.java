package dev.spearsuite.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.spearsuite.arena.ArenaView;
import dev.spearsuite.config.SuiteConfig;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
abstract class EntityRenderDispatcherMixin {
	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private void spearsuite$hideOutside(CallbackInfoReturnable<Boolean> cir, @Local(argsOnly = true) Entity entity) {
		if (entity instanceof Player || entity instanceof Projectile || !SuiteConfig.get().arena.hideEntities) {
			return;
		}
		if (ArenaView.hides(entity.getBlockX(), entity.getBlockZ())) {
			cir.setReturnValue(false);
		}
	}
}
