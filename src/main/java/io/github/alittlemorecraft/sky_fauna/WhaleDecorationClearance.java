package io.github.alittlemorecraft.sky_fauna;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Authored geometry and animation envelopes supplement native collision parts during placement. */
public final class WhaleDecorationClearance {
  private static final Map<WhaleVariant, List<AABB>> EXTENTS = load();

  private WhaleDecorationClearance() {}

  static List<AABB> at(WhaleVariant variant, Vec3 position, float yaw, float scale) {
    return EXTENTS.get(variant).stream().map(bounds -> at(bounds, position, yaw, scale)).toList();
  }

  private static AABB at(AABB model, Vec3 position, float yaw, float scale) {
    Vec3 forward = Vec3.directionFromRotation(0, yaw);
    double halfWidth = Math.max(Math.abs(model.minX), Math.abs(model.maxX)) * scale / 16.0;
    double minimumX = Double.POSITIVE_INFINITY, maximumX = Double.NEGATIVE_INFINITY;
    double minimumZ = Double.POSITIVE_INFINITY, maximumZ = Double.NEGATIVE_INFINITY;
    for (double side : new double[] {-halfWidth, halfWidth}) {
      for (double ahead : new double[] {-model.maxZ * scale / 16.0, -model.minZ * scale / 16.0}) {
        double x = position.x + forward.x * ahead - forward.z * side;
        double z = position.z + forward.z * ahead + forward.x * side;
        minimumX = Math.min(minimumX, x);
        maximumX = Math.max(maximumX, x);
        minimumZ = Math.min(minimumZ, z);
        maximumZ = Math.max(maximumZ, z);
      }
    }
    return new AABB(
        minimumX,
        position.y + model.minY * scale / 16.0,
        minimumZ,
        maximumX,
        position.y + model.maxY * scale / 16.0,
        maximumZ);
  }

  private static Map<WhaleVariant, List<AABB>> load() {
    try (var input =
        WhaleDecorationClearance.class.getResourceAsStream(
            "/assets/sky_fauna/whales/material_layout.json")) {
      if (input == null) throw new IOException("Missing whale habitat extents");
      JsonElement parsed =
          JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8));
      if (!parsed.isJsonObject()) throw new IOException("Whale habitat layout must be an object");
      var layout = parsed.getAsJsonObject();
      Map<WhaleVariant, List<AABB>> result = new EnumMap<>(WhaleVariant.class);
      for (WhaleVariant variety : WhaleVariant.values()) {
        var entry = layout.get(variety.id());
        if (entry == null || !entry.isJsonObject())
          throw new IOException("Missing whale habitat " + variety.id());
        var extents = entry.getAsJsonObject().get("spawn_clearance");
        if (extents == null || !extents.isJsonArray() || extents.getAsJsonArray().isEmpty())
          throw new IOException("Missing whale spawn clearance " + variety.id());
        List<AABB> bounds = new ArrayList<>();
        for (JsonElement value : extents.getAsJsonArray()) {
          if (!value.isJsonObject()) throw new IOException("Invalid whale habitat extent");
          Vec3 minimum = vector(value.getAsJsonObject().get("min"));
          Vec3 maximum = vector(value.getAsJsonObject().get("max"));
          if (minimum.x >= maximum.x || minimum.y >= maximum.y || minimum.z >= maximum.z)
            throw new IOException("Empty whale habitat extent");
          bounds.add(new AABB(minimum, maximum));
        }
        result.put(variety, List.copyOf(bounds));
      }
      return Map.copyOf(result);
    } catch (IOException exception) {
      throw new IllegalStateException("Cannot load generated whale spawn clearance", exception);
    }
  }

  private static Vec3 vector(JsonElement value) throws IOException {
    if (value == null || !value.isJsonArray()) throw new IOException("Invalid habitat coordinate");
    JsonArray array = value.getAsJsonArray();
    if (array.size() != 3) throw new IOException("Expected three habitat coordinates");
    double[] coordinates = new double[3];
    for (int index = 0; index < coordinates.length; index++) {
      var coordinate = array.get(index);
      if (!coordinate.isJsonPrimitive() || !coordinate.getAsJsonPrimitive().isNumber())
        throw new IOException("Habitat coordinate must be numeric");
      coordinates[index] = coordinate.getAsDouble();
      if (!Double.isFinite(coordinates[index]))
        throw new IOException("Nonfinite habitat coordinate");
    }
    return new Vec3(coordinates[0], coordinates[1], coordinates[2]);
  }
}
