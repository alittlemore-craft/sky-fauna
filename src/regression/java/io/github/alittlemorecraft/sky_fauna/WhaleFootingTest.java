package io.github.alittlemorecraft.sky_fauna;

import io.github.alittlemorecraft.sky_fauna.client.WhaleAttachmentTest;
import java.io.IOException;
import net.minecraft.world.phys.Vec3;

public final class WhaleFootingTest {
  private static final WhaleFooting PLAYER = new WhaleFooting(.3, 1.8, .6);

  private static void require(boolean ok, String failure) {
    if (!ok) throw new AssertionError(failure);
  }

  private static WhaleBack.Frame still(WhaleVariant form) {
    return WhaleBack.of(form).frame(Vec3.ZERO, 0, 1, 0, Vec3.ZERO, 0);
  }

  private static void chainContacts(WhaleVariant form) {
    var body = WhaleBack.of(form);
    for (int turn : new int[] {0, -6, 6}) {
      var velocity = new Vec3(.18, .07, 0);
      var frame = body.frame(velocity, 180 + turn, 1, 1.35, velocity, turn);
      var pose = new WhaleSurfaces.Pose(frame);
      var center = frame.world(0, new Vec3(0, 4, -2));
      var top = frame.world(0, new Vec3(0, 20, -2));
      var bottom = frame.world(0, new Vec3(0, -10, -2));
      var side = frame.world(0, new Vec3(13, 4, -2));
      var leftFin =
          frame.hulls().stream().filter(hull -> hull.part() == 5).findFirst().orElseThrow();
      var fin = new Vec3(leftFin.center().x, leftFin.center().y, leftFin.center().z);
      crossing(form, pose, side, center);
      crossing(form, pose, top, bottom);
      crossing(form, pose, bottom, top);
      crossing(form, pose, fin.add(0, 5, 0), fin);
    }
  }

  private static void crossing(WhaleVariant form, WhaleSurfaces.Pose pose, Vec3 origin, Vec3 end) {
    var hit = pose.clip(origin, end);
    require(hit != null, form + " missing surface from " + origin);
    var cube = hit.solid();
    var local = cube.local(hit.position());
    require(cube.world(local).distanceToSqr(hit.position()) < 1e-12, form + " cube transform");
    require(
        cube.box().inflate(1e-5).contains(local) && !cube.box().deflate(1e-5).contains(local),
        form + " cube boundary");
    require(pose.contains(hit.position().subtract(hit.normal().scale(.001))), form + " inside");
    require(
        pose.sweepBlocked(
            origin, origin, end, (box, start, bend, target) -> box.clip(start, target).isPresent()),
        form + " swept cube");
  }

  private static void turns(WhaleVariant form) {
    var frame = still(form);
    var start = new Vec3(.55, 17, -3.5);
    var position = start.add(PLAYER.move(frame, start, new Vec3(0, -16, 0)));
    require(
        position.y > 4 && position.y < 12 && PLAYER.supported(frame, position, .001),
        form + " landing");
    var anchor = frame.relative(position);
    var materialPoint = position;
    for (int tick = 1; tick <= 120; tick++) {
      var motion = new Vec3(.18, .07, 0);
      var next = frame.back().frame(motion.scale(tick), tick * 12, 1, tick * .05, motion, 12);
      var previous = frame.relative(position);
      position = position.add(PLAYER.carry(frame, next, position, true));
      require(PLAYER.supported(next, position, .001), form + " lost footing at " + tick);
      materialPoint = frame.carry(next, 0, materialPoint);
      require(
          next.relative(materialPoint).distance(anchor) < 1e-5, form + " moving anchor at " + tick);
      // A banked ledge can meet an upright corner. Allow a lateral correction
      // only when the same stance at the old coordinates would be invalid.
      var local = next.relative(position);
      var planted = next.world(0, new Vec3(previous.x, local.y, previous.z));
      if (PLAYER.supported(next, planted, 1e-6))
        require(
            Math.hypot(local.x - previous.x, local.z - previous.z) < 1e-5,
            form + " drifted on clear ground at " + tick + " from " + previous + " to " + local);
      require(
          Math.hypot(local.x - anchor.x, local.z - anchor.z) < PLAYER.radius(),
          form
              + " moved off the original foothold at "
              + tick
              + " from "
              + anchor
              + " to "
              + local);
      frame = next;
    }
  }

  private static void joint(WhaleVariant form, double x, double z) {
    var back = WhaleBack.of(form);
    var origin = Vec3.ZERO;
    var motion = new Vec3(-.18, .07, 0);
    int yaw = 180;
    var frame = back.frame(origin, yaw, 1, 0, motion, 0);
    var start = new Vec3(x, 24, z);
    var feet = start.add(PLAYER.move(frame, start, new Vec3(0, -26, 0)));
    for (int tick = 1; tick <= 100; tick++) {
      int turn = tick < 20 || tick >= 80 ? 0 : tick < 50 ? 4 : -4;
      yaw += turn;
      motion = new Vec3(.18, .07, 0).yRot((float) Math.toRadians(-yaw));
      origin = origin.add(motion);
      var next = back.frame(origin, yaw, 1, tick * .05, motion, turn);
      feet = feet.add(PLAYER.carry(frame, next, feet, true));
      feet = feet.add(PLAYER.move(next, feet, new Vec3(0, -.0784, 0)));
      require(PLAYER.supported(next, feet, .003), form + " lost footing near joint at " + tick);
      frame = next;
    }
  }

  private static void surface() throws IOException {
    int misses = 0, total = 0;
    for (var form : WhaleVariant.values()) {
      int missed = 0, lost = 0, points = 0;
      var back = WhaleBack.of(form);
      for (int turn : new int[] {0, -8, 8}) {
        double t = turn == 0 ? 0 : 1.35;
        var velocity = new Vec3(.18, .07, 0);
        var frame = back.frame(Vec3.ZERO, 180, 1, t, velocity, turn);
        var next = back.frame(velocity, 180 + turn, 1, t + .05, velocity, turn);
        for (var point : WhaleAttachmentTest.surface(form, t, turn)) {
          points++;
          var start = new Vec3(point.x, 24, point.z);
          var landed = start.add(PLAYER.move(frame, start, new Vec3(0, -26, 0)));
          if (landed.y < point.y - .002 || !PLAYER.supported(frame, landed, .003)) {
            if (missed++ == 0) System.out.println(form + " miss at " + point + " -> " + landed);
            continue;
          }
          var carried = landed.add(PLAYER.carry(frame, next, landed, true));
          var idle = carried.add(PLAYER.move(next, carried, new Vec3(0, -.0784, 0)));
          if (!PLAYER.supported(next, carried, .003)
              || !PLAYER.supported(next, idle, .003)
              || idle.y < carried.y - .003) {
            if (lost++ == 0) System.out.println(form + " lost " + landed + " -> " + carried);
          }
        }
      }
      System.out.println(form + " points=" + points + " missed=" + missed + " lost=" + lost);
      misses += missed + lost;
      total += points;
    }
    require(misses == 0, misses + " failed surface samples of " + total);
  }

  public static void main(String[] args) throws IOException {
    WhaleMovementTest.run();
    WhaleTravelTest.run();
    WhaleSkeletonTest.run();
    joint(WhaleVariant.STONE, -3.5, -3.25);
    joint(WhaleVariant.ROOTED, -3.5, -3.25);
    joint(WhaleVariant.GRANITE, 2.25, -3.75);
    joint(WhaleVariant.CHALK, -1.5, -3.75);
    joint(WhaleVariant.MOSS, -4, -1.75);
    for (var form : WhaleVariant.values()) {
      turns(form);
      chainContacts(form);
    }
    surface();
    var granite = still(WhaleVariant.GRANITE);
    var under = new Vec3(2.8, 6, .8);
    require(
        new WhaleFooting(.3, 1.5, .6).supported(granite, under, .003), "Crouched under granite");
    require(
        granite.contact(under, .3, 1.8, .003).ceiling < 0,
        "Granite overhang must prevent standing");
    var moss = still(WhaleVariant.MOSS);
    var start = new Vec3(0, 8, 0);
    var standing = start.add(PLAYER.move(moss, start, new Vec3(0, -3, 0)));
    require(Math.abs(standing.y - 6.3125) < .001, "Moss landing height");
    var shelf = new Vec3(.75, 8, 0);
    require(
        Math.abs(shelf.add(PLAYER.move(moss, shelf, new Vec3(0, -3, 0))).y - 6.5) < .001,
        "Raised moss shelf");
    var raised = moss.back().frame(new Vec3(0, .07, 0), 0, 1, 0, Vec3.ZERO, 0);
    var air = standing.add(0, .02, 0);
    var caught = air.add(PLAYER.carry(moss, raised, air, false));
    require(PLAYER.supported(raised, caught, .001), "Rising whale crossed the player's feet");
    require(
        PLAYER.carry(moss, raised, standing.add(0, -.1, 0), false).equals(Vec3.ZERO),
        "Pulled up from below");
    var fungal = still(WhaleVariant.FUNGAL);
    var jump = new Vec3(0, 8.45, 2.6);
    var slide = PLAYER.move(fungal, jump, new Vec3(.25, .12, 0));
    require(slide.x == 0 && slide.y == .12, "Jump through a mushroom stem");
    var outside = new Vec3(8, 7, 0);
    require(!PLAYER.supported(moss, outside, .6), "Invisible ledge");
    require(PLAYER.move(moss, outside, new Vec3(0, -4, 0)).y == -4, "Fall past the edge");
    System.out.println("Whale walking passed for all forms, rising landings, growth and edges");
  }
}
