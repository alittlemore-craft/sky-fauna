package io.github.alittlemorecraft.sky_fauna;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class WhaleHabitatTest {
  private static final Map<String, Set<WhaleVariant>> FORMS =
      Map.of(
          "natures_spirit", Set.of(WhaleVariant.CHALK, WhaleVariant.WISTERIA, WhaleVariant.REDWOOD),
          "betterend",
              Set.of(
                  WhaleVariant.END_CRYSTAL,
                  WhaleVariant.END_FUNGAL,
                  WhaleVariant.ICE_STARFIELD,
                  WhaleVariant.UMBRELLA,
                  WhaleVariant.AMBER),
          "betternether", Set.of(WhaleVariant.UPSIDE_DOWN, WhaleVariant.BONE_REEF));

  private WhaleHabitatTest() {}

  public static void main(String[] args) {
    var providers = List.copyOf(FORMS.keySet());
    for (int mask = 0; mask < 1 << providers.size(); mask++) {
      var present = java.util.EnumSet.allOf(WhaleVariant.class);
      var loaded = new java.util.HashSet<String>();
      for (int i = 0; i < providers.size(); i++) {
        String mod = providers.get(i);
        if ((mask & (1 << i)) == 0) present.removeAll(FORMS.get(mod));
        else loaded.add(mod);
      }
      var available =
          Arrays.stream(WhaleVariant.values())
              .filter(form -> form.available(loaded::contains, biome -> true))
              .toList();
      if (available.size() != present.size() || !present.containsAll(available))
        throw new AssertionError("Unexpected habitats with " + loaded + ": " + available);
    }

    for (var form : WhaleVariant.values()) {
      var original = WhaleVariant.fromId(form.id());
      if (original != form || WhaleVariant.fromIndex(form.ordinal()) != form)
        throw new AssertionError("Whale identity changed: " + form);
      boolean vanilla = FORMS.values().stream().noneMatch(forms -> forms.contains(form));
      if (form.available(mod -> true, biome -> false) != vanilla)
        throw new AssertionError("Disabled biome changed the wrong form: " + form);
    }
    if (WhaleVariant.CHALK.available(
        mod -> true, id -> !id.toString().equals("natures_spirit:white_cliffs")))
      throw new AssertionError("Chalk whale lost its link to white cliffs");
    System.out.println("All habitat provider combinations verified");
  }
}
