package io.github.alittlemorecraft.sky_fauna.mixin;

import io.github.alittlemorecraft.sky_fauna.WhaleWalking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class WhaleSupportMixin {
  @Inject(method = "noBlocksAround", at = @At("RETURN"), cancellable = true)
  private void skyFaunaSupport(Entity entity, CallbackInfoReturnable<Boolean> result) {
    if (result.getReturnValueZ()
        && entity instanceof ServerPlayer player
        && (WhaleWalking.hasSupport(player) || WhaleWalking.immersion(player) > 0))
      result.setReturnValue(false);
  }

  @Inject(method = "isPlayerCollidingWithAnythingNew", at = @At("RETURN"), cancellable = true)
  private void skyFaunaCrossing(
      LevelReader level,
      AABB before,
      double x,
      double y,
      double z,
      CallbackInfoReturnable<Boolean> result) {
    if (result.getReturnValueZ()) return;
    var player = ((ServerGamePacketListenerImpl) (Object) this).player;
    if (WhaleWalking.crossesHull(player, before, new Vec3(x, y, z))) result.setReturnValue(true);
  }
}
