package io.github.alittlemorecraft.sky_fauna.mixin;

import io.github.alittlemorecraft.sky_fauna.WhaleWalking;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
abstract class WhaleEdgeMixin {
  @Inject(
      method = "canPlayerFitWithinBlocksAndEntitiesWhen",
      at = @At("RETURN"),
      cancellable = true)
  private void skyFaunaHeadroom(Pose pose, CallbackInfoReturnable<Boolean> result) {
    if (result.getReturnValueZ() && WhaleWalking.obstructsPose((Player) (Object) this, pose))
      result.setReturnValue(false);
  }

  @Inject(method = "canFallAtLeast", at = @At("RETURN"), cancellable = true)
  private void skyFaunaEdge(
      double dx, double dz, float step, CallbackInfoReturnable<Boolean> result) {
    if (result.getReturnValueZ()
        && WhaleWalking.edgeSupported((Player) (Object) this, dx, dz, step))
      result.setReturnValue(false);
  }
}
