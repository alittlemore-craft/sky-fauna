package io.github.alittlemorecraft.sky_fauna;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** The floating carcass silhouette from Sky Whales 0.1.9, adapted for face-connected placement. */
final class WhaleCarcassShape {
  private static final int SPINE_HEIGHT = 3;
  private static final int SPINE_HALF_LENGTH = 8;
  private static final double RIB_SWEEP = Math.PI * 0.55;

  private WhaleCarcassShape() {}

  static Map<BlockPos, Direction.Axis> calf() {
    var bones = new LinkedHashMap<BlockPos, Direction.Axis>();
    for (int z = -6; z <= 6; z++) bones.put(new BlockPos(0, 2, z), Direction.Axis.Z);
    for (int side : new int[] {-1, 1}) {
      for (int z = -7; z <= -4; z++) {
        bones.put(new BlockPos(side, 2, z), Direction.Axis.Z);
        bones.put(new BlockPos(side, 1, z), Direction.Axis.Y);
        if (z > -7) bones.put(new BlockPos(side * 2, 1, z), Direction.Axis.Z);
      }
      for (int z = -3; z <= 3; z += 2) {
        bones.put(new BlockPos(side, 2, z), Direction.Axis.X);
        for (int y = 0; y <= 2; y++) bones.put(new BlockPos(2 * side, y, z), Direction.Axis.Y);
      }
      for (int x = 3; x <= 5; x++) bones.put(new BlockPos(side * x, 0, -1), Direction.Axis.X);
      for (int x = 1; x <= 3; x++) bones.put(new BlockPos(side * x, 2, 6), Direction.Axis.X);
      bones.put(new BlockPos(side * 3, 2, 7), Direction.Axis.Z);
      bones.put(new BlockPos(side * 4, 2, 7), Direction.Axis.X);
    }
    return bones;
  }

  // Expand shared cell boundaries so neighboring bone and tissue voxels stay connected.
  static <T> Map<BlockPos, T> giant(Map<BlockPos, T> adult) {
    var cells = new LinkedHashMap<BlockPos, T>();
    adult.forEach(
        (pos, value) -> {
          for (int x = edge(pos.getX()); x < edge(pos.getX() + 1); x++)
            for (int y = edge(pos.getY() - 1) + 1; y <= edge(pos.getY()); y++)
              for (int z = edge(pos.getZ()); z < edge(pos.getZ() + 1); z++)
                cells.put(new BlockPos(x, y, z), value);
        });
    return cells;
  }

  private static int edge(int index) {
    return (int) Math.round(index * 1.5);
  }

  static Map<BlockPos, Direction.Axis> create() {
    var bones = new LinkedHashMap<BlockPos, Direction.Axis>();
    for (int z = -SPINE_HALF_LENGTH - 1; z <= SPINE_HALF_LENGTH; z++) {
      bones.put(new BlockPos(0, SPINE_HEIGHT, z), Direction.Axis.Z);
    }
    for (int z = -SPINE_HALF_LENGTH; z <= SPINE_HALF_LENGTH; z += 2) {
      double position = (double) z / (SPINE_HALF_LENGTH + 1);
      double halfWidth = 4.0 * Math.sqrt(1 - position * position);
      addRibs(bones, z, halfWidth);
    }
    addSkull(bones);
    addTail(bones);
    return bones;
  }

  private static void addRibs(Map<BlockPos, Direction.Axis> bones, int z, double halfWidth) {
    int steps = (int) Math.ceil((halfWidth + SPINE_HEIGHT) * 2);
    for (int side = -1; side <= 1; side += 2) {
      int previousX = 0;
      int previousY = SPINE_HEIGHT;
      for (int step = 1; step <= steps; step++) {
        double angle = RIB_SWEEP * step / steps;
        int x = side * (int) Math.round(halfWidth * Math.sin(angle));
        int y = (int) Math.round(SPINE_HEIGHT * Math.cos(angle));
        if (x != previousX && y != previousY) {
          bones.putIfAbsent(new BlockPos(previousX, y, z), Direction.Axis.Y);
        }
        bones.putIfAbsent(
            new BlockPos(x, y, z), x == previousX ? Direction.Axis.Y : Direction.Axis.X);
        previousX = x;
        previousY = y;
      }
    }
  }

  private static void addSkull(Map<BlockPos, Direction.Axis> bones) {
    for (int x = -3; x <= 3; x++) {
      for (int y = -1; y <= 3; y++) {
        for (int z = -16; z <= -8; z++) {
          double across = x / 3.0;
          double height = (y - 1) / 2.8;
          double length = (z + 12) / 4.0;
          double radiusSquared = across * across + height * height + length * length;
          if (radiusSquared >= 0.42 && radiusSquared <= 1) {
            bones.putIfAbsent(new BlockPos(x, y, z), Direction.Axis.Y);
          }
        }
      }
    }
    bones.put(new BlockPos(0, 2, -8), Direction.Axis.Y);
    bones.put(new BlockPos(-1, 0, -16), Direction.Axis.Z);
    bones.put(new BlockPos(1, 0, -16), Direction.Axis.Z);
  }

  private static void addTail(Map<BlockPos, Direction.Axis> bones) {
    // The original fin tapers vertically. Fill its steps to keep it attached to the spine.
    bones.put(new BlockPos(0, 2, 8), Direction.Axis.Y);
    bones.put(new BlockPos(0, 2, 9), Direction.Axis.Z);
    bones.put(new BlockPos(0, 1, 9), Direction.Axis.Y);
    bones.put(new BlockPos(0, 0, 12), Direction.Axis.Y);
    for (int row = 0; row < 6; row++) {
      int halfWidth = row + 1;
      for (int x = -halfWidth; x <= halfWidth; x++) {
        if (row < 4 || Math.abs(x) >= row - 3) {
          bones.put(new BlockPos(x, -(row / 3), 9 + row), Direction.Axis.X);
        }
      }
    }
  }
}
