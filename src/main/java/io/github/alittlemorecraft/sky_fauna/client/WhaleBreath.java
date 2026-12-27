package io.github.alittlemorecraft.sky_fauna.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.world.phys.Vec3;

public final class WhaleBreath {
  private WhaleBreath() {}

  public static boolean extendRange(Vec3 point) {
    var client = Minecraft.getInstance();
    // The whole giant fits in view beyond the normal 32-block particle cutoff.
    if (client.options.particles().get() != ParticleStatus.ALL) return false;
    double distance = client.gameRenderer.getMainCamera().getPosition().distanceToSqr(point);
    return distance > 32 * 32 && distance <= 64 * 64;
  }
}
