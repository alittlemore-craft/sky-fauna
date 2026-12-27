package io.github.alittlemorecraft.sky_fauna;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

record WhaleFooting(double radius, double height, double stepHeight) {
  private static final double CONTACT = .003;

  private WhaleBack.Contact query(WhaleBack.Frame frame, Vec3 feet, double limit) {
    return frame.contact(feet, radius, height, limit);
  }

  boolean supported(WhaleBack.Frame frame, Vec3 position, double distance) {
    return support(frame, position, distance) >= 0;
  }

  double immersion(WhaleBack.Frame frame, Vec3 feet) {
    return frame.waterDepth(feet, radius - .001, height - .001);
  }

  boolean freeToSurface(WhaleBack.Frame frame, Vec3 feet) {
    return immersion(frame, feet) == 0 && query(frame, feet, 0).ceiling >= -1e-6;
  }

  int support(WhaleBack.Frame frame, Vec3 position, double distance) {
    var hit = query(frame, position, distance);
    return Math.abs(hit.floor) <= distance && hit.ceiling >= hit.floor - CONTACT ? hit.part : -1;
  }

  double renderLift(WhaleBack.Frame frame, Vec3 feet) {
    var hit = query(frame, feet, 1);
    return Math.abs(hit.floor) <= 1 && hit.ceiling >= hit.floor - CONTACT ? hit.floor : 0;
  }

  // Apply platform motion separately from air friction. Retain the launch point's local
  // coordinates while the player's own movement and gravity advance normally.
  @Nullable
  Vec3 jumpMotion(WhaleBack.Frame previous, WhaleBack.Frame current, int part, Vec3 feet) {
    var below = query(previous, feet, CONTACT);
    if (below.floor < -2.75 || below.ceiling < -CONTACT) return null;
    var anchor = feet.add(0, below.floor, 0);
    var shift = previous.carry(current, part, anchor).subtract(anchor);
    if (shift.lengthSqr() > 36) return null;
    var moved = feet.add(shift);
    if (query(current, moved, CONTACT).ceiling < -CONTACT)
      return current.escape(moved, radius, height).subtract(feet);
    return shift;
  }

  // A packet describes the client's interpolated pose. Only reject a crossing
  // when every recent pose puts the destination or the path inside the whale.
  boolean blocksPacket(Iterable<WhaleBack.Frame> frames, Vec3 start, Vec3 target) {
    double margin = Math.min(.1, Math.min(height * .2, radius * .5));
    var from = start.add(0, margin, 0);
    var to = target.add(0, margin, 0);
    var motion = target.subtract(start);
    boolean entered = false;
    for (var frame : frames) {
      boolean overlap =
          frame.contact(to, radius - margin, height - 2 * margin, 0).ceiling < -CONTACT;
      if (!overlap
          && (motion.lengthSqr() <= 1
              || frame.sweep(from, motion, radius - margin, height - 2 * margin).part < 0))
        return false;
      if (!entered
          && frame.contact(from, radius - margin, height - 2 * margin, 0).ceiling >= -CONTACT)
        entered = true;
    }
    return entered;
  }

  Vec3 carry(WhaleBack.Frame previous, WhaleBack.Frame current, Vec3 position, boolean grounded) {
    if (immersion(previous, position) > 0) {
      var moved = previous.carry(current, 0, position);
      if (query(current, moved, CONTACT).ceiling < -CONTACT)
        moved = current.escape(moved, radius, height);
      return moved.subtract(position);
    }
    double tolerance = grounded ? CONTACT : 1e-6;
    var before = query(previous, position, tolerance);
    if (Math.abs(before.floor) <= tolerance && before.ceiling >= -tolerance) {
      var next = previous.carry(current, before.part, position);
      return settle(current, next, before.part).subtract(position);
    }
    if (before.ceiling < -CONTACT) return Vec3.ZERO;
    // A moving flank may cross a stationary player, including during a jump.
    var push = current.push(previous, position, radius, height);
    var moved = position.add(push);
    if (query(current, moved, CONTACT).ceiling < -CONTACT) {
      return current.escape(moved, radius, height).subtract(position);
    }
    return push;
  }

  private Vec3 settle(WhaleBack.Frame frame, Vec3 feet, int part) {
    // When a rotating bank brushes the corner of the upright hitbox, prefer
    // the nearest free side over stepping onto the neighbouring block.
    if (frame.rigidHabitat(part) && query(frame, feet, CONTACT).ceiling < -CONTACT) {
      var clear = frame.escape(feet, radius, height);
      if (clear.distanceToSqr(feet) <= radius * radius / 16 && supported(frame, clear, 1e-6))
        return clear;
    }
    // Keep the planted point on a banked support. The upright player's
    // footprint changes as it turns, so the center can rise above that point.
    Vec3 vertical =
        frame.world(part, new Vec3(0, 1, 0)).subtract(frame.world(part, Vec3.ZERO)).normalize();
    if (vertical.y > .7) {
      var local = frame.contact(feet, vertical, radius, height, stepHeight);
      if (Math.abs(local.floor) <= stepHeight && local.floor <= local.ceiling) {
        var aligned = feet.add(vertical.scale(local.floor));
        if (supported(frame, aligned, 1e-6)) return aligned;
      }
    }
    var hit = query(frame, feet, stepHeight);
    if (Math.abs(hit.floor) <= stepHeight && hit.floor <= hit.ceiling)
      return feet.add(0, hit.floor, 0);

    // A fin or overhang can press sideways into a stationary player during a turn.
    // Search outward from the joint for the nearest clear stance before abandoning support.
    double reach = stepHeight + radius;
    for (int ring = 1; ring <= 12; ring++) {
      double distance = ring * radius / 4;
      for (int i = 0; i < 16; i++) {
        double angle = i * Math.PI / 8;
        var target = feet.add(distance * Math.cos(angle), 0, distance * Math.sin(angle));
        hit = query(frame, target, reach);
        if (Math.abs(hit.floor) <= reach && hit.floor <= hit.ceiling)
          return target.add(0, hit.floor, 0);
      }
    }
    return frame.escape(feet, radius, height);
  }

  Vec3 move(WhaleBack.Frame frame, Vec3 position, Vec3 motion) {
    var here = query(frame, position, CONTACT);
    if (here.ceiling < -CONTACT) {
      var raised = query(frame, position, stepHeight);
      var safe =
          raised.floor > 0 && raised.floor <= raised.ceiling
              ? position.add(0, raised.floor, 0)
              : frame.escape(position, radius, height);
      var restored = query(frame, safe, CONTACT);
      return safe.subtract(position)
          .add(resolve(frame, safe, Math.abs(restored.floor) <= CONTACT, motion));
    }
    return resolve(frame, position, Math.abs(here.floor) <= CONTACT, motion);
  }

  private Vec3 resolve(WhaleBack.Frame frame, Vec3 feet, boolean standing, Vec3 motion) {
    if (motion.horizontalDistanceSqr() > 0) {
      var horizontal = new Vec3(motion.x, 0, motion.z);
      if (standing && motion.y <= 0) {
        var target = query(frame, feet.add(horizontal), stepHeight);
        if (Math.abs(target.floor) <= stepHeight && target.floor <= target.ceiling) {
          double up = Math.max(0, target.floor);
          if (query(frame, feet, CONTACT).ceiling >= up
              && clear(frame, feet.add(0, up, 0), horizontal))
            return horizontal.add(0, target.floor, 0);
        }
      }
      if (!clear(frame, feet, horizontal)) {
        if (motion.x != 0 && motion.z != 0) {
          var slide = resolve(frame, feet, standing, new Vec3(motion.x, motion.y, 0));
          if (slide.x != 0) return slide;
          return resolve(frame, feet, standing, new Vec3(0, motion.y, motion.z));
        }
        return resolve(frame, feet, standing, new Vec3(0, motion.y, 0));
      }
    }
    var hit = query(frame, feet.add(motion.x, 0, motion.z), CONTACT);
    double vertical =
        motion.y > 0 ? Math.min(motion.y, hit.ceiling) : Math.max(motion.y, hit.floor);
    return vertical == motion.y ? motion : new Vec3(motion.x, vertical, motion.z);
  }

  private boolean clear(WhaleBack.Frame frame, Vec3 from, Vec3 motion) {
    return frame.sweep(from, motion, radius, height).fraction >= 1 - 1e-6;
  }
}
