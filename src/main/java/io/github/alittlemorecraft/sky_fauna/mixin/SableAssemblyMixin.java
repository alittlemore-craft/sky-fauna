package io.github.alittlemorecraft.sky_fauna.mixin;

import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.alittlemorecraft.sky_fauna.SableWhaleRemains;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.api.SubLevelAssemblyHelper", remap = false)
abstract class SableAssemblyMixin {
  // This overload moves blocks from reference to the child's plot center without rotation.
  @Inject(
      method =
          "assembleBlocks(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;"
              + "Ljava/lang/Iterable;Ldev/ryanhcode/sable/companion/math/BoundingBox3ic;)"
              + "Ldev/ryanhcode/sable/sublevel/ServerSubLevel;",
      at = @At("RETURN"),
      require = 0)
  private static void skyFaunaTrackSplit(
      ServerLevel level,
      BlockPos reference,
      Iterable<BlockPos> positions,
      BoundingBox3ic bounds,
      CallbackInfoReturnable<ServerSubLevel> result) {
    var child = result.getReturnValue();
    if (child != null) SableWhaleRemains.trackSplit(level, reference, positions, child);
  }
}
