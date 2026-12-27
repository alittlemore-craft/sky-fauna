package io.github.alittlemorecraft.sky_fauna.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.alittlemorecraft.sky_fauna.WhaleBody;
import io.github.alittlemorecraft.sky_fauna.WhaleProp;
import io.github.alittlemorecraft.sky_fauna.WhaleSize;
import io.github.alittlemorecraft.sky_fauna.WhaleSwim;
import io.github.alittlemorecraft.sky_fauna.WhaleVariant;
import io.github.alittlemorecraft.sky_fauna.client.WhaleTextureComposer.Pixels;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarFile;
import javax.imageio.ImageIO;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Tests the authored cuboids in model units, including flat vegetation and moving joints. */
public final class WhaleAttachmentTest {
  static final float EPS = .0005F;

  record Box(String name, int index, Vector3f center, Vector3f[] axes, Vector3f half) {
    boolean contains(Vector3f point) {
      var delta = point.sub(center, new Vector3f());
      for (int i = 0; i < 3; i++) {
        if (Math.abs(delta.dot(axes[i])) >= half.get(i)) return false;
      }
      return true;
    }

    Box transform(Matrix4f matrix) {
      var directions = new Vector3f[3];
      var extent = new Vector3f(half);
      for (int i = 0; i < 3; i++) {
        directions[i] = matrix.transformDirection(axes[i], new Vector3f());
        extent.setComponent(i, half.get(i) * directions[i].length());
        directions[i].normalize();
      }
      return new Box(
          name, index, matrix.transformPosition(center, new Vector3f()), directions, extent);
    }

    private float radius(Vector3f axis) {
      return half.x * Math.abs(axes[0].dot(axis))
          + half.y * Math.abs(axes[1].dot(axis))
          + half.z * Math.abs(axes[2].dot(axis));
    }

    private boolean separated(Box other, Vector3f delta, Vector3f axis) {
      return Math.abs(delta.dot(axis)) > radius(axis) + other.radius(axis) + EPS;
    }

    boolean touches(Box other) {
      Vector3f delta = other.center.sub(center, new Vector3f());
      int seams = 0;
      for (var axis : axes) {
        float overlap = radius(axis) + other.radius(axis) - Math.abs(delta.dot(axis));
        if (overlap < -EPS) return false;
        if (overlap < EPS) seams++;
      }
      // A corner or an edge between solid blocks cannot carry a load.
      if (seams > 1
          && half.get(half.minComponent()) > 0
          && other.half.get(other.half.minComponent()) > 0) return false;
      for (var axis : other.axes) if (separated(other, delta, axis)) return false;
      Vector3f normal = new Vector3f();
      for (var a : axes)
        for (var b : other.axes) {
          a.cross(b, normal);
          if (normal.lengthSquared() > 1e-8F && separated(other, delta, normal.normalize()))
            return false;
        }
      return true;
    }
  }

  record Part(String name, String parent, Vector3f pivot, List<List<Box>> groups) {}

  private static Vector3f vector(JsonArray values) {
    return new Vector3f(
        values.get(0).getAsFloat(), values.get(1).getAsFloat(), values.get(2).getAsFloat());
  }

  private static Matrix4f rotate(Matrix4f matrix, Vector3f pivot, Vector3f angles) {
    float rad = (float) Math.PI / 180;
    return matrix.translate(pivot).rotateZYX(angles.z * rad, -angles.y * rad, -angles.x * rad);
  }

  private static List<Part> parts(JsonObject source) {
    var result = new ArrayList<Part>();
    for (var node :
        source
            .getAsJsonArray("minecraft:geometry")
            .get(0)
            .getAsJsonObject()
            .getAsJsonArray("bones")) {
      var bone = node.getAsJsonObject();
      String name = bone.get("name").getAsString();
      var groups = new ArrayList<List<Box>>();
      int index = 0;
      for (var entry : bone.getAsJsonArray("cubes")) {
        var cube = entry.getAsJsonObject();
        var half = vector(cube.getAsJsonArray("size")).mul(.5F);
        if (!(half.x > 0 && half.y > 0 && half.z >= 0))
          throw new AssertionError("Invalid extents " + name + ":" + index);
        var center = vector(cube.getAsJsonArray("origin")).add(half).mul(-1, 1, 1);
        var box =
            new Box(
                name + ":" + index,
                index++,
                center,
                new Vector3f[] {
                  new Vector3f(1, 0, 0), new Vector3f(0, 1, 0), new Vector3f(0, 0, 1)
                },
                half);
        if (cube.has("rotation")) {
          var pivot = vector(cube.getAsJsonArray("pivot")).mul(-1, 1, 1);
          box =
              box.transform(
                  rotate(new Matrix4f(), pivot, vector(cube.getAsJsonArray("rotation")))
                      .translate(new Vector3f(pivot).negate()));
        }
        var group = new ArrayList<Box>();
        group.add(box);
        var current = box;
        for (var it = groups.iterator(); it.hasNext(); ) {
          var previous = it.next();
          // A transparent plane cannot bridge two pieces of solid anatomy.
          if (current.half.z > 0
              && previous.getFirst().half.z > 0
              && previous.stream().anyMatch(current::touches)) {
            group.addAll(previous);
            it.remove();
          }
        }
        groups.add(group);
      }
      result.add(
          new Part(
              name,
              bone.has("parent") ? bone.get("parent").getAsString() : null,
              vector(bone.getAsJsonArray("pivot")).mul(-1, 1, 1),
              groups));
    }
    return result;
  }

  private static Pixels vanilla(String id) throws IOException {
    try (var stream =
        WhaleAttachmentTest.class.getResourceAsStream(
            "/assets/" + id.replace(":", "/textures/") + ".png")) {
      var image = ImageIO.read(Objects.requireNonNull(stream, id));
      int w = image.getWidth(), h = image.getHeight();
      return new Pixels(w, h, image.getRGB(0, 0, w, h, null, 0, w));
    }
  }

  private static void checkFaces(
      WhaleMesh.Bone mesh, Map<String, JsonArray> bones, Set<String> failures) {
    int expected = 0;
    for (var value : bones.get(mesh.name())) {
      var cube = value.getAsJsonObject();
      boolean flat = cube.getAsJsonArray("size").get(2).getAsInt() == 0;
      expected += flat ? 1 : cube.getAsJsonObject("uv").size();
    }
    if (mesh.faces().size() != expected)
      failures.add(
          mesh.name() + " expected " + expected + " two-sided quads, got " + mesh.faces().size());
    for (var child : mesh.children()) checkFaces(child, bones, failures);
  }

  // A rectangular face is convex. If one host covers both ends of a visible texel
  // edge (all four corners for patches), the entire contact lies on that face.
  private static boolean supported(Box plant, List<Box> hosts, int col, int row, boolean patch) {
    for (var host : hosts) {
      boolean covers = true;
      for (int x = col; x <= col + 1 && covers; x++)
        for (int y = patch ? row : row + 1; y <= row + 1; y++) {
          var point =
              new Vector3f(plant.center)
                  .fma(x - plant.half.x, plant.axes[0])
                  .fma(plant.half.y - y, plant.axes[1])
                  .sub(host.center);
          float gap = point.dot(host.axes[1]) - host.half.y;
          if (gap < -EPS
              || gap > (patch ? .1F : EPS)
              || Math.abs(point.dot(host.axes[0])) > host.half.x + EPS
              || Math.abs(point.dot(host.axes[2])) > host.half.z + EPS) {
            covers = false;
            break;
          }
        }
      if (covers) return true;
    }
    return false;
  }

  // Diagonal branches in Minecraft pixel art touch at corners. Inspect the
  // first square frame, which is the one used by the whale atlas.
  private static boolean connected(Pixels pixels) {
    int w = pixels.width();
    var opaque = new java.util.HashSet<Integer>();
    for (int y = 0; y < w; y++)
      for (int x = 0; x < w; x++) if ((pixels.get(x, y) >>> 24) >= 26) opaque.add(y * (w + 2) + x);
    if (opaque.isEmpty()) return false;
    var queue = new java.util.ArrayDeque<Integer>();
    int first = opaque.iterator().next();
    queue.add(first);
    opaque.remove(first);
    while (!queue.isEmpty()) {
      int here = queue.remove();
      for (int dy = -1; dy <= 1; dy++)
        for (int dx = -1; dx <= 1; dx++) {
          int next = here + dy * (w + 2) + dx;
          if (opaque.remove(next)) queue.add(next);
        }
    }
    return opaque.isEmpty();
  }

  private static WhaleMeshAudit checkSprites(
      JsonObject geometry, JsonObject layout, Pixels atlas, List<Part> parts, Set<String> failures)
      throws IOException {
    var planes = new HashMap<String, Box>();
    var hanging = new java.util.HashSet<String>();
    var hosts = new HashMap<String, List<Box>>();
    for (var part : parts) {
      var boxes = part.groups.stream().flatMap(List::stream).toList();
      hosts.put(part.name, boxes.stream().filter(b -> b.half.z > 0).toList());
      for (var box : boxes) if (box.half.z == 0) planes.put(box.name, box);
    }
    for (var part : parts)
      if (part.name.startsWith("flora") && hosts.get(part.name).isEmpty())
        hosts.put(part.name, hosts.get(part.parent));
    var bones = new HashMap<String, JsonArray>();
    for (var node :
        geometry
            .getAsJsonArray("minecraft:geometry")
            .get(0)
            .getAsJsonObject()
            .getAsJsonArray("bones")) {
      var bone = node.getAsJsonObject();
      bones.put(bone.get("name").getAsString(), bone.getAsJsonArray("cubes"));
    }
    var mesh = WhaleMesh.bake(geometry);
    checkFaces(mesh, bones, failures);
    for (var node : layout.getAsJsonArray("decorations")) {
      var entry = node.getAsJsonObject();
      String bone = entry.get("bone").getAsString();
      int index = entry.get("cube").getAsInt();
      var box = planes.remove(bone + ":" + index);
      if (box == null) continue;
      var cube = bones.get(bone).get(index).getAsJsonObject();
      String id =
          layout
              .getAsJsonArray("slots")
              .get(entry.get("slot").getAsInt())
              .getAsJsonObject()
              .get("side")
              .getAsString();
      var expected = vanilla(id);
      boolean kelp = id.equals("minecraft:block/kelp_plant");
      if (kelp) hanging.add(box.name);
      boolean patch = Math.abs(box.axes[1].y) < EPS;
      if (Math.abs(box.axes[1].y - 1) > EPS && !patch) failures.add(box.name + " unsupported tilt");
      if (!entry.has("sampling")
          || !entry.get("sampling").getAsString().equals("sprite")
          || cube.getAsJsonArray("size").get(0).getAsFloat() != expected.width()
          || cube.getAsJsonArray("size").get(1).getAsFloat() != expected.width())
        throw new AssertionError("Unsupported cutout " + box.name);
      if (!patch && !connected(expected))
        failures.add(box.name + " detached sprite fragments " + id);
      for (String face : List.of("north", "south")) {
        int[] uv = WhaleTextureComposer.face(cube, face);
        boolean root = false, tip = false;
        if (uv[2] != expected.width() || uv[3] != expected.width())
          throw new AssertionError("Unexpected sprite scale " + box.name);
        for (int row = 0; row < uv[3]; row++) {
          for (int col = 0; col < uv[2]; col++) {
            int pixel = atlas.get(uv[0] + col, uv[1] + row);
            if (pixel != expected.get(col, row))
              failures.add(box.name + " incompatible sprite " + id);
            if ((pixel >>> 24) < 26) continue;
            if (Math.abs(col + .5 - uv[2] / 2.) <= .5) {
              root |= row == uv[3] - 1;
              tip |= row == 0;
            }
            if (face.equals("south")
                && !kelp
                && (patch || row == uv[3] - 1)
                && !supported(box, hosts.get(bone), col, row, patch))
              failures.add(box.name + " unsupported visible texel " + col + "," + row);
          }
        }
        if (id.equals("minecraft:block/kelp_plant") && !tip)
          failures.add(box.name + " transparent hanging joint on " + face);
        if (box.axes[1].y > .999F && !root) failures.add(box.name + " transparent base on " + face);
      }
    }
    if (!planes.isEmpty()) failures.add("Unmapped planes " + planes.keySet());
    checkPlants(parts, hanging, failures);
    return new WhaleMeshAudit(mesh, bones, parts, failures);
  }

  // Contact at a leaf tip or with the other half of a crossed sprite can hide a floating stem.
  private static void checkPlants(List<Part> parts, Set<String> hanging, Set<String> failures) {
    for (var part : parts) {
      var boxes = part.groups.stream().flatMap(List::stream).toList();
      var support =
          parts.stream()
              .filter(p -> part.name.startsWith("flora") ? p.name.equals(part.parent) : p == part)
              .flatMap(p -> p.groups.stream())
              .flatMap(List::stream)
              .filter(b -> b.half.get(b.half.minComponent()) > 0)
              .toList();
      for (var plant : boxes) {
        if (plant.half.z != 0 || plant.axes[1].y < .999F) continue;
        boolean crossed =
            boxes.stream()
                .anyMatch(
                    b ->
                        b.half.z == 0
                            && b.center.distance(plant.center) < 2
                            && Math.abs(b.axes[0].dot(plant.axes[0])) < EPS);
        if (crossed == hanging.contains(plant.name))
          failures.add(plant.name + " unclassified attachment");
        if (!crossed) {
          // Each hanging segment must reach a solid ceiling or the next segment on this bone.
          var top = new Vector3f(plant.center).add(0, plant.half.y, 0);
          boolean joined =
              boxes.stream()
                  .anyMatch(
                      b ->
                          b.half.z == 0
                              && hanging.contains(b.name)
                              && b.axes[0].equals(plant.axes[0], EPS)
                              && new Vector3f(b.center).sub(0, b.half.y, 0).equals(top, EPS));
          if (!joined && support.stream().noneMatch(b -> b.contains(top)))
            failures.add(plant.name + " missing hanging support");
          continue;
        }
        var base = new Vector3f(plant.center).sub(0, plant.half.y, 0);
        if (part.name.startsWith("flora") && !part.pivot.equals(base, EPS))
          failures.add(plant.name + " sways around a point away from its stem");
        for (float x : new float[] {-.5F, .5F}) {
          for (float z : new float[] {-.5F, .5F}) {
            var soil = new Vector3f(base).add(x, -.25F, z);
            var stem = new Vector3f(base).add(x, .25F, z);
            if (support.stream().noneMatch(b -> b.contains(soil))
                || support.stream().anyMatch(b -> b.contains(stem)))
              failures.add(plant.name + " stem is off the surface");
          }
        }
      }
    }
  }

  private static JsonObject read(String path) throws IOException {
    try (var stream = WhaleAttachmentTest.class.getResourceAsStream("/assets/sky_fauna/" + path)) {
      return JsonParser.parseReader(
              new InputStreamReader(Objects.requireNonNull(stream), StandardCharsets.UTF_8))
          .getAsJsonObject();
    }
  }

  private static boolean joined(List<Box> group, List<Box> parent) {
    for (var box : group) for (var support : parent) if (box.touches(support)) return true;
    return false;
  }

  private static ArrayList<List<Box>> pose(
      List<Part> parts, WhaleSwim swim, WhaleSwim.Frame frame, WhaleMeshAudit audit) {
    var matrices = new java.util.HashMap<String, Matrix4f>();
    var groups = new ArrayList<List<Box>>();
    for (var part : parts) {
      var matrix = part.parent == null ? new Matrix4f() : new Matrix4f(matrices.get(part.parent));
      var pose = swim.pose(part.name, frame);
      if (pose != null && pose.scale().y == 0) {
        if (!part.name.equals("eyelid_left") && !part.name.equals("eyelid_right"))
          throw new AssertionError("Invisible attachment " + part.name);
        continue;
      }
      if (pose != null)
        rotate(matrix, part.pivot, pose.rotation())
            .scale(pose.scale())
            .translate(new Vector3f(part.pivot).negate());
      matrices.put(part.name, matrix);
      for (var group : part.groups)
        if (group.getFirst().half.z > 0)
          groups.add(group.stream().map(box -> box.transform(matrix)).toList());
    }
    if (audit != null) audit.verify(swim, frame, matrices);
    return groups;
  }

  /** Independent vertical ray against a rendered cuboid in model pixels. */
  private static double faceHeight(Box box, float x, float z, boolean top) {
    var c = box.center;
    double low = Double.NEGATIVE_INFINITY, high = Double.POSITIVE_INFINITY;
    for (int i = 0; i < 3; i++) {
      var axis = box.axes[i];
      double d = axis.x * (x - c.x) + axis.z * (z - c.z), half = box.half.get(i);
      if (Math.abs(axis.y) < 1e-7) {
        if (Math.abs(d) > half) {
          high = Double.NEGATIVE_INFINITY;
          break;
        }
      } else {
        double mid = c.y - d / axis.y, extent = half / Math.abs(axis.y);
        low = Math.max(low, mid - extent);
        high = Math.min(high, mid + extent);
      }
    }
    return high > low ? (top ? high : low) : Double.NaN;
  }

  private static List<Part> adult(WhaleVariant form) throws IOException {
    var geometry = read("geo/whales/" + form.id() + ".geo.json");
    var layout = read("whales/material_layout.json").getAsJsonObject(form.id());
    return parts(WhaleBody.shape(geometry, layout, WhaleSize.ADULT));
  }

  public static double underside(WhaleVariant form, double song, Vec3 position) throws IOException {
    var parts = adult(form);
    var swim = WhaleSwim.read(read("animations/whales/" + form.swimClip() + ".animation.json"));
    double bottom = Double.POSITIVE_INFINITY;
    for (var group : pose(parts, swim, swim.frame(0, 0, 0, 0, song), null)) {
      for (var box : group) {
        double low = faceHeight(box, (float) (16 * position.x), (float) (16 * position.z), false);
        if (Double.isFinite(low)) bottom = Math.min(bottom, low / 16);
      }
    }
    return bottom;
  }

  public static List<Vec3> surface(WhaleVariant form, double time, double turn) throws IOException {
    var parts = adult(form);
    var swim = WhaleSwim.read(read("animations/whales/" + form.swimClip() + ".animation.json"));
    var slots = new java.util.HashMap<Long, Double>();
    for (var group : pose(parts, swim, swim.frame(time, .18, .07, turn), null))
      for (var box : group) {
        if (box.half.x * box.half.y * box.half.z == 0) continue;
        var c = box.center;
        double r = box.half.length();
        for (int x = (int) Math.floor((c.x - r) / 4) * 4; x < c.x + r; x += 4)
          for (int z = (int) Math.floor((c.z - r) / 4) * 4; z < c.z + r; z += 4) {
            double high = faceHeight(box, x, z, true);
            if (Double.isFinite(high)) slots.merge(column(x, z), high, Math::max);
          }
      }
    var points = new ArrayList<Vec3>();
    slots.forEach((k, y) -> points.add(new Vec3((k >> 32) / 16., y / 16., k.intValue() / 16.)));
    return points;
  }

  private static void check(
      List<Part> parts,
      WhaleSwim swim,
      WhaleSwim.Frame frame,
      WhaleMeshAudit audit,
      Set<String> failures) {
    var groups = pose(parts, swim, frame, audit);
    var connected = new ArrayList<List<Box>>();
    connected.add(groups.stream().max(java.util.Comparator.comparingInt(List::size)).orElseThrow());
    groups.remove(connected.getFirst());
    boolean changed;
    do {
      changed = false;
      for (var it = groups.iterator(); it.hasNext(); ) {
        var group = it.next();
        if (connected.stream().anyMatch(other -> joined(group, other))) {
          connected.add(group);
          it.remove();
          changed = true;
        }
      }
    } while (changed && !groups.isEmpty());
    for (var group : groups) failures.add(group.getFirst().name + " (" + group.size() + ")");
  }

  // Flank inlays can remain connected at one end and still form a fence.
  // Scan the upper envelope in the bone's own pixel grid to expose
  // unsupported sections along either horizontal axis.
  private static void checkRidges(List<Part> parts, Set<String> failures) {
    for (var part : parts) {
      // Eyelids slide over the head, they are not terrain on their own bone.
      if (part.name.equals("eyelid_left") || part.name.equals("eyelid_right")) continue;
      var heights = new HashMap<Long, Float>();
      var grid =
          part.groups.stream()
              .flatMap(List::stream)
              .filter(
                  box ->
                      box.half.z > 0
                          && box.axes[1].equals(new Vector3f(0, 1, 0), EPS)
                          && box.axes[0].equals(new Vector3f(1, 0, 0), EPS))
              .toList();
      for (var box : grid) {
        for (int x = Math.round(box.center.x - box.half.x); x < box.center.x + box.half.x; x++)
          for (int z = Math.round(box.center.z - box.half.z); z < box.center.z + box.half.z; z++)
            heights.merge(column(x, z), box.center.y + box.half.y, Math::max);
      }
      for (var box : grid) {
        boolean alongZ = box.half.z > box.half.x;
        float thickness = 2 * Math.min(box.half.x, box.half.z);
        int length = Math.round(2 * Math.max(box.half.x, box.half.z));
        // Scan inlays at most 1/8 block thick and at least half a block long.
        if (thickness > 2 || length < 8 || box.half.y * 2 <= thickness) continue;
        int x = Math.round(box.center.x - box.half.x), z = Math.round(box.center.z - box.half.z);
        float top = box.center.y + box.half.y;
        for (int i = 0; i < length; i++) {
          int a = x + (alongZ ? 0 : i), b = z + (alongZ ? i : 0);
          if (heights.getOrDefault(column(a, b), -Float.MAX_VALUE) > top + EPS) continue;
          float left =
              heights.getOrDefault(
                  column(a - (alongZ ? 1 : 0), b - (alongZ ? 0 : 1)), Float.NEGATIVE_INFINITY);
          int width = Math.round(thickness);
          float right =
              heights.getOrDefault(
                  column(a + (alongZ ? width : 0), b + (alongZ ? 0 : width)),
                  Float.NEGATIVE_INFINITY);
          if (top - Math.max(left, right) > thickness + EPS) {
            failures.add(box.name + " exposed narrow wall at " + a + "," + b);
            break;
          }
        }
      }
    }
  }

  private static long column(int x, int z) {
    return ((long) x << 32) | (z & 0xffffffffL);
  }

  private static void naturalMaterials(JsonObject layouts) throws IOException {
    var processed = new TreeSet<String>();
    for (var entry : layouts.entrySet()) {
      String form = entry.getKey();
      var layout = entry.getValue().getAsJsonObject();
      for (var node : layout.getAsJsonArray("decorations")) {
        var paint = node.getAsJsonObject();
        String bone = paint.get("bone").getAsString();
        if (!bone.startsWith("tail") && !bone.startsWith("flipper") && !bone.startsWith("pectoral"))
          continue;
        var material =
            paint.has("slot")
                ? layout.getAsJsonArray("slots").get(paint.get("slot").getAsInt()).getAsJsonObject()
                : layout.getAsJsonObject(paint.get("role").getAsString());
        for (var face : material.entrySet()) {
          String id = face.getValue().getAsString();
          if (id.matches(".*_(log|stem|wood|hyphae|planks)(_.+)?"))
            processed.add(form + " " + bone + " " + id);
        }
      }
      var textures = WhaleTextureComposer.requiredTextureIds(layout);
      for (String id : textures) {
        // Smooth basalt occurs around geodes. The hollow oak interior matches fallen logs.
        if (id.equals("minecraft:block/smooth_basalt")
            || (form.equals("rooted") && id.equals("minecraft:block/stripped_oak_log"))) continue;
        String block = id.substring(id.lastIndexOf('/') + 1);
        if (block.matches("(smooth|polished|cut|stripped)_.*")
            || block.matches(
                ".*_(planks|bricks?|wool|concrete|glass|stained_glass|glazed_terracotta)")
            || block.matches("(packed_mud|glass|bricks|anvil|(?:iron|gold|copper|netherite)_block)")
            || (block.endsWith("_terracotta")
                && !block.matches("(white|orange|yellow|red|brown|light_gray)_terracotta"))
            || (block.endsWith("_chalk") && !id.equals("natures_spirit:block/white_chalk")))
          processed.add(form + " " + id);
      }
    }
    if (!processed.isEmpty()) throw new AssertionError("Processed whale materials: " + processed);
  }

  private static void checkMine(List<Part> parts, WhaleMesh.Bone mesh) {
    var bones = new ArrayList<WhaleMesh.Bone>();
    bones.add(mesh);
    bones.addAll(mesh.children());
    int carts = 0, rails = 0, bushes = 0;
    for (var bone : bones) {
      var support =
          parts.stream()
              .filter(part -> part.name.equals(bone.name()))
              .findFirst()
              .orElseThrow()
              .groups
              .stream()
              .flatMap(List::stream)
              .toList();
      for (var prop : bone.props()) {
        Vec3 base = prop.base().scale(16);
        if (prop.kind() == WhaleProp.Kind.DEAD_BUSH) bushes++;
        else if (!bone.name().equals("body")
            || base.x < -76
            || base.x > -16
            || base.y != 64
            || base.z < -63
            || base.z > -30) throw new AssertionError("Manufactured prop outside the mine " + prop);
        if (prop.kind() == WhaleProp.Kind.MINECART) {
          carts++;
          for (int x = -10; x < 10; x++) {
            var foot = prop.base().add((x + .5) / 16, 0, 0);
            if (bone.props().stream()
                .noneMatch(
                    rail ->
                        rail.kind() == WhaleProp.Kind.RAIL
                            && rail.base().y == foot.y
                            && rail.base().z == foot.z
                            && Math.abs(rail.base().x - foot.x) < .5))
              throw new AssertionError("Cart outside track " + foot);
          }
        } else {
          if (prop.kind() == WhaleProp.Kind.RAIL) rails++;
          int extent = prop.kind() == WhaleProp.Kind.RAIL ? 8 : 2;
          for (int x = -extent; x < extent; x++)
            for (int z = -extent; z < extent; z++) {
              var point =
                  new Vector3f(
                      (float) base.x + x + .5F, (float) base.y - .25F, (float) base.z + z + .5F);
              if (support.stream().noneMatch(box -> box.contains(point)))
                throw new AssertionError("Missing support for " + prop + " at " + point);
            }
        }
      }
    }
    if (carts != 1 || rails < 2 || bushes == 0)
      throw new AssertionError("Incomplete badlands mine");
  }

  private static void inventory(JsonObject layouts) throws IOException {
    var ids = new TreeSet<String>();
    for (var variant : WhaleVariant.values()) ids.add(variant.id());
    if (!layouts.keySet().equals(ids))
      throw new AssertionError(
          "Material layouts differ from registered whales: " + layouts.keySet());
    String prefix = "assets/sky_fauna/geo/whales/";
    var files = new TreeSet<String>();
    try (var jar =
        new JarFile(
            Path.of(WhaleMesh.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                .toFile())) {
      jar.stream()
          .map(java.util.jar.JarEntry::getName)
          .filter(name -> name.startsWith(prefix) && name.endsWith(".geo.json"))
          .forEach(
              name ->
                  files.add(name.substring(prefix.length(), name.length() - ".geo.json".length())));
    } catch (java.net.URISyntaxException ex) {
      throw new IOException(ex);
    }
    if (!files.equals(ids))
      throw new AssertionError(
          "Packaged whale geometry differs from registry: " + files + " vs " + ids);
  }

  private static void checkStarfield(List<Part> parts, JsonObject layout) {
    var palette =
        Set.of(
            "minecraft:block/end_stone",
            "betterend:block/dense_snow",
            "betterend:block/ancient_emerald_ice",
            "betterend:block/dense_emerald_ice",
            "betterend:block/emerald_ice");
    if (!WhaleTextureComposer.requiredTextureIds(layout).equals(palette))
      throw new AssertionError("Starfield surfaces differ from the biome");
    var rays =
        parts.stream()
            .filter(part -> part.name.equals("body"))
            .flatMap(part -> part.groups.stream())
            .flatMap(List::stream)
            .map(box -> box.axes[1])
            .toList();
    // Flat spokes have coplanar directions even when their plane is tilted.
    var normal = new Vector3f();
    for (var a : rays)
      for (var b : rays) {
        a.cross(b, normal);
        if (normal.lengthSquared() < .25F) continue;
        for (var c : rays) if (Math.abs(c.dot(normal)) > .5F) return;
      }
    throw new AssertionError("Starfield rays lie in one plane");
  }

  private static void checkCanopy() {
    var sheet = new Pixels(32, 32, new int[1024]);
    for (int i = 0; i < 1024; i++) sheet.argb()[i] = 0xff000000 | i;
    if (WhaleTextureComposer.blockFace(sheet, "minecraft:block/leaves") != sheet)
      throw new AssertionError("An ordinary HD leaf tile must retain its full extent");
    for (String model : List.of("betterleaves:block/leaves", "betterleaves:block/leaves_notint")) {
      var tile = WhaleTextureComposer.blockFace(sheet, model);
      for (int x = 0; x < 16; x++)
        for (int y = 0; y < 16; y++)
          if (WhaleTextureComposer.sample(tile, x, y) != sheet.get(x + 8, y + 8))
            throw new AssertionError("Wrong block UVs for " + model);
    }

    // A branch meets the lower face away from the centre, a second leaf meets
    // the mirrored side. Neither seam may punch a hole in the outside of the crown.
    var geometry =
        JsonParser.parseString(
                """
        {"minecraft:geometry":[{"bones":[{"name":"body","cubes":[
          {"origin":[0,0,0],"size":[16,16,16],"uv":[0,0]},
          {"origin":[3,-5,2],"size":[6,5,4],"uv":[80,0]},
          {"origin":[-4,4,7],"size":[4,8,6],"uv":[120,0]}
        ]}]}]}
        """)
            .getAsJsonObject();
    var layout =
        JsonParser.parseString(
                """
        {"schema":2,"variety":"tree","slots":[],"eyes":[],
          "decorations":[{"bone":"body","cube":0,"role":"growth"},
                         {"bone":"body","cube":1,"role":"skin"},
                         {"bone":"body","cube":2,"role":"growth"}]}
        """)
            .getAsJsonObject();
    for (String role : List.of("skin", "growth", "edge", "coat")) {
      var surface = new JsonObject();
      for (String face : List.of("top", "bottom", "side"))
        surface.addProperty(face, role.equals("growth") ? "leaves" : "trunk");
      layout.add(role, surface);
    }
    var leaves = new Pixels(16, 16, new int[256]);
    java.util.Arrays.fill(leaves.argb(), 0xff83bf45);
    leaves.argb()[0] = 0;
    var atlas =
        WhaleTextureComposer.compose(
            "tree", geometry, layout, Map.of("leaves", leaves, "trunk", sheet));
    for (int x = 0; x < 16; x++)
      for (int z = 0; z < 16; z++) {
        boolean branch = x >= 3 && x < 9 && z >= 2 && z < 6;
        if (atlas.get(32 + x, 15 - z) != (branch ? 0 : leaves.get(x, z)))
          throw new AssertionError("Wrong branch cutout at " + x + "," + z);
        boolean neighbor = z >= 7 && z < 13 && x >= 4 && x < 12;
        if (atlas.get(15 - z, 16 + x) != (neighbor ? 0 : leaves.get(z, x)))
          throw new AssertionError("Wrong side cutout at " + x + "," + z);
      }
    if (atlas.get(84, 0) == 0 || atlas.get(130, 6) != 0)
      throw new AssertionError("Missing trunk or duplicate leaf seam");
  }

  private static void checkTreePixels(JsonObject original, JsonObject model, WhaleSize size) {
    var occupied = new java.util.BitSet();
    for (var source : List.of(original, model)) {
      for (var bone :
          source
              .getAsJsonArray("minecraft:geometry")
              .get(0)
              .getAsJsonObject()
              .getAsJsonArray("bones")) {
        var cubes = bone.getAsJsonObject().getAsJsonArray("cubes");
        if (cubes == null) continue;
        for (var entry : cubes) {
          var cube = entry.getAsJsonObject();
          if (source == model && !cube.has("treeMaterial")) continue;
          for (var side : cube.getAsJsonObject("uv").keySet()) {
            var rect = WhaleTextureComposer.face(cube, side);
            int tile = WhaleTextureComposer.SIZE;
            if (source == original) {
              for (int y = rect[1] + Math.min(0, rect[3]);
                  y < rect[1] + Math.max(0, rect[3]);
                  y++) {
                int start = y * tile + rect[0];
                occupied.set(start, start + rect[2]);
              }
            } else {
              var dims = cube.getAsJsonArray("size");
              int horizontal = side.equals("west") || side.equals("east") ? 2 : 0;
              int vertical = side.equals("up") || side.equals("down") ? 2 : 1;
              if (Math.abs(dims.get(horizontal).getAsDouble() * size.factor() - rect[2]) > .01
                  || Math.abs(dims.get(vertical).getAsDouble() * size.factor() - rect[3]) > .01)
                throw new AssertionError("Distorted tree face " + side);
              for (int y = rect[1]; y < rect[1] + rect[3]; y++) {
                int start = y * tile + rect[0];
                if (!occupied.get(start, start + rect[2]).isEmpty())
                  throw new AssertionError("Tree overwrites adult atlas");
              }
            }
          }
        }
      }
    }
  }

  private static void checkTrialStroke(WhaleSwim swim, double period) {
    for (String name :
        List.of(
            "pectoral_fin_left",
            "pectoral_fin_right",
            "flipper_tip_left",
            "flipper_tip_right",
            "tail",
            "tail_flukes")) {
      double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY, previous = Double.NaN;
      for (int i = 0; i <= 2000; i++) {
        int sign = i % 2 == 0 ? -1 : 1;
        var frame = swim.frame(i * period / 2000, i % 2 * .38, sign * .12, sign * 8, 1, 1);
        if (swim.pose("head", frame) != null || swim.pose("body", frame) != null)
          throw new AssertionError("Giant habitat shifted during stroke");
        var rotation = swim.pose(name, frame).rotation();
        double angle = name.startsWith("tail") ? rotation.x : rotation.z;
        if (!Double.isFinite(angle) || Math.abs(angle - previous) > 1)
          throw new AssertionError("Discontinuous stroke on " + name);
        previous = angle;
        min = Math.min(min, angle);
        max = Math.max(max, angle);
      }
      if (max - min < 14) throw new AssertionError("Missing stroke on " + name);
    }
  }

  private static void outflow(JsonObject model) {
    var pools = new ArrayList<Vector3f[]>();
    var ledges = new ArrayList<Vector3f[]>();
    for (var bone :
        model
            .getAsJsonArray("minecraft:geometry")
            .get(0)
            .getAsJsonObject()
            .getAsJsonArray("bones")) {
      for (var raw : bone.getAsJsonObject().getAsJsonArray("cubes")) {
        var cube = raw.getAsJsonObject();
        if (!cube.has("blockMaterial")
            || !cube.getAsJsonObject("blockMaterial")
                .get("side")
                .getAsString()
                .endsWith("/water_still")
            || !cube.getAsJsonObject("uv").has("up")) continue;
        var origin = vector(cube.getAsJsonArray("origin"));
        var end = vector(cube.getAsJsonArray("size")).add(origin);
        if (cube.has("pool")) pools.add(new Vector3f[] {origin, end});
        else if (end.x - origin.x > 16 / WhaleSize.TRIAL_FACTOR)
          ledges.add(new Vector3f[] {origin, end});
      }
    }
    if (ledges.isEmpty()) throw new AssertionError("Missing waterfall outlet");
    for (var lip : ledges) {
      boolean joined =
          pools.stream()
              .anyMatch(
                  pool ->
                      Math.abs(pool[1].y - lip[1].y) < EPS
                          && Math.min(pool[1].z, lip[1].z) > Math.max(pool[0].z, lip[0].z) + EPS
                          && (Math.abs(pool[1].x - lip[0].x) < EPS
                              || Math.abs(pool[0].x - lip[1].x) < EPS));
      if (!joined) throw new AssertionError("Waterfall does not meet pool at " + lip[0]);
    }
  }

  public static void main(String[] args) throws IOException {
    checkCanopy();
    // A replacement block model can use a cut-up atlas even at the original resolution.
    var layouts = read("whales/material_layout.json");
    inventory(layouts);
    naturalMaterials(layouts);
    var replacement = new Pixels(16, 16, new int[256]);
    java.util.Arrays.fill(replacement.argb(), 0, 128, 0xff85a640);
    var materials =
        WhaleTextureComposer.loadMaterials(
            layouts, id -> replacement, WhaleAttachmentTest::vanilla);
    if (materials.get("minecraft:block/moss_block").get(0, 0) != replacement.get(0, 0))
      throw new AssertionError("Block surfaces must retain pack textures");
    for (String name : args)
      if (!layouts.has(name)) throw new AssertionError("Unknown form " + name);
    boolean failed = false;
    for (var form : WhaleVariant.values()) {
      if (args.length > 0 && !List.of(args).contains(form.id())) continue;
      var geometry = read("geo/whales/" + form.id() + ".geo.json");
      var parts = parts(geometry);
      var layout = layouts.getAsJsonObject(form.id());
      if (form.id().equals("ice_starfield")) checkStarfield(parts, layout);
      if (form == WhaleVariant.BADLANDS) checkMine(parts, WhaleMesh.bake(geometry));
      var atlas = WhaleTextureComposer.compose(form.id(), geometry, layout, materials);
      var clip = read("animations/whales/" + form.swimClip() + ".animation.json");
      var swim = WhaleSwim.read(clip);
      double length =
          clip.getAsJsonObject("animations")
              .getAsJsonObject("animation.sky_whale.idle")
              .get("animation_length")
              .getAsDouble();
      if (!(length > 0 && Double.isFinite(length)))
        throw new AssertionError("Invalid animation length for " + form);
      var failures = new TreeSet<String>();
      for (var size : WhaleSize.values()) {
        var model = WhaleBody.shape(geometry, layout, size);
        WhaleTextureComposer.trees(model, atlas, materials, size);
        checkTreePixels(geometry, model, size);
        var shaped = parts(model);
        WhaleMesh.bake(model);
        var loose = new TreeSet<String>();
        for (int phase = 0; phase < 8; phase++) {
          var frame = swim.frame(phase * length / 8, .18, .07, 8, phase % 2, (phase / 2) % 2);
          check(shaped, swim, frame, null, loose);
        }
        for (var part : loose) failures.add(size + " " + part);
      }
      if (form == WhaleVariant.STONE || form == WhaleVariant.CHERRY) {
        checkTrialStroke(swim.forTrial(), length);
        // Preview textures survive resource reload as a per-form subset of the full material map.
        var tiles = new HashMap<String, Pixels>();
        for (var id : WhaleTextureComposer.requiredTextureIds(layout))
          tiles.put(id, materials.get(id));
        for (long seed : new long[] {1, 17, 241}) {
          var model = WhaleBody.shape(geometry, layout, WhaleSize.GIANT, seed);
          var preview = WhaleTextureComposer.compose(form.id(), geometry, layout, tiles);
          WhaleTextureComposer.trees(model, preview, tiles, WhaleSize.GIANT);
          outflow(model);
          GiantShellTest.check(
              model, WhaleMesh.bake(model), swim.forTrial(), form + " " + seed, failures);
        }
      }
      checkRidges(parts, failures);
      var audit = checkSprites(geometry, layout, atlas, parts, failures);

      for (int step = 0; step < length * 10; step++) {
        for (double speed : new double[] {0, .18, .38, .5})
          check(parts, swim, swim.frame(step * .1, speed, 0, 0), audit, failures);
        for (int turn : new int[] {-8, 8}) {
          check(parts, swim, swim.frame(step * .1, .18, 0, turn), audit, failures);
          check(
              parts,
              swim,
              swim.frame(step * .1, .18, Math.copySign(.12, turn), turn, 1),
              audit,
              failures);
        }
      }
      System.out.println(form + " verified " + audit.summary());
      System.out.println(form + " unattached: " + failures);
      failed |= !failures.isEmpty();
    }
    if (failed) throw new AssertionError("Invalid whale geometry or attachments");
  }
}
