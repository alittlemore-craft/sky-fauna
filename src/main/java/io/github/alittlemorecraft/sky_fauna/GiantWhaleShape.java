package io.github.alittlemorecraft.sky_fauna;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.util.RandomSource;

/** A weathered 85-block skeleton. The jaw points toward negative Z. */
final class GiantWhaleShape {
  static final int LENGTH = 42;
  static final int WIDTH = 16;
  static final int HEIGHT = 13;
  static final List<BlockPos> FOOTPRINT;
  private static final Map<BlockPos, Axis> BONES = new LinkedHashMap<>();
  private static final List<BlockPos> HEAVY = new ArrayList<>();
  private static final List<BlockPos> EXPOSED = new ArrayList<>();

  static {
    spine();
    ribs();
    skull();
    flippers();
    tail();
    Set<BlockPos> columns = new LinkedHashSet<>();
    for (var point : BONES.keySet()) {
      columns.add(point.atY(0));
      if (point.getY() > 6) {
        EXPOSED.add(point);
        if (point.getZ() <= -20 || Math.abs(point.getX()) <= 1) HEAVY.add(point);
      }
    }
    FOOTPRINT = List.copyOf(columns);
  }

  private GiantWhaleShape() {}

  record Bone(BlockPos pos, Axis axis, SkyWhaleFallShape.Material material) {}

  static List<Bone> create(long seed) {
    var random = RandomSource.create(seed);
    var heavy = sample(random, HEAVY, 16);
    var available = new ArrayList<>(EXPOSED);
    available.removeAll(heavy);
    var cracked = sample(random, available, 40);
    var result = new ArrayList<Bone>(BONES.size());
    BONES.forEach(
        (point, axis) ->
            result.add(
                new Bone(
                    point,
                    axis,
                    heavy.contains(point)
                        ? SkyWhaleFallShape.Material.WHALE_BONE
                        : cracked.contains(point)
                            ? SkyWhaleFallShape.Material.CRACKED_WHALE_BONE
                            : SkyWhaleFallShape.Material.BONE)));
    return result;
  }

  private static Set<BlockPos> sample(RandomSource random, List<BlockPos> points, int count) {
    var selected = new LinkedHashSet<BlockPos>();
    var options = new ArrayList<>(points);
    for (int i = 0; i < count; i++) selected.add(options.remove(random.nextInt(options.size())));
    return selected;
  }

  private static void put(int x, int y, int z, Axis axis) {
    BONES.putIfAbsent(new BlockPos(x, y, z), axis);
  }

  private static int spineHeight(int z) {
    if (z > 12) return Math.max(0, 10 - (z - 12) / 2);
    return 11 - Math.max(0, Math.abs(z + 3) - 7) / 4;
  }

  private static void spine() {
    for (int z = -24; z <= 39; z++) {
      int top = spineHeight(z);
      put(0, top, z, Axis.Z);
      if (top > 0) put(0, top - 1, z, Axis.Z);
      if (z % 4 == 0 && top >= 2) {
        put(0, top + 1, z, Axis.Y);
        if (Math.abs(z) < 12) put(0, top + 2, z, Axis.Y);
        for (int side : new int[] {-1, 1}) {
          put(side, top, z, Axis.X);
          put(side, top - 1, z, Axis.X);
          put(side, top, z + 1, Axis.Z);
        }
      }
    }
  }

  private static void ribs() {
    for (int z = -16; z <= 20; z += 3) {
      int top = spineHeight(z);
      double width = 10.5 - Math.pow((z + 3) / 8., 2);
      for (int side : new int[] {-1, 1}) {
        boolean broken = side < 0 ? z == -10 || z == 8 : z == 2 || z == 17;
        int lastX = 0, lastY = top;
        for (int i = 1; i <= (broken ? 24 : 40); i++) {
          double angle = Math.PI * .55 * i / 40;
          int x = side * (int) Math.round(width * Math.sin(angle));
          int y = Math.max(0, (int) Math.round(top * Math.cos(angle)));
          if (lastY != y && lastX != x) put(lastX, y, z, Axis.Y);
          put(x, y, z, lastY == y ? Axis.X : Axis.Y);
          if (y > top - 3 && z < 14) put(x, y, z + 1, Axis.Z);
          lastX = x;
          lastY = y;
        }
        if (broken) {
          for (int k = 0; k < 5; k++) put(side * ((int) width + 1 + k), 0, z + 1, Axis.X);
        }
      }
    }
  }

  private static void skull() {
    for (int z = -34; z <= -19; z++) {
      for (int x = -8; x <= 8; x++) {
        for (int y = 0; y <= 9; y++) {
          double shell =
              Math.pow(x / 8., 2) + Math.pow((y - 2.) / 7., 2) + Math.pow((z + 26.) / 8., 2);
          if (shell < .62 || shell > 1) continue;
          if (Math.abs(x) >= 4 && y >= 3 && y <= 5 && z >= -29 && z <= -26) continue;
          put(x, y, z, y > 6 ? Axis.Z : Axis.Y);
        }
      }
    }
    for (int side : new int[] {-1, 1}) {
      for (int z = -42; z <= -24; z++) {
        int x = side * Math.min(7, 1 + (z + 42) / 2);
        put(x, 0, z, Axis.Z);
        put(x + side, 0, z, Axis.Z);
        if (z > -39) put(x, 1, z, Axis.Z);
        if (z > -36) put(side, 2, z, Axis.Z);
      }
    }
  }

  private static void flippers() {
    for (int side : new int[] {-1, 1}) {
      for (int i = 0; i < 8; i++) {
        int z = -14 + i;
        int x = side * (8 + i);
        put(x, 0, z, Axis.X);
        put(x + side, 0, z, Axis.X);
        if (i < 5) put(x, 1, z, Axis.X);
      }
      for (int finger = 0; finger < 3; finger++) {
        int x = side * (12 + 2 * finger);
        for (int i = 0; i < 7 - finger; i++) put(x, 0, -7 + i + (side < 0 ? 1 : 0), Axis.Z);
      }
    }
  }

  private static void tail() {
    for (int side : new int[] {-1, 1}) {
      for (int x = 0; x <= 10; x++) {
        int z = 35 + x / 2;
        put(side * x, 0, z, Axis.X);
        put(side * x, 0, z + 1, Axis.X);
        if (x % 3 == 0) {
          for (int i = 2; i <= 3; i++) put(side * x, 0, z + i, Axis.Z);
        }
      }
    }
  }
}
