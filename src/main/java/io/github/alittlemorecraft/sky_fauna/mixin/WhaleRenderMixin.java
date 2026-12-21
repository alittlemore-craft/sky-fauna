package io.github.alittlemorecraft.sky_fauna.mixin;

import io.github.alittlemorecraft.sky_fauna.WhaleWalking;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerRenderer.class)
abstract class WhaleRenderMixin {
  @Inject(
      method =
          "getRenderOffset(Lnet/minecraft/client/player/AbstractClientPlayer;F)Lnet/minecraft/world/phys/Vec3;",
      at = @At("RETURN"),
      cancellable = true)
  private void skyFaunaFeet(
      AbstractClientPlayer player, float partialTick, CallbackInfoReturnable<Vec3> result) {
    double lift = WhaleWalking.renderLift(player, partialTick);
    if (lift != 0) result.setReturnValue(result.getReturnValue().add(0, lift, 0));
  }
}
