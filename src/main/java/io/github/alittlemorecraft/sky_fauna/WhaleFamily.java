package io.github.alittlemorecraft.sky_fauna;

import java.util.ArrayDeque;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

final class WhaleFamily {
  private static final int TURN_DELAY = 18;
  private final ArrayDeque<Vec3> trail = new ArrayDeque<>();
  private @Nullable UUID parent;
  private int side;
  private Vec3 drift = Vec3.ZERO;

  void follow(UUID leader, int flank) {
    parent = leader;
    side = flank;
    trail.clear();
  }

  void save(CompoundTag tag) {
    if (parent == null) return;
    tag.putUUID("WhaleParent", parent);
    tag.putInt("WhaleFlank", side);
  }

  void load(CompoundTag tag) {
    if (tag.hasUUID("WhaleParent"))
      follow(tag.getUUID("WhaleParent"), tag.getInt("WhaleFlank") < 0 ? -1 : 1);
  }

  static Vec3 flank(Vec3 centre, float yaw, int side) {
    return centre
        .add(Vec3.directionFromRotation(0, yaw + 90 * side).scale(15))
        .subtract(Vec3.directionFromRotation(0, yaw).scale(5));
  }

  Vec3 target(Vec3 current) {
    trail.addLast(current);
    if (trail.size() > TURN_DELAY) {
      var previous = trail.removeFirst();
      drift = trail.getFirst().subtract(previous);
      if (drift.lengthSqr() > .25) drift = drift.normalize().scale(.5);
    } else drift = Vec3.ZERO;
    return trail.getFirst();
  }

  @Nullable
  Vec3 direction(ServerLevel level, SkyWhale calf) {
    if (parent == null
        || !(level.getEntity(parent) instanceof SkyWhale adult)
        || !adult.isAlive()
        || adult.sizeClass() != WhaleSize.ADULT) {
      trail.clear();
      return null;
    }
    var away = calf.position().subtract(adult.position());
    var wanted = target(flank(adult.position(), adult.getYRot(), side));
    if (away.horizontalDistanceSqr() < 13 * 13 && away.horizontalDistanceSqr() > .01)
      return away.normalize().scale(14);
    var direction = wanted.subtract(calf.position());
    return direction.add(drift.scale(6));
  }
}
