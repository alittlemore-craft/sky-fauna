package io.github.alittlemorecraft.sky_fauna;

import java.util.function.Consumer;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class CloudJellyCover {
  private CloudJellyCover() {}

  static AABB worldBounds(LivingEntity victim) {
    return SableFauna.available() ? SableJellyCover.worldBounds(victim) : victim.getBoundingBox();
  }

  static boolean exposed(
      LivingEntity victim, double time, Vec3 core, Vec3 root, Vec3 skin, Vec3 center) {
    if (SableFauna.available())
      return SableJellyCover.exposed(victim, time, core, root, skin, center);
    Consumer<ClipContext> vanillaClip = clip -> {};
    Level level = victim.level();
    return !blocked(level, victim, core, root, vanillaClip)
        && !blocked(level, victim, root, skin, vanillaClip)
        && !blocked(level, victim, skin, center, vanillaClip);
  }

  static boolean blocked(
      Level level, LivingEntity victim, Vec3 from, Vec3 to, Consumer<ClipContext> adjust) {
    if (from.distanceToSqr(to) < 1.0e-10) return false;
    AABB path = new AABB(from, to);
    for (int x = SectionPos.blockToSectionCoord(Mth.floor(path.minX));
        x <= SectionPos.blockToSectionCoord(Mth.floor(path.maxX));
        x++) {
      for (int z = SectionPos.blockToSectionCoord(Mth.floor(path.minZ));
          z <= SectionPos.blockToSectionCoord(Mth.floor(path.maxZ));
          z++) {
        if (level.getChunkSource().getChunkNow(x, z) == null) return true;
      }
    }
    var clip =
        new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, victim);
    adjust.accept(clip);
    return level.clip(clip).getType() != HitResult.Type.MISS;
  }
}
