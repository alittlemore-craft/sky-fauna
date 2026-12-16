package io.github.alittlemorecraft.sky_fauna.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.alittlemorecraft.sky_fauna.WhaleWalking;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class WhaleCollisionMixin {
  @Unique private boolean skyFaunaSelfMotion;

  @Inject(method = "move", at = @At("HEAD"))
  private void skyFaunaMotion(MoverType type, Vec3 motion, CallbackInfo info) {
    skyFaunaSelfMotion = type == MoverType.SELF;
  }

  // Sable computes grounded state from collide's return value inside its own move hook.
  @ModifyReturnValue(method = "collide", at = @At("RETURN"))
  private Vec3 skyFaunaBack(Vec3 allowed) {
    if (skyFaunaSelfMotion && (Object) this instanceof Player player)
      return WhaleWalking.collide(player, allowed);
    return allowed;
  }
}
