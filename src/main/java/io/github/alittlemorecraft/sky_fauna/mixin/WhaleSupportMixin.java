package io.github.alittlemorecraft.sky_fauna.mixin;

import io.github.alittlemorecraft.sky_fauna.WhaleWalking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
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
        && WhaleWalking.hasSupport(player)) result.setReturnValue(false);
  }
}
