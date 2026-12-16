package io.github.alittlemorecraft.sky_fauna;

import java.util.Locale;

/** Stable names and ordering for the ecological forms and their existing journal entries. */
public enum WhaleVariant {
  STONE,
  MOSS,
  ROOTED,
  FUNGAL,
  GRANITE,
  CHALK,
  DRIPSTONE,
  BASALT,
  LAVA,
  SANDSTONE,
  REEF,
  SNOW,
  CLOUD,
  END_CRYSTAL,
  END_FUNGAL;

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
    return this == END_CRYSTAL || this == END_FUNGAL;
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
