package io.github.alittlemorecraft.sky_fauna;

import java.util.function.Predicate;
import net.minecraft.world.phys.Vec3;

/** A blocked turn can take several probes of sideways travel before the tail clears. */
final class WhaleEscape {
  private Vec3 direction = Vec3.ZERO;

  void reset() {
    direction = Vec3.ZERO;
  }

  Vec3 step(Vec3 forward, double speed, Predicate<Vec3> clear) {
    if (direction != Vec3.ZERO && clear.test(direction.scale(speed))) return direction.scale(speed);

    var side = new Vec3(forward.z, 0, -forward.x);
    var up = new Vec3(0, 1, 0);
    for (var candidate :
        new Vec3[] {forward.reverse(), side, side.reverse(), up, up.reverse(), forward}) {
      // Try perpendicular exits before retracing the step that brought us here.
      if (Math.abs(candidate.dot(direction)) > .5) continue;
      var velocity = candidate.scale(speed);
      if (clear.test(velocity)) {
        direction = candidate;
        return velocity;
      }
    }
    if (direction != Vec3.ZERO && clear.test(direction.scale(-speed))) {
      direction = direction.reverse();
      return direction.scale(speed);
    }
    return Vec3.ZERO;
  }
}
