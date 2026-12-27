package io.github.alittlemorecraft.sky_fauna.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.alittlemorecraft.sky_fauna.WhaleSize;
import io.github.alittlemorecraft.sky_fauna.WhaleSwim;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.joml.Vector3f;

/** Compare the generated solid volume with the quads submitted to the cutout renderer. */
final class GiantShellTest implements VertexConsumer {
  private record Surface(BlockPos block, Direction normal) {}

  private record Plane(BlockPos corner, Direction.Axis axis) {}

  private record Block(JsonObject cube, boolean solid) {}

  private final Map<BlockPos, Block> volume = new HashMap<>();
  private final Map<Surface, JsonObject> expected = new HashMap<>();
  private final Set<Plane> drawn = new HashSet<>();
  private final Vector3f[] points = new Vector3f[4];
  private final float[] u = new float[4];
  private final float[] v = new float[4];
  private final Vector3f low = new Vector3f();
  private final Vector3f high = new Vector3f();
  private int corner;
  private boolean aligned;
  private boolean fluid;
  private Set<Surface> assembled;
  private double upperWater, lowerWater, drawnUpper, drawnLower;
  private int quads;
  private int extra;
  private int coincident;

  static void check(
      JsonObject model, WhaleMesh.Bone mesh, WhaleSwim swim, String label, Set<String> failures) {
    var groups = new HashMap<String, GiantShellTest>();
    var geometry = model.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
    for (var value : geometry.getAsJsonArray("bones")) {
      var bone = value.getAsJsonObject();
      var test =
          groups.computeIfAbsent(
              group(bone.get("name").getAsString()), key -> new GiantShellTest());
      for (var cube : bone.getAsJsonArray("cubes")) test.addBlock(cube.getAsJsonObject());
    }
    for (var entry : groups.entrySet()) {
      var test = entry.getValue();
      test.checkSupport(label + " " + entry.getKey(), failures);
      test.volume.forEach(
          (pos, block) -> {
            for (var side : Direction.values()) {
              var neighbor = test.volume.get(pos.relative(side));
              if (neighbor == null || block.solid() && !neighbor.solid())
                test.expected.put(new Surface(pos, side), block.cube());
            }
          });
      test.volume.clear();
    }
    draw(mesh, swim, groups);
    // Separate caps are needed during rotation. At rest, check the assembled animal
    // too: two closed meshes can still present the same outward face at a joint.
    var rest = new GiantShellTest();
    rest.assembled = new HashSet<>();
    mesh.render(new PoseStack(), rest, swim, swim.frame(0, 0, 0, 0), 0, 0);
    if (rest.coincident != 0)
      failures.add(label + " overlapping joint faces at rest=" + rest.coincident);
    for (var test : groups.values()) {
      if (Math.abs(test.upperWater - test.drawnUpper) > .002
          || Math.abs(test.lowerWater - test.drawnLower) > .002)
        failures.add(
            label
                + " water surface / outlet underside, expected "
                + test.upperWater
                + " / "
                + test.lowerWater
                + ", rendered "
                + test.drawnUpper
                + " / "
                + test.drawnLower);
    }
    int total = 0, quads = 0, missing = 0, extra = 0, coincident = 0;
    for (var entry : groups.entrySet()) {
      var test = entry.getValue();
      if (test.corner != 0) throw new AssertionError("Incomplete quad in " + entry.getKey());
      total += test.drawn.size();
      quads += test.quads;
      missing += test.expected.size();
      extra += test.extra;
      coincident += test.coincident;
      if (!test.expected.isEmpty() || test.extra != 0 || test.coincident != 0) {
        String issue =
            label
                + " "
                + entry.getKey()
                + " missing="
                + test.expected.size()
                + " extra="
                + test.extra
                + " coincident="
                + test.coincident;
        System.out.println(issue);
        failures.add(issue);
      }
    }
    if (total == 0) throw new AssertionError(label + " empty giant shell");
    System.out.println(
        label
            + " giant shell unit faces="
            + total
            + " quads="
            + quads
            + " missing="
            + missing
            + " extra="
            + extra
            + " coincident="
            + coincident);
  }

  // Only head and body stay rigid together throughout the swim and song.
  private static String group(String name) {
    return name.equals("head") ? "body" : name;
  }

  private static void draw(
      WhaleMesh.Bone bone, WhaleSwim swim, Map<String, GiantShellTest> groups) {
    // Draw each moving part at rest in its own frame, including the caps exposed by rotation.
    var rest =
        new WhaleMesh.Bone(
            "body", new Vector3f(), false, bone.faces(), List.of(), List.of(), List.of());
    rest.render(
        new PoseStack(), groups.get(group(bone.name())), swim, swim.frame(0, 0, 0, 0), 0, 0);
    var sink = groups.get(group(bone.name()));
    sink.fluid = true;
    var water =
        new WhaleMesh.Bone(
            "body", new Vector3f(), false, List.of(), bone.water(), List.of(), List.of());
    water.renderWater(new PoseStack(), sink, swim, swim.frame(0, 0, 0, 0), 0, 0);
    sink.fluid = false;
    for (var child : bone.children()) draw(child, swim, groups);
  }

  // A tree needs a rigid path to its own moving part. Leaves cannot carry logs or soil.
  private void checkSupport(String label, Set<String> failures) {
    if (volume.isEmpty()) return;
    Set<BlockPos> solids = new HashSet<>();
    Set<BlockPos> leaves = new HashSet<>();
    volume.forEach((pos, block) -> (block.solid() ? solids : leaves).add(pos));
    Set<BlockPos> base = Set.of();
    while (!solids.isEmpty()) {
      var component = new HashSet<BlockPos>();
      var seed = solids.iterator().next();
      solids.remove(seed);
      component.add(seed);
      extend(component, solids);
      if (component.size() > base.size()) base = component;
    }
    if (!base.isEmpty()) extend(base, leaves);
    if (!leaves.isEmpty())
      failures.add(label + " unsupported foliage at " + leaves.iterator().next());
    for (var entry : volume.entrySet()) {
      if (base.contains(entry.getKey())) continue;
      String id =
          entry.getValue().cube().getAsJsonObject("blockMaterial").get("side").getAsString();
      if (id.endsWith("_log")) {
        failures.add(label + " unsupported trunk at " + entry.getKey());
        break;
      }
    }
  }

  private static void extend(Set<BlockPos> connected, Set<BlockPos> remaining) {
    var queue = new ArrayDeque<>(connected);
    var directions = Direction.values();
    while (!queue.isEmpty() && !remaining.isEmpty()) {
      var pos = queue.remove();
      for (var direction : directions) {
        var next = pos.relative(direction);
        if (remaining.remove(next)) {
          connected.add(next);
          queue.add(next);
        }
      }
    }
  }

  private static Vector3f blocks(JsonArray vector) {
    return new Vector3f(
            vector.get(0).getAsFloat(), vector.get(1).getAsFloat(), vector.get(2).getAsFloat())
        .mul(WhaleSize.TRIAL_FACTOR / 16);
  }

  private static boolean integral(Vector3f v) {
    return v.equals(new Vector3f(v).round(), .0001F);
  }

  private void addBlock(JsonObject cube) {
    if (!cube.has("blockMaterial") || cube.has("rotation")) return;
    String id = cube.getAsJsonObject("blockMaterial").get("side").getAsString();
    if (id.endsWith("/water_still")) {
      // Each stream narrows inside its preceding step. Its exposed undersides
      // together cover the spillway footprint exactly once.
      if (cube.getAsJsonObject("uv").has("up")) {
        var size = blocks(cube.getAsJsonArray("size"));
        upperWater += size.x * size.z;
        if (!cube.has("pool")) lowerWater += size.x * size.z;
      }
      return;
    }
    var start = blocks(cube.getAsJsonArray("origin"));
    var end = blocks(cube.getAsJsonArray("size")).add(start);
    // Grass, eyes and fractional details are separate geometry, outside the block lattice.
    if (!integral(start) || !integral(end)) return;
    var block = new Block(cube, !id.endsWith("_leaves"));
    for (int x = Math.round(start.x); x < Math.round(end.x); x++)
      for (int y = Math.round(start.y); y < Math.round(end.y); y++)
        for (int z = Math.round(start.z); z < Math.round(end.z); z++)
          volume.merge(new BlockPos(-x - 1, y, z), block, (a, b) -> b.solid() ? b : a);
  }

  @Override
  public VertexConsumer addVertex(float x, float y, float z) {
    var point = new Vector3f(x, y, z).mul(WhaleSize.TRIAL_FACTOR);
    if (corner == 0) {
      low.set(point);
      high.set(point);
      aligned = true;
    }
    low.min(point);
    high.max(point);
    aligned &= integral(point);
    points[corner] = point.round();
    return this;
  }

  @Override
  public VertexConsumer setNormal(float nx, float ny, float nz) {
    corner = (corner + 1) % 4;
    if (fluid && corner == 0) {
      double area = (high.x - low.x) * (high.z - low.z);
      if (ny > .99f) drawnUpper += area;
      if (ny < -.99f) drawnLower += area;
    }
    if (corner != 0 || fluid || !aligned) return this;
    var side = Direction.getNearest(nx, ny, nz);
    int axis = side.getAxis().ordinal();
    low.round();
    high.round();
    if (low.get(axis) != high.get(axis)) throw new AssertionError("Incorrect normal " + side);
    if (assembled == null) quad(side);
    quads++;
    high.setComponent(axis, low.get(axis) + 1);
    for (int x = (int) low.x; x < high.x; x++)
      for (int y = (int) low.y; y < high.y; y++)
        for (int z = (int) low.z; z < high.z; z++) {
          var point = new BlockPos(x, y, z);
          if (assembled == null && !drawn.add(new Plane(point, side.getAxis()))) coincident++;
          var owner =
              side.getAxisDirection() == Direction.AxisDirection.POSITIVE
                  ? point.relative(side.getOpposite())
                  : point;
          var surface = new Surface(owner, side);
          if (assembled != null) {
            if (!assembled.add(surface)) coincident++;
            continue;
          }
          var cube = expected.remove(surface);
          if (cube == null) extra++;
          else checkTile(cube, side);
        }
    return this;
  }

  private void quad(Direction side) {
    var across = points[1].sub(points[0], new Vector3f());
    var down = points[2].sub(points[1], new Vector3f());
    var normal = across.cross(down, new Vector3f());
    var span = high.sub(low, new Vector3f());
    float area = span.x * span.y + span.x * span.z + span.y * span.z;
    // The bounding rectangle alone would also accept a folded or triangular face.
    if (area <= 0
        || !points[3].equals(new Vector3f(points[0]).add(down), .0001F)
        || across.dot(down) != 0
        || normal.dot(side.step()) != area)
      throw new AssertionError("Invalid quad or winding at " + points[0] + " " + side);
    float width = 16 * across.length(), height = 16 * down.length();
    for (int i = 0; i < 4; i++) {
      float x = u[1] + (i == 0 || i == 3 ? width : 0);
      float y = v[1] + (i >= 2 ? height : 0);
      if (!Float.isFinite(u[i])
          || !Float.isFinite(v[i])
          || Math.abs(u[i] - x) > .001F
          || Math.abs(v[i] - y) > .001F)
        throw new AssertionError("Stretched or reversed texture at " + points[0] + " " + side);
    }
  }

  private void checkTile(JsonObject cube, Direction side) {
    var face = cube.getAsJsonObject("uv").getAsJsonObject(side.getName());
    if (face == null) throw new AssertionError("No material for " + side + " at " + low);
    var origin = face.getAsJsonArray("uv");
    int x = origin.get(0).getAsInt(), y = origin.get(1).getAsInt();
    int span = WhaleTextureComposer.REPEAT;
    if (u[1] < x - .001F || v[1] < y - .001F || u[0] > x + span + .001F || v[2] > y + span + .001F)
      throw new AssertionError("Wrong atlas tile at " + low + " " + side);
  }

  @Override
  public VertexConsumer setColor(int r, int g, int b, int a) {
    return this;
  }

  @Override
  public VertexConsumer setUv(float x, float y) {
    u[corner] = x * WhaleTextureComposer.SIZE;
    v[corner] = y * WhaleTextureComposer.SIZE;
    return this;
  }

  @Override
  public VertexConsumer setUv1(int u, int v) {
    return this;
  }

  @Override
  public VertexConsumer setUv2(int u, int v) {
    return this;
  }
}
