package io.github.alittlemorecraft.sky_fauna;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** One natural encounter keeps stable lanes across saves and temporary chunk separation. */
final class FaunaFormation {
  static final int WAVE_INTERVAL = 160;
  static final int WAVE_REST = 10;
  private @Nullable UUID leader;
  private int slot;
  private long survey;
  private boolean narrow;
  private double spread = 1;

  void join(Mob lead, int index) {
    leader = lead.getUUID();
    slot = index;
  }

  void save(CompoundTag tag) {
    if (leader == null) return;
    tag.putUUID("FlightLeader", leader);
    tag.putInt("FlightSlot", slot);
  }

  void load(CompoundTag tag) {
    if (!tag.hasUUID("FlightLeader")) return;
    leader = tag.getUUID("FlightLeader");
    slot = Mth.clamp(tag.getInt("FlightSlot"), 0, 4);
  }

  @Nullable
  <T extends Mob> T leader(ServerLevel level, Class<T> type) {
    if (leader == null) return null;
    var entity = level.getEntity(leader);
    return type.isInstance(entity) && entity.isAlive() ? type.cast(entity) : null;
  }

  long wave(long now) {
    // Send the next stroke while all bells are still open.
    long start = now + WAVE_REST;
    return start - Math.floorMod(start, WAVE_INTERVAL) + slot * 12;
  }

  double space(ServerLevel level, AABB bounds, Vec3 forward) {
    long now = level.getGameTime();
    if (now >= survey) {
      survey = now + 10;
      var corridor = bounds.expandTowards(forward.scale(12));
      var wing = new Vec3(forward.z, 0, -forward.x).scale(15);
      narrow =
          !FaunaEncounters.clear(level, corridor.expandTowards(wing))
              || !FaunaEncounters.clear(level, corridor.expandTowards(wing.scale(-1)));
    }
    spread = Mth.approach((float) spread, narrow ? 0 : 1, narrow ? .018F : .009F);
    return spread;
  }

  static Vec3 lane(Vec3 forward, int slot, double spread, double clearance) {
    int row = (slot + 1) / 2;
    double side = (slot % 2 == 1 ? -1 : 1) * spread * row * clearance;
    double trail = Mth.lerp(spread, slot * clearance, row * clearance * .65);
    return new Vec3(forward.z, 0, -forward.x).scale(side).subtract(forward.scale(trail));
  }

  Vec3 steer(
      Vec3 own,
      Vec3 centre,
      Vec3 heading,
      Vec3 motion,
      double spacing,
      double width,
      double maximum) {
    var target = centre.add(lane(heading, slot, spacing, width));
    var velocity = motion.add(target.subtract(own).scale(.045));
    return velocity.lengthSqr() > maximum * maximum
        ? velocity.normalize().scale(maximum)
        : velocity;
  }
}
