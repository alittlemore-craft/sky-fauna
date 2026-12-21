package io.github.alittlemorecraft.sky_fauna.mixin;

import io.github.alittlemorecraft.sky_fauna.WhaleWalking;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LivingEntity.class)
abstract class WhaleStrideMixin {
  // Sable can replace the input to this method at its call site.
  @ModifyVariable(method = "updateWalkAnimation", at = @At("HEAD"), argsOnly = true)
  private float skyFaunaStride(float distance) {
    return (Object) this instanceof Player player
        ? WhaleWalking.stride(player, distance)
        : distance;
  }
}
