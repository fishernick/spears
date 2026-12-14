package dev.spearsuite.mixin;

import dev.spearsuite.arena.ArenaView;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(ClientLevel.class)
abstract class ClientLevelMixin {
	@ModifyVariable(method = "setServerVerifiedBlockState", at = @At("HEAD"), argsOnly = true)
	private BlockState spearsuite$hideOutside(BlockState state, BlockPos pos, BlockState original, int flags) {
		return ArenaView.filterServerBlock((ClientLevel) (Object) this, pos, state);
	}
}
