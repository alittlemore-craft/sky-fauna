package io.github.alittlemorecraft.sky_fauna.mixin;

import io.github.alittlemorecraft.sky_fauna.WhaleWalking;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FogType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
abstract class WhaleCameraMixin {
  @Inject(method = "getFluidInCamera", at = @At("RETURN"), cancellable = true)
  private void skyFaunaPoolFog(CallbackInfoReturnable<FogType> info) {
    Camera camera = (Camera) (Object) this;
    if (info.getReturnValue() == FogType.NONE
        && camera.getEntity() instanceof Player player
        && WhaleWalking.submergedCamera(player, camera.getPosition(), camera.getPartialTickTime()))
      info.setReturnValue(FogType.WATER);
  }
}
