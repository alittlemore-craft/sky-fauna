package io.github.alittlemorecraft.sky_fauna;

import static io.github.alittlemorecraft.sky_fauna.WhaleBody.vector;

import com.google.gson.JsonObject;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import net.minecraft.core.Direction;

/** Enlarged native jaw and shoulder terraces support the habitat at block scale. */
final class GiantHull {
  private static final double UNIT = 16.0 / WhaleSize.TRIAL_FACTOR;
  private static final int NECK = -19;
  private final Map<String, JsonObject> bones;
  private final Map<String, JsonObject> palette;
  private final String form;
  private final long seed;
  private final Random random;
  private final String back, shadow, pale, light, wash;
  private final double throat;
  private final int eyeZ;
  private final int shoulder;

  GiantHull(
      Map<String, JsonObject> bones, Map<String, JsonObject> palette, String form, long seed) {
    this.bones = bones;
    this.palette = palette;
    this.form = form;
    this.seed = seed * 0x262d9a97f0873a1bL + form.hashCode();
    random = new Random(this.seed);
    String[] hide =
        switch (form) {
          case "stone" -> new String[] {"deepslate", "blackstone", "andesite", "calcite", "tuff"};
          case "cherry" -> new String[] {"skin", "tuff", "diorite", "calcite", "rooted_dirt"};
          default -> throw new IllegalArgumentException("Unknown giant trial habitat " + form);
        };
    back = hide[0];
    shadow = hide[1];
    pale = hide[2];
    light = hide[3];
    wash = hide[4];
    shoulder = random.nextInt(22, 24);
    throat = random.nextDouble(.10, .19);
    eyeZ = random.nextInt(-56, -52);
  }

  void formBody(GiantHabitat habitat) {
    body(habitat);
    for (int side : new int[] {-1, 1}) eye(side);
  }

  private static double square(double v) {
    return v * v;
  }

  private static double smooth(double v) {
    v = Math.clamp(v, 0, 1);
    return v * v * (3 - 2 * v);
  }

  private static double mix(double a, double b, double f) {
    return a + (b - a) * f;
  }

  private double sample(int x, int y, int z) {
    long a = seed + 0x9e3779b97f4a7c15L * x + 0xc2b2ae3d27d4eb4fL * y + 0x165667b19e3779f9L * z;
    a = (a ^ (a >>> 30)) * 0xbf58476d1ce4e5b9L;
    a = (a ^ (a >>> 27)) * 0x94d049bb133111ebL;
    return (a ^ (a >>> 31)) * 0x1.0p-63;
  }

  private double noise(double x, double y, double z) {
    int a = (int) Math.floor(x), b = (int) Math.floor(y), c = (int) Math.floor(z);
    double u = smooth(x - a), v = smooth(y - b), w = smooth(z - c);
    double first =
        mix(
            mix(sample(a, b, c), sample(a + 1, b, c), u),
            mix(sample(a, b + 1, c), sample(a + 1, b + 1, c), u),
            v);
    double last =
        mix(
            mix(sample(a, b, c + 1), sample(a + 1, b, c + 1), u),
            mix(sample(a, b + 1, c + 1), sample(a + 1, b + 1, c + 1), u),
            v);
    return mix(first, last, w);
  }

  private int breadth(double z) {
    if (z < -64) return 9;
    if (z < -61) return 13;
    if (z < -58) return 16;
    if (z < -50) return 17;
    if (z < -47) return 20;
    if (z < -36) return 22;
    if (z < -6) return shoulder;
    if (z < 3) return 22;
    if (z < 9) return 21;
    if (z < 13) return 18;
    if (z < 17) return 15;
    if (z < 20) return 12;
    return 10;
  }

  private int keel(double z) {
    if (z < -64) return 12;
    if (z < -61) return 9;
    if (z < -53) return 7;
    if (z < -45) return 5;
    if (z < -36) return 3;
    if (z < NECK) return 2;
    if (z < 4) return 4;
    return z < 14 ? 6 : 8;
  }

  private boolean stone() {
    return form.equals("stone");
  }

  private int belly(int x, int z) {
    double r = Math.abs(x + .5);
    double edge = r / breadth(z);
    double groove = (r + .65 * noise(x / 6., 33, z / 5.)) / (1 + .036 * (z + 58));
    double p = noise(x * .21, 2.8, z * .13);
    if (!stone() && z > -48 && z < 5) p += Math.sin(.32 * z + .18 * x + p) * 1.12;
    double folds = z > -56 && z < -8 && edge < .75 ? Math.sin(3.6 * groove) * .86 : 0;
    return keel(z)
        + (int) Math.round(3 * edge * edge + 1.46 * p + folds + .74 * noise(x * .46, 8, z * .37));
  }

  private int rim(int sign, int y, int z) {
    int width = breadth(z);
    double h = y - keel(z);
    double shoulder = Math.min(1, Math.max(0, (y - 10.) / 7.));
    double shelf = noise(.85 * sign, y * .28, (z - .63 * y) * .14);
    double cleft = noise(sign * 5., y * .12, z * .16);
    double ledge = shelf * 1.45 + cleft * 1.55 + .72 * noise(sign * 11, y * .57, z * .34);
    if (!stone() && y < 24 && z > -45 && z < 2) ledge += 2.34 * Math.cos((z + y) * .38 + cleft);
    if (!stone() && z > -49 && z < 1) {
      double shelfHeight = 16.5 + 2.1 * Math.cos(z * .32) + 1.74 * noise(5, sign * 3, z * .19);
      double bench = 1 - square((y - shelfHeight) / 2.7);
      ledge += 4.15 * Math.max(0, bench) * Math.min(1, (z + 49) * .32) + .8 * cleft;
    }
    if (stone()) ledge += 1.6 * Math.max(0, Math.cos(y * 1.2 + .16 * z) + .7 * cleft);
    else ledge += 1.8 * Math.max(0, Math.cos(.50 * z + y * .27 + 2 * cleft) - .14);
    int edge = width - (int) Math.round(2.5 * (1 - shoulder) + Math.max(0, 5 - h) * .78 - ledge);
    if (Math.abs(z - eyeZ) <= 3 && y >= 15 && y <= 21) return width;
    if (y >= 23 && z >= -56 && z <= 15) {
      int support =
          Math.min(
              22,
              (int)
                  Math.ceil(
                      22.45
                          - .023 * square(Math.max(0, -z - 35))
                          - .021 * square(Math.max(0, z + 4))));
      edge = Math.max(edge, Math.min(width, support));
    }
    if (z >= 2 && z <= 11 && y >= 11) edge = Math.min(width, edge);
    return Math.max(4, edge);
  }

  private boolean recess(int x, int y, int z) {
    double r = Math.abs(x + .5);
    int side = x < 0 ? -1 : 1;
    double seam = .67 * noise(x * .2, y * .41, z * .29);
    double center =
        stone()
            ? -33 + sample(1, 4, 0) + Math.sin(x * .16) * .65
            : -28 + 3 * sample(side, 4, 0) + Math.sin(x * .24) * 1.6;
    if (!stone()) {
      double vault = square((z - center - side * 3) / 8.3) + square((y - 17) / 5.7);
      if (vault + square((r - 21) / 13.) < 1 + seam * .53 && y >= 13) return true;
    }
    double arch =
        square((z - center) / (stone() ? 4.4 : 6.3)) + square((y - 18) / (stone() ? 3.6 : 5.6));
    if (r < 10) return false;
    if (arch + square((r - 22) / (stone() ? 8.0 : 12.0)) < 1 + seam * .56 && y >= 15) return true;
    double hollow =
        square((z + 44 + side * 1.8) / 3.5) + square((y - 12.4) / 2.5) + square((r - 21) / 5.);
    if (hollow < 1 + seam * .57) return true;
    return z > -8
        && z < 12
        && square((z - 2.1 * side) / 5) + square((y - 18) / 3.1) + square((r - 22) / 8)
            < .97 + seam * .73;
  }

  private void body(GiantHabitat habitat) {
    var jaw = new Cells("lower_jaw");
    var skull = new Cells("head");
    var torso = new Cells("body");
    for (int z = -67; z < 23; z++) {
      int high = z < -64 ? 21 : z < -61 ? 23 : z >= 20 ? 23 : 26;
      int low = keel(z);
      int lip = z < -61 ? 14 : z < -53 ? 11 : 9;
      for (int y = low - 3; y < high; y++) {
        boolean chin = z < NECK && y < lip;
        boolean smile = z < eyeZ + 6 && y == lip;
        var part = chin ? jaw : z < NECK ? skull : torso;
        for (int sign : new int[] {-1, 1}) {
          int width = rim(sign, y, z);
          for (int i = 0; i < width; i++) {
            int x = sign < 0 ? -1 - i : i;
            int base = belly(x, z);
            if (y < base || recess(x, y, z)) continue;
            double range = (y + .5 - base) / Math.max(1, high - base);
            boolean wall =
                i >= width - 4
                    || (Math.abs(z + 31) < 10 && y > 10 && y < 25 && (!stone() || i > 9));
            String material;
            if (smile) material = "obsidian";
            else if (!wall && y - base > 2 && y < high - 2 && z > -65)
              material = chin ? light : back;
            else material = hide(x, y, z, range, i, lip);
            if (wall && z > -22 && z < 1 && y >= 15 && y < 24) {
              double hollow = noise(x * .22, y * .26, z * .25);
              if (hollow > .05) material = hollow > .38 ? "moss_block" : wash;
            }
            if (wall && y >= 12 && z > -49 && z < 12) {
              double strata = noise(x / 5., y * .31 + z * .09, z * .126);
              if (!stone() && i > 14 && y < 23 && i >= rim(sign, y + 1, z) - 1) {
                material =
                    strata < -.41
                        ? "diorite"
                        : strata < .05 ? "rooted_dirt" : strata < .55 ? "moss_block" : "skin";
              }
              if (stone() && strata > .43 && sample(x, y, z) > .02) {
                material = strata > .76 ? "copper_ore" : z < -23 ? "iron_ore" : "coal_ore";
              }
              if (!stone() && y > 22 + 2.2 * strata && strata < .3)
                material =
                    y > 24 + strata && noise(z * .3, x * .07, 15) > .23
                        ? "moss_block"
                        : "rooted_dirt";
            }
            part.put(x, y, z, material);
          }
        }
      }
    }
    for (var piece : new Cells[] {jaw, skull, torso}) {
      piece.grow();
      if (piece != jaw) {
        piece.slope(piece == skull);
        piece.coastline(habitat, piece == skull);
      }
      piece.connect();
      piece.bake();
    }
    box("lower_jaw", light, -8, 4.1, -33, 16, 4.1, 5);
  }

  void limb(String name, JsonObject bone) {
    var cells = new Cells(name);
    boolean tail = name.startsWith("tail");
    boolean stalk = name.equals("tail");
    int direction = name.endsWith("left") ? -1 : 1;
    for (var value : bone.getAsJsonArray("cubes")) {
      var cube = value.getAsJsonObject();
      var origin = cube.getAsJsonArray("origin");
      var size = cube.getAsJsonArray("size");
      int[] from = new int[3], to = new int[3];
      for (int k = 0; k < 3; k++) {
        double start = origin.get(k).getAsDouble() / UNIT;
        from[k] = (int) Math.floor(start + .18);
        to[k] = (int) Math.ceil(start + size.get(k).getAsDouble() / UNIT - .18);
      }
      for (int x = from[0]; x < to[0]; x++) {
        double wing = Math.abs(x + .5);
        int taper = (int) Math.round(noise(.23 * x, 41., direction * 4) * 1.23);
        for (int z = from[2] + Math.min(0, taper); z < to[2] + Math.max(0, taper); z++) {
          double patch = noise(x * .24, 8, z * .24);
          double swash = Math.sin((tail ? .69 * z : .39 * z) + wing * .27 + patch * 2);
          int top = to[1] + (int) Math.round(patch * 1.36 + swash * .42);
          int bottom = from[1] + (int) Math.round(noise(x * .25, 12, z * .3) * 1.16);
          if (stalk) {
            if (wing > 3.45 && Math.abs(x) > 5.5 - .11 * (z - 23) + patch * 1.9 && z > 24 && z < 36)
              continue;
            int delta = (int) Math.round(2.1 * noise(12, x * .25, z * .18));
            top += delta;
            bottom += (int) Math.floor(wing * .38) - 1;
          } else {
            double edge = Math.abs((z + .5 - from[2]) / (to[2] - from[2]) - .5);
            if (edge > .33 && swash < -.3 && !tail && wing > 23) top--;
            if (tail && wing > 15 && patch < -.2 && edge > .25) continue;
            if (edge < .20 && patch > .12) top++;
          }
          top = Math.max(top, bottom + 1);
          for (int y = bottom; y < top; y++) {
            String m = y == bottom ? light : y < bottom + 2 ? pale : back;
            if (y >= top - 2) {
              double band = swash + .78 * patch + .21 * sample(x, y, z);
              m = band > .95 ? pale : band < -.73 ? shadow : band < -.38 ? wash : back;
              if (patch > .47 && swash > .12) m = "moss_block";
              if (stone() && patch < -.5 && sample(x, y, z) > .12) m = "copper_ore";
            }
            if (stalk && y >= bottom + 3 && y < top - 3) {
              double seam = noise(x * .28, y * .23, z * .29) + .4 * swash;
              m = seam > .32 ? wash : seam < -.36 ? shadow : back;
              if (y > top - 6 && patch > .22) m = "moss_block";
            }
            if (y == bottom && patch < -.16) m = patch < -.54 ? wash : pale;
            if (!stone() && !stalk && swash > .44 && y >= top - 2) m = "coat";
            cells.put(x, y, z, m);
          }
        }
      }
    }
    cells.grow();
    if (stalk) cells.peduncle();
    cells.connect();
    cells.bake();
  }

  private String hide(double x, double y, double z, double v, double radial, int lip) {
    double banks = noise(x / 6, y * .2 - z * .055, z * .081);
    double grain = noise(x * .42, y * .54, z * .35);
    double patch = banks + .44 * grain + .17 * noise(x, y, z);
    double flood =
        .24 + .14 * noise(x * .22, y * .22, z * .12) + .12 * patch + .084 * sample(1, 6, 9);
    if (z < eyeZ + 6 && y < lip) flood = .55;
    if (z < eyeZ + 6 && y >= lip) flood = 0;
    if (v < flood) {
      double l = z + 57;
      if (l > 0 && l < 55 && y - keel(z) < 1.4) {
        double gap = radial / (1 + .045 * l + .0003 * l * l);
        if (Math.abs(gap - .7) < throat
            || (l > 1.6 && Math.abs(gap - 1.98) < .18)
            || (l > 4 && l < 49 && Math.abs(gap - 3.4) < .21)
            || (l > 10 && l < 41 && Math.abs(gap - 4.65) < .16)) return pale;
      }
      double marbling =
          noise(x * .13, 2.2 + z * .034, z * .105) + patch * .52 + .29 * sample(4, 6, 3);
      if (z > eyeZ && marbling > 1.02) return wash;
      return marbling > .51 || v > flood - .046 ? pale : light;
    }
    double brow = (z - eyeZ) / 11;
    double eyeLine = 17.1 + 3.6 * Math.max(-.7, Math.min(.9, brow));
    double cheekDistance = Math.abs(y - eyeLine) + 1.5 * brow * brow;
    if (cheekDistance < 3.6 + patch * 1.5 && Math.abs(x) > 16) return shadow;
    if (cheekDistance < 5 + patch * 1.9 && brow < .85 && Math.abs(x) > 16) return wash;
    if (Math.abs(x) > 14 && z > eyeZ + 3 && z < eyeZ + 24) {
      double highlight = 15.5 + 2.85 * Math.sin((z - eyeZ - 2) * .19) + 2 * banks;
      if (Math.abs(y - highlight) < .75 + 1.3 * patch && y > 14) return patch > .49 ? light : pale;
    }
    double wave = patch + Math.exp(-square((v - .36) / .156)) * .4;
    if (form.equals("stone") && wave > .67 && y > 12 && z > eyeZ)
      return wave > .88 ? "moss_block" : "mossy_cobblestone";
    if (wave > .95) return light;
    if (wave > .77) return pale;
    if (wave > .45) return wash;
    return wave < -.41 ? shadow : back;
  }

  private void eye(int sign) {
    String lid = sign < 0 ? "eyelid_left" : "eyelid_right";
    double x = breadth(eyeZ);
    double y = form.equals("stone") ? 17.3 : 19.1;
    pivot(lid, sign * x, y - 1.45, eyeZ);
    sideBox("head", shadow, sign, x - .2, y - 1.6, eyeZ - 2, .47, 3.2, 4);
    sideBox("head", "obsidian", sign, x + .27, y - 1.35, eyeZ - 1.74, .23, 2.7, 3.48);
    sideBox(
        "head",
        seed % 3 == 0 ? "blue_ice" : "prismarine",
        sign,
        x + .5,
        y - 1.2,
        eyeZ - 1.57,
        .10,
        1.85,
        3.14);
    sideBox("head", "blackstone", sign, x + .6, y - .84, eyeZ - 1.25, .12, 1.97, 2.27);
    sideBox("head", "snow", sign, x + .72, y + .28, eyeZ - 1.09, .09, .68, .68);
    sideBox(lid, back, sign, x - .05, y - 1.45, eyeZ - 1.82, .95, 2.92, 3.64);
  }

  void falls(int side, int[] starts, int y, int outlet, String channel) {
    double bank = Math.max(breadth(outlet + .5), breadth(outlet + 1.5));
    double end = Math.max(bank + .86, Math.max(starts[0], starts[1]) + 1.6);
    int intake = 1 << (side > 0 ? Direction.EAST : Direction.WEST).get3DDataValue();
    for (int lane = 0; lane < 2; lane++) {
      int x = starts[lane], z = outlet + lane;
      int joint = 1 << (lane == 0 ? Direction.SOUTH : Direction.NORTH).get3DDataValue();
      double length = random.nextDouble(10, 16);
      var rim = sideBox("body", channel, side, x, y - 1, z, end - x, .875, 1);
      rim.addProperty("hidden", intake | joint);
      double lip = end - .34;
      double left = x, width = end - x, depth = 1;
      double h = y - 1;
      for (int i = 0; i < 7; i++) {
        double t = i / 6.;
        double drop = i == 0 ? 3 : length * (.24 - .0324 * i);
        double w = .64 * (1 - .91 * t), d = 1 - .93 * t;
        h -= drop;
        var stream = sideBox("body", channel, side, lip - w * .5, h, z + .5 - d * .5, w, drop, d);
        stream.addProperty("hidden", (1 << Direction.UP.get3DDataValue()) | (i == 0 ? joint : 0));
        // Cut the next step out of this one's underside. Each stream is centred in its lane.
        double u = (lip - w * .5 - left) / width;
        rim.add("outlet", vector(side > 0 ? u : 1 - u - w / width, w / width, d / depth));
        rim = stream;
        left = lip - w * .5;
        width = w;
        depth = d;
        lip += .042 * (1 - t);
      }
    }
  }

  private void pivot(String name, double x, double y, double z) {
    bones.get(name).add("pivot", vector(x * UNIT, y * UNIT, z * UNIT));
  }

  private JsonObject sideBox(
      String name,
      String paint,
      int side,
      double x,
      double y,
      double z,
      double w,
      double h,
      double d) {
    return box(name, paint, side < 0 ? -x - w : x, y, z, w, h, d);
  }

  private JsonObject box(
      String name, String paint, double x, double y, double z, double w, double h, double d) {
    var block = new JsonObject();
    block.add("origin", vector(x * UNIT, y * UNIT, z * UNIT));
    block.add("size", vector(w * UNIT, h * UNIT, d * UNIT));
    block.add("blockMaterial", Objects.requireNonNull(palette.get(paint), paint));
    bones.get(name).getAsJsonArray("cubes").add(block);
    return block;
  }

  // Merge same-stone runs into disjoint cuboids before building both mesh and contact surfaces.
  private final class Cells {
    private final String name;
    private final String[][][] rows = new String[132][60][];

    Cells(String name) {
      this.name = name;
    }

    void put(int x, int y, int z, String paint) {
      if (rows[z + 68][y + 17] == null) rows[z + 68][y + 17] = new String[112];
      rows[z + 68][y + 17][x + 56] = paint;
    }

    String get(int x, int y, int z) {
      if (x < -56 || x >= 56 || z < -68 || z >= 64 || y < -17 || y >= 43) return null;
      var row = rows[z + 68][y + 17];
      return row == null ? null : row[x + 56];
    }

    // Discard isolated noise without adding connections across animated joints.
    void connect() {
      if (!stone() && (name.equals("head") || name.equals("body") || name.equals("tail")))
        connect(true);
      connect(false);
    }

    // A bridge of leaves alone cannot support detached earth, timber or stone.
    private void connect(boolean structural) {
      var queue = new ArrayDeque<Integer>();
      var seen = new BitSet();
      var kept = new BitSet();
      var group = new BitSet();
      int largest = 0;
      int[] neighbors = {1, -1, 128, -128, 8192, -8192};
      for (int z = 0; z < rows.length; z++)
        for (int y = 0; y < rows[z].length; y++) {
          var row = rows[z][y];
          if (row == null) continue;
          for (int x = 0; x < 112; x++) {
            int start = index(x, y, z);
            if (row[x] == null || seen.get(start) || structural && "growth".equals(row[x]))
              continue;
            group.clear();
            queue.add(start);
            seen.set(start);
            while (!queue.isEmpty()) {
              int n = queue.remove();
              group.set(n);
              for (int step : neighbors) {
                int next = n + step;
                if (next < 0 || seen.get(next)) continue;
                String material =
                    get((next & 127) - 56, ((next >> 7) & 63) - 17, (next >> 13) - 68);
                if (material == null || structural && material.equals("growth")) continue;
                queue.add(next);
                seen.set(next);
              }
            }
            int count = group.cardinality();
            if (count > largest) {
              largest = count;
              kept.clear();
              kept.or(group);
            } else if (count == largest) kept.or(group);
          }
        }
      seen.andNot(kept);
      for (int n = seen.nextSetBit(0); n >= 0; n = seen.nextSetBit(n + 1))
        rows[n >> 13][(n >> 7) & 63][n & 127] = null;
    }

    void grow() {
      boolean wing =
          name.startsWith("pectoral") || name.startsWith("flipper") || name.startsWith("tail");
      for (int z = -63; z < 60; z++)
        for (int x = -52; x < 52; x++) {
          int low = -10, high = 26;
          while (low < high && get(x, low, z) == null) low++;
          if (low == 26) continue;
          while (high > low && get(x, high, z) == null) high--;
          double bed = noise(x * .178, 9, z * .136);
          double spire = Math.max(0, bed + .46 * noise(x * .38, 5, z * .33) - .21);
          if (stone()) {
            int length = (int) Math.round(spire * (wing ? 3.3 : 4.8));
            if (sample(x, 3, z) > .80 && spire > .20) length += 2;
            for (int k = 1; k <= length; k++) {
              String vein = k > length * .63 ? light : k > length * .35 ? pale : "tuff";
              put(x, low - k, z, vein);
            }
            if (wing && !name.equals("tail")) {
              int rise = (int) Math.max(0, Math.round(4 * noise(x * .27, 27, z * .28) - 1));
              for (int k = 1; k <= rise; k++)
                put(x, high + k, z, k == rise ? "moss_block" : "andesite");
            }
          } else {
            double ridge = Math.cos(.48 * z - .82 * x + 2.7 * bed);
            if (ridge > .51 && bed > -.05 && z > -48 && (Math.abs(x) > 6 || wing)) {
              int len =
                  1
                      + (int)
                          Math.round(
                              1.4 * spire
                                  + Math.max(0, noise(x * .24, 14, z * .2)) * (wing ? 2 : 5));
              for (int k = 1; k <= len; k++)
                put(
                    x,
                    low - k,
                    z,
                    k == 1 ? "rooted_dirt" : k == len && len > 2 ? "growth" : "cherry_log");
            }
            if (wing && !name.equals("tail") && bed > .27 && ridge > -.3) {
              put(x, high + 1, z, "moss_block");
              if (bed + ridge * .3 > .65) put(x, high + 2, z, "growth");
            }
          }
        }
      if (!stone() && wing && !name.equals("tail")) {
        for (int z = -17; z <= 51; z++)
          for (int x = -50; x <= 50; x++) {
            if (get(x, 12, z) == null && get(x, 15, z) == null) continue;
            int top = 27;
            while (top > 9 && get(x, top, z) == null) top--;
            double bank = noise(.17 * x, 19, z * .24) + .31 * noise(.53 * x, 31, z * .48);
            if (bank > .17 && top < 24) {
              // Keep both growth passes, but carry the lower petals above the new moss.
              boolean petals = "growth".equals(get(x, top, z));
              if (petals) put(x, top, z, "moss_block");
              put(x, top + 1, z, petals ? "growth" : "moss_block");
              if (bank > .27) put(x, top + 2, z, "growth");
              if (bank > .52) put(x, top + 3, z, "growth");
            }
          }
      }
      if (!name.equals("body") && !name.equals("head")) return;
      for (int side : new int[] {-1, 1}) {
        for (int z = -47; z < 17; z++) {
          double field = noise(18 * side, 3, z * .147);
          int x = side > 0 ? 28 : -29;
          while (Math.abs(x) > 10 && get(x, 24, z) == null) x -= side;
          if (get(x, 24, z) == null || z > 1 && z < 12) continue;
          if (!stone() && field > -.28) {
            int depth = (int) Math.round(2.5 + field * 5.1 + 2 * noise(z * .33, 11, side * 3.));
            boolean root = field > .12 && noise(2.1, z * .42, side * .71) > .14;
            if (root) depth += 3;
            int cap = 1 + (int) Math.abs(4 * noise(z * .25, 3 * side, 15));
            for (int k = 0; k < cap; k++) {
              int edge = x + side * (1 + k);
              put(edge, 25, z, k + 1 == cap ? "moss_block" : "rooted_dirt");
              if (k > 0 && field > .19) put(edge, 24, z, "moss_block");
              if (k > 0 && field > .38 && Math.abs(edge) > 22) put(edge, 26, z, "growth");
            }
            if (field > .04) depth += 3;
            if (field > .03 || z > -19 && z < -8) {
              int tip = x + side * (field > .26 ? 4 : 2);
              int level = 23 - (int) Math.round(1.61 * Math.sin(z * .39) + 1.21 * field);
              for (int a = x; a != tip; a += side) {
                put(a, level, z, "cherry_log");
                put(a, level + 1, z, "rooted_dirt");
                put(a, level + 2, z, "moss_block");
              }
              for (int u = -2; u < 3; u++)
                for (int y = -3; y < 3; y++) {
                  double density =
                      square(u / 2.6) + square(y / 3.1) + noise(z * .34, y * .24, side * 42) * .57;
                  if (density < 1) put(tip + u * side, level + y, z, "growth");
                }
            }
            for (int k = 0; k < depth; k++) {
              int edge = x + side * (1 + k / 5);
              if (root && k > 0) {
                int b = z + (int) Math.round(k * .42) * side;
                int extension = side * (1 + (int) Math.round(k * .24));
                for (int i = 0; i <= Math.abs(extension); i++)
                  put(edge + i * side, 24 - k, b, i == 0 ? "rooted_dirt" : "cherry_log");
                if (k >= depth - 3) {
                  put(edge + extension, 24 - k, b + 1, "growth");
                  put(edge + extension + side, 24 - k, b, "growth");
                  put(edge + extension, 23 - k, b, "growth");
                }
              }
              put(
                  edge,
                  24 - k,
                  z,
                  k == 0 && field > .18
                      ? "moss_block"
                      : root ? "cherry_log" : field > .29 ? "moss_block" : "rooted_dirt");
              if (k > 0 && (k >= depth - 2 || noise(k * .22, side * 19., z * .24) > .47)) {
                put(edge + side, 24 - k, z, "growth");
                put(edge + side, 23 - k, z, "growth");
                if (k >= depth - 2 && field > .19) put(edge + 2 * side, 24 - k, z, "growth");
              }
            }
          } else if (stone() && field > -.15) {
            int shelf = (int) Math.round(1.7 + field * 2 + .77 * sample(x, 25, z));
            int terrace =
                23 - (int) Math.round(1.6 * Math.cos(.37 * z) + 1.3 * noise(z * .29, side, 32));
            for (int k = 1; k <= shelf; k++) {
              put(
                  x + k * side,
                  terrace,
                  z,
                  k == shelf && sample(x, 7, z) > .06 ? "moss_block" : "tuff");
              int len =
                  (int) Math.max(1, Math.round((shelf - k) * 1.4 + 2 * noise(k * .32, 2, z * .33)));
              for (int h = 1; h <= len; h++)
                put(x + k * side, terrace - h, z, h == len && len > 2 ? "calcite" : "andesite");
            }
          }
        }
      }
    }

    private double mound(double x, double z, double width, double depth) {
      return Math.max(0, 1 - square(x / width) - square(z / depth));
    }

    private int roof(int x, int z) {
      int y = 35;
      while (y > 0 && get(x, y, z) == null) y--;
      return y;
    }

    // Outside the watershed the same occupancy grid owns the path, cliff and overhang.
    private void slope(boolean front) {
      double lean = sample(front ? 13 : 17, 35, 47) * 1.7;
      int length = front ? 10 : 6;
      for (int d = 0; d <= length; d++) {
        int z = front ? -57 - d : 16 + d;
        for (int x = -22; x < 22; x++) {
          int old = roof(x, z);
          if (old < 18) continue;
          double u = x + .5, t = d / (double) length;
          double center = lean + 1.25 * Math.sin(.37 * d + (front ? 0 : 2));
          double r = Math.abs(u - center);
          double route = smooth((r - 1.25) / 2.3);
          double strata = noise(u * .21, z * .26, 73) + .43 * noise(u * .44, z * .47, 86);
          double grade = 26 - (front ? 6 : 3) * t;
          double fall = 2.8 * square(Math.abs(u) / breadth(z));
          double h = grade + route * (crest(u, t, front, strata, lean) + 1.55 * strata - fall);
          int top = (int) Math.round(Math.clamp(h, 18, 37));
          int anchor = 17;
          while (anchor <= old && get(x, anchor, z) == null) anchor++;
          if (anchor > old) continue;
          top = Math.max(top, Math.min(anchor, 21));
          if (anchor > top) {
            for (int y = anchor; y <= old; y++) put(x, y, z, null);
            continue;
          }
          for (int y = top + 1; y <= old; y++) put(x, y, z, null);
          for (int y = anchor; y <= top; y++) {
            if (y < top - 5 && y < old && get(x, y, z) != null) continue;
            put(x, y, z, stratum(x, y, z, top, strata));
          }
          // Short shelves below the nose interrupt the straight leading edge, above the lip.
          if (z == -67 && top > 18 && strata + .46 * Math.cos(u * .73) > -.1) {
            int edge = top - 1 - (int) Math.round(Math.abs(strata));
            for (int y = Math.max(16, edge - 2); y <= edge; y++)
              put(x, y, -68, stratum(x, y, -68, edge, strata));
          }
        }
      }
      if (!stone()) blossom(front ? -1 : 1);
    }

    private String stratum(int x, int y, int z, int top, double patch) {
      int depth = top - y;
      double seam = .48 * Math.sin(.47 * x - .36 * z) + noise(.2 * x, .18 * z, 88);
      double band = 1.75 * seam + .39 * x + .23 * z + y;
      double split = Math.abs(band - 6.6 * Math.rint(band / 6.6));
      double wet = .79 * patch + noise(.18 * x, .2 * z, 79) + .23 * sample(x, y, z);
      if (!stone()) {
        if (depth == 0 && wet > -.69) return "moss_block";
        if (depth < 3 && wet > -.12 + .2 * depth) return depth == 1 ? "moss_block" : wash;
        if (split < .53 && wet < .01) return "diorite";
        if (depth < 3 && wet > -.58) return wash;
        return back;
      }
      if (depth == 0 && wet > -.31) return "moss_block";
      if (depth <= 2 && wet > .32) return "mossy_cobblestone";
      if (split < .51) return seam > -.54 ? pale : light;
      if (split < 1.28) return wash;
      return wet < -.42 ? shadow : back;
    }

    private void peduncle() {
      for (int z = 24; z <= 39; z++) {
        double t = Math.min(1, (z - 24) / 14.);
        for (int x = -8; x < 8; x++) {
          int old = roof(x, z);
          if (old < 13) continue;
          double u = x + .5;
          double vein = noise(.32 * u, .26 * z, 101);
          double height = 22.5 - 3.8 * t - .065 * u * u + 1.23 * vein + spine(u, t);
          int top = (int) Math.round(height);
          for (int y = top + 1; y <= old; y++) put(x, y, z, null);
          for (int y = Math.min(old, top - 3); y <= top; y++)
            put(x, y, z, stratum(x, y, z, top, vein));
        }
        if (z >= 38) continue;
        // Fold overlapping terraces into the stalk itself, not into either moving neighbour.
        for (int side : new int[] {-1, 1}) {
          int base = side > 0 ? 3 : -4;
          int cap = roof(base, z);
          for (int y = Math.min(cap - 1, 24); y >= 10; y--) {
            double row = noise(z * .27, y * .25, side * 47.);
            double ledge = Math.cos(.65 * z + side * .83 * y + row * 1.35);
            double width = 5.73 - 1.82 * t + 1.8 * row + 1.38 * ledge + (stone() ? .8 : 0);
            int radius = (int) Math.round(width - .08 * square(Math.max(0, 14 - y)));
            if (get(base, y, z) == null) continue;
            for (int i = 4; i < radius; i++) {
              int x = side > 0 ? i : -i - 1;
              boolean exposed = get(x, y + 1, z) == null;
              String rock = stratum(x, y, z, exposed ? y : y + 3, row + .35 * ledge);
              if (y < 13) rock = y < 12 && ledge > .35 ? light : pale;
              put(x, y, z, rock);
            }
          }
          if (stone()) {
            int shelf = 15 + (int) Math.round(1.8 * Math.cos(.46 * z + side));
            int x = side > 0 ? 10 : -11;
            while (Math.abs(x) > 3 && get(x, shelf, z) == null) x -= side;
            int length = (int) Math.round(2 + 2.65 * noise(.34 * z, 13, side * 17.));
            for (int i = 1; i <= length; i++)
              if (get(x, shelf - i, z) == null) put(x, shelf - i, z, i == length ? light : pale);
          }
        }
      }
      if (!stone()) blossom(0);
    }

    private void branch(int x, int y, int z, int... joints) {
      put(x, y, z, "cherry_log");
      for (int i = 0; i < joints.length; i += 3) {
        int dx = joints[i] - x, dy = joints[i + 1] - y, dz = joints[i + 2] - z;
        int n = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
        int a = x, b = y, c = z;
        for (int k = 1; k <= n; k++) {
          double t = k / (double) n;
          x = a + (int) Math.round(dx * t);
          put(x, y, z, "cherry_log");
          y = b + (int) Math.round(dy * t);
          put(x, y, z, "cherry_log");
          z = c + (int) Math.round(dz * t);
          put(x, y, z, "cherry_log");
        }
      }
    }

    private void cluster(int cx, int cy, int cz, double radius, int fringe) {
      int width = (int) Math.ceil(radius + 1);
      double lean = sample(cx, cy, cz);
      for (int x = cx - width; x <= cx + width; x++) {
        for (int z = cz - width; z <= cz + width; z++) {
          if (z < -68 || z > -57 && z < 16 || z > 22 && z < 25 || z > 36) continue;
          if (cz <= 22 && z > 22 || cz >= 25 && z < 25) continue;
          double patch = noise(.48 * x, cy, .46 * z);
          double dx = (x - cx) / radius, dz = (z - cz) / radius;
          double crown = 1 - square(dx - .32 * dz * lean) - square(dz / .82);
          double depth = crown + .35 * patch + .21 * sample(x, cy, z);
          if (depth <= 0) continue;
          double edge = sample(z, cy + 19, x);
          if (depth < .32 && edge < -.2) continue;
          int cap = (int) Math.round(1.6 * depth + .47 * patch + .38 * dx * lean);
          int tip = depth < .65 && edge > .36 ? (int) Math.round(fringe * (.14 + .81 * edge)) : 0;
          int low = (int) Math.round(.66 * depth) + tip;
          for (int y = cy + cap; y >= cy - low; y--) {
            if (get(x, y, z) != null) break;
            put(x, y, z, "growth");
          }
        }
      }
    }

    // Tuck the hull beneath the actual watershed. Its river outlet keeps its own open lip.
    private void coastline(GiantHabitat habitat, boolean front) {
      for (int z = front ? -56 : NECK; z < (front ? NECK : 16); z++) {
        for (int side : new int[] {-1, 1}) {
          int width = habitat.shore(side, z);
          double fold = noise(11 * side, z * .15, 103);
          for (int i = 0; i < 32; i++) {
            int x = side < 0 ? -i - 1 : i;
            if (i < width) {
              for (int y = 26; y <= 30; y++) if (get(x, y, z) != null) put(x, y, z, null);
              if (get(x, 25, z) == null) put(x, 25, z, back);
              continue;
            }
            if (get(x, 24, z) == null && get(x, 25, z) == null) continue;
            if ("growth".equals(get(x, 25, z)) || "cherry_log".equals(get(x, 25, z))) continue;
            int old = roof(x, z);
            if (old > 25) continue;
            double d = i - width + .5;
            double fan = noise(x * .26, z * .19, 113);
            double vein = .68 * Math.cos(d * 1.16 + .64 * z + 1.4 * fold) + .92 * fan;
            double strata = .6 * fold + .41 * noise(x * .38, z * .39, 114);
            double h = 26.8 - .63 * d + 1.76 * fold + 1.17 * vein;
            if (z <= -48) h += 1.65 * mound(x + .5 - side * 14, z + 54, 3.9, 4.4);
            int top = (int) Math.round(Math.clamp(h, 23, 30));
            if (habitat.outflow(side, z)) top = Math.min(top, 25);
            if (get(x, 24, z) == null) top = Math.min(top, 25);
            for (int y = top + 1; y <= old; y++) put(x, y, z, null);
            for (int y = Math.min(top, old) - 1; y <= top; y++) {
              if (y < old && get(x, y, z) == null) continue;
              if (!"growth".equals(get(x, y, z)) && !"cherry_log".equals(get(x, y, z)))
                put(x, y, z, stratum(x, y, z, top, strata));
            }
          }
        }
      }
    }

    private double crest(double x, double t, boolean front, double roughness, double lean) {
      double u = x - lean * .6 + roughness * .74;
      double sweep = front ? -1 : 1;
      double bank = Math.abs(u + sweep * 1.8 * Math.sin(3.4 * t)) + 4.7 * t;
      double spur = 3.9 * mound(bank - 10.4, t - .42, 3.34, .69);
      double spurTip = 2.6 * mound(bank - 6.52, t - .69, 1.86, .45);
      double secondary = 3.3 * mound(bank - 15.1, t - .12, 2.74, .59);
      double shoulder = 2.18 * mound(u + sweep * 8.4, t - .27, 4.1, .47);
      return Math.max(spur, Math.max(spurTip, secondary)) + shoulder * (stone() ? 1 : .59);
    }

    private double spine(double x, double t) {
      double side = Math.abs(x + .84 * Math.sin(6 * t));
      return (stone() ? 3.1 : 2.28) * mound(side - 3.5 + 2.6 * t, t - .36, 2.12, .78);
    }

    private void blossom(int end) {
      if (end == 0) {
        branch(-2, 19, 25, -4, 24, 27, -6, 22, 29, -8, 19, 30, -9, 15, 30);
        branch(-6, 22, 29, -6, 22, 32, -8, 20, 34);
        cluster(-8, 19, 30, 2.5, 3);
        cluster(-8, 20, 34, 2.3, 2);
        cluster(-9, 15, 30, 1.71, 2);
        branch(2, 20, 28, 4, 24, 29, 7, 22, 30, 8, 20, 32, 7, 17, 34);
        branch(7, 22, 30, 8, 21, 28, 8, 18, 27);
        cluster(7, 22, 30, 2.45, 2);
        cluster(7, 17, 34, 2.45, 3);
        cluster(8, 18, 27, 2.3, 2);
        return;
      }
      if (end < 0) {
        branch(-8, 21, -57, -9, 28, -58, -7, 28, -61, -5, 25, -64, -3, 22, -67);
        branch(-7, 28, -61, -11, 27, -62, -14, 24, -63, -14, 21, -64);
        branch(-9, 27, -58, -13, 27, -59, -15, 26, -61);
        cluster(-7, 28, -61, 2.53, 2);
        cluster(-14, 24, -63, 2.32, 3);
        cluster(-12, 26, -62, 1.78, 1);
        cluster(-15, 26, -61, 2.2, 2);
        cluster(-3, 22, -67, 2.23, 3);
        branch(5, 21, -57, 6, 27, -58, 10, 29, -59, 12, 27, -61, 14, 24, -63);
        branch(10, 29, -59, 9, 26, -63, 8, 24, -65, 6, 21, -67);
        cluster(12, 27, -60, 2.75, 2);
        cluster(10, 29, -59, 1.74, 1);
        cluster(14, 24, -63, 2.25, 3);
        cluster(8, 24, -65, 2.6, 3);
        return;
      }
      for (int sign : new int[] {-1, 1}) {
        int delta = sign < 0 ? 2 : 0;
        branch(
            6 * sign,
            21,
            16,
            7 * sign,
            28 + delta,
            17,
            10 * sign,
            27,
            19,
            13 * sign,
            24,
            20,
            14 * sign,
            20,
            21);
        branch(7 * sign, 28 + delta, 17, 5 * sign, 26, 20, 4 * sign, 24, 22);
        cluster(12 * sign, 25 + delta / 2, 19, 2.83, 3);
        cluster(10 * sign, 27, 18, 1.91, 1);
        cluster(14 * sign, 20, 21, 2.31, 4);
        cluster(5 * sign, 26, 20, 2.21, 2);
      }
    }

    boolean same(String[] row, String paint, int x, int end) {
      if (row == null) return false;
      for (int i = x; i < end; i++) if (!paint.equals(row[i])) return false;
      return true;
    }

    // The 112 by 60 cross section leaves a gap on both axes between packed slices.
    private static int index(int x, int y, int z) {
      return z * 8192 + y * 128 + x;
    }

    private static int hidden(BitSet filled, int x, int y, int z, int end, int high, int last) {
      int mask = 0;
      sides:
      for (var d : Direction.values()) {
        // The atlas uses rendered directions. Bedrock X runs opposite to the rendered X axis.
        int a = -d.getStepX(), b = d.getStepY(), c = d.getStepZ();
        int nx = a > 0 ? end - 1 : x, ny = b > 0 ? high - 1 : y, nz = c > 0 ? last - 1 : z;
        for (int i = nx; i < (a == 0 ? end : nx + 1); i++)
          for (int j = ny; j < (b == 0 ? high : ny + 1); j++)
            for (int k = nz; k < (c == 0 ? last : nz + 1); k++) {
              if (i + a < 0 || j + b < 0 || k + c < 0 || !filled.get(index(i + a, j + b, k + c)))
                continue sides;
            }
        mask |= 1 << d.get3DDataValue();
      }
      return mask;
    }

    void bake() {
      var filled = new BitSet();
      for (int z = 0; z < rows.length; z++)
        for (int y = 0; y < rows[z].length; y++) {
          var row = rows[z][y];
          if (row == null) continue;
          for (int x = 0; x < row.length; x++)
            if (row[x] != null && !row[x].equals("growth")) filled.set(index(x, y, z));
        }
      for (int z = 0; z < rows.length; z++)
        for (int y = 0; y < rows[z].length; y++) {
          var row = rows[z][y];
          if (row == null) continue;
          for (int x = 0; x < row.length; x++) {
            String paint = row[x];
            if (paint == null) continue;
            int end = x + 1;
            while (end < row.length && paint.equals(row[end])) end++;
            int high = y + 1;
            while (high < rows[z].length && same(rows[z][high], paint, x, end)) high++;
            int last = z + 1;
            length:
            while (last < rows.length) {
              for (int j = y; j < high; j++) if (!same(rows[last][j], paint, x, end)) break length;
              last++;
            }
            for (int k = z; k < last; k++)
              for (int j = y; j < high; j++) Arrays.fill(rows[k][j], x, end, null);
            var cube = box(name, paint, x - 56, y - 17, z - 68, end - x, high - y, last - z);
            int hidden = hidden(filled, x, y, z, end, high, last);
            if (hidden != 0) cube.addProperty("hidden", hidden);
            x = end - 1;
          }
        }
    }
  }
}
