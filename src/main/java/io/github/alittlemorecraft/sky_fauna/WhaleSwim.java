package io.github.alittlemorecraft.sky_fauna;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

public final class WhaleSwim {
  private static final Pattern NUMBER = Pattern.compile("(?<![a-z_])[-+]?\\d+(?:\\.\\d+)?");
  private static final Vector3f IDENTITY_SCALE = new Vector3f(1, 1, 1);
  private static final Vector3f ZERO = new Vector3f();
  private final double length;
  private final boolean trial;
  private final Map<String, Channels> bones;

  private WhaleSwim(double length, Map<String, Channels> bones, boolean trial) {
    this.trial = trial;
    this.length = length;
    this.bones = bones;
  }

  public static WhaleSwim read(JsonObject source) {
    var clip = source.getAsJsonObject("animations").getAsJsonObject("animation.sky_whale.idle");
    Map<String, Channels> bones = new LinkedHashMap<>();
    clip.getAsJsonObject("bones")
        .entrySet()
        .forEach(
            entry -> {
              var channel = entry.getValue().getAsJsonObject();
              bones.put(
                  entry.getKey(),
                  new Channels(track(channel.get("rotation")), track(channel.get("scale"))));
            });
    return new WhaleSwim(clip.get("animation_length").getAsDouble(), Map.copyOf(bones), false);
  }

  public WhaleSwim forTrial() {
    return new WhaleSwim(length, bones, true);
  }

  double duration() {
    return length;
  }

  public Frame frame(double age, double groundSpeed, double verticalSpeed, double yawSpeed) {
    return frame(age, groundSpeed, verticalSpeed, yawSpeed, 0);
  }

  public Frame frame(
      double age, double groundSpeed, double verticalSpeed, double yawSpeed, double song) {
    return frame(age, groundSpeed, verticalSpeed, yawSpeed, song, 0);
  }

  public Frame frame(
      double age,
      double groundSpeed,
      double verticalSpeed,
      double yawSpeed,
      double song,
      float breath) {
    return new Frame(age % length, groundSpeed, verticalSpeed, yawSpeed, (float) song, breath);
  }

  public Pose pose(String name, Frame frame) {
    if (name.equals("throat") && frame.song() > 0)
      return new Pose(ZERO, new Vector3f(1 + .07F * frame.song(), 1 + .2F * frame.song(), 1));
    if (trial && name.equals("lower_jaw")) {
      // Seat the lip just inside the skull between calls. Flush voxel faces flicker at rest.
      float call = frame.song();
      return new Pose(
          new Vector3f(Mth.lerp(call, -.24F, 3.5F), 0, 0),
          new Vector3f(Mth.lerp(call, .993F, 1.035F), 1 + .12F * call, 1));
    }
    if (name.equals("lower_jaw") && frame.song() > 0) {
      return new Pose(
          new Vector3f(3.5F * frame.song(), 0, 0),
          new Vector3f(1 + .035F * frame.song(), 1 + .12F * frame.song(), 1));
    }
    if (trial) {
      // The entire watershed is one rigid walking surface. Do not bank it with a
      // per-tick speed or yaw sample: even one degree shifts its rim by a block.
      if (name.equals("body") || name.equals("head")) return null;
      if (name.startsWith("pectoral_fin") || name.startsWith("flipper_tip")) {
        int side = name.endsWith("left") ? -1 : 1;
        boolean distal = name.startsWith("flipper_tip");
        double phase = 2 * Math.PI * frame.time() / length;
        double stroke = 4 * phase + side * .15 - (distal ? .85 : 0);
        double roll = distal ? 6 + 10 * Math.sin(stroke) : 14 + 16 * Math.sin(stroke);
        double sweep = 7 * Math.cos(stroke) + 2 * Math.sin(phase);
        return rotated(5 * Math.sin(stroke + .75), side * sweep, side * roll);
      }
      if (name.equals("tail") || name.equals("tail_flukes")) {
        boolean flukes = name.equals("tail_flukes");
        double phase = 2 * Math.PI * frame.time() / length;
        // The lateral sweep and vertical stroke must not both stop on the hull grid.
        double surge = 6 * phase + .62 - (flukes ? 1.18 : 0);
        return rotated((flukes ? 11 : 13) * Math.sin(surge), 2 * Math.sin(phase + .34), 0);
      }
    }
    var channels = bones.get(name);
    if (channels == null) return null;
    var rotation = sample(channels.rotation(), frame, ZERO);
    if (name.equals("head") && frame.breath() > 0)
      rotation = new Vector3f(rotation).add(-4 * frame.breath(), 0, 0);
    return new Pose(rotation, sample(channels.scale(), frame, IDENTITY_SCALE));
  }

  private static Pose rotated(double pitch, double yaw, double roll) {
    return new Pose(new Vector3f((float) pitch, (float) yaw, (float) roll), IDENTITY_SCALE);
  }

  private static List<Key> track(JsonElement data) {
    if (data == null) return List.of();
    if (data.isJsonArray()) return List.of(key(0, data.getAsJsonArray()));
    var keys = new ArrayList<Key>();
    for (var entry : data.getAsJsonObject().entrySet()) {
      var value = entry.getValue().getAsJsonObject();
      if (!"easeInOutSine".equals(value.get("easing").getAsString()))
        throw new IllegalArgumentException("Unsupported whale animation easing");
      keys.add(key(Double.parseDouble(entry.getKey()), value.getAsJsonArray("vector")));
    }
    keys.sort(Comparator.comparingDouble(Key::time));
    return List.copyOf(keys);
  }

  private static Key key(double time, JsonArray array) {
    return new Key(
        time, expression(array.get(0)), expression(array.get(1)), expression(array.get(2)));
  }

  private static Vector3f sample(List<Key> track, Frame frame, Vector3f fallback) {
    if (track.isEmpty()) return fallback;
    var before = track.getFirst();
    if (frame.time() <= before.time()) return before.at(frame);
    for (int i = 1; i < track.size(); i++) {
      var after = track.get(i);
      if (frame.time() <= after.time()) {
        double between = (frame.time() - before.time()) / (after.time() - before.time());
        float eased = (float) (0.5 - 0.5 * Math.cos(Math.PI * between));
        return before.at(frame).lerp(after.at(frame), eased);
      }
      before = after;
    }
    return before.at(frame);
  }

  private static DoubleValue expression(JsonElement json) {
    if (json.getAsJsonPrimitive().isNumber()) {
      double constant = json.getAsDouble();
      return frame -> constant;
    }
    String source = json.getAsString();
    double[] n =
        NUMBER
            .matcher(source)
            .results()
            .map(MatchResult::group)
            .mapToDouble(Double::parseDouble)
            .toArray();
    // Only the expressions used by the three owned swimming clips are supported.
    return switch (NUMBER.matcher(source).replaceAll("#")) {
      case "# * (# + # * math.clamp(query.ground_speed * #, #, #)) +"
              + " math.clamp(-query.vertical_speed * #, #, #)" ->
          f -> n[0] * gait(f, n, 1) + Mth.clamp(-f.verticalSpeed() * n[6], n[7], n[8]);
      case "math.clamp(math.atan2(math.sin(query.yaw_speed), math.cos(query.yaw_speed)) * #, #, #)"
              + " + # * math.sin(query.anim_time * # / #)" ->
          f -> Mth.clamp(f.yawSpeed() * n[0], n[1], n[2]) + n[3] * sine(f.time() * n[4] / n[5]);
      case "math.clamp(-query.vertical_speed * #, #, #)" ->
          f -> Mth.clamp(-f.verticalSpeed() * n[0], n[1], n[2]);
      case "# * math.sin(query.anim_time * # / #)" -> f -> n[0] * sine(f.time() * n[1] / n[2]);
      case "math.lerp(#, # * math.sin(query.anim_time * # + #), math.clamp((query.ground_speed - #)"
              + " * #, #, #))" ->
          f -> Mth.lerp(blend(f, n, 4), n[0], n[1] * sine(f.time() * n[2] + n[3]));
      case "math.lerp(# * (# + # * math.clamp(query.ground_speed * #, #, #)), # *"
              + " math.sin(query.anim_time * # + #), math.clamp((query.ground_speed - #) * #, #,"
              + " #))" ->
          f -> Mth.lerp(blend(f, n, 9), n[0] * gait(f, n, 1), n[6] * sine(f.time() * n[7] + n[8]));
      case "# * math.sin(query.anim_time * # / # + #)" ->
          f -> n[0] * sine(f.time() * n[1] / n[2] + n[3]);
      case "# + # * math.sin(query.anim_time * # / # + #) +"
              + " (math.clamp(math.atan2(math.sin(query.yaw_speed), math.cos(query.yaw_speed)) *"
              + " #, #, #)) * #" ->
          f ->
              n[0]
                  + n[1] * sine(f.time() * n[2] / n[3] + n[4])
                  + Mth.clamp(f.yawSpeed() * n[5], n[6], n[7]) * n[8];
      default ->
          throw new IllegalArgumentException("Unsupported expression in whale swim clip " + source);
    };
  }

  private static double gait(Frame frame, double[] n, int start) {
    return n[start]
        + n[start + 1] * Mth.clamp(frame.groundSpeed() * n[start + 2], n[start + 3], n[start + 4]);
  }

  private static double blend(Frame frame, double[] n, int start) {
    return Mth.clamp((frame.groundSpeed() - n[start]) * n[start + 1], n[start + 2], n[start + 3]);
  }

  private static double sine(double degrees) {
    return Math.sin(Math.toRadians(degrees));
  }

  public record Frame(
      double time,
      double groundSpeed,
      double verticalSpeed,
      double yawSpeed,
      float song,
      float breath) {}

  public record Pose(Vector3f rotation, Vector3f scale) {}

  private record Channels(List<Key> rotation, List<Key> scale) {}

  private record Key(double time, DoubleValue x, DoubleValue y, DoubleValue z) {
    Vector3f at(Frame frame) {
      return new Vector3f((float) x.get(frame), (float) y.get(frame), (float) z.get(frame));
    }
  }

  @FunctionalInterface
  private interface DoubleValue {
    double get(Frame frame);
  }
}
