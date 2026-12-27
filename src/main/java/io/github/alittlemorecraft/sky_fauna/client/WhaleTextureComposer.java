package io.github.alittlemorecraft.sky_fauna.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.alittlemorecraft.sky_fauna.WhaleSize;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Direction;
import net.minecraft.util.FastColor;

/** Shared CPU composition: installed block pixels retain their native sixteen-texel world scale. */
public final class WhaleTextureComposer {
  // Keep the authored 1024-square UVs intact. The extra strips hold repeatable block tiles.
  private static final int ART = 1024;
  static final int REPEAT = 80;
  public static final int SIZE = ART + 160;

  private WhaleTextureComposer() {}

  public record Pixels(int width, int height, int[] argb) {
    public Pixels {
      if (width <= 0
          || height < width
          || height % width != 0
          || argb.length != Math.multiplyExact(width, height))
        throw new IllegalArgumentException("Invalid square-frame texture pixels");
    }

    public int get(int x, int y) {
      return argb[y * width + x];
    }
  }

  // Better Leaves puts the cube face in the middle of the sheet. The border
  // belongs to the larger, crossed planes of its block model.
  static Pixels blockFace(Pixels sheet, String parent) {
    if (!parent.equals("betterleaves:block/leaves")
        && !parent.equals("betterleaves:block/leaves_notint")) return sheet;
    int size = sheet.width() / 2;
    int start = sheet.width() / 4;
    int[] pixels = new int[size * size];
    for (int y = 0; y < size; y++)
      System.arraycopy(sheet.argb(), (start + y) * sheet.width() + start, pixels, y * size, size);
    return new Pixels(size, size, pixels);
  }

  @FunctionalInterface
  interface TextureSource {
    Pixels read(String id) throws IOException;
  }

  static Map<String, Pixels> loadMaterials(
      JsonObject layouts, TextureSource installed, TextureSource vanilla) throws IOException {
    // A pack can remap a flower to a 3D model. Its UV islands cannot cover our flat planes.
    var sprites = new HashSet<String>();
    for (var entry : layouts.entrySet()) {
      var layout = entry.getValue().getAsJsonObject();
      for (var value : layout.getAsJsonArray("decorations")) {
        var surface = value.getAsJsonObject();
        if (sprite(surface)) textures(material(layout, surface), sprites);
      }
    }
    sprites.add("minecraft:block/short_grass");
    var materials = new HashMap<String, Pixels>();
    for (var entry : layouts.entrySet()) {
      var layout = entry.getValue().getAsJsonObject();
      for (String id : requiredTextureIds(layout))
        if (!materials.containsKey(id)) {
          var source = id.startsWith("minecraft:") && sprites.contains(id) ? vanilla : installed;
          materials.put(id, source.read(id));
        }
    }
    return materials;
  }

  private static boolean sprite(JsonObject surface) {
    return surface.has("sampling") && surface.get("sampling").getAsString().equals("sprite");
  }

  public static Set<String> requiredTextureIds(JsonObject layout) {
    Set<String> result = new HashSet<>();
    for (String role : Set.of("skin", "coat", "edge", "growth"))
      textures(layout.getAsJsonObject(role), result);
    for (var slot : layout.getAsJsonArray("slots")) textures(slot.getAsJsonObject(), result);
    var form = layout.get("variety").getAsString();
    if (form.equals("stone") || form.equals("cherry")) {
      for (var mineral :
          new String[] {
            "water_still",
            "short_grass",
            "gravel",
            "moss_block",
            "deepslate",
            "tuff",
            "calcite",
            "blackstone",
            "obsidian",
            "prismarine",
            "snow",
            "blue_ice",
            "mossy_cobblestone",
            "andesite"
          }) result.add("minecraft:block/" + mineral);
      if (form.equals("stone"))
        result.addAll(
            Set.of(
                "minecraft:block/oak_log",
                "minecraft:block/oak_log_top",
                "minecraft:block/oak_leaves"));
      else result.add("minecraft:block/rooted_dirt");
    }
    return Set.copyOf(result);
  }

  private static void textures(JsonObject surface, Set<String> result) {
    for (String face : Set.of("side", "top", "bottom")) result.add(surface.get(face).getAsString());
  }

  public static Pixels compose(
      String variety, JsonObject geometry, JsonObject layout, Map<String, Pixels> blocks) {
    if (layout.get("schema").getAsInt() != 2)
      throw new IllegalArgumentException("Unsupported whale material layout schema");
    if (!layout.get("variety").getAsString().equals(variety))
      throw new IllegalArgumentException("Whale material layout does not match its variety");
    for (String id : requiredTextureIds(layout))
      if (!blocks.containsKey(id))
        throw new IllegalArgumentException("Missing installed block texture " + id);
    int[] output = new int[SIZE * SIZE];
    var cutouts = new HashSet<String>();
    blocks.forEach(
        (id, tile) -> {
          for (int i = 0; i < tile.width() * tile.width(); i++)
            if ((tile.argb()[i] >>> 24) < 26) {
              cutouts.add(id);
              break;
            }
        });
    Map<String, JsonObject> surfaces = new HashMap<>();
    for (var value : layout.getAsJsonArray("decorations")) {
      JsonObject decoration = value.getAsJsonObject();
      String key = decoration.get("bone").getAsString() + ":" + decoration.get("cube").getAsInt();
      if (surfaces.put(key, decoration) != null)
        throw new IllegalArgumentException("Duplicate whale cube material " + key);
      material(layout, decoration);
    }
    Map<String, JsonObject> cubesByName = new HashMap<>();
    for (var value :
        geometry
            .getAsJsonArray("minecraft:geometry")
            .get(0)
            .getAsJsonObject()
            .getAsJsonArray("bones")) {
      JsonObject bone = value.getAsJsonObject();
      String name = bone.get("name").getAsString();
      if (!bone.has("cubes")) continue;
      JsonArray cubes = bone.getAsJsonArray("cubes");
      var solids = new ArrayList<CubePixels>();
      for (var node : cubes) {
        var shape = node.getAsJsonObject();
        var box = CubePixels.read(shape);
        if (!shape.has("rotation") && box.depth > 0) solids.add(box);
      }
      for (int index = 0; index < cubes.size(); index++) {
        JsonObject cube = cubes.get(index).getAsJsonObject();
        String key = name + ":" + index;
        cubesByName.put(key, cube);
        JsonObject surface = surfaces.get(key);
        if (surface == null) throw new IllegalArgumentException("Unassigned whale cube " + key);
        var cubePixels = CubePixels.read(cube);
        for (String face : Set.of("north", "south", "east", "west", "up", "down")) {
          if (cube.get("uv").isJsonObject() && !cube.getAsJsonObject("uv").has(face)) continue;
          int[] uv = face(cube, face);
          JsonObject reference =
              surface.has("faces") && surface.getAsJsonObject("faces").has(face)
                  ? surface.getAsJsonObject("faces").getAsJsonObject(face)
                  : surface;
          JsonObject selected = material(layout, reference);
          String direction = face.equals("up") ? "top" : face.equals("down") ? "bottom" : "side";
          String texture = selected.get(direction).getAsString();
          Pixels source = blocks.get(texture);
          // A moving habitat has no world block state to supply its foliage tint.
          int tint = tint(texture, cubePixels.x, cubePixels.z);
          boolean sprite = sprite(surface);
          // A hanging sprite is a single bunch. The bottom rows contain
          // transparent space and cannot be repeated along the branch.
          boolean pendant =
              surface.has("sampling") && surface.get("sampling").getAsString().equals("pendant");
          boolean rotate =
              surface.has("axis")
                  && switch (surface.get("axis").getAsString()) {
                    case "x" -> !face.equals("east") && !face.equals("west");
                    case "z" -> face.equals("east") || face.equals("west");
                    default -> throw new IllegalArgumentException("Unknown branch axis");
                  };
          var phase = pendant ? new FacePhase((16 - uv[2]) / 2, 0, 1, 1) : cubePixels.phase(face);
          for (int row = 0; row < Math.abs(uv[3]); row++) {
            for (int column = 0; column < uv[2]; column++) {
              int x = uv[0] + column;
              int y = uv[3] < 0 ? uv[1] - 1 - row : uv[1] + row;
              if (x < 0 || y < 0 || x >= SIZE || y >= SIZE)
                throw new IllegalArgumentException("Whale face outside atlas " + key + ":" + face);
              if (sprite) {
                output[y * SIZE + x] =
                    source.get(
                        column * source.width() / uv[2], row * source.width() / Math.abs(uv[3]));
              } else {
                int u = phase.u() + column * phase.du();
                int v = phase.v() + row * phase.dv();
                int color = rotate ? sample(source, v, -u) : sample(source, u, v);
                output[y * SIZE + x] = tint == -1 ? color : FastColor.ARGB32.multiply(color, tint);
              }
            }
          }
          if (cutouts.contains(texture) && !cube.has("rotation") && cubePixels.depth > 0)
            for (var other : solids) cubePixels.clip(face, uv, other, output);
        }
      }
    }
    eyes(output, layout, cubesByName);
    return new Pixels(SIZE, SIZE, output);
  }

  private static int tint(String texture, int x, int z) {
    return switch (texture) {
      case "minecraft:block/oak_leaves" -> 0xff74a048;
      case "minecraft:block/short_grass" -> 0xff91bd59;
      case "minecraft:block/water_still" -> 0xff4696e5;
      case "minecraft:block/mangrove_leaves" -> 0xFF8DB127;
      case "betterend:block/helix_tree_leaves" -> {
        int stage = Math.floorMod(x / 8 + z / 8, 8);
        yield FastColor.ARGB32.color(255, 237, 80 + 78 * stage / 7, 20);
      }
      default -> -1;
    };
  }

  // The selected tree forms leave this square unused. Original leaf faces include
  // cutouts for adjacent branches and cannot be stretched across a new crown.
  private static final int TREE_START = 784;
  private static final int TILE = 80;

  static void trees(JsonObject model, Pixels atlas, Map<String, Pixels> blocks, WhaleSize size) {
    var painted = new HashSet<Integer>();
    var tiles = new HashMap<String, Integer>();
    for (var bone :
        model
            .getAsJsonArray("minecraft:geometry")
            .get(0)
            .getAsJsonObject()
            .getAsJsonArray("bones")) {
      var cubes = bone.getAsJsonObject().getAsJsonArray("cubes");
      if (cubes == null) continue;
      for (var value : cubes) {
        var cube = value.getAsJsonObject();
        if (cube.has("blockMaterial")) {
          tile(cube, atlas, blocks, tiles, WhaleSize.TRIAL_FACTOR);
          continue;
        }
        if (!cube.has("treeMaterial")) continue;
        var material = cube.getAsJsonObject("treeMaterial");
        var dimensions = cube.getAsJsonArray("size");
        var faces = new JsonObject();
        int x = TREE_START + (cube.get("leaves").getAsBoolean() ? TILE : 0);
        for (var side : Set.of("north", "south", "east", "west", "up", "down")) {
          boolean cap = side.equals("up") || side.equals("down");
          int y = TREE_START + (cap ? TILE : 0);
          if (painted.add(x + y * SIZE)) {
            String id = material.get(cap ? "top" : "side").getAsString();
            var pixels = blocks.get(id);
            int color = tint(id, x, y);
            for (int v = 0; v < TILE; v++)
              for (int u = 0; u < TILE; u++) {
                int pixel = sample(pixels, u, v);
                atlas.argb()[(y + v) * SIZE + x + u] =
                    color == -1 ? pixel : FastColor.ARGB32.multiply(pixel, color);
              }
          }
          int w =
              Math.round(
                  dimensions.get(side.equals("west") || side.equals("east") ? 2 : 0).getAsFloat()
                      * size.factor());
          int h = Math.round(dimensions.get(cap ? 2 : 1).getAsFloat() * size.factor());
          if (w > TILE || h > TILE) throw new IllegalArgumentException("Tree exceeds texture tile");
          var surface = new JsonObject();
          surface.add("uv", pair(x, y));
          surface.add("uv_size", pair(w, h));
          faces.add(side, surface);
        }
        cube.add("uv", faces);
      }
    }
  }

  private static void tile(
      JsonObject cube,
      Pixels atlas,
      Map<String, Pixels> blocks,
      Map<String, Integer> tiles,
      float scale) {
    var material = cube.getAsJsonObject("blockMaterial");
    var dimensions = cube.getAsJsonArray("size");
    var faces = new JsonObject();
    int hidden = cube.has("hidden") ? cube.get("hidden").getAsInt() : 0;
    for (var direction : Direction.values()) {
      if ((hidden & (1 << direction.get3DDataValue())) != 0) continue;
      String side = direction.getName();
      if (cube.has("pool") && !side.equals("up")) continue;
      if (dimensions.get(2).getAsDouble() == 0 && !side.equals("south")) continue;
      String id =
          material
              .get(
                  switch (side) {
                    case "up" -> "top";
                    case "down" -> "bottom";
                    default -> "side";
                  })
              .getAsString();
      int shade = material.has("shade") ? material.get("shade").getAsInt() : 0;
      int salt = material.has("salt") ? material.get("salt").getAsInt() : 0;
      var key = id + ":" + shade + ":" + salt;
      boolean fresh = !tiles.containsKey(key);
      int index = tiles.computeIfAbsent(key, k -> tiles.size());
      int column = ART / REPEAT, row = SIZE / REPEAT;
      int x =
          index < 2 * column
              ? ART + (index / column) * REPEAT
              : ((index - 2 * column) % row) * REPEAT;
      int y =
          index < 2 * column
              ? (index % column) * REPEAT
              : ART + ((index - 2 * column) / row) * REPEAT;
      if (x + REPEAT > SIZE || y + REPEAT > SIZE)
        throw new IllegalArgumentException("Too many habitat materials: " + tiles.keySet());
      if (fresh) {
        var pixels = java.util.Objects.requireNonNull(blocks.get(id), id);
        int tint = tint(id, x, y);
        if (id.equals("minecraft:block/water_still")) tint = 0xb24696e5;
        for (int v = 0; v < REPEAT; v++)
          for (int u = 0; u < REPEAT; u++) {
            int color = sample(pixels, u + (salt & 15), v + ((salt >>> 5) & 15));
            if (shade != 0) {
              int red = (color >> 16) & 255, green = (color >> 8) & 255, blue = color & 255;
              int n = Integer.rotateLeft((salt + u * 234321 + v * 1234198), 17);
              double light = 1 + shade * .061 + .012 * (n & 3) - .018;
              int sky = Math.max(shade, 0) * 3;
              color =
                  (color & 0xff000000)
                      | (Math.min(255, (int) (red * light) + sky) << 16)
                      | (Math.min(255, (int) (green * light) + sky) << 8)
                      | Math.min(255, (int) (blue * light) + sky);
            }
            atlas.argb()[(y + v) * SIZE + x + u] =
                tint == -1 ? color : FastColor.ARGB32.multiply(color, tint);
          }
      }
      int w =
          Math.max(
              1,
              Math.round(
                  dimensions.get(side.equals("west") || side.equals("east") ? 2 : 0).getAsFloat()
                      * scale));
      int h =
          Math.max(
              1,
              Math.round(
                  dimensions.get(side.equals("up") || side.equals("down") ? 2 : 1).getAsFloat()
                      * scale));
      var face = new JsonObject();
      face.add("uv", pair(x, y));
      face.add("uv_size", pair(w, h));
      faces.add(side, face);
    }
    cube.add("uv", faces);
  }

  private static JsonArray pair(int a, int b) {
    var values = new JsonArray();
    values.add(a);
    values.add(b);
    return values;
  }

  private static JsonObject material(JsonObject layout, JsonObject reference) {
    if (reference.has("role") == reference.has("slot"))
      throw new IllegalArgumentException("Whale material needs exactly one role or slot");
    if (reference.has("role")) {
      String role = reference.get("role").getAsString();
      if (!Set.of("skin", "coat", "edge", "growth").contains(role))
        throw new IllegalArgumentException("Unknown whale material role " + role);
      return layout.getAsJsonObject(role);
    }
    return layout.getAsJsonArray("slots").get(reference.get("slot").getAsInt()).getAsJsonObject();
  }

  public static int sample(Pixels source, int horizontal, int vertical) {
    int x = Math.floorMod(horizontal, 16) * source.width() / 16;
    int y = Math.floorMod(vertical, 16) * source.width() / 16;
    return source.get(x, y);
  }

  public static int[] face(JsonObject cube, String face) {
    // Pinned GeckoLib reflects model X and traverses the native DOWN box face with negative V.
    JsonArray size = cube.getAsJsonArray("size");
    int width = size.get(0).getAsInt();
    int height = size.get(1).getAsInt();
    int depth = size.get(2).getAsInt();
    if (cube.get("uv").isJsonObject()) {
      JsonObject mapping = cube.getAsJsonObject("uv").getAsJsonObject(face);
      JsonArray uv = mapping.getAsJsonArray("uv");
      JsonArray extent = mapping.getAsJsonArray("uv_size");
      return new int[] {
        uv.get(0).getAsInt(),
        uv.get(1).getAsInt(),
        extent.get(0).getAsInt(),
        extent.get(1).getAsInt()
      };
    }
    JsonArray uv = cube.getAsJsonArray("uv");
    int u = uv.get(0).getAsInt();
    int v = uv.get(1).getAsInt();
    return switch (face) {
      case "north" -> new int[] {u + depth, v + depth, width, height};
      case "south" -> new int[] {u + 2 * depth + width, v + depth, width, height};
      case "west" -> new int[] {u + depth + width, v + depth, depth, height};
      case "east" -> new int[] {u, v + depth, depth, height};
      case "up" -> new int[] {u + depth, v, width, depth};
      case "down" -> new int[] {u + depth + width, v + depth, width, -depth};
      default -> throw new IllegalArgumentException("Unknown cube face " + face);
    };
  }

  private record CubePixels(int x, int y, int z, int width, int height, int depth) {
    static CubePixels read(JsonObject cube) {
      JsonArray origin = cube.getAsJsonArray("origin");
      JsonArray size = cube.getAsJsonArray("size");
      return new CubePixels(
          origin.get(0).getAsInt(),
          origin.get(1).getAsInt(),
          origin.get(2).getAsInt(),
          size.get(0).getAsInt(),
          size.get(1).getAsInt(),
          size.get(2).getAsInt());
    }

    // An internal leaf face can still show through the outer cutout. Remove
    // only the contact rectangle, keeping the adjacent solid trunk visible.
    void clip(String side, int[] uv, CubePixels other, int[] pixels) {
      boolean contact =
          switch (side) {
            case "north" -> z == other.z + other.depth;
            case "south" -> z + depth == other.z;
            case "west" -> x + width == other.x;
            case "east" -> x == other.x + other.width;
            case "up" -> y + height == other.y;
            case "down" -> y == other.y + other.height;
            default -> throw new IllegalArgumentException(side);
          };
      if (!contact) return;
      boolean end = side.equals("east") || side.equals("west");
      boolean horizontal = side.equals("up") || side.equals("down");
      int left = end ? other.z - z : other.x - x;
      int right = left + (end ? other.depth : other.width);
      int top = horizontal ? other.z - z : y + height - other.y - other.height;
      int bottom = top + (horizontal ? other.depth : other.height);
      int w = uv[2], h = Math.abs(uv[3]);
      boolean reverse = side.equals("south") || side.equals("east");
      int from = Math.max(0, reverse ? w - right : left);
      int to = Math.min(w, reverse ? w - left : right);
      if (from >= to) return;
      for (int row = Math.max(0, top); row < Math.min(h, bottom); row++) {
        int v = side.equals("up") ? h - 1 - row : row;
        int offset = (uv[3] < 0 ? uv[1] - 1 - v : uv[1] + v) * SIZE + uv[0];
        java.util.Arrays.fill(pixels, offset + from, offset + to, 0);
      }
    }

    FacePhase phase(String face) {
      int vertical = -(y + height);
      return switch (face) {
        case "north" -> new FacePhase(x, vertical, 1, 1);
        case "south" -> new FacePhase(x + width - 1, vertical, -1, 1);
        case "east" -> new FacePhase(z + depth - 1, vertical, -1, 1);
        case "west" -> new FacePhase(z, vertical, 1, 1);
        case "up" -> new FacePhase(x, z + depth - 1, 1, -1);
        case "down" -> new FacePhase(x, z, 1, 1);
        default -> throw new IllegalArgumentException("Unknown cube face " + face);
      };
    }
  }

  private record FacePhase(int u, int v, int du, int dv) {}

  private static void eyes(int[] pixels, JsonObject layout, Map<String, JsonObject> cubes) {
    String[] shape = {"..rrrr..", ".riccpr.", "riicpprr", "riippprr", ".riirrr.", "..rrrr.."};
    for (var value : layout.getAsJsonArray("eyes")) {
      JsonObject eye = value.getAsJsonObject();
      String key = eye.get("bone").getAsString() + ":" + eye.get("cube").getAsInt();
      JsonObject cube = cubes.get(key);
      if (cube == null) throw new IllegalArgumentException("Missing whale eye cube " + key);
      int[] uv = face(cube, eye.get("face").getAsString());
      int horizontal = eye.get("u").getAsInt();
      int vertical = eye.get("v").getAsInt();
      if (horizontal < 0
          || vertical < 0
          || horizontal + 8 > uv[2]
          || vertical + 6 > Math.abs(uv[3]))
        throw new IllegalArgumentException("Whale eye outside its authored face " + key);
      boolean mirror = eye.has("mirror") && eye.get("mirror").getAsBoolean();
      for (int row = 0; row < shape.length; row++) {
        for (int column = 0; column < shape[row].length(); column++) {
          char point = shape[row].charAt(column);
          if (point == '.') continue;
          int color =
              switch (point) {
                case 'r' -> 0xff313a36;
                case 'i' -> 0xff779f88;
                case 'p' -> 0xff141c1b;
                case 'c' -> 0xffe5eddf;
                default -> throw new IllegalArgumentException("Invalid authored eye stencil");
              };
          int x = uv[0] + horizontal + (mirror ? 7 - column : column);
          int y = uv[3] < 0 ? uv[1] - 1 - vertical - row : uv[1] + vertical + row;
          pixels[y * SIZE + x] = color;
        }
      }
    }
  }
}
