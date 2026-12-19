package io.github.alittlemorecraft.sky_fauna;

import io.github.alittlemorecraft.sky_fauna.client.WhaleAttachmentTest;
import java.io.IOException;
import java.util.List;
import net.minecraft.world.phys.Vec3;

final class WhaleMovementTest {
  private WhaleMovementTest() {}

  static void run() throws IOException {
    hollow();
    minecart();
    passingFlank();
    for (WhaleFooting player :
        new WhaleFooting[] {
          new WhaleFooting(.3, 1.8, .6),
          new WhaleFooting(.3 * 1.08, 1.8 * .83, .6),
          new WhaleFooting(.3 * .94, 1.8 * 1.06, .6),
          new WhaleFooting(.3 * .83, 1.8 * .65, .6)
        }) {
      chalk(player, -1, -1.75, -.105, 0, -1);
      chalk(player, -1, -3.5, 0, .105, 3);
      chalk(player, -1, -3.25, -.105, 0, 3);
      chalk(player, -.8, -2.75, 0, -.105, 3);
    }
    for (var form : WhaleVariant.values()) {
      lostContact(form);
      impacts(form);
    }
  }

  private static void minecart() {
    var frame = WhaleBack.of(WhaleVariant.BADLANDS).frame(Vec3.ZERO, 180, 1, 0, Vec3.ZERO, 0);
    // The unobstructed outer rim is eight model pixels above the inside floor.
    var player = new WhaleFooting(.3, 1.8, .6);
    var drop = new Vec3(-75, 88, -47).scale(1. / 16);
    var rim = drop.add(player.move(frame, drop, new Vec3(0, -3, 0)));
    var base = frame.sweep(new Vec3(-66, 88, -47).scale(1. / 16), new Vec3(0, -2, 0), 0, 0);
    if (Math.abs(rim.y - 76. / 16) > 1e-5
        || base.part < 0
        || Math.abs(base.fraction - 20. / 32) > 1e-5)
      throw new AssertionError("Missing badlands cart rim or floor " + rim + " " + base.fraction);
  }

  private static void passingFlank() {
    var back = WhaleBack.of(WhaleVariant.STONE);
    var player = new WhaleFooting(.3, 1.8, .6);
    var frame = back.frame(Vec3.ZERO, 180, 1, 0, Vec3.ZERO, 0);
    var motion = new Vec3(.18, 0, 0);
    var next = back.frame(motion, 180, 1, 0, Vec3.ZERO, 0);
    var start = new Vec3(12, 4, 0);
    var toward = new Vec3(-12, 0, 0);
    var cast = frame.sweep(start, toward, player.radius(), player.height());
    if (cast.part < 0 || cast.normal.x < .99) throw new AssertionError("Missing stone flank");
    var feet = start.add(toward.scale(cast.fraction)).add(.03, 0, 0);
    var pushed = player.carry(frame, next, feet, false);
    if (Math.abs(pushed.x - .15) > 1e-5
        || next.contact(feet.add(pushed), player.radius(), player.height(), 0).ceiling < -.003)
      throw new AssertionError("Moving whale crossed a stationary player " + pushed);
  }

  private static void hollow() {
    var back = WhaleBack.of(WhaleVariant.CHALK);
    var frame = back.frame(Vec3.ZERO, 180, 1, 0, Vec3.ZERO, 0);
    var start = new Vec3(-1.82, 141.0 / 16, -35.5 / 16);
    var feet = start;
    var player = new WhaleFooting(.3 * .83, 1.8 * .65, .6);
    for (int i = 0; i < 18; i++) {
      feet = feet.add(player.move(frame, feet, new Vec3(.1, -.0784, 0)));
    }
    if (feet.x < -.4 || Math.abs(feet.y - 139.0 / 16) > .0001)
      throw new AssertionError("Missed the solid floor inside the chalk opening " + feet);
    // A human cannot walk through the same low roof.
    var human = new WhaleFooting(.3, 1.8, .6);
    if (human.move(frame, start, new Vec3(.6, -.0784, 0)).x != 0)
      throw new AssertionError("Entered the chalk opening without headroom");
    for (int tick = 1; tick <= 140; tick++) {
      Vec3 motion = new Vec3(.18, .07, 0);
      int turn = tick < 70 ? 4 : -4;
      var next =
          back.frame(
              motion.scale(tick),
              180 + 4 * Math.min(tick, 138 - tick),
              1,
              tick * .05,
              motion,
              turn);
      feet = feet.add(player.carry(frame, next, feet, true));
      feet = feet.add(player.move(next, feet, new Vec3(0, -.0784, 0)));
      if (!player.supported(next, feet, .003) || Math.abs(next.relative(feet).y - 139.0 / 16) > .1)
        throw new AssertionError(
            "Lost chalk opening support at " + tick + " " + next.relative(feet));
      frame = next;
    }
  }

  private static void chalk(
      WhaleFooting player, double x, double z, double dx, double dz, int jump) {
    var back = WhaleBack.of(WhaleVariant.CHALK);
    var origin = Vec3.ZERO;
    Vec3 motion = new Vec3(.18, .07, 0);
    float yaw = 180;
    var frame = back.frame(origin, yaw, 1, 0, motion, 0);
    var start = new Vec3(x, 24, z);
    var feet = start.add(player.move(frame, start, new Vec3(0, -26, 0)));
    double speed = -.0784;
    boolean grounded = true;
    for (int tick = 1; tick < 100; tick++) {
      int turn = tick < 10 ? 0 : tick < 30 ? 4 : tick < 50 ? -4 : 0;
      yaw += turn;
      motion = new Vec3(.18, .07, 0).yRot((float) Math.toRadians(-yaw));
      origin = origin.add(motion);
      var next = back.frame(origin, yaw, 1, tick * .05, motion, turn);
      if (tick == jump) {
        speed = .42;
        grounded = false;
      }
      if (grounded || speed <= 0) feet = feet.add(player.carry(frame, next, feet, grounded));
      var step = tick <= 12 ? new Vec3(dx, speed, dz) : new Vec3(0, speed, 0);
      var applied = player.move(next, feet, step);
      feet = feet.add(applied);
      grounded = applied.y != speed && speed < 0;
      speed = ((applied.y == speed ? speed : 0) - .08) * .98;
      var local = next.relative(feet);
      if (Math.abs(local.x) < 1.6 && local.z > -4.1 && local.z < .5 && local.y < 6.85)
        throw new AssertionError("Fell into chalk hump at " + tick + " " + local + " " + player);
      frame = next;
    }
  }

  private static void lostContact(WhaleVariant form) {
    var player = new WhaleFooting(.3, 1.8, .6);
    var back = WhaleBack.of(form);
    var frame = back.frame(Vec3.ZERO, 180, 1, 0, Vec3.ZERO, 0);
    var rising = back.frame(new Vec3(0, .07, 0), 180, 1, .05, new Vec3(0, .07, 0), 0);
    var start = new Vec3(0, 24, -2);
    var landing = start.add(player.move(frame, start, new Vec3(0, -26, 0)));
    var feet = landing.add(0, .02, 0);
    var movement = player.move(rising, feet, new Vec3(0, -.0784, 0));
    if (!player.supported(rising, feet.add(movement), .003))
      throw new AssertionError(
          "Missed rising surface " + form + " at " + feet + " movement " + movement);
  }

  private static void impacts(WhaleVariant form) throws IOException {
    var player = new WhaleFooting(.3, 1.8, .6);
    var back = WhaleBack.of(form);
    var below = new Vec3(.127, -14, -11.863);
    var up = new Vec3(0, 32, 0);
    for (float song : new float[] {0, .5F, 1}) {
      var frame = back.frame(Vec3.ZERO, 180, 1, 0, Vec3.ZERO, 0, song);
      var top = new Vec3(.15, 22, -2);
      var feet = top.add(player.move(frame, top, new Vec3(0, -26, 0)));
      var higher = back.frame(new Vec3(0, .35, 0), 180, 1, 0, Vec3.ZERO, 0, song);
      if (player.blocksPacket(List.of(higher, frame), top, feet))
        throw new AssertionError("Rejected delayed landing on " + form);
      if (!player.blocksPacket(List.of(higher, frame), feet, new Vec3(.15, 3, -2)))
        throw new AssertionError("Accepted embedded player on " + form);
      if (!player.blocksPacket(List.of(higher, frame), top, top.add(0, -30, 0)))
        throw new AssertionError("Accepted fall through " + form);
      var underside = WhaleAttachmentTest.underside(form, song, below);
      var hit = frame.sweep(below, up, 0, 0);
      var contact = below.add(up.scale(hit.fraction));
      if (hit.part < 0 || Math.abs(contact.y - underside) > .0001 || hit.normal.y >= 0)
        throw new AssertionError(
            "Jaw miss on " + form + " at " + song + " " + contact + " vs " + underside);
      var jump = player.move(frame, below, up);
      if (below.y + jump.y + player.height() > underside + .0001)
        throw new AssertionError("Jump through singing jaw on " + form);
      var next = back.frame(new Vec3(.18, .07, 0), 192, 1, .05, new Vec3(.18, .07, 0), 12, song);
      var local = frame.local(hit.part, contact);
      var carried = frame.carry(next, hit.part, contact);
      if (next.local(hit.part, carried).distanceToSqr(local) > 1e-10)
        throw new AssertionError("Lost moving attachment on " + form);
      for (int sign : new int[] {-1, 1}) {
        var side = new Vec3(sign * 16, 3, -2);
        var crossing = new Vec3(-sign * 32, 0, 0);
        var stopped = player.move(frame, side, crossing);
        if (stopped.equals(crossing)) throw new AssertionError("Crossed whale flank " + form);
      }
    }
  }
}
