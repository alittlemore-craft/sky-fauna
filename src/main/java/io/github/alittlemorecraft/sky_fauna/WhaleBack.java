package io.github.alittlemorecraft.sky_fauna;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Vector3d;

/** Collision geometry follows the same bone hierarchy and animation as the rendered whale. */
final class WhaleBack {
  private static final double EPS = 1e-6;
  private static final Map<WhaleVariant, WhaleBack> FORMS = load();

  private record Bone(String name, int parent, Vector3d pivot, List<Solid> solids) {}

  private final WhaleSwim swim;
  private final List<Bone> bones = new ArrayList<>();

  static WhaleBack of(WhaleVariant variant) {
    return FORMS.get(variant);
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

  private static Map<WhaleVariant, WhaleBack> load() {
    var forms = new EnumMap<WhaleVariant, WhaleBack>(WhaleVariant.class);
    var clips = new HashMap<String, WhaleSwim>();
    for (var form : WhaleVariant.values()) {
      var clip =
          clips.computeIfAbsent(
              form.swimClip(),
              name -> WhaleSwim.read(read("animations/whales/" + name + ".animation.json")));
      var geometry =
          read("geo/whales/" + form.id() + ".geo.json")
              .getAsJsonArray("minecraft:geometry")
              .get(0)
              .getAsJsonObject();
      forms.put(form, new WhaleBack(geometry, clip));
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
  }

  private static List<Solid> solids(JsonObject body) {
    var solids = new ArrayList<Solid>();
    for (var value : body.getAsJsonArray("cubes")) {
      var cube = value.getAsJsonObject();
      var half = vector(cube, "size").div(32);
      if (half.x * half.y * half.z == 0) continue;
      var center = point(cube, "origin").add(-half.x, half.y, half.z);
      var transform = new Matrix4d();
      if (cube.has("rotation")) rotate(transform, point(cube, "pivot"), vector(cube, "rotation"));
      solids.add(Solid.create(center, half, transform));
    }
    return solids;
  }

  private record Part(Matrix4d world, Matrix4d local) {
    Vector3d relative(Vec3 p) {
      return local.transformPosition(new Vector3d(p.x, p.y, p.z));
    }
  }

  record Frame(WhaleBack back, List<Part> parts, double scale) {
    Vector3d relative(Vec3 point) {
      return parts.getFirst().relative(point);
    }

    Vec3 carry(Frame next, int part, Vec3 point) {
      var p = next.parts.get(part).world.transformPosition(parts.get(part).relative(point));
      return new Vec3(p.x, p.y, p.z);
    }

    Contact contact(Vec3 feet, double radius, double height, double limit) {
      var contact = new Contact(limit);
      for (int i = 0; i < parts.size(); i++) {
        var part = parts.get(i);
        var pos = part.relative(feet);
        var up = part.local.transformDirection(new Vector3d(0, 1, 0));
        for (var solid : back.bones.get(i).solids)
          solid.intersect(pos, up, radius / scale, height / scale, i, contact);
      }
      return contact;
    }
  }

  Frame frame(Vec3 origin, float yaw, double scale, double time, Vec3 motion, double turn) {
    var sample = swim.frame(time, motion.horizontalDistance(), motion.y, turn);
    var root =
        new Matrix4d()
            .translation(origin.x, origin.y, origin.z)
            .rotateY(Math.toRadians(180 - yaw))
            .scale(scale);
    var parts = new ArrayList<Part>(bones.size());
    for (var bone : bones) {
      var world = new Matrix4d(bone.parent < 0 ? root : parts.get(bone.parent).world);
      var pose = swim.pose(bone.name, sample);
      if (pose != null) rotate(world, bone.pivot, new Vector3d(pose.rotation()));
      parts.add(new Part(world, world.invert(new Matrix4d())));
    }
    return new Frame(this, parts, scale);
  }

  // Each separating axis bounds the interval of foot heights that intersects this solid.
  private record Axis(Vector3d normal, double extent) {}

  private record Solid(Vector3d center, Vector3d bounds, List<Axis> axes) {
    static Solid create(Vector3d center, Vector3d half, Matrix4d rotation) {
      var basis = List.of(new Vector3d(1, 0, 0), new Vector3d(0, 1, 0), new Vector3d(0, 0, 1));
      var sides = basis.stream().map(v -> rotation.transformDirection(v, new Vector3d())).toList();
      var normals = new ArrayList<>(basis);
      if (!basis.equals(sides)) {
        normals.addAll(sides);
        for (var a : basis)
          for (var b : sides) {
            var cross = a.cross(b, new Vector3d());
            if (cross.lengthSquared() > EPS * EPS) normals.add(cross.normalize());
          }
      }
      var axes = new ArrayList<Axis>();
      for (var n : normals) {
        double radius = 0;
        for (int i = 0; i < 3; i++) radius += half.get(i) * Math.abs(n.dot(sides.get(i)));
        axes.add(new Axis(n, radius));
      }
      var bounds = new Vector3d(axes.get(0).extent, axes.get(1).extent, axes.get(2).extent);
      return new Solid(rotation.transformPosition(center), bounds, axes);
    }

    void intersect(
        Vector3d feet, Vector3d up, double radius, double height, int part, Contact hit) {
      // Cast along world Y, which has horizontal components in the banked bone's frame.
      double dx = feet.x - center.x, dy = feet.y + height * .5 - center.y, dz = feet.z - center.z;
      double mid = -dy / up.y, span = (bounds.y + height * .5) / up.y;
      double low = mid - span, high = mid + span;
      if (Math.abs(dx + mid * up.x) > bounds.x + radius + span * Math.abs(up.x)
          || Math.abs(dz + mid * up.z) > bounds.z + radius + span * Math.abs(up.z)) return;
      for (int i = 0; i < axes.size(); i++) {
        if (i == 1) continue;
        var axis = axes.get(i);
        var n = axis.normal;
        double extent =
            axis.extent + radius * (Math.abs(n.x) + Math.abs(n.z)) + height * .5 * Math.abs(n.y);
        double offset = n.x * dx + n.y * dy + n.z * dz;
        double slope = n.dot(up);
        if (Math.abs(slope) < 1e-9) {
          if (Math.abs(offset) >= extent - EPS) return;
        } else {
          double middle = -offset / slope, range = extent / Math.abs(slope);
          low = Math.max(low, middle - range);
          high = Math.min(high, middle + range);
          if (high <= low + EPS) return;
        }
      }
      hit.include(low, high, part);
    }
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
