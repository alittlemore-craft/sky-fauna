package io.github.alittlemorecraft.sky_fauna;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.world.phys.Vec3;

/** A native model placed on the supporting face of an animated bone. */
public record WhaleProp(Kind kind, Vec3 base) {
  public enum Kind {
    RAIL,
    MINECART,
    DEAD_BUSH
  }

  public static List<WhaleProp> read(JsonObject bone) {
    if (!bone.has("props")) return List.of();
    var props = new ArrayList<WhaleProp>();
    for (var value : bone.getAsJsonArray("props")) {
      var tuple = value.getAsJsonArray();
      var kind = Kind.valueOf(tuple.get(0).getAsString().toUpperCase(Locale.ROOT));
      var base =
          new Vec3(
              -tuple.get(1).getAsDouble(), tuple.get(2).getAsDouble(), tuple.get(3).getAsDouble());
      props.add(new WhaleProp(kind, base.scale(1.0 / 16)));
    }
    return List.copyOf(props);
  }
}
