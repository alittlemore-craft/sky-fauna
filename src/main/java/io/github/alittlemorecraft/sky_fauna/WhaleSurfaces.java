package io.github.alittlemorecraft.sky_fauna;

import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/** Moving solid surfaces of living whales. Coordinates are in world space unless marked local. */
public final class WhaleSurfaces {
  private WhaleSurfaces() {}

  /** The local attachment sits 0.025 blocks outside the exact surface position. */
  public record Hit(SkyWhale whale, int part, Vec3 local, Vec3 position, Vec3 normal) {}

  public static List<SkyWhale> nearby(Level level, AABB bounds) {
    var normal = bounds.inflate(WhaleSize.REACH);
    return level.getEntitiesOfClass(
        SkyWhale.class,
        bounds.inflate(WhaleSize.TRIAL_REACH),
        whale ->
            whale.isAlive() && (whale.giantTrial() || normal.intersects(whale.getBoundingBox())));
  }

  public static Pose pose(SkyWhale whale, float partialTick) {
    return new Pose(
        whale.level().isClientSide ? whale.walking.render(partialTick) : whale.walking.current());
  }

  public record Crossing(Solid solid, Vec3 position, Vec3 normal) {}

  @FunctionalInterface
  public interface TriangleTest {
    boolean intersects(AABB box, Vec3 from, Vec3 bend, Vec3 to);
  }

  /** One pose for a complete path query, including visibility tests at interpolated client time. */
  public static final class Pose {
    private final WhaleBack.Frame frame;

    Pose(WhaleBack.Frame frame) {
      this.frame = frame;
    }

    public @Nullable Crossing clip(Vec3 start, Vec3 end) {
      var motion = end.subtract(start);
      var cast = frame.sweep(start, motion, 0, 0);
      return cast.hull == null
          ? null
          : new Crossing(new Solid(cast.hull), start.add(motion.scale(cast.fraction)), cast.normal);
    }

    public boolean contains(Vec3 point) {
      var cast = new WhaleHull.Cast(point, Vec3.ZERO, 0, 0);
      for (var hull : frame.hulls()) {
        if (hull.intersect(cast, 0, 1)) return true;
      }
      return false;
    }

    public boolean sweepBlocked(Vec3 from, Vec3 bend, Vec3 to, TriangleTest test) {
      var bounds = new AABB(from, bend).minmax(new AABB(bend, to));
      for (var hull : frame.hulls()) {
        if (!hull.overlaps(bounds)) continue;
        var solid = new Solid(hull);
        if (test.intersects(solid.box(), solid.local(from), solid.local(bend), solid.local(to)))
          return true;
      }
      return false;
    }
  }

  /** A cube's axes include its own rotation as well as the animated bone's transform. */
  public static final class Solid {
    private final WhaleHull hull;

    private Solid(WhaleHull hull) {
      this.hull = hull;
    }

    public int part() {
      return hull.part();
    }

    public AABB box() {
      var half = hull.half();
      return new AABB(-half.x, -half.y, -half.z, half.x, half.y, half.z);
    }

    public Vec3 local(Vec3 world) {
      var p = new Vector3d(world.x, world.y, world.z).sub(hull.center());
      hull.basis().inverse.transform(p);
      return new Vec3(p.x, p.y, p.z);
    }

    public Vec3 world(Vec3 local) {
      var p = new Vector3d(local.x, local.y, local.z);
      hull.basis().world.transform(p).add(hull.center());
      return new Vec3(p.x, p.y, p.z);
    }
  }

  public static @Nullable Hit clip(Level level, Vec3 start, Vec3 end) {
    Vec3 motion = end.subtract(start);
    Hit nearest = null;
    double fraction = 1;
    for (var whale : nearby(level, new AABB(start, end))) {
      var frame = whale.walking.current();
      var hit = frame.sweep(start, motion, 0, 0);
      if (hit.part < 0 || hit.fraction >= fraction) continue;
      fraction = hit.fraction;
      var position = start.add(motion.scale(fraction));
      var local = frame.local(hit.part, position.add(hit.normal.scale(.025)));
      nearest = new Hit(whale, hit.part, local, position, hit.normal);
    }
    return nearest;
  }

  /** Return the first upward-facing landing, accounting for the player's full footprint. */
  public static @Nullable Vec3 blinkHit(Player player, Vec3 from, Vec3 to) {
    var hit = clip(player.level(), from, to);
    if (hit == null || hit.normal().y < .6) return null;
    var contact =
        hit.whale()
            .walking
            .current()
            .contact(hit.position(), player.getBbWidth() * .5, player.getBbHeight(), .55);
    if (Math.abs(contact.floor) > .55) return null;
    // The caller tests clearance in the chosen pose, which may be lower than the current pose.
    return hit.position().add(0, contact.floor, 0);
  }

  /** Test an upright player box against each animated solid, excluding mere surface contact. */
  public static boolean intersects(Player player, AABB box) {
    double radius = Math.max(box.getXsize(), box.getZsize()) * .5;
    var cast = new WhaleHull.Cast(box.getBottomCenter(), Vec3.ZERO, radius, box.getYsize());
    for (var whale : nearby(player.level(), box)) {
      for (var hull : whale.walking.current().hulls()) {
        if (hull.overlaps(box) && hull.intersect(cast, 0, 1)) return true;
      }
    }
    return false;
  }

  public static @Nullable Vec3 resolve(SkyWhale whale, int part, Vec3 local) {
    var frame = whale.walking.current();
    return whale.isAlive() && frame.valid(part) ? frame.world(part, local) : null;
  }

  public static @Nullable Vec3 local(SkyWhale whale, int part, Vec3 world) {
    var frame = whale.walking.current();
    return whale.isAlive() && frame.valid(part) ? frame.local(part, world) : null;
  }

  public static @Nullable Vec3 resolve(SkyWhale whale, int part, Vec3 local, float partialTick) {
    var frame =
        whale.level().isClientSide ? whale.walking.render(partialTick) : whale.walking.current();
    return whale.isAlive() && frame.valid(part) ? frame.world(part, local) : null;
  }

  public static @Nullable Quaternionf orientation(SkyWhale whale, int part, float partialTick) {
    var frame =
        whale.level().isClientSide ? whale.walking.render(partialTick) : whale.walking.current();
    return whale.isAlive() && frame.valid(part) ? frame.orientation(part) : null;
  }

  /** Check an entire player movement segment against the whale, including both end poses. */
  private static boolean clear(SkyWhale whale, Vec3 fromFeet, Vec3 toFeet, Player player) {
    if (!whale.isAlive()) return false;
    var frame = whale.walking.current();
    double radius = player.getBbWidth() * .5, height = player.getBbHeight();
    return frame.contact(fromFeet, radius, height, .003).ceiling >= -.003
        && frame.contact(toFeet, radius, height, .003).ceiling >= -.003
        && frame.sweep(fromFeet, toFeet.subtract(fromFeet), radius, height).fraction >= 1 - 1e-6;
  }

  /** Limit a direct position correction that bypasses Entity.move. */
  public static Vec3 restrict(Player player, Vec3 worldMotion) {
    double fraction = 1;
    for (var whale : WhaleWalking.nearby(player, worldMotion)) {
      var hit =
          whale
              .walking
              .current()
              .sweep(
                  player.position(), worldMotion, player.getBbWidth() * .5, player.getBbHeight());
      fraction = Math.min(fraction, hit.fraction);
    }
    return fraction == 1 ? worldMotion : worldMotion.scale(fraction);
  }

  /** Find room to stand after pulling vertically up to a lip then moving over it. */
  public static @Nullable Vec3 landing(SkyWhale whale, Vec3 anchor, Vec3 feet, Player player) {
    if (!whale.isAlive() || whale.level() != player.level()) return null;
    var frame = whale.walking.current();
    var inward = anchor.subtract(feet).multiply(1, 0, 1).normalize();
    double radius = player.getBbWidth() * .5;
    for (double depth : new double[] {radius + .1, .12, .6}) {
      Vec3 probe = anchor.add(inward.scale(depth));
      var support = frame.contact(probe, radius, player.getBbHeight(), .55);
      if (support.floor < -.55 || support.floor > support.ceiling) continue;
      Vec3 target = probe.add(0, support.floor, 0);
      double rise = target.y - feet.y;
      if (rise < -.1
          || rise > player.getBbHeight() + .6
          || target.subtract(feet).horizontalDistance() > 1.5) continue;
      Vec3 above = feet.add(0, rise, 0);
      if (open(whale, player, feet, above) && open(whale, player, above, target)) return target;
    }
    return null;
  }

  /**
   * Check a boarding step from the previous foothold carried to the current pose. Terrain and other
   * whales see the player's actual world displacement.
   */
  public static boolean transfer(SkyWhale whale, Player player, Vec3 carriedFrom, Vec3 to) {
    return clear(whale, carriedFrom, to, player)
        && clearWorld(whale, player, player.position(), to);
  }

  private static boolean open(SkyWhale whale, Player player, Vec3 from, Vec3 to) {
    return clear(whale, from, to, player) && clearWorld(whale, player, from, to);
  }

  private static boolean clearWorld(SkyWhale whale, Player player, Vec3 from, Vec3 to) {
    var level = player.level();
    for (var other : nearby(level, new AABB(from, to)))
      if (other != whale && !clear(other, from, to, player)) return false;
    var box = player.getBoundingBox().move(from.subtract(player.position()));
    var delta = to.subtract(from);
    var allowed =
        Entity.collideBoundingBox(
            player, delta, box, level, level.getEntityCollisions(player, box.expandTowards(delta)));
    return allowed.distanceToSqr(delta) < 1e-10 && level.noCollision(player, box.move(delta));
  }
}
