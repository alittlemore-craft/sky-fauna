package io.github.alittlemorecraft.sky_fauna;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;

record FossilShape(
    int width,
    int length,
    int height,
    List<BlockPos> footprint,
    Set<BlockPos> supports,
    LongFunction<List<GiantWhaleShape.Bone>> bones) {
  static final FossilShape WHALE =
      new FossilShape(
          GiantWhaleShape.WIDTH,
          GiantWhaleShape.LENGTH,
          GiantWhaleShape.HEIGHT,
          GiantWhaleShape.FOOTPRINT,
          Set.of(),
          GiantWhaleShape::create);

  static final FossilShape RAY = read("giant_sky_ray_fossil");
  static final FossilShape FLYER = read("long_necked_flyer_fossil");

  private static FossilShape read(String name) {
    try (var stream =
        FossilShape.class.getResourceAsStream("/data/sky_fauna/skeletons/" + name + ".json")) {
      if (stream == null) throw new IOException("Missing fossil " + name);
      int[][][] strokes =
          new Gson()
              .fromJson(new InputStreamReader(stream, StandardCharsets.UTF_8), int[][][].class);
      return skeleton(strokes);
    } catch (IOException failure) {
      throw new IllegalStateException("Cannot read fossil " + name, failure);
    }
  }

  private static FossilShape skeleton(int[][][] strokes) {
    var cells = new LinkedHashMap<BlockPos, Axis>();
    for (var line : strokes) {
      for (int i = 1; i < line.length; i++) connect(cells, line[i - 1], line[i]);
    }
    var bones =
        cells.entrySet().stream()
            .map(
                entry ->
                    new GiantWhaleShape.Bone(
                        entry.getKey(), entry.getValue(), SkyWhaleFallShape.Material.BONE))
            .toList();
    var columns = new LinkedHashMap<BlockPos, BlockPos>();
    for (var pos : cells.keySet()) {
      columns.merge(pos.atY(0), pos, (a, b) -> a.getY() <= b.getY() ? a : b);
    }
    var footprint = List.copyOf(columns.values());
    int width = 0, length = 0, height = 0;
    for (var point : cells.keySet()) {
      width = Math.max(width, Math.abs(point.getX()));
      length = Math.max(length, Math.abs(point.getZ()));
      height = Math.max(height, point.getY());
    }
    // Choose contacts in template order so adjacent chunks agree. Filling every low
    // column turns the tail and wing tips into solid walls on sloping ground.
    var supports = new LinkedHashSet<BlockPos>();
    for (var point : footprint) {
      if (point.getY() == 0 && supports.stream().noneMatch(p -> p.distSqr(point) < 36))
        supports.add(point);
    }
    return new FossilShape(
        width, length, height, footprint, Set.copyOf(supports), ignored -> bones);
  }

  private static void connect(Map<BlockPos, Axis> cells, int[] from, int[] to) {
    int steps = 0;
    for (int k = 0; k < 3; k++) steps = Math.max(steps, Math.abs(to[k] - from[k]));
    int[] at = from.clone();
    // Step one axis at a time so even steep diagonals share a face.
    for (int i = 1; i <= steps; i++) {
      for (int k = 0; k < 3; k++) {
        int value = from[k] + (int) Math.round((to[k] - from[k]) * (double) i / steps);
        if (value == at[k]) continue;
        Axis axis = k == 0 ? Axis.X : k == 1 ? Axis.Y : Axis.Z;
        cells.putIfAbsent(new BlockPos(at[0], at[1], at[2]), axis);
        at[k] = value;
        cells.putIfAbsent(new BlockPos(at[0], at[1], at[2]), axis);
      }
    }
  }
}
