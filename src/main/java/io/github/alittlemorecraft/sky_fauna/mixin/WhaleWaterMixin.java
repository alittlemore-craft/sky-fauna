package io.github.alittlemorecraft.sky_fauna.mixin;

import io.github.alittlemorecraft.sky_fauna.WhaleWalking;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.fluids.FluidType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
abstract class WhaleWaterMixin {
  @Shadow private FluidType forgeFluidTypeOnEyes;

  @Shadow
  protected abstract void setFluidTypeHeight(FluidType type, double height);

  @Inject(method = "updateFluidHeightAndDoFluidPushing()V", at = @At("RETURN"))
  private void skyFaunaPool(CallbackInfo info) {
    if ((Object) this instanceof Player player) {
      double depth = WhaleWalking.immersion(player);
      var water = NeoForgeMod.WATER_TYPE.value();
      if (depth > player.getFluidTypeHeight(water)) setFluidTypeHeight(water, depth);
    }
  }

  // Vanilla boosts a swimmer up a bank if the shifted body is dry and unobstructed.
  // A moving pool and its banks are invisible to the world's block queries.
  @Inject(method = "isFree(DDD)Z", at = @At("RETURN"), cancellable = true)
  private void skyFaunaBank(double x, double y, double z, CallbackInfoReturnable<Boolean> result) {
    if (result.getReturnValueZ()
        && (Object) this instanceof Player player
        && player.isInWater()
        && !WhaleWalking.freeToSurface(player, new Vec3(x, y, z))) result.setReturnValue(false);
  }

  @Inject(method = "updateFluidOnEyes", at = @At("RETURN"))
  private void skyFaunaEyes(CallbackInfo info) {
    if ((Object) this instanceof Player player
        && WhaleWalking.waterDepth(player, player.getEyePosition()) > 0)
      forgeFluidTypeOnEyes = NeoForgeMod.WATER_TYPE.value();
  }
}
