package io.github.alittlemorecraft.sky_fauna;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Matrix4d;
import org.joml.Vector3d;

/** Continuous separating-axis test between a world-aligned player and an animated cuboid. */
record WhaleHull(int part, Vector3d center, Vector3d half, Basis basis) {
  private static final double EPS = 1e-8;

  private record Axis(Vec3 normal, double x, double y, double z) {
    double extent(Vector3d half) {
      return x * half.x + y * half.y + z * half.z;
    }
  }

  static final class Basis {
    private static final List<Vector3d> WORLD =
        List.of(new Vector3d(1, 0, 0), new Vector3d(0, 1, 0), new Vector3d(0, 0, 1));
    private final List<Axis> axes = new ArrayList<>(15);
    final Matrix3d world;
    final Matrix3d inverse;

    Basis(Matrix4d transform) {
      world = new Matrix3d(transform);
      inverse = world.invert(new Matrix3d());
      var edges = new Vector3d[3];
      for (int i = 0; i < 3; i++)
        edges[i] = transform.transformDirection(WORLD.get(i), new Vector3d());
      for (var axis : WORLD) add(axis, edges);
      for (int i = 0; i < 3; i++) {
        add(edges[i].cross(edges[(i + 1) % 3], new Vector3d()), edges);
        for (var world : WORLD) add(edges[i].cross(world, new Vector3d()), edges);
      }
    }

    private void add(Vector3d axis, Vector3d[] edges) {
      if (axis.lengthSquared() < EPS * EPS) return;
      var n = axis.normalize(new Vector3d());
      axes.add(
          new Axis(
              new Vec3(n.x, n.y, n.z),
              Math.abs(n.dot(edges[0])),
              Math.abs(n.dot(edges[1])),
              Math.abs(n.dot(edges[2]))));
    }
  }

  static final class Cast {
    final Vec3 center;
    final Vec3 motion;
    final double radius;
    final double halfHeight;
    double low, high;
    Vec3 incoming;
    double fraction = 1;
    int part = -1;
    WhaleHull hull;
    Vec3 normal;

    Cast(Vec3 feet, Vec3 motion, double radius, double height) {
      this.center = feet.add(0, height * .5, 0);
      this.motion = motion;
      this.radius = radius;
      this.halfHeight = height * .5;
    }
  }

  boolean overlaps(AABB box) {
    var axes = basis.axes;
    double dx = axes.get(0).extent(half);
    double dy = axes.get(1).extent(half);
    double dz = axes.get(2).extent(half);
    return box.intersects(
        center.x - dx, center.y - dy, center.z - dz, center.x + dx, center.y + dy, center.z + dz);
  }

  boolean intersect(Cast cast, double min, double max) {
    double dx = cast.center.x - center.x,
        dy = cast.center.y - center.y,
        dz = cast.center.z - center.z;
    Vec3 incoming = null;
    cast.low = Double.NEGATIVE_INFINITY;
    cast.high = Double.POSITIVE_INFINITY;
    for (int i = 0; i < basis.axes.size(); i++) {
      var axis = basis.axes.get(i);
      var n = axis.normal;
      double extent =
          axis.extent(half)
              + cast.radius * (Math.abs(n.x) + Math.abs(n.z))
              + cast.halfHeight * Math.abs(n.y);
      double offset = n.x * dx + n.y * dy + n.z * dz;
      double speed = n.dot(cast.motion);
      if (Math.abs(speed) < EPS) {
        if (Math.abs(offset) >= extent - EPS) return false;
      } else {
        double middle = -offset / speed, span = extent / Math.abs(speed);
        if (middle - span > cast.low) {
          cast.low = middle - span;
          incoming = n;
        }
        cast.high = Math.min(cast.high, middle + span);
        if (cast.high <= Math.max(min, cast.low) + EPS || cast.low >= max) return false;
      }
    }
    if (min == 0 && incoming != null)
      cast.incoming = incoming.dot(cast.motion) > 0 ? incoming.reverse() : incoming;
    return true;
  }
}
