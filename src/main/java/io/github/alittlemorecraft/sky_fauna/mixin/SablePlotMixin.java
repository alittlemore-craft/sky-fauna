package io.github.alittlemorecraft.sky_fauna.mixin;

import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import io.github.alittlemorecraft.sky_fauna.SableWhaleRemains;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot", remap = false)
abstract class SablePlotMixin {
  @Inject(method = "onBlockChange", at = @At("TAIL"))
  private void skyFaunaTrackAttachment(BlockPos position, BlockState state, CallbackInfo callback) {
    SableWhaleRemains.trackAttachment(
        ((ServerLevelPlot) (Object) this).getSubLevel(), position, state);
  }
}
