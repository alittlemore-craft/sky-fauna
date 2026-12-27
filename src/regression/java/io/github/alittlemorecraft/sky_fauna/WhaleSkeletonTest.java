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
    var calf = WhaleCarcassShape.calf();
    if (calf.isEmpty() || calf.size() >= bones.size() / 2)
      throw new AssertionError("Calf carcass too large");
    var larger = WhaleCarcassShape.giant(WhaleCarcassShape.create());
    var patterns = new HashSet<Map<BlockPos, WhaleTissue.Material>>();
    for (int seed = 0; seed < 128; seed++) {
      var flesh = WhaleTissue.create(bones, RandomSource.create(seed));
      var tissue = WhaleCarcassShape.giant(flesh);
      if (tissue.keySet().stream().anyMatch(larger::containsKey)
          || tissue.values().stream().filter(v -> v == WhaleTissue.Material.BLUBBER).count() < 36
          || tissue.values().stream().filter(v -> v == WhaleTissue.Material.MEAT).count() < 144)
        throw new AssertionError("Giant yield " + seed);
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
    for (var shape : new FossilShape[] {FossilShape.RAY, FossilShape.FLYER}) {
      var cells = new HashSet<BlockPos>();
      var stack = new ArrayDeque<BlockPos>();
      var columns = new java.util.HashMap<BlockPos, Integer>();
      for (var bone : shape.bones().apply(0)) {
        columns.merge(bone.pos().atY(0), bone.pos().getY(), Math::min);
        if (bone.material() != SkyWhaleFallShape.Material.BONE || !cells.add(bone.pos()))
          throw new AssertionError("Invalid non-whale bone " + bone);
        if (shape.supports().contains(bone.pos())) stack.add(bone.pos());
      }
      for (var foot : shape.footprint()) {
        if (foot.getY() == 0 && shape.supports().stream().noneMatch(p -> p.distSqr(foot) < 36))
          throw new AssertionError("Fossil span without a nearby support " + foot);
        if (!columns.remove(foot.atY(0), foot.getY()))
          throw new AssertionError("Invalid lowest bone " + foot);
      }
      for (var point : shape.supports()) {
        if (!cells.contains(point) || point.getY() != 0)
          throw new AssertionError("Support outside the lowest bones " + point);
        for (var direction : Direction.Plane.HORIZONTAL) {
          if (shape.supports().contains(point.relative(direction)))
            throw new AssertionError("Continuous bone wall at " + point);
        }
      }
      if (!columns.isEmpty()) throw new AssertionError("Missing footprint columns " + columns);
      if (shape.width() < 32 || shape.length() < 34 || shape.height() < 4)
        throw new AssertionError("Missing fossil extremities");
      while (!stack.isEmpty()) {
        var point = stack.remove();
        if (cells.remove(point)) for (var dir : Direction.values()) stack.add(point.relative(dir));
      }
      if (!cells.isEmpty()) throw new AssertionError("Unsupported fossil " + cells);
    }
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
