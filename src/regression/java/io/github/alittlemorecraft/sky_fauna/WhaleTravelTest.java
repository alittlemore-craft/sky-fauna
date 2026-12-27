package io.github.alittlemorecraft.sky_fauna;

import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.phys.Vec3;

final class WhaleTravelTest {
  private static final WhaleFooting PLAYER = new WhaleFooting(.3, 1.8, .6);

  private WhaleTravelTest() {}

  static void run() {
    for (var form : WhaleVariant.values()) {
      jump(form, 0, 0);
      jump(form, 3, 0);
      tail(form);
      for (var size : WhaleSize.values()) checkBreath(form, size);
      toss(form, PLAYER, 1, WhaleSize.ADULT);
      toss(form, PLAYER, 1, WhaleSize.GIANT);
      toss(form, new WhaleFooting(.249, .975, .6), -1, WhaleSize.ADULT);
    }
    jump(WhaleVariant.STONE, 0, .09);
    remoteFooting();
  }

  private static void toss(WhaleVariant form, WhaleFooting player, int side, WhaleSize size) {
    var back = WhaleBack.of(form, size);
    var frame = back.frame(Vec3.ZERO, 0, size.factor(), 0, Vec3.ZERO, 0);
    var above = frame.lobe(side).add(0, 5, 0);
    var feet = above.add(player.move(frame, above, new Vec3(0, -10, 0)));
    if (!frame.tail(player.support(frame, feet, .003)))
      throw new AssertionError(form + " missing tail support");
    double takeoff = feet.y;
    var launch = new Vec3(0, WhaleTail.LAUNCH_SPEED, 0);
    boolean giant = size == WhaleSize.GIANT;
    double speed =
        giant ? WhaleTail.GIANT_SPEED : new ClientboundSetEntityMotionPacket(1, launch).getYa();
    for (int tick = 1; speed > 0; tick++) {
      feet = feet.add(player.move(frame, feet, new Vec3(0, speed, 0)));
      var next = back.frame(Vec3.ZERO, 0, size.factor(), tick * .05, Vec3.ZERO, 0);
      feet = feet.add(player.carry(frame, next, feet, false));
      frame = next;
      speed = (speed - .08) * .98F;
    }
    double rise = feet.y - takeoff;
    if (Math.abs(rise - (giant ? 100 : 15)) > .01)
      throw new AssertionError(form + " tail toss height " + rise);
  }

  private static void checkBreath(WhaleVariant form, WhaleSize size) {
    var back = WhaleBack.of(form, size);
    var rest = back.frame(Vec3.ZERO, 37, size.factor(), 0, Vec3.ZERO, 0, 0, 0);
    var raised = back.frame(Vec3.ZERO, 37, size.factor(), 0, Vec3.ZERO, 0, 0, 1);
    if (raised.blowhole().y < rest.blowhole().y + .08)
      throw new AssertionError("Head did not lift " + form + size);
    var start = raised.blowhole().add(0, .12, 0);
    var obstruction = raised.sweep(start, new Vec3(0, 3, 0), .03, .03);
    if (obstruction.fraction < 1) throw new AssertionError("Blocked breath " + form + size);
  }

  private static void remoteFooting() {
    var back = WhaleBack.of(WhaleVariant.STONE);
    var motion = new Vec3(0, 0, .1);
    boolean buried = false, floating = false;
    for (int tick = 0; tick < 120; tick++) {
      var frame = back.frame(Vec3.ZERO, 0, 1, tick * .05, motion, 0);
      for (var drop : new Vec3[] {new Vec3(.526, 16, 4.77), new Vec3(-2.7, 16, -10)}) {
        var feet = drop.add(PLAYER.move(frame, drop, new Vec3(0, -20, 0)));
        var travel = drop.z > 0 ? motion.scale(6) : Vec3.ZERO;
        var shown = back.frame(travel, 0, 1, (tick + 6) * .05, motion, 0);
        double lift = PLAYER.renderLift(shown, feet);
        buried |= drop.z > 0 && lift > .15;
        floating |= drop.z < 0 && lift < -.15;
        if (!PLAYER.supported(shown, feet.add(0, lift, 0), .003))
          throw new AssertionError("Remote feet missed surface " + feet + " offset " + lift);
      }
    }
    if (!buried || !floating) throw new AssertionError("Expected ledge and tail desync");
  }

  private static void jump(WhaleVariant form, int turn, double forward) {
    var back = WhaleBack.of(form);
    var motion = new Vec3(0, .02, .18);
    var frame = back.frame(Vec3.ZERO, 0, 1, 0, motion, 0);
    var drop = new Vec3(.55, 24, -3.5);
    var feet = drop.add(PLAYER.move(frame, drop, new Vec3(0, -26, 0)));
    int part = PLAYER.support(frame, feet, .003);
    if (part < 0 || frame.tail(part)) throw new AssertionError("Launch site " + form);
    var start = frame.local(part, feet);
    double speed = .42;
    for (int tick = 1; tick <= 18; tick++) {
      var step = new Vec3(0, speed, forward);
      var moved = PLAYER.move(frame, feet, step);
      feet = feet.add(moved);
      if (speed < 0 && moved.y != speed) {
        var delta = frame.local(part, feet).subtract(start);
        if (forward == 0 && delta.horizontalDistance() > .04 || forward > 0 && delta.z > -.4)
          throw new AssertionError(form + " landing drift " + delta + " with turn " + turn);
        return;
      }
      speed = (speed - .08) * .98;
      var next = back.frame(motion.scale(tick), tick * turn, 1, tick * .05, motion, turn);
      var carried = PLAYER.jumpMotion(frame, next, part, feet);
      if (carried == null) throw new AssertionError(form + " detached above whale at " + tick);
      feet = feet.add(carried);
      frame = next;
    }
    throw new AssertionError("Missed landing on " + form);
  }

  private static void tail(WhaleVariant form) {
    var back = WhaleBack.of(form);
    boolean rising = false, falling = false;
    var motion = new Vec3(.18, 0, 0);
    var frame = back.frame(Vec3.ZERO, 180, 1, 0, motion, 0);
    for (int tick = 1; tick <= 96; tick++) {
      var next = back.frame(motion.scale(tick), 180 + tick, 1, tick * .05, motion, 1);
      double step = next.strokeHeight() - frame.strokeHeight();
      rising |= step > .015;
      falling |= step < -.015;
      frame = next;
    }
    if (!rising || !falling) throw new AssertionError("Missing tail stroke on " + form);
    for (int side : new int[] {-1, 1}) {
      var top = frame.lobe(side).add(0, 5, 0);
      var hit = frame.sweep(top, new Vec3(0, -10, 0), 0, 0);
      if (!frame.tail(hit.part)) throw new AssertionError("Missing fluke " + form);
    }
    var tip = frame.flukes(0, 0, 0);
    var forward = frame.world(0, new Vec3(0, 0, 4)).subtract(frame.world(0, Vec3.ZERO));
    if (!WhaleTail.inWake(frame, tip.add(forward))
        || WhaleTail.inWake(frame, tip.subtract(forward)))
      throw new AssertionError("Wake position " + form);
  }
}
