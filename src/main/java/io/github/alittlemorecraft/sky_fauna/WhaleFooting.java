package io.github.alittlemorecraft.sky_fauna;

import net.minecraft.world.phys.Vec3;

record WhaleFooting(double radius, double height, double stepHeight) {
  private static final double CONTACT = .003;

  private WhaleBack.Contact query(WhaleBack.Frame frame, Vec3 feet, double limit) {
    return frame.contact(feet, radius, height, limit);
  }

  boolean supported(WhaleBack.Frame frame, Vec3 position, double distance) {
    var hit = query(frame, position, distance);
    return Math.abs(hit.floor) <= distance && hit.ceiling >= hit.floor - CONTACT;
  }

  Vec3 carry(WhaleBack.Frame previous, WhaleBack.Frame current, Vec3 position, boolean grounded) {
    var before = query(previous, position, CONTACT);
    if (Math.abs(before.floor) <= CONTACT && before.ceiling >= -CONTACT) {
      var next = previous.carry(current, before.part, position);
      return settle(current, next).subtract(position);
    }
    if (grounded || before.ceiling < 0) return Vec3.ZERO;
    var hit = query(current, position, stepHeight);
    if (hit.floor <= 0 || hit.floor > hit.ceiling || before.floor == Double.NEGATIVE_INFINITY)
      return Vec3.ZERO;
    return new Vec3(0, hit.floor, 0);
  }

  private Vec3 settle(WhaleBack.Frame frame, Vec3 feet) {
    var hit = query(frame, feet, stepHeight);
    if (Math.abs(hit.floor) <= stepHeight && hit.floor <= hit.ceiling)
      return feet.add(0, hit.floor, 0);

    // A fin or overhang can press sideways into a stationary player during a turn.
    // Search within one footprint for the nearest clear stance on the joint.
    double reach = stepHeight + radius;
    for (int ring = 1; ring <= 8; ring++) {
      double distance = ring * radius / 4;
      for (int i = 0; i < 8; i++) {
        double angle = i * Math.PI / 4;
        var target = feet.add(distance * Math.cos(angle), 0, distance * Math.sin(angle));
        hit = query(frame, target, reach);
        if (Math.abs(hit.floor) <= reach && hit.floor <= hit.ceiling)
          return target.add(0, hit.floor, 0);
      }
    }
    return feet;
  }

  Vec3 move(WhaleBack.Frame frame, Vec3 position, Vec3 motion) {
    var here = query(frame, position, CONTACT);
    if (here.ceiling < -CONTACT) return motion;
    return resolve(frame, position, Math.abs(here.floor) <= CONTACT, motion);
  }

  private Vec3 resolve(WhaleBack.Frame frame, Vec3 feet, boolean standing, Vec3 move) {
    double step = standing && move.y <= 0 && move.horizontalDistanceSqr() > 0 ? stepHeight : 0;
    var target = feet.add(move.x, 0, move.z);
    var hit = query(frame, target, step + CONTACT);
    if ((hit.ceiling < -CONTACT || hit.floor > hit.ceiling) && move.horizontalDistanceSqr() > 0) {
      if (move.x != 0 && move.z != 0) {
        var slide = resolve(frame, feet, standing, new Vec3(move.x, move.y, 0));
        if (slide.x != 0) return slide;
        return resolve(frame, feet, standing, new Vec3(0, move.y, move.z));
      }
      return resolve(frame, feet, standing, new Vec3(0, move.y, 0));
    }
    if (move.y > 0) {
      if (hit.ceiling >= 0 && hit.ceiling < move.y) return new Vec3(move.x, hit.ceiling, move.z);
      return move;
    }
    if (hit.floor > hit.ceiling || hit.floor < Math.min(move.y, -step)) return move;
    return new Vec3(move.x, hit.floor, move.z);
  }
}
