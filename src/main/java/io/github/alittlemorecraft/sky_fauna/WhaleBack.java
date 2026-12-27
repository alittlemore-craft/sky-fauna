package io.github.alittlemorecraft.sky_fauna;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/** Collision geometry follows the same bone hierarchy and animation as the rendered whale. */
final class WhaleBack {
  private static final double EPS = 1e-6;
  private static final Map<WhaleVariant, Map<WhaleSize, WhaleBack>> FORMS = load();

  private record Bone(String name, int parent, Vector3d pivot, List<Solid> solids) {}

  private final WhaleSwim swim;
  private volatile List<AABB> envelope;
  private final List<Bone> bones = new ArrayList<>();
  private final int head;
  private final Vec3 vent;
  private final int tail;
  private final int flukes;
  private final Vec3 left;
  private final Vec3 right;

  static WhaleBack of(WhaleVariant variant) {
    return of(variant, WhaleSize.ADULT);
  }

  static WhaleBack of(WhaleVariant variant, WhaleSize size) {
    return FORMS.get(variant).get(size);
  }

  private static final Map<WhaleVariant, Map<Long, WhaleBack>> TRIALS = loadTrials();

  private static Map<WhaleVariant, Map<Long, WhaleBack>> loadTrials() {
    var trials = new EnumMap<WhaleVariant, Map<Long, WhaleBack>>(WhaleVariant.class);
    for (var form : List.of(WhaleVariant.STONE, WhaleVariant.CHERRY)) {
      var individuals = new HashMap<Long, WhaleBack>();
      for (long seed : WhaleSize.TRIAL_SEEDS) {
        individuals.put(seed, buildTrial(form, seed));
      }
      trials.put(form, Map.copyOf(individuals));
    }
    return Map.copyOf(trials);
  }

  static void prepareTrials() {
    for (var individuals : TRIALS.values()) {
      for (var back : individuals.values()) back.envelope();
    }
  }

  static WhaleBack trial(WhaleVariant form, long seed) {
    var back = TRIALS.getOrDefault(form, Map.of()).get(seed);
    return back != null ? back : buildTrial(form, seed);
  }

  private static WhaleBack buildTrial(WhaleVariant form, long seed) {
    var geometry = read("geo/whales/" + form.id() + ".geo.json");
    var layout = read("whales/material_layout.json").getAsJsonObject(form.id());
    var adjusted = WhaleBody.shape(geometry, layout, WhaleSize.GIANT, seed);
    return new WhaleBack(
        adjusted.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject(),
        of(form, WhaleSize.GIANT).swim.forTrial());
  }

  private static JsonObject read(String name) {
    try (var stream = WhaleBack.class.getResourceAsStream("/assets/sky_fauna/" + name)) {
      if (stream == null) throw new IOException("Missing whale resource " + name);
      return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8))
          .getAsJsonObject();
    } catch (IOException failure) {
      throw new UncheckedIOException(failure);
    }
  }

  private static Map<WhaleVariant, Map<WhaleSize, WhaleBack>> load() {
    var forms = new EnumMap<WhaleVariant, Map<WhaleSize, WhaleBack>>(WhaleVariant.class);
    var layout = read("whales/material_layout.json");
    var clips = new HashMap<String, WhaleSwim>();
    for (var form : WhaleVariant.values()) {
      var clip =
          clips.computeIfAbsent(
              form.swimClip(),
              name -> WhaleSwim.read(read("animations/whales/" + name + ".animation.json")));
      var geometry = read("geo/whales/" + form.id() + ".geo.json");
      var sizes = new EnumMap<WhaleSize, WhaleBack>(WhaleSize.class);
      for (var size : WhaleSize.values()) {
        var adjusted = WhaleBody.shape(geometry, layout.getAsJsonObject(form.id()), size);
        sizes.put(
            size,
            new WhaleBack(
                adjusted.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject(), clip));
      }
      forms.put(form, sizes);
    }
    return forms;
  }

  private static Vector3d vector(JsonObject object, String key) {
    var v = object.getAsJsonArray(key);
    return new Vector3d(v.get(0).getAsDouble(), v.get(1).getAsDouble(), v.get(2).getAsDouble());
  }

  private static Vector3d point(JsonObject object, String key) {
    return vector(object, key).mul(-1, 1, 1).div(16);
  }

  private static Matrix4d rotate(Matrix4d matrix, Vector3d pivot, Vector3d degrees) {
    return matrix
        .translate(pivot)
        .rotateZYX(
            Math.toRadians(degrees.z), -Math.toRadians(degrees.y), -Math.toRadians(degrees.x))
        .translate(-pivot.x, -pivot.y, -pivot.z);
  }

  private WhaleBack(JsonObject geometry, WhaleSwim swim) {
    this.swim = swim;
    var indices = new HashMap<String, Integer>();
    for (var node : geometry.getAsJsonArray("bones")) {
      var raw = node.getAsJsonObject();
      String name = raw.get("name").getAsString();
      if (name.startsWith("eyelid")) continue;
      int parent = raw.has("parent") ? indices.get(raw.get("parent").getAsString()) : -1;
      indices.put(name, bones.size());
      bones.add(new Bone(name, parent, point(raw, "pivot"), solids(raw)));
    }
    head = indices.get("head");
    var hole = point(geometry.getAsJsonArray("bones").get(head).getAsJsonObject(), "vent");
    vent = new Vec3(hole.x, hole.y, hole.z);
    tail = indices.get("tail");
    flukes = indices.get("tail_flukes");
    left = lobe(-1);
    right = lobe(1);
  }

  private Vec3 lobe(int side) {
    var solid =
        bones.get(flukes).solids.stream()
            .filter(s -> s.center.x * side > 0)
            .max(Comparator.comparingDouble(s -> s.half.x * s.half.z))
            .orElseThrow();
    return new Vec3(solid.center.x, solid.center.y, solid.center.z);
  }

  private final List<Solid> pools = new ArrayList<>();

  private List<Solid> solids(JsonObject body) {
    var solids = new ArrayList<Solid>();
    for (var value : body.getAsJsonArray("cubes")) {
      var cube = value.getAsJsonObject();
      var half = vector(cube, "size").div(32);
      if (half.x * half.y * half.z == 0) continue;
      var center = point(cube, "origin").add(-half.x, half.y, half.z);
      if (cube.has("pool")) {
        pools.add(new Solid(center, half, null));
        continue;
      }
      if (cube.has("blockMaterial")
          && cube.getAsJsonObject("blockMaterial")
              .get("side")
              .getAsString()
              .endsWith("water_still")) continue;
      Matrix4d transform = null;
      if (cube.has("rotation")) {
        transform = rotate(new Matrix4d(), point(cube, "pivot"), vector(cube, "rotation"));
        transform.transformPosition(center);
      }
      solids.add(new Solid(center, half, transform));
    }
    for (var prop : WhaleProp.read(body)) {
      if (prop.kind() != WhaleProp.Kind.MINECART) continue;
      // Native empty minecart: base, end panels and side panels in model pixels.
      Vec3 base = prop.base();
      solids.add(panel(base, 0, 3, 0, 10, 1, 8));
      for (int sign : new int[] {-1, 1}) {
        solids.add(panel(base, 9 * sign, 8, 0, 1, 4, 8));
        solids.add(panel(base, 0, 8, 7 * sign, 8, 4, 1));
      }
    }
    return solids;
  }

  private static Solid panel(
      Vec3 base, double x, double y, double z, double dx, double dy, double dz) {
    var center = new Vector3d(x, y, z).div(16).add(base.x, base.y, base.z);
    return new Solid(center, new Vector3d(dx, dy, dz).div(16), null);
  }

  private record Solid(Vector3d center, Vector3d half, Matrix4d rotation) {
    AABB bounds() {
      var extent = new Vector3d(half);
      if (rotation != null) {
        var opposite = new Vector3d(half).negate();
        new Matrix4d(rotation)
            .setTranslation(0, 0, 0)
            .transformAab(opposite, half, opposite, extent);
      }
      return new AABB(
          center.x - extent.x,
          center.y - extent.y,
          center.z - extent.z,
          center.x + extent.x,
          center.y + extent.y,
          center.z + extent.z);
    }
  }

  // The giant has its own terrain and wider skeleton. Sweep each bone's real bounds
  // through the clip once, including bank, pitch, breathing and the expanded throat.
  List<AABB> envelope() {
    var cached = envelope;
    if (cached != null) return cached;
    var solids =
        bones.stream()
            .map(bone -> bone.solids.stream().map(Solid::bounds).reduce(AABB::minmax).orElse(null))
            .toList();
    AABB[] result = new AABB[bones.size()];
    var min = new Vector3d();
    var max = new Vector3d();
    for (double age = 0; age < swim.duration(); age += .25) {
      for (int mode = 0; mode < 16; mode++) {
        var motion = new Vec3((mode & 8) == 0 ? .125 : .68, (mode & 1) == 0 ? -.12 : .12, 0);
        double bank = (mode & 2) == 0 ? -WhaleSize.TRIAL_TURN : WhaleSize.TRIAL_TURN;
        float call = (mode & 4) == 0 ? 0 : 1;
        var pose = frame(Vec3.ZERO, 0, 1, age, motion, bank, call, call);
        for (int i = 0; i < result.length; i++) {
          var box = solids.get(i);
          if (box == null) continue;
          pose.parts
              .get(i)
              .world
              .transformAab(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, min, max);
          var bounds = new AABB(min.x, min.y, min.z, max.x, max.y, max.z);
          result[i] = result[i] == null ? bounds : result[i].minmax(bounds);
        }
      }
    }
    // Allow for motion between samples and the slower idle stroke.
    cached =
        java.util.Arrays.stream(result)
            .filter(java.util.Objects::nonNull)
            .map(box -> box.inflate(.5))
            .toList();
    envelope = cached;
    return cached;
  }

  private record Part(Matrix4d world, Matrix4d local) {
    Vector3d relative(Vec3 p) {
      return local.transformPosition(new Vector3d(p.x, p.y, p.z));
    }
  }

  static final class Frame {
    private final WhaleBack back;
    private final List<Part> parts;
    private List<WhaleHull> hulls;
    private List<WhaleHull> water;

    Frame(WhaleBack back, List<Part> parts) {
      this.back = back;
      this.parts = parts;
    }

    WhaleBack back() {
      return back;
    }

    boolean valid(int part) {
      return part >= 0 && part < parts.size();
    }

    boolean tail(int part) {
      return part == back.tail || part == back.flukes;
    }

    boolean rigidHabitat(int part) {
      return !back.pools.isEmpty() && (part == 0 || part == back.head);
    }

    Vec3 crown() {
      var top =
          back.bones.getFirst().solids.stream()
              .max(Comparator.comparingDouble(s -> s.center.y + s.half.y))
              .orElseThrow();
      return world(0, new Vec3(top.center.x, top.center.y + top.half.y, top.center.z));
    }

    Vec3 blowhole() {
      return world(back.head, back.vent);
    }

    Vec3 flukes(double across, double height, double behind) {
      return world(back.flukes, new Vec3(across, 3.25 + height, 11 + behind));
    }

    Vec3 lobe(int side) {
      return world(back.flukes, side < 0 ? back.left : back.right);
    }

    double strokeHeight() {
      return local(0, flukes(0, 0, 0)).y;
    }

    Vector3d relative(Vec3 point) {
      return parts.getFirst().relative(point);
    }

    double waterDepth(Vec3 point) {
      return waterDepth(point, EPS, 0);
    }

    double waterDepth(Vec3 feet, double radius, double height) {
      if (back.pools.isEmpty()) return 0;
      if (water == null) {
        water = new ArrayList<>(back.pools.size());
        var world = parts.getFirst().world;
        var basis = new WhaleHull.Basis(world);
        for (var pool : back.pools)
          water.add(
              new WhaleHull(
                  0, world.transformPosition(pool.center, new Vector3d()), pool.half, basis));
      }
      // At a cascade the footprint can overlap more than one water level.
      var cast = new WhaleHull.Cast(feet, new Vec3(0, 1, 0), radius, height);
      double depth = 0;
      for (var pool : water)
        if (pool.intersect(cast, -EPS, Double.POSITIVE_INFINITY) && cast.low <= EPS)
          depth = Math.max(depth, cast.high);
      return depth;
    }

    Vec3 local(int part, Vec3 point) {
      var p = parts.get(part).relative(point);
      return new Vec3(p.x, p.y, p.z);
    }

    Vec3 world(int part, Vec3 point) {
      var p = parts.get(part).world.transformPosition(new Vector3d(point.x, point.y, point.z));
      return new Vec3(p.x, p.y, p.z);
    }

    Quaternionf orientation(int part) {
      return parts.get(part).world.getUnnormalizedRotation(new Quaternionf());
    }

    Vec3 carry(Frame next, int part, Vec3 point) {
      return next.world(part, local(part, point));
    }

    List<WhaleHull> hulls() {
      if (hulls != null) return hulls;
      hulls = new ArrayList<>();
      for (int i = 0; i < parts.size(); i++) {
        var world = parts.get(i).world;
        if (back.bones.get(i).solids.isEmpty()) continue;
        var basis = new WhaleHull.Basis(world);
        for (var solid : back.bones.get(i).solids) {
          var shape =
              solid.rotation == null
                  ? basis
                  : new WhaleHull.Basis(world.mul(solid.rotation, new Matrix4d()));
          hulls.add(
              new WhaleHull(
                  i, world.transformPosition(solid.center, new Vector3d()), solid.half, shape));
        }
      }
      return hulls;
    }

    Contact contact(Vec3 feet, double radius, double height, double limit) {
      return contact(feet, new Vec3(0, 1, 0), radius, height, limit);
    }

    Contact contact(Vec3 feet, Vec3 axis, double radius, double height, double limit) {
      var contact = new Contact(limit);
      var cast = new WhaleHull.Cast(feet, axis, radius, height);
      for (var hull : hulls()) {
        if (hull.intersect(cast, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY))
          contact.include(cast.low, cast.high, hull.part());
      }
      return contact;
    }

    // For each animated part, express last tick's player in this tick's frame.
    // The relative sweep also catches a fast fin that ends beyond the player.
    Vec3 push(Frame previous, Vec3 feet, double radius, double height) {
      int part = -1;
      WhaleHull.Cast cast = null;
      var center = feet.add(0, height * .5, 0);
      Vec3 push = Vec3.ZERO;
      for (var hull : hulls()) {
        if (part != hull.part()) {
          part = hull.part();
          var start = previous.carry(this, part, center).add(0, -height * .5, 0);
          cast = new WhaleHull.Cast(start, feet.subtract(start), radius, height);
        }
        if (!hull.intersect(cast, 0, 1) || cast.low < -EPS) continue;
        double remaining =
            -cast.motion.dot(cast.incoming) * (1 - cast.low) - push.dot(cast.incoming);
        if (remaining > 0) push = push.add(cast.incoming.scale(remaining));
      }
      return push;
    }

    // A network adjustment or rotating joint can put the player inside multiple
    // solids at once. Exit their connected interval through the nearest free side.
    Vec3 escape(Vec3 feet, double radius, double height) {
      double nearest = Double.POSITIVE_INFINITY;
      Vec3 safe = feet;
      for (var direction :
          List.of(
              new Vec3(0, 1, 0),
              new Vec3(-1, 0, 0),
              new Vec3(1, 0, 0),
              new Vec3(0, 0, -1),
              new Vec3(0, 0, 1),
              new Vec3(0, -1, 0))) {
        var cast = new WhaleHull.Cast(feet, direction, radius, height);
        double distance = 0;
        double start;
        do {
          start = distance;
          for (var hull : hulls()) {
            if (hull.intersect(cast, 0, nearest) && cast.low < distance - EPS)
              distance = Math.max(distance, cast.high);
          }
        } while (start < distance && distance < nearest);
        if (distance < nearest) {
          nearest = distance;
          safe = feet.add(direction.scale(distance));
          if (distance == 0) return safe;
        }
      }
      return safe;
    }

    WhaleHull.Cast sweep(Vec3 feet, Vec3 motion, double radius, double height) {
      var cast = new WhaleHull.Cast(feet, motion, radius, height);
      for (var hull : hulls()) {
        if (hull.intersect(cast, 0, cast.fraction)
            && cast.low >= -EPS
            && cast.low < cast.fraction) {
          cast.fraction = Math.max(0, cast.low);
          cast.hull = hull;
          cast.part = hull.part();
          cast.normal = cast.incoming;
        }
      }
      return cast;
    }
  }

  Frame frame(Vec3 origin, float yaw, double scale, double time, Vec3 motion, double turn) {
    return frame(origin, yaw, scale, time, motion, turn, 0);
  }

  Frame frame(
      Vec3 origin, float yaw, double scale, double time, Vec3 motion, double turn, float song) {
    return frame(origin, yaw, scale, time, motion, turn, song, 0);
  }

  Frame frame(
      Vec3 origin,
      float yaw,
      double scale,
      double time,
      Vec3 motion,
      double turn,
      float song,
      float breath) {
    var sample = swim.frame(time, motion.horizontalDistance(), motion.y, turn, song, breath);
    var root =
        new Matrix4d()
            .translation(origin.x, origin.y, origin.z)
            .rotateY(Math.toRadians(180 - yaw))
            .scale(scale);
    var parts = new ArrayList<Part>(bones.size());
    for (var bone : bones) {
      var world = new Matrix4d(bone.parent < 0 ? root : parts.get(bone.parent).world);
      var pose = swim.pose(bone.name, sample);
      if (pose != null) {
        rotate(world, bone.pivot, new Vector3d(pose.rotation()));
        var size = pose.scale();
        world
            .translate(bone.pivot)
            .scale(size.x, size.y, size.z)
            .translate(-bone.pivot.x, -bone.pivot.y, -bone.pivot.z);
      }
      parts.add(new Part(world, world.invert(new Matrix4d())));
    }
    return new Frame(this, parts);
  }

  static final class Contact {
    private final double limit;
    double floor = Double.NEGATIVE_INFINITY;
    double ceiling = Double.POSITIVE_INFINITY;
    int part = -1;

    Contact(double limit) {
      this.limit = limit;
    }

    void include(double bottom, double top, int index) {
      if (top <= limit + EPS) {
        if (top > floor) {
          floor = top;
          part = index;
        }
      } else ceiling = Math.min(ceiling, bottom);
    }
  }
}
