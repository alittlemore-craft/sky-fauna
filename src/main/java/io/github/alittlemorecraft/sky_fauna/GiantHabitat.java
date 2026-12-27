package io.github.alittlemorecraft.sky_fauna;

import static io.github.alittlemorecraft.sky_fauna.WhaleBody.vector;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.Direction;

/** A giant's shoulder carries a watershed. Emit the same solids for movement and rendering. */
final class GiantHabitat {
  private static final double UNIT = 16.0 / WhaleSize.TRIAL_FACTOR;
  private static final int NECK = -19;
  private static final int FRONT = -56;
  private static final int REAR = 22;
  private static final int WIDTH = 22;
  private static final int BASE = 26;

  private final JsonArray head;
  private final JsonArray body;
  private final String form;
  private final Map<String, JsonObject> palette = new HashMap<>();
  private final Cell[][] land = new Cell[REAR - FRONT][WIDTH * 2];

  static GiantHull grow(Map<String, JsonObject> bones, JsonObject layout, long seed) {
    return new GiantHabitat(bones, layout, seed).hull;
  }

  private final GiantHull hull;

  private GiantHabitat(Map<String, JsonObject> bones, JsonObject layout, long seed) {
    form = layout.get("variety").getAsString();
    head = bones.get("head").getAsJsonArray("cubes");
    body = bones.get("body").getAsJsonArray("cubes");
    for (var role : new String[] {"skin", "coat", "edge", "growth"})
      palette.put(role, layout.getAsJsonObject(role));
    for (var slot : layout.getAsJsonArray("slots")) {
      var paint = slot.getAsJsonObject();
      var id = paint.get("side").getAsString();
      palette.put(id.substring(id.lastIndexOf('/') + 1), paint);
    }
    for (var id :
        new String[] {
          "water_still",
          "short_grass",
          "gravel",
          "rooted_dirt",
          "moss_block",
          "oak_log",
          "oak_leaves"
        }) {
      var surface = new JsonObject();
      for (var side : new String[] {"side", "bottom", "top"})
        surface.addProperty(
            side,
            "minecraft:block/"
                + (id.equals("oak_log") && !side.equals("side") ? "oak_log_top" : id));
      palette.putIfAbsent(id, surface);
    }
    // Each habitat shares the body's landmarks. Its rock strata run with the ribs.
    for (var id :
        new String[] {
          "deepslate",
          "tuff",
          "calcite",
          "blackstone",
          "obsidian",
          "prismarine",
          "snow",
          "mossy_cobblestone",
          "blue_ice",
          "andesite"
        }) {
      var block = new JsonObject();
      for (String f : new String[] {"side", "bottom", "top"})
        block.addProperty(f, "minecraft:block/" + id);
      palette.putIfAbsent(id, block);
    }
    for (var entry : bones.entrySet()) {
      entry.getValue().getAsJsonArray("cubes").asList().clear();
    }

    hull = new GiantHull(bones, palette, form, seed);
    this.seed = mix(seed + 0x9871caL * form.hashCode());
    random = new java.util.SplittableRandom(this.seed);
    watershed(hull);
    benches();
    landmarks();
    understory();
    pruneBranches();
    grass();
    emit();
  }

  private static void solid(
      JsonArray cubes,
      JsonObject paint,
      double x,
      double y,
      double z,
      double w,
      double h,
      double d) {
    var cube = new JsonObject();
    cube.add("origin", vector(x * UNIT, y * UNIT, z * UNIT));
    cube.add("size", vector(w * UNIT, h * UNIT, d * UNIT));
    cube.add("blockMaterial", paint);
    cubes.add(cube);
  }

  private static final int TOP = 64;
  private final long seed;
  private final java.util.SplittableRandom random;

  private record Bench(int x, int y, int z) {}

  private final java.util.List<Bench> clearings = new java.util.ArrayList<>();
  private final java.util.List<Bench> landmarks = new java.util.ArrayList<>();

  private static class Cell {
    double margin;
    double bank;
    int height;
    int bed;
    boolean clearing;
    boolean occupied;
    boolean detail;
    int outletSide;
    String cover;
    final String[] layers = new String[TOP - BASE];
    final int[] hidden = new int[TOP - BASE];
  }

  private Cell at(int x, int z) {
    return x < -WIDTH || x >= WIDTH || z < FRONT || z >= REAR ? null : land[z - FRONT][x + WIDTH];
  }

  int shore(int side, int z) {
    int width = WIDTH;
    while (width > 0 && at(side < 0 ? -width : width - 1, z) == null) width--;
    return width;
  }

  boolean outflow(int side, int z) {
    int width = shore(side, z);
    Cell cell = at(side < 0 ? -width : width - 1, z);
    return cell != null && cell.outletSide == side;
  }

  private static long mix(long key) {
    key = (key ^ (key >>> 30)) * 0xbf58476d1ce4e5b9L;
    key = (key ^ (key >>> 27)) * 0x94d049bb133111ebL;
    return key ^ (key >>> 31);
  }

  private double sample(int x, int z, int layer) {
    return (mix(seed + x * 0x4ead45ad3L + z * 0x95a7175adL + layer * 0x419b473fL) >>> 11)
            * 0x1.0p-52
        - 1;
  }

  private static double smooth(double t) {
    return t * t * (3 - 2 * t);
  }

  private static double blend(double a, double b, double t) {
    return a + (b - a) * t;
  }

  private double noise(double x, double z, int layer) {
    int u = (int) Math.floor(x), v = (int) Math.floor(z);
    double f = smooth(x - u);
    return blend(
        blend(sample(u, v, layer), sample(u + 1, v, layer), f),
        blend(sample(u, v + 1, layer), sample(u + 1, v + 1, layer), f),
        smooth(z - v));
  }

  private static double sq(double v) {
    return v * v;
  }

  private void watershed(GiantHull hull) {
    int side = random.nextBoolean() ? 1 : -1;
    int outlet = random.nextInt(3, 10);
    int source = random.nextInt(-46, -33);
    int lake = random.nextInt(source + 6, -9);
    double pool = random.nextDouble(2.3, 4.1);
    int escarpment = random.nextInt(-40, 0);
    int west = random.nextBoolean() ? 1 : -1;
    int spring = random.nextInt(source + 5, -18);
    int step = random.nextInt(-14, 0);
    int relief = (int) (seed & 7);
    boolean delta = relief == 5 || relief == 6;
    boolean tarn = relief == 3 || relief == 4;
    boolean gorge = relief == 0 || relief == 7;
    if (tarn) {
      source = random.nextInt(-39, -28);
      lake = source + 1;
      pool = random.nextDouble(4.4, 6.2);
      spring = source + 8;
    }
    if (gorge) {
      source = random.nextInt(-27, -19);
      spring = source + 5;
      pool = 0;
    }
    if (delta) {
      pool = 0;
      source = random.nextInt(-45, -35);
      spring = Math.max(spring, source + 8);
    }
    int split = source + random.nextInt(12, 21);
    int forkSide = random.nextBoolean() ? 1 : -1;
    int previous = 0;
    int priorBranch = 0;
    int mouth = 0;
    int[] lips = new int[2];
    for (int z = FRONT; z < 16; z++) {
      double width = 20.2 - .023 * sq(Math.max(0, -z - 35)) - .021 * sq(Math.max(0, z + 4));
      double course = 5.6 * noise(0, z * .079, 10) + 2.1 * noise(1, z * .145, 11);
      double reach = side * course;
      double span =
          (delta ? .9 : gorge ? 1.68 : 1.22)
              + .56 * noise(0, z * .18, 20)
              + .22 * noise(1, z * .5, 20);
      double bend = Math.clamp((z - outlet + 9) / 9., 0, 1);
      reach = blend(reach, 11.5, Math.pow(bend, 2.26));
      int center = (int) Math.floor(side * reach);
      double branch =
          course
              + forkSide
                  * (5.8 + 1.9 * noise(2, z * .21, 144) + 1.45 * noise(0, z * .33, 14))
                  * Math.clamp((split - z) / 7., 0, 1);
      int other = (int) Math.floor(branch);
      int limit = 0;
      for (int x = -WIDTH; x < WIDTH; x++) {
        double a = x + .5, b = z + .5;
        double margin =
            Math.min(
                Math.min(z - FRONT, 15 - z),
                width - Math.abs(a) - 1.45 * noise(a / 9, b / 7, 4) - .77 * noise(a / 4, b / 3, 7));
        if (margin < 0) continue;
        Cell c = land[z - FRONT][x + WIDTH] = new Cell();
        c.margin = margin;
        double lean = side * a - reach;
        double slack = noise(a / 2, b / 2, 21) * .47;
        double right = side * a;
        double distance = Math.hypot(lean, Math.max(0, Math.max(source - z, z - outlet))) - span;
        double lakeX = 5.6 * noise(0, lake * .079, 10) + 2.1 * noise(1, lake * .145, 11);
        if (pool > 0) {
          double basin = Math.hypot((a - lakeX) * .96, (z - lake) * .8) - pool;
          distance = Math.min(distance, basin + .99 * noise(a * .19, b * .23, 18));
        }
        if (delta && z >= source - 1 && z <= split) {
          double fork = Math.abs(a - branch) - .89 - .28 * noise(0, z * .3, 128);
          int end = z == source - 1 ? other : priorBranch;
          double gap = Math.max(0, Math.max(Math.min(other, end) - x, x - Math.max(other, end)));
          distance = Math.min(distance, Math.min(fork, gap - .64));
        }
        if (z >= source && z <= outlet) {
          int tail = z == source ? center : previous;
          double gap =
              Math.max(0, Math.max(Math.min(center, tail) - x, x - Math.max(center, tail)));
          distance = Math.min(distance, gap - .64);
        }
        if (right > 9.5)
          distance = Math.min(distance, Math.max(11.5 - right, Math.abs(z - outlet - .5) - 1.13));
        c.bank = distance + slack;
        c.bed = z < spring ? 32 : z < step ? 30 : 29;
        if (z >= outlet - 7 && right >= -2)
          c.bed = Math.min(c.bed, 27 + Math.max(0, (int) ((margin - 1) * .26)));
        if ((z == outlet || z == outlet + 1) && right >= 11) {
          c.bank = -1;
          limit = side > 0 ? Math.max(limit, x + 1) : Math.min(limit, x);
        }
        if (c.bank <= 0) {
          c.cover = "water_still";
          c.height = c.bed;
          continue;
        }
        double u = a + 3.1 * noise(a / 8, b / 9, 1);
        double v = b + 3.2 * noise(a / 7, b / 11, 2);
        double main =
            3.8 * noise(u / 14, v / 18, 42)
                + 1.53 * noise(a / 7, b / 7, 38)
                + .86 * noise(a / 3.5, b / 3.5, 27);
        double peak = 6.1 * Math.max(0, 1 - sq((u - 12 * west) / 8) - sq((v - escarpment) / 15));
        double range =
            (gorge ? 6.7 : tarn ? 3.7 : 2.2)
                * Math.max(0, 1 - Math.abs(noise(u / 16, v / 14, 29)) * 2.05);
        double altitude = 32.9 + main + peak + range - 1.6 * Math.abs((b + 20) / 35);
        double shelf =
            26.5
                + margin * (1.28 + .65 * noise(a / 8, b / 10, 57))
                + 1.62 * noise(a * .31, b * .22, 66);
        if (margin < 1.5) shelf = Math.min(shelf, 27 + margin * 1.3);
        altitude = Math.min(altitude, shelf);
        double seam = .6 * noise(a / 3, b / 3, 17) + .15 * sample(x, z, 12);
        altitude = blend(c.bed + 1, altitude, smooth(Math.clamp((c.bank + seam) * .24, 0, 1)));
        c.height = (int) Math.round(Math.clamp(altitude, 27, 41));
      }
      previous = center;
      priorBranch = other;
      if ((z == outlet || z == outlet + 1)) {
        lips[z - outlet] = Math.abs(limit);
        at(side > 0 ? limit - 1 : limit, z).outletSide = side;
        if (z == outlet) mouth = side > 0 ? limit - 1 : limit;
      }
    }
    hull.formBody(this);
    hull.falls(side, lips, 27, outlet, "water_still");
    banks(mouth, outlet);
  }

  // A jagged shore occasionally cuts a cell off from the stream. Dry these
  // pockets before choosing clearings, preserving a single continuous outflow.
  private void banks(int mouth, int outlet) {
    boolean[][] wet = new boolean[REAR - FRONT][WIDTH * 2];
    var queue = new java.util.ArrayDeque<Bench>();
    queue.add(new Bench(mouth, 0, outlet));
    while (!queue.isEmpty()) {
      var pos = queue.removeFirst();
      int x = pos.x, z = pos.z;
      var c = at(x, z);
      if (c == null || c.bank > 0 || wet[z - FRONT][x + WIDTH]) continue;
      wet[z - FRONT][x + WIDTH] = true;
      queue.add(new Bench(x + 1, 0, z));
      queue.add(new Bench(x - 1, 0, z));
      queue.add(new Bench(x, 0, z + 1));
      queue.add(new Bench(x, 0, z - 1));
    }
    for (int z = FRONT; z < 16; z++)
      for (int x = -WIDTH; x < WIDTH; x++) {
        var c = at(x, z);
        if (c != null && c.bank <= 0 && !wet[z - FRONT][x + WIDTH]) {
          c.bank = .14;
          c.height = c.bed + 1;
        }
      }
  }

  private void benches() {
    var candidates = new java.util.ArrayList<Bench>();
    for (int z = -46; z <= 4; z++) {
      if (z >= NECK - 3 && z < NECK + 3) continue;
      cells:
      for (int x = -14; x <= 13; x++) {
        for (int dz = -3; dz <= 3; dz++)
          for (int dx = -3; dx <= 3; dx++) {
            Cell cell = at(x + dx, z + dz);
            if (cell == null || cell.bank < .18 || cell.margin < .8) continue cells;
          }
        candidates.add(new Bench(x, at(x, z).height, z));
      }
    }
    for (int pass = 0; clearings.size() < 8 && pass < 64; pass++) {
      clearings.clear();
      for (int i = 0; i < 8; i++) {
        Bench best = null;
        double priority = -1;
        for (Bench b : candidates) {
          double space = 20;
          for (Bench other : clearings)
            space = Math.min(space, Math.max(Math.abs(other.x - b.x), Math.abs(other.z - b.z)));
          if (space < (pass < 12 ? 9 : 8)) continue;
          double score =
              random.nextDouble() * 14 + Math.min(11, space) + Math.min(at(b.x, b.z).margin, 6);
          if (score > priority) {
            priority = score;
            best = b;
          }
        }
        if (best == null) break;
        clearings.add(best);
      }
    }
    if (clearings.size() != 8)
      throw new IllegalStateException("Only " + clearings.size() + " clearings on " + form);
    clearings.sort(java.util.Comparator.comparingInt(Bench::y));
    for (int i = 0; i < 8; i++) {
      Bench b = clearings.get(i);
      int h =
          switch (i) {
            case 0 -> 30;
            case 1 -> Math.clamp(b.y, 30, 31);
            case 2 -> 31;
            case 3 -> Math.clamp(b.y, 31, 33);
            case 4 -> 33;
            case 5 -> Math.clamp(b.y, 33, 35);
            case 6 -> 35;
            default -> Math.clamp(b.y, 35, 37);
          };
      clearings.set(i, new Bench(b.x, h, b.z));
    }
    for (int z = FRONT; z < 16; z++)
      for (int x = -WIDTH; x < WIDTH; x++) {
        Cell c = at(x, z);
        if (c == null || c.bank <= 0) continue;
        double best = 0;
        int level = c.height;
        for (Bench b : clearings) {
          int dx = b.x - x, dz = b.z - z;
          if (Math.max(Math.abs(dx), Math.abs(dz)) <= 3) {
            c.clearing = true;
            level = b.y;
            break;
          }
          double d = Math.hypot(dx, dz);
          if (d > 8) continue;
          double w =
              1 - smooth(Math.clamp((d - 4.26 + noise(x * .28, z * .28, 18) * .76) / 3.25, 0, 1));
          if (w <= best) continue;
          w *= Math.clamp(c.margin * .39, 0, 1) * Math.clamp(c.bank * .78, 0, 1);
          best = w;
          level = (int) Math.round(blend(c.height, b.y, w));
        }
        // A low lip lets a swimmer step out before the bank climbs away.
        c.height = !c.clearing && c.bank < .95 ? c.bed : level;
        c.cover = surface(c, x, z);
      }
  }

  private String surface(Cell c, int x, int z) {
    double fade =
        noise(x / 6., z / 7., 32) + .43 * noise(x * .48, z * .48, 23) + sample(x, z, 34) * .14;
    if (form.equals("stone")) {
      if (c.margin < 2.3 + fade * 3.9)
        return fade > .43 ? "mossy_cobblestone" : fade < -.13 ? "andesite" : "tuff";
    } else if (c.margin < .72 + fade) return "skin";
    if (c.bank < 1.22 + fade && !c.clearing) return fade < .65 ? "gravel" : "mossy_cobblestone";
    if (form.equals("stone"))
      return fade < -.74 ? "andesite" : fade > .81 ? "mossy_cobblestone" : "moss_block";
    return fade < -.80 ? "rooted_dirt" : "coat";
  }

  private void emit() {
    for (int z = FRONT; z < 16; z++)
      for (int x = -WIDTH; x < WIDTH; x++) {
        var c = at(x, z);
        if (c == null) continue;
        int top = c.height - BASE;
        String rock =
            form.equals("stone")
                ? (noise(x * .24, z * .17, 107) > .23 ? "andesite" : "tuff")
                : "skin";
        java.util.Arrays.fill(c.layers, 0, top - 1, rock);
        if (form.equals("stone")) {
          int depth =
              (int)
                  Math.round(
                      Math.max(0, 2.1 * noise(x / 4., z / 6., 211) + .85 * sample(x, z, 212)));
          if (depth > 0)
            java.util.Arrays.fill(
                c.layers, Math.max(0, top - 1 - depth), top - 1, "mossy_cobblestone");
        }
        if (c.bank <= 0) {
          int bottom = Math.max(0, top - (c.bank < -.42 ? 3 : 2));
          cascade(c, x, z, 1, 0);
          cascade(c, x, z, -1, 0);
          cascade(c, x, z, 0, 1);
          cascade(c, x, z, 0, -1);
          if (bottom > 0) c.layers[bottom - 1] = "gravel";
          java.util.Arrays.fill(c.layers, bottom, top, "water_still");
        } else c.layers[top - 1] = c.cover;
      }
    hideLeafJoints();
    for (int k = 0; k < TOP - BASE; k++)
      for (int z = FRONT; z < 16; z++) {
        for (int x = -WIDTH; x < WIDTH; x++) {
          var start = at(x, z);
          if (start == null || start.layers[k] == null) continue;
          String material = start.layers[k];
          int hidden = start.hidden[k];
          int end = x + 1, last = z + 1, high = k + 1;
          while (high < TOP - BASE
              && material.equals(start.layers[high])
              && hidden == start.hidden[high]) high++;
          while (matches(end, z, k, high, material, hidden)) end++;
          rows:
          while (last < 16 && last != NECK) {
            for (int i = x; i < end; i++)
              if (!matches(i, last, k, high, material, hidden)) break rows;
            last++;
          }
          for (int i = x; i < end; i++)
            for (int j = z; j < last; j++) java.util.Arrays.fill(at(i, j).layers, k, high, null);
          var cube = box(z, material, x, BASE + k, z, end - x, high - k, last - z);
          if (hidden != 0) cube.addProperty("hidden", hidden);
        }
      }
  }

  private void hideLeafJoints() {
    String leaves = form.equals("stone") ? "oak_leaves" : "growth";
    for (int z = FRONT; z < 16; z++)
      for (int x = -WIDTH; x < WIDTH; x++) {
        var cell = at(x, z);
        if (cell == null) continue;
        for (int y = cell.height - BASE; y < TOP - BASE; y++) {
          if (!leaves.equals(cell.layers[y])) continue;
          // Bedrock model X is reversed when the mesh is baked.
          for (var side : Direction.values()) {
            var adjacent = at(x - side.getStepX(), z + side.getStepZ());
            int level = y + side.getStepY();
            if (adjacent == null || level < 0 || level >= TOP - BASE) continue;
            String neighbor = adjacent.layers[level];
            if (neighbor != null && !neighbor.equals("water_still"))
              cell.hidden[y] |= 1 << side.get3DDataValue();
          }
        }
      }
  }

  private void cascade(Cell source, int x, int z, int dx, int dz) {
    Cell neighbor = at(x + dx, z + dz);
    if (dx != 0 && source.outletSide == dx) return;
    double lower = neighbor == null ? BASE : neighbor.height - (neighbor.bank <= 0 ? .125 : 0);
    if (lower >= source.height - .125) return;
    var group = z < NECK ? head : body;
    double cx = x + .5 + dx * .5;
    double cz = z + .5 + dz * .5;
    solid(
        group, palette.get("water_still"), cx - .5, lower, cz, 1, source.height - .125 - lower, 0);
    if (dx != 0) {
      var sheet = group.get(group.size() - 1).getAsJsonObject();
      sheet.add("pivot", vector(cx * UNIT, lower * UNIT, cz * UNIT));
      sheet.add("rotation", vector(0, 90, 0));
    }
  }

  private void grass() {
    for (int z = FRONT; z < 16; z++)
      for (int x = -WIDTH; x < WIDTH; x++) {
        Cell c = at(x, z);
        if (c == null
            || c.occupied
            || c.bank <= 0
            || c.layers[c.height - BASE] != null
            || !("moss_block".equals(c.cover) || "coat".equals(c.cover))) continue;
        double tuft = noise(x * .23, z * .19, 197) + .58 * sample(x, z, 200);
        if (tuft < (c.clearing ? .72 : .37)) continue;
        var cubes = z < NECK ? head : body;
        double cx = x + .5 + sample(x, z, 201) * .11;
        double cz = z + .5 + sample(x, z, 202) * .11;
        for (int angle : new int[] {-45, 45}) {
          solid(cubes, palette.get("short_grass"), cx - .5, c.height, cz, 1, 1, 0);
          var blade = cubes.get(cubes.size() - 1).getAsJsonObject();
          blade.add("pivot", vector(cx * UNIT, c.height * UNIT, cz * UNIT));
          blade.add("rotation", vector(0, angle, 0));
        }
      }
  }

  private boolean matches(int x, int z, int low, int high, String material, int hidden) {
    var c = at(x, z);
    if (c == null || material.equals("water_still") && c.height != BASE + high) return false;
    for (int i = low; i < high; i++)
      if (!material.equals(c.layers[i]) || hidden != c.hidden[i]) return false;
    return true;
  }

  private JsonObject box(
      int bone,
      String paint,
      double x,
      double y,
      double z,
      double width,
      double height,
      double depth) {
    var group = bone < NECK ? head : body;
    boolean pool = paint.equals("water_still");
    solid(
        group,
        java.util.Objects.requireNonNull(palette.get(paint), form + " " + paint),
        x,
        y,
        z,
        width,
        pool ? height - .125 : height,
        depth);
    var cube = group.get(group.size() - 1).getAsJsonObject();
    if (pool) cube.addProperty("pool", true);
    return cube;
  }

  private Bench find(boolean onBody, int radius, boolean high, boolean spaced) {
    double best = Double.NEGATIVE_INFINITY;
    Bench chosen = null;
    for (int z = FRONT + 3; z < 13; z++) {
      if ((z >= NECK) != onBody || z < NECK && z + radius >= NECK || z >= NECK && z - radius < NECK)
        continue;
      for (int x = -18; x <= 17; x++) {
        var c = at(x, z);
        if (c == null || c.clearing || c.bank <= 0 || c.occupied || c.margin < 1.45) continue;
        double space = 17;
        for (Bench b : landmarks) space = Math.min(space, Math.hypot(b.x - x, b.z - z));
        if (space < 2) continue;
        double clear = 10;
        for (Bench b : clearings)
          clear = Math.min(clear, Math.max(Math.abs(b.x - x), Math.abs(b.z - z)) - 3);
        double score =
            random.nextDouble() * 6
                + (high ? c.height * .6 : -Math.min(c.bank, 7) * .4)
                + Math.min(clear, radius + 1) * 1.8
                + Math.min(c.margin, radius) * .51
                + (spaced ? space * .74 : -space * .5);
        if (spaced && radius >= 5 && space < 10) score -= 25;
        if (score > best) {
          best = score;
          chosen = new Bench(x, c.height, z);
        }
      }
    }
    if (chosen == null) throw new IllegalStateException("No perch on " + form);
    landmarks.add(chosen);
    at(chosen.x, chosen.z).occupied = true;
    return chosen;
  }

  private void voxel(int x, int y, int z, String paint) {
    var c = at(x, z);
    if (c == null
        || y < c.height
        || c.detail && y == c.height
        || y >= TOP
        || c.clearing && y < c.height + 7) return;
    c.layers[y - BASE] = paint;
  }

  private void foliage(int x, int y, int z, String paint) {
    var c = at(x, z);
    if (c != null && y >= c.height && y < TOP && c.layers[y - BASE] == null) voxel(x, y, z, paint);
  }

  private void canopy(int x, int y, int z, int radius, int tall, String leaves) {
    double drift = random.nextDouble(-.7, .7);
    for (int dz = -radius; dz <= radius; dz++)
      for (int dx = -radius; dx <= radius; dx++) {
        double rim = sq((dx + drift) / radius) + sq((dz - drift) / (radius + .3));
        if (rim > 1.02 + random.nextDouble(-.18, .28)) continue;
        int high =
            Math.max(1, (int) Math.round(tall * (1 - .64 * rim) + random.nextDouble(-.5, .5)));
        int skirt = random.nextDouble() < .21 ? -1 : 0;
        for (int k = skirt; k < high; k++) foliage(x + dx, y + k, z + dz, leaves);
      }
  }

  private void tree(Bench b, String stem, String leaves, int h) {
    boolean cherry = form.equals("cherry");
    int x = b.x, z = b.z, y = b.y;
    for (int j = 0; j < h; j++) voxel(x, y + j, z, stem);
    int limbs = random.nextInt(3, 6);
    double angle = random.nextDouble(6.28);
    for (int arm = 0; arm < limbs; arm++) {
      angle += 2.4 + random.nextDouble(-.41, .41);
      int level = y + h - random.nextInt(2, 5);
      int length = random.nextInt(2, cherry ? 6 : 5);
      int u = x, v = z;
      double a = Math.cos(angle), d = Math.sin(angle);
      for (int k = 0; k < length; k++) {
        if (random.nextDouble() * (Math.abs(a) + Math.abs(d)) < Math.abs(a)) u += a > 0 ? 1 : -1;
        else v += d > 0 ? 1 : -1;
        voxel(u, level, v, stem);
        if ((k + arm) % 2 == 0) voxel(u, ++level, v, stem);
      }
      canopy(u, level + 1, v, random.nextInt(2, 4), random.nextInt(2, 4), leaves);
    }
    canopy(x, y + h, z, 2, 3, leaves);
  }

  private void copse(String stem, String leaves) {
    boolean first = random.nextBoolean();
    for (int i = 0; i < 3; i++) {
      boolean back = i == 0 ? first : i == 1 ? !first : random.nextBoolean();
      var b = find(back, 5, i != 1, true);
      tree(b, stem, leaves, 5 + random.nextInt(i == 0 ? 3 : 0, i == 0 ? 7 : 4));
    }
    for (int saplings = random.nextInt(2, 6); saplings > 0; saplings--) {
      var b = find(random.nextBoolean(), 3, false, false);
      int height = random.nextInt(3, 6);
      for (int j = 0; j < height; j++) voxel(b.x, b.y + j, b.z, stem);
      canopy(b.x, b.y + height - 1, b.z, random.nextInt(1, 3), random.nextInt(2, 4), leaves);
    }
  }

  private void rock(Bench b, String primary, String secondary, int height, int spread) {
    int lobes = random.nextInt(3, 7);
    for (int i = 0; i < lobes; i++) {
      int cx = b.x + (i == 0 ? 0 : random.nextInt(-spread, spread + 1));
      int cz = b.z + (i == 0 ? 0 : random.nextInt(-spread, spread + 1));
      int rise = i == 0 ? height : random.nextInt(1, height + 1);
      int wide = random.nextInt(1, spread + 1);
      for (int x = cx - wide; x <= cx + wide; x++)
        for (int z = cz - wide; z <= cz + wide; z++) {
          var c = at(x, z);
          if (c == null || c.bank <= 0 || c.occupied && (x != b.x || z != b.z)) continue;
          double face = 1 - (sq((x - cx) / (wide + .35)) + sq((z - cz) / (wide + .45))) * .77;
          if (face <= .02) continue;
          int summit = b.y + (int) Math.round(rise * face + sample(x, z, 72) * .62);
          for (int y = c.height; y < summit; y++) {
            String paint =
                (y + Math.floorDiv(z, 3) == b.y + Math.floorDiv(cz, 3)
                        || noise(x * .46, z * .44, 96) > .44)
                    ? secondary
                    : primary;
            voxel(x, y, z, paint);
          }
        }
    }
  }

  private void landmarks() {
    boolean first = random.nextBoolean();
    switch (form) {
      case "stone" -> {
        copse("oak_log", "oak_leaves");
        int edge = 2 + (int) (seed >>> 9 & 3);
        for (int i = 0; i < edge; i++) {
          boolean rear = i == 0 ? first : i == 1 ? !first : random.nextBoolean();
          var center = find(rear, i == 0 ? 4 : 3, i < 2, i < 2);
          int height = i == 0 ? random.nextInt(7, 12) : random.nextInt(4, 8);
          rock(
              center,
              i == 0 ? "andesite" : "tuff",
              i == 0 ? "tuff" : "mossy_cobblestone",
              height,
              i < 2 ? 3 : 2);
        }
      }
      case "cherry" -> {
        copse("cherry_log", "growth");
        rock(find(first, 3, true, true), "diorite", "calcite", 4, 2);
      }
      default -> throw new IllegalArgumentException("Unknown giant habitat " + form);
    }
  }

  private void understory() {
    String leaves = form.equals("stone") ? "oak_leaves" : "growth";
    for (int z = FRONT; z < 16; z++)
      for (int x = -WIDTH; x < WIDTH; x++) {
        Cell c = at(x, z);
        if (c == null
            || c.clearing
            || c.occupied
            || c.bank <= 0
            || c.layers[c.height - BASE] != null) continue;
        if (c.margin < 1.8) {
          double rim = noise(x / 3., z / 4., 116) + .38 * sample(x, z, 128);
          if (form.equals("cherry") && rim > .12) {
            int height = 1 + (int) Math.floor(rim * 2.15);
            for (int j = 0; j < height; j++)
              voxel(x, c.height + j, z, rim > .68 ? "growth" : "rooted_dirt");
          } else if (rim < -.18 && !form.equals("cherry")) {
            int height = 1 + (int) Math.floor(-rim * 2);
            for (int j = 0; j < height; j++) voxel(x, c.height + j, z, leaves);
          } else if (form.equals("stone") && rim > .2) {
            int height = 1 + (int) Math.floor(rim * 2.4);
            for (int j = 0; j < height; j++)
              voxel(x, c.height + j, z, rim > .57 ? "tuff" : "mossy_cobblestone");
          }
          continue;
        }
        double field = noise(x * .21, z * .19, 112) + .54 * noise(x * .39, z * .41, 113);
        if (field > .61 && c.bank > 1 && random.nextDouble() < .29) {
          canopy(x, c.height, z, random.nextInt(1, 3), random.nextInt(1, 3), leaves);
        } else if (sample(x, z, 111) > .83 && c.bank < 2) {
          c.detail = c.occupied = true;
          box(
              z,
              "mossy_cobblestone",
              x + .09,
              c.height,
              z + .16,
              random.nextDouble(.23, .8),
              random.nextDouble(.12, .41),
              random.nextDouble(.35, .78));
        } else if (field > .52 && random.nextDouble() < .44) {
          c.detail = c.occupied = true;
          double w = random.nextDouble(.15, .66);
          box(z, leaves, x + .1, c.height, z + .18, w, random.nextDouble(.22, .63), w);
        }
      }
  }

  private void pruneBranches() {
    var queue = new java.util.ArrayDeque<Bench>();
    boolean[][][] marks = new boolean[REAR - FRONT][WIDTH * 2][TOP - BASE];
    for (int z = FRONT; z < 16; z++)
      for (int x = -WIDTH; x < WIDTH; x++) {
        var c = at(x, z);
        if (c == null) continue;
        for (int y = c.height; y < TOP; y++) {
          if (c.layers[y - BASE] == null) continue;
          if (y == c.height
              || higher(x - 1, y, z)
              || higher(x + 1, y, z)
              || z != NECK && higher(x, y, z - 1)
              || z != NECK - 1 && higher(x, y, z + 1)) {
            marks[z - FRONT][x + WIDTH][y - BASE] = true;
            queue.addLast(new Bench(x, y, z));
          }
        }
      }
    int[][] around = {{-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}};
    while (!queue.isEmpty()) {
      var p = queue.removeFirst();
      for (int[] step : around) {
        int x = p.x + step[0], y = p.y + step[1], z = p.z + step[2];
        var c = at(x, z);
        if (c == null || y < c.height || y >= TOP || (z < NECK) != (p.z < NECK)) continue;
        if (c.layers[y - BASE] != null && !marks[z - FRONT][x + WIDTH][y - BASE]) {
          marks[z - FRONT][x + WIDTH][y - BASE] = true;
          queue.addLast(new Bench(x, y, z));
        }
      }
    }
    for (int z = FRONT; z < 16; z++)
      for (int x = -WIDTH; x < WIDTH; x++) {
        var c = at(x, z);
        if (c == null) continue;
        for (int y = c.height; y < TOP; y++)
          if (!marks[z - FRONT][x + WIDTH][y - BASE]) c.layers[y - BASE] = null;
      }
  }

  private boolean higher(int x, int y, int z) {
    var c = at(x, z);
    return c != null && c.height > y;
  }
}
