package io.github.alittlemorecraft.sky_fauna.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.alittlemorecraft.sky_fauna.WhaleSize;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.BitSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import org.joml.Vector3f;

/** Clip partially covered faces of the merged habitat and hull cuboids at mesh bake time. */
final class GiantShell {
  private static final int PIXELS = 16;
  private static final int SPAN = WhaleTextureComposer.REPEAT / PIXELS;

  private final Long2ObjectOpenHashMap<GiantShell> cells;
  private final boolean leaves;

  private GiantShell(Long2ObjectOpenHashMap<GiantShell> cells, boolean leaves) {
    this.cells = cells;
    this.leaves = leaves;
  }

  static Map<JsonObject, GiantShell> index(JsonArray bones) {
    var shells = new IdentityHashMap<JsonObject, GiantShell>();
    var groups = new HashMap<String, Long2ObjectOpenHashMap<GiantShell>>();
    for (var entry : bones) {
      var bone = entry.getAsJsonObject();
      String name = bone.get("name").getAsString();
      // Only the head and body stay rigid together. Every joint needs both of its end caps.
      String group = name.equals("head") ? "body" : name;
      for (var value : bone.getAsJsonArray("cubes")) {
        var cube = value.getAsJsonObject();
        if (!cube.has("blockMaterial") || cube.has("rotation")) continue;
        String id = cube.getAsJsonObject("blockMaterial").get("side").getAsString();
        if (id.endsWith("/water_still")) continue;
        var start = grid(cube.getAsJsonArray("origin"));
        var size = grid(cube.getAsJsonArray("size"));
        if (start == null || size == null || size[0] <= 0 || size[1] <= 0 || size[2] <= 0) continue;
        var cells = groups.computeIfAbsent(group, key -> new Long2ObjectOpenHashMap<>());
        var shell = new GiantShell(cells, id.endsWith("_leaves"));
        shells.put(cube, shell);
        for (int x = start[0]; x < start[0] + size[0]; x++)
          for (int y = start[1]; y < start[1] + size[1]; y++)
            for (int z = start[2]; z < start[2] + size[2]; z++) {
              long key = BlockPos.asLong(-x - 1, y, z);
              if (shell.leaves) cells.putIfAbsent(key, shell);
              else cells.put(key, shell);
            }
      }
    }
    return shells;
  }

  private static int[] grid(JsonArray vector) {
    var result = new int[3];
    for (int axis = 0; axis < 3; axis++) {
      double v = vector.get(axis).getAsDouble() * WhaleSize.TRIAL_FACTOR / PIXELS;
      result[axis] = (int) Math.round(v);
      if (Math.abs(result[axis] - v) > .0001) return null;
    }
    return result;
  }

  @FunctionalInterface
  interface Section {
    void draw(int x, int y, int width, int height);
  }

  void emit(
      Vector3f origin,
      Vector3f right,
      Vector3f down,
      Vector3f normal,
      int width,
      int height,
      Section section) {
    int columns = width / PIXELS, rows = height / PIXELS;
    var visible = new BitSet(columns * rows);
    var center = new Vector3f();
    for (int v = 0; v < rows; v++)
      for (int u = 0; u < columns; u++) {
        center
            .set(origin)
            .fma((u + .5F) * PIXELS, right)
            .fma((v + .5F) * PIXELS, down)
            .mul(WhaleSize.TRIAL_FACTOR)
            .fma(-.5F, normal);
        int x = (int) Math.floor(center.x),
            y = (int) Math.floor(center.y),
            z = (int) Math.floor(center.z);
        if (cells.get(BlockPos.asLong(x, y, z)) != this) continue;
        var neighbor =
            cells.get(BlockPos.asLong(x + (int) normal.x, y + (int) normal.y, z + (int) normal.z));
        if (neighbor == null || !leaves && neighbor.leaves) visible.set(v * columns + u);
      }

    // Keep the original atlas phase even when a partial cover cuts into the middle of a tile.
    for (int bit = visible.nextSetBit(0); bit >= 0; bit = visible.nextSetBit(bit)) {
      int x = bit % columns, y = bit / columns;
      int w = Math.min(Math.min(SPAN - x % SPAN, columns - x), visible.nextClearBit(bit) - bit);
      int limit = Math.min(SPAN - y % SPAN, rows - y);
      int h = 0;
      while (h < limit) {
        int start = bit + h * columns;
        if (visible.nextClearBit(start) < start + w) break;
        visible.clear(start, start + w);
        h++;
      }
      section.draw(x * PIXELS, y * PIXELS, w * PIXELS, h * PIXELS);
    }
  }
}
