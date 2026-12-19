package io.github.alittlemorecraft.sky_fauna;

import java.util.Locale;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

/** Stable names and ordering for the ecological forms and their existing journal entries. */
public enum WhaleVariant {
  STONE,
  MOSS,
  ROOTED,
  FUNGAL,
  GRANITE,
  CHALK("natures_spirit:white_cliffs"),
  DRIPSTONE,
  BASALT,
  LAVA,
  SANDSTONE,
  REEF,
  SNOW,
  CLOUD,
  END_CRYSTAL("betterend:crystal_mountains"),
  END_FUNGAL("betterend:foggy_mushroomland"),
  MANGROVE("minecraft:mangrove_swamp"),
  CHERRY("minecraft:cherry_grove"),
  BADLANDS("minecraft:badlands"),
  SOUL_VALLEY("minecraft:soul_sand_valley"),
  WISTERIA("natures_spirit:wisteria_forest"),
  REDWOOD("natures_spirit:redwood_forest"),
  ICE_STARFIELD("betterend:ice_starfield"),
  UMBRELLA("betterend:umbrella_jungle"),
  AMBER("betterend:amber_land"),
  UPSIDE_DOWN("betternether:upside_down_forest"),
  BONE_REEF("betternether:bone_reef");

  private final @Nullable ResourceLocation habitat;

  WhaleVariant() {
    habitat = null;
  }

  WhaleVariant(String habitat) {
    this.habitat = ResourceLocation.parse(habitat);
  }

  public String id() {
    return name().toLowerCase(Locale.ROOT);
  }

  public String swimClip() {
    return switch (this) {
      case CLOUD, SNOW -> "cloud";
      case MOSS, ROOTED, FUNGAL, REEF, END_FUNGAL -> "reef";
      default -> "mineral";
    };
  }

  public boolean isEndForm() {
    return habitat != null && habitat.getNamespace().equals("betterend");
  }

  public boolean isNetherForm() {
    return switch (this) {
      case SOUL_VALLEY, BONE_REEF, UPSIDE_DOWN, LAVA, BASALT -> true;
      default -> false;
    };
  }

  private boolean optional() {
    return habitat != null && !habitat.getNamespace().equals("minecraft");
  }

  private static boolean loaded(String mod) {
    return ModList.get().isLoaded(mod);
  }

  public boolean providerInstalled() {
    return !optional() || loaded(habitat.getNamespace());
  }

  /** The provider may be installed while a world has disabled one of its biomes. */
  public boolean available(Level level) {
    return available(level.registryAccess());
  }

  public boolean available(HolderLookup.Provider registries) {
    return available(
        WhaleVariant::loaded,
        id ->
            registries
                .lookup(Registries.BIOME)
                .flatMap(biomes -> biomes.get(ResourceKey.create(Registries.BIOME, id)))
                .isPresent());
  }

  boolean available(Predicate<String> loaded, Predicate<ResourceLocation> registered) {
    return !optional() || (loaded.test(habitat.getNamespace()) && registered.test(habitat));
  }

  /** Select a local habitat before considering generic climate and terrain rules. */
  public static @Nullable WhaleVariant forBiome(Holder<Biome> biome) {
    var id = biome.unwrapKey().map(key -> key.location()).orElse(null);
    if (id != null) {
      for (var form : values()) if (id.equals(form.habitat)) return form;
    }
    return biome.is(BiomeTags.IS_BADLANDS) ? BADLANDS : null;
  }

  public static WhaleVariant fromIndex(int index) {
    var forms = values();
    return index >= 0 && index < forms.length ? forms[index] : STONE;
  }

  public static WhaleVariant fromId(String id) {
    for (var form : values()) if (form.id().equals(id)) return form;
    return STONE;
  }
}
