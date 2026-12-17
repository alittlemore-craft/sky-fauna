package io.github.alittlemorecraft.sky_fauna;

import net.minecraft.world.phys.Vec3;

public final class WhaleEscapeTest {
  private WhaleEscapeTest() {}

  public static void main(String[] args) {
    for (float yaw : new float[] {0, 90, -43, 2432.8584F}) {
      for (double speed : new double[] {.18, .38}) {
        var forward = Vec3.directionFromRotation(0, yaw);
        var side = new Vec3(forward.z, 0, -forward.x);
        for (int sign : new int[] {-1, 1}) {
          // One side is initially blocked. After one probe both sides open, but
          // the tail needs three full probes of travel before the whale can turn.
          var escape = new WhaleEscape();
          double offset = 0;
          for (int probe = 0; probe < 3; probe++) {
            double start = offset;
            var step =
                escape.step(
                    forward,
                    speed,
                    v -> Math.abs(v.dot(side)) > .01 && start + sign * v.dot(side) * 6 >= 0);
            offset += sign * step.dot(side) * 6;
          }
          if (offset < speed * 17.99) throw new AssertionError("Reversed before clearing the tail");
          var rise = escape.step(forward, speed, v -> v.y > 0 || sign * v.dot(side) < -speed / 2);
          if (rise.y != speed) throw new AssertionError("Missed a vertical exit");
          if (escape.step(forward, speed, v -> false).lengthSqr() != 0)
            throw new AssertionError("Crossed a solid obstacle");
          if (escape.step(forward, speed, v -> v.y < 0).y != -speed)
            throw new AssertionError("Could not retreat from a dead end");
          escape.reset();
          if (escape.step(forward, speed, v -> true).dot(forward) >= 0)
            throw new AssertionError("Carried a previous turn into the next one");
        }
      }
    }
    System.out.println(
        "Whale escape passed for both sides, vertical exits, blocked routes and resets");
  }
}
