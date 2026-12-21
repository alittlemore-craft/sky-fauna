package io.github.alittlemorecraft.sky_fauna;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;

final class WhaleSkeletonTest {
  private WhaleSkeletonTest() {}

  static void run() {
    var bones = WhaleCarcassShape.create().keySet();
    var patterns = new HashSet<Map<BlockPos, WhaleTissue.Material>>();
    for (int seed = 0; seed < 128; seed++) {
      var flesh = WhaleTissue.create(bones, RandomSource.create(seed));
      patterns.add(flesh);
      if (flesh.size() != 90
          || flesh.values().stream().filter(v -> v == WhaleTissue.Material.BLUBBER).count() != 18)
        throw new AssertionError("Fresh yield " + seed);
      for (var point : flesh.keySet()) {
        boolean attached = false;
        for (var face : Direction.values()) attached |= bones.contains(point.relative(face));
        if (bones.contains(point) || !attached)
          throw new AssertionError("Unsupported tissue " + point);
      }
      var positions = flesh.keySet();
      if (positions.stream().noneMatch(p -> p.getZ() < -10)
          || positions.stream().noneMatch(p -> p.getZ() > 8)
          || positions.stream().noneMatch(p -> p.getY() >= 4)
          || positions.stream().noneMatch(p -> p.getX() >= 4)
          || positions.stream().noneMatch(p -> p.getX() <= -4))
        throw new AssertionError("Missing patch " + seed);
    }
    if (patterns.size() < 100) throw new AssertionError("Repeated tissue layouts");
    var giant = GiantWhaleShape.create(444);
    if (!giant.equals(GiantWhaleShape.create(444)))
      throw new AssertionError("Unstable fossil across chunk boundaries");
    int intact = 0, cracked = 0;
    var unsupported = new HashSet<BlockPos>();
    var queue = new ArrayDeque<BlockPos>();
    for (var bone : giant) {
      var p = bone.pos();
      if (!unsupported.add(p)
          || Math.abs(p.getX()) > GiantWhaleShape.WIDTH
          || Math.abs(p.getZ()) > GiantWhaleShape.LENGTH
          || p.getY() > GiantWhaleShape.HEIGHT)
        throw new AssertionError("Invalid fossil block " + p);
      if (p.getY() == 0) queue.add(p);
      if (bone.material() == SkyWhaleFallShape.Material.WHALE_BONE) intact++;
      if (bone.material() == SkyWhaleFallShape.Material.CRACKED_WHALE_BONE) cracked++;
    }
    if (intact != 16 || cracked != 40)
      throw new AssertionError("Giant yield " + intact + "/" + cracked);
    while (!queue.isEmpty()) {
      var p = queue.remove();
      if (unsupported.remove(p))
        for (var direction : Direction.values()) queue.add(p.relative(direction));
    }
    if (!unsupported.isEmpty()) throw new AssertionError("Floating bones " + unsupported);
  }
}
