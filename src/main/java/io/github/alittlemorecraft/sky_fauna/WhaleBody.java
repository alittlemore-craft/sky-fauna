package io.github.alittlemorecraft.sky_fauna;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The client mesh and physical support share the same transformed cubes and bone pivots. */
public final class WhaleBody {
  private static final Pattern PLANT =
      Pattern.compile(
          "leaves|log|roots|mushroom|glowshroom|vine|tree|poppy|orchid|bluet|dandelion|cactus|dead_bush|kelp|coral|lichen");

  private WhaleBody() {}

  public static JsonObject shape(JsonObject source, JsonObject layout, WhaleSize size) {
    return shape(source, layout, size, null);
  }

  public static JsonObject shape(
      JsonObject source, JsonObject layout, WhaleSize size, Long trialSeed) {
    var copy = source.deepCopy();
    var bones =
        copy.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
    Map<String, JsonObject> names = new HashMap<>();
    for (var value : bones) {
      var bone = value.getAsJsonObject();
      names.put(bone.get("name").getAsString(), bone);
    }
    var head = names.get("head");
    var eye = layout.getAsJsonArray("eyes").get(0).getAsJsonObject();
    var face =
        head.getAsJsonArray("cubes")
            .get(eye.get("cube").getAsInt())
            .getAsJsonObject()
            .getAsJsonObject("uv")
            .getAsJsonObject(eye.get("face").getAsString());
    var uv = face.getAsJsonArray("uv");
    head.add(
        "ventUv",
        vector(
            uv.get(0).getAsInt() + eye.get("u").getAsInt() + 4,
            uv.get(1).getAsInt() + eye.get("v").getAsInt() + 3,
            0));
    if (trialSeed != null && size == WhaleSize.GIANT) {
      var limbs = new HashMap<String, JsonObject>();
      for (var entry : names.entrySet()) {
        var key = entry.getKey();
        if (key.startsWith("tail")
            || key.startsWith("pectoral_fin")
            || key.startsWith("flipper_tip")) limbs.put(key, entry.getValue().deepCopy());
      }
      var hull = GiantHabitat.grow(names, layout, trialSeed);
      for (var entry : limbs.entrySet()) {
        var name = entry.getKey();
        var part = entry.getValue();
        if (!name.startsWith("tail")) {
          var offset = new Vec3(name.endsWith("left") ? -22 : 22, 0, 0);
          transform(part, "pivot", Vec3.ZERO, offset, new Vec3(1, 1, 1));
          for (var shape : part.getAsJsonArray("cubes"))
            scale(shape.getAsJsonObject(), Vec3.ZERO, offset, new Vec3(1, 1, 1));
        }
        var dst = names.get(name);
        dst.add("pivot", part.get("pivot"));
        hull.limb(name, part);
      }
    } else if (size != WhaleSize.ADULT) {
      var form = layout.get("variety").getAsString();
      var plants = new HashMap<String, List<Integer>>();
      JsonObject branch = null, crown = null, detail = null;
      for (var entry : layout.getAsJsonArray("decorations")) {
        var ref = entry.getAsJsonObject();
        var name = ref.get("bone").getAsString();
        if (!name.equals("body") && !name.equals("head")) continue;
        var material =
            ref.has("role")
                ? layout.getAsJsonObject(ref.get("role").getAsString())
                : layout.getAsJsonArray("slots").get(ref.get("slot").getAsInt()).getAsJsonObject();
        var texture = material.get("side").getAsString();
        var cube =
            names
                .get(name)
                .getAsJsonArray("cubes")
                .get(ref.get("cube").getAsInt())
                .getAsJsonObject();
        if (!cube.has("rotation")
            && !ref.has("sampling")
            && bounds(cube).getYsize() > 2
            && bounds(cube).getZsize() > 3
            && bounds(cube).getXsize() > 3) {
          if (texture.contains("_log") || texture.contains("_stem"))
            branch = treePart(cube, material, false);
          if (texture.contains("_leaves")
              || texture.contains("_cap_")
              || texture.contains("tree_membrane")) crown = treePart(cube, material, true);
          if (ref.has("slot") && !PLANT.matcher(texture).find()
              || ref.has("role") && ref.get("role").getAsString().equals("coat"))
            detail = cube.deepCopy();
        }
        boolean decoration = ref.has("slot") || ref.get("role").getAsString().equals("growth");
        if (decoration && !form.equals("badlands") && PLANT.matcher(texture).find())
          plants.computeIfAbsent(name, k -> new ArrayList<>()).add(ref.get("cube").getAsInt());
      }
      boolean trees = branch != null && crown != null && !form.equals("upside_down");
      for (var entry : names.entrySet()) {
        var bone = entry.getValue();
        var name = entry.getKey();
        var cubes = bone.getAsJsonArray("cubes");
        var vegetation = new ArrayList<JsonObject>();
        var indices = plants.getOrDefault(name, List.of());
        for (int index : indices) vegetation.add(cubes.get(index).getAsJsonObject());
        for (int index : indices.stream().sorted(java.util.Comparator.reverseOrder()).toList())
          cubes.remove(index);
        if (!indices.isEmpty()) removeUnsupportedCover(cubes);
        if (size == WhaleSize.CALF) {
          if (name.equals("head") || name.equals("lower_jaw") || name.startsWith("eyelid"))
            scaleBone(bone, new Vec3(0, 56, -64), new Vec3(1.15, 1.26, 1.035));
          if (name.startsWith("pectoral_fin") || name.startsWith("flipper_tip"))
            scaleBone(bone, new Vec3(0, 48, -48), new Vec3(.64, 1, 1));
        }
        if (!trees && !vegetation.isEmpty()) plant(cubes, vegetation, size);
      }
      var back = names.get("body").getAsJsonArray("cubes");
      if (trees) {
        double unit = 1.0 / size.factor();
        if (size == WhaleSize.CALF) {
          for (int side : new int[] {-1, 1}) {
            double x = side * 12;
            double z = -43 + side * 6;
            double y = surface(back, x, z);
            if (y < 70 || y > 145) continue;
            sprig(back, branch, x, y, z, 5 * unit, 10 * unit, 5 * unit);
            sprig(back, crown, x, y + 10 * unit, z, 17 * unit, 9 * unit, 13 * unit);
          }
        } else {
          boolean tall = form.equals("redwood") || form.equals("snow");
          tree(head.getAsJsonArray("cubes"), branch, crown, -9, -126, unit, tall);
          tree(back, branch, crown, 6, -49, unit, tall);
          tree(back, branch, crown, -4, 24, unit, tall);
        }
      } else if (size == WhaleSize.GIANT && detail != null) {
        for (int i = -2; i <= 2; i++) {
          double x = i % 2 == 0 ? -17 : 17;
          double z = i * 20;
          double y = surface(back, x, z);
          if (y >= 70 && y <= 145) sprig(back, detail, x, y, z, 8 + i, 6 + Math.abs(i), 9);
        }
      }
    }
    var jaw = names.get("lower_jaw");
    var throat = new JsonObject();
    throat.addProperty("name", "throat");
    throat.addProperty("parent", "lower_jaw");
    var neck = new JsonArray();
    // A throat pouch nests inside a broad jaw plate at rest. Moving the teeth separately
    // from their base would pull the thin inlays out of the jaw during a call.
    JsonObject plate = null;
    double score = Double.NEGATIVE_INFINITY;
    for (var value : jaw.getAsJsonArray("cubes")) {
      var shape = value.getAsJsonObject();
      var box = bounds(shape);
      if (shape.has("rotation") || box.getXsize() < 12 || box.getZsize() < 10) continue;
      double rank =
          box.getXsize() + box.getZsize() * .5 - box.minY - Math.abs(box.getCenter().z + 95);
      if (rank > score) {
        score = rank;
        plate = shape;
      }
    }
    if (plate == null) throw new IllegalArgumentException("Missing throat plate");
    var box = bounds(plate);
    var pivot = new Vec3(box.getCenter().x, box.maxY, box.getCenter().z);
    throat.add("pivot", vector(pivot.x, pivot.y, pivot.z));
    var pocket = plate.deepCopy();
    scale(pocket, pivot, pivot.add(0, -.04, 0), new Vec3(.76, .96, .8));
    neck.add(pocket);
    throat.add("cubes", neck);
    bones.add(throat);
    var vent = vent(head.getAsJsonArray("cubes"));
    head.add("vent", vector(vent.x, vent.y, vent.z));
    return copy;
  }

  private static void removeUnsupportedCover(JsonArray cubes) {
    // Snow caps and moss on a mature tree have separate material roles. Keep only cover
    // still connected to the body after replacing that tree.
    var solids = new ArrayList<AABB>();
    int largest = 0;
    for (var value : cubes) {
      var box = bounds(value.getAsJsonObject());
      solids.add(box);
      if (box.getSize() > solids.get(largest).getSize()) largest = solids.size() - 1;
    }
    boolean[] retained = new boolean[solids.size()];
    var queue = new java.util.ArrayDeque<Integer>();
    queue.add(largest);
    retained[largest] = true;
    while (!queue.isEmpty()) {
      var box = solids.get(queue.remove()).inflate(.001);
      for (int index = 0; index < solids.size(); index++) {
        if (retained[index] || !box.intersects(solids.get(index))) continue;
        retained[index] = true;
        if (solids.get(index).getZsize() > 0) queue.add(index);
      }
    }
    for (int i = retained.length - 1; i >= 0; i--) if (!retained[i]) cubes.remove(i);
  }

  private static JsonObject treePart(JsonObject template, JsonObject material, boolean leaves) {
    var part = template.deepCopy();
    part.add("treeMaterial", material);
    part.addProperty("leaves", leaves);
    return part;
  }

  private static void tree(
      JsonArray body,
      JsonObject stem,
      JsonObject leaves,
      double x,
      double z,
      double unit,
      boolean tall) {
    double y = surface(body, x, z);
    if (y <= 0) return;
    double h = tall ? 51 : 34;
    sprig(body, stem, x, y, z, 14 * unit, h * unit, 14 * unit);
    for (int side : new int[] {-1, 1}) {
      double rise = h - 13 + side * 3;
      sprig(body, stem, x + side * 17 * unit, y + rise * unit, z, 20 * unit, 7 * unit, 9 * unit);
      sprig(
          body,
          leaves,
          x + side * 27 * unit,
          y + (rise + 7) * unit,
          z + side * 10 * unit,
          (tall ? 24 : 32) * unit,
          13 * unit,
          (tall ? 39 : 57) * unit);
    }
    sprig(body, leaves, x, y + h * unit, z, 29 * unit, 18 * unit, (tall ? 32 : 64) * unit);
    sprig(body, leaves, x, y + (h + 18) * unit, z, 24 * unit, (tall ? 24 : 10) * unit, 35 * unit);
  }

  private static double surface(JsonArray cubes, double x, double z) {
    double y = 0;
    for (var value : cubes) {
      var box = bounds(value.getAsJsonObject());
      if (box.minX <= x && box.maxX >= x && box.minZ <= z && box.maxZ >= z)
        y = Math.max(y, box.maxY);
    }
    return y;
  }

  private static void sprig(
      JsonArray back,
      JsonObject source,
      double x,
      double y,
      double z,
      double w,
      double h,
      double depth) {
    var part = source.deepCopy();
    part.add("origin", vector(x - w / 2, y, z - depth / 2));
    part.add("size", vector(w, h, depth));
    back.add(part);
  }

  private static void scaleBone(JsonObject bone, Vec3 fixed, Vec3 factor) {
    transform(bone, "pivot", fixed, fixed, factor);
    for (var shape : bone.getAsJsonArray("cubes"))
      scale(shape.getAsJsonObject(), fixed, fixed, factor);
    if (bone.has("props"))
      for (var raw : bone.getAsJsonArray("props")) {
        var prop = raw.getAsJsonArray();
        var at =
            new Vec3(
                prop.get(1).getAsDouble(), prop.get(2).getAsDouble(), prop.get(3).getAsDouble());
        var target = at.subtract(fixed).multiply(factor).add(fixed);
        var xyz = vector(target.x, target.y, target.z);
        for (int i = 0; i < 3; i++) prop.set(i + 1, xyz.get(i));
      }
  }

  private static void scale(JsonObject cube, Vec3 from, Vec3 to, Vec3 factor) {
    transform(cube, "origin", from, to, factor);
    transform(cube, "size", Vec3.ZERO, Vec3.ZERO, factor);
    if (cube.has("pivot")) transform(cube, "pivot", from, to, factor);
  }

  private static void transform(JsonObject obj, String key, Vec3 from, Vec3 to, Vec3 factor) {
    var result = point(obj, key).subtract(from).multiply(factor).add(to);
    obj.add(key, vector(result.x, result.y, result.z));
  }

  static JsonArray vector(double x, double y, double z) {
    var result = new JsonArray();
    result.add(x);
    result.add(y);
    result.add(z);
    return result;
  }

  private static Vec3 point(JsonObject cube, String key) {
    var values = cube.getAsJsonArray(key);
    return new Vec3(
        values.get(0).getAsDouble(), values.get(1).getAsDouble(), values.get(2).getAsDouble());
  }

  private static AABB bounds(JsonObject cube) {
    var start = point(cube, "origin");
    return new AABB(start, start.add(point(cube, "size")));
  }

  private static void plant(JsonArray body, List<JsonObject> remaining, WhaleSize size) {
    List<AABB> supports = new ArrayList<>();
    for (var raw : body) supports.add(bounds(raw.getAsJsonObject()));
    // Grow a connected plant around its original root instead of stretching leaves apart.
    while (!remaining.isEmpty()) {
      var group = new ArrayList<JsonObject>();
      group.add(remaining.removeLast());
      for (int i = 0; i < group.size(); i++) {
        var adjacent = bounds(group.get(i)).inflate(.05);
        for (int j = remaining.size() - 1; j >= 0; j--)
          if (adjacent.intersects(bounds(remaining.get(j)))) group.add(remaining.remove(j));
      }
      var span = bounds(group.getFirst());
      for (var node : group) span = span.minmax(bounds(node));
      if (size == WhaleSize.CALF
          && (span.getYsize() > 25 || span.getXsize() > 30 || span.getZsize() > 30)) continue;
      var stem =
          group.stream()
              .map(WhaleBody::bounds)
              .min(java.util.Comparator.comparingDouble(box -> box.minY))
              .orElseThrow();
      var root = new Vec3(stem.getCenter().x, stem.minY, stem.getCenter().z);
      var contact = root;
      if (size == WhaleSize.CALF && root.z < -69)
        contact = root.subtract(0, 56, -64).multiply(1.15, 1.26, 1.035).add(0, 56, -64);
      var factor = new Vec3(1, 1, 1).scale(1.0 / size.factor());
      for (var node : group) scale(node, root, contact, factor);
      if (group.stream()
          .noneMatch(
              node -> supports.stream().anyMatch(box -> box.inflate(.1).intersects(bounds(node)))))
        continue;
      for (var node : group) body.add(node);
      if (size == WhaleSize.GIANT
          && span.getYsize() <= 40
          && span.getXsize() < 45
          && span.getZsize() < 45) {
        var target = new Vec3(-contact.x, contact.y, contact.z);
        if (Math.abs(target.x) < 15) continue;
        var duplicate = new ArrayList<JsonObject>();
        for (var node : group) {
          var copy = node.deepCopy();
          scale(copy, contact, target, new Vec3(1, 1, 1));
          duplicate.add(copy);
        }
        var foot =
            bounds(
                duplicate.stream()
                    .min(java.util.Comparator.comparingDouble(n -> bounds(n).minY))
                    .orElseThrow());
        if (supports.stream()
            .noneMatch(
                box -> Math.abs(box.maxY - foot.minY) < .1 && box.inflate(.1).intersects(foot)))
          continue;
        boolean available = true;
        for (var raw : body) {
          var obstacle = bounds(raw.getAsJsonObject()).deflate(.01);
          for (var node : duplicate) if (obstacle.intersects(bounds(node))) available = false;
        }
        if (available) for (var node : duplicate) body.add(node);
      }
    }
  }

  private static Vec3 vent(JsonArray head) {
    var best = Vec3.ZERO;
    double score = Double.MAX_VALUE;
    for (int z = -197; z <= -114; z++) {
      double top = 0, face = 0;
      for (var raw : head) {
        var box = bounds(raw.getAsJsonObject());
        if (box.minX > 4 || box.maxX < -4 || box.minZ > z + 3 || box.maxZ < z - 3) continue;
        top = Math.max(top, box.maxY);
        if (box.minX <= -4 && box.maxX >= 4 && box.minZ <= z - 3 && box.maxZ >= z + 3)
          face = Math.max(face, box.maxY);
      }
      double cost = top + Math.abs(z + 172) * .4 + (face == top ? 0 : 90);
      if (top >= 80 && cost < score) {
        best = new Vec3(0, top, z);
        score = cost;
      }
    }
    if (best == Vec3.ZERO)
      throw new IllegalArgumentException("Whale head lacks a clear breathing surface");
    return best;
  }
}
