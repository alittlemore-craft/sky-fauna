package io.github.alittlemorecraft.sky_fauna;

import java.util.List;
import java.util.Locale;

public enum WhaleSize {
  ADULT(1),
  CALF(.56F),
  GIANT(1.6F);

  public static final List<Long> TRIAL_SEEDS = List.of(1L, 17L, 241L);
  public static final float TRIAL_FACTOR = 4.5F;
  static final int TRIAL_REACH = 84;
  static final float TRIAL_TURN = 1.25F;
  static final int REACH = 32;
  private static final WhaleSize[] SIZES = values();
  private final float factor;

  static int riderRangeSqr(boolean trial) {
    int radius = trial ? 112 : 44;
    return radius * radius;
  }

  static WhaleSize at(int index) {
    return index >= 0 && index < SIZES.length ? SIZES[index] : ADULT;
  }

  WhaleSize(float factor) {
    this.factor = factor;
  }

  public float factor() {
    return factor;
  }

  String id() {
    return name().toLowerCase(Locale.ROOT);
  }

  static WhaleSize fromId(String id) {
    for (var size : values()) if (size.id().equals(id)) return size;
    return ADULT;
  }
}
