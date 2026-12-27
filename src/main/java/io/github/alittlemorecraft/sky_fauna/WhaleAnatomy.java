package io.github.alittlemorecraft.sky_fauna;

import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class WhaleAnatomy {
  static final List<AABB> HIT_SECTIONS =
      List.of(
          new AABB(-2.8, 0.6, 2.5, 2.8, 5.2, 8.3),
          new AABB(-2.3, 1.4, -4.4, 2.3, 4.8, -1.5),
          new AABB(-1.4, 1.3, -9.1, 1.4, 4.2, -4.2),
          new AABB(-4.3, 1.3, -11.9, 4.3, 4.1, -8.7),
          new AABB(1.8, 0.5, -2.0, 7.0, 3.4, 2.0),
          new AABB(-7.0, 0.5, -2.0, -1.8, 3.4, 2.0));

  private static final List<AABB> CALF_PARTS =
      List.of(
          new AABB(-3.2, 0, 2.5, 3.2, 5.7, 8.5),
          HIT_SECTIONS.get(1),
          HIT_SECTIONS.get(2),
          HIT_SECTIONS.get(3),
          new AABB(1.8, .5, -2, 4.48, 3.4, 2),
          new AABB(-4.48, .5, -2, -1.8, 3.4, 2));

  private static final List<AABB> GIANT_PARTS =
      List.of(
          new AABB(-4.1, .6, 2.5, 4.1, 5.2, 11.8),
          new AABB(-3.3, 1.4, -4.4, 3.3, 4.8, -1.5),
          new AABB(-2, 1.3, -9.1, 2, 4.2, -4.2),
          new AABB(-6.2, 1.3, -11.9, 6.2, 4.1, -8.7),
          new AABB(2.9, .5, -2, 8.1, 3.4, 2),
          new AABB(-8.1, .5, -2, -2.9, 3.4, 2));

  private WhaleAnatomy() {}

  public static List<AABB> clearance(WhaleVariant form, Vec3 origin, float yaw, float scale) {
    return WhaleDecorationClearance.at(form, origin, yaw, scale);
  }

  static List<AABB> trialClearance(WhaleBack back, Vec3 origin, float yaw, float scale) {
    return back.envelope().stream().map(box -> rotate(box, origin, yaw, scale)).toList();
  }

  static List<AABB> hitBounds(Vec3 origin, float yaw, float scale, WhaleSize size, boolean trial) {
    var sections = trial ? GIANT_PARTS : size == WhaleSize.CALF ? CALF_PARTS : HIT_SECTIONS;
    return sections.stream().map(box -> rotate(box, origin, yaw, scale)).toList();
  }

  private static AABB rotate(AABB box, Vec3 origin, float yaw, float scale) {
    double angle = -yaw * Mth.DEG_TO_RAD;
    double sin = Math.sin(angle), cos = Math.cos(angle);
    double centerX = (box.minX + box.maxX) * 0.5;
    double centerZ = (box.minZ + box.maxZ) * 0.5;
    double x = origin.x + scale * (centerX * cos + centerZ * sin);
    double z = origin.z + scale * (centerZ * cos - centerX * sin);
    double halfX = (box.maxX - box.minX) * 0.5 * scale;
    double halfZ = (box.maxZ - box.minZ) * 0.5 * scale;
    double dx = Math.abs(cos) * halfX + Math.abs(sin) * halfZ;
    double dz = Math.abs(sin) * halfX + Math.abs(cos) * halfZ;
    return new AABB(
        x - dx, origin.y + box.minY * scale, z - dz, x + dx, origin.y + box.maxY * scale, z + dz);
  }
}
