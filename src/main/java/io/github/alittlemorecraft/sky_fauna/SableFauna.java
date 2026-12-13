package io.github.alittlemorecraft.sky_fauna;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

final class SableFauna {
  private SableFauna() {}

  static boolean available() {
    var mods = ModList.get();
    return mods != null && mods.isLoaded("sable");
  }

  static Vec3 worldPosition(ServerLevel level, Vec3 position) {
    return Provider.worldPosition(level, position);
  }

  static boolean intersectsTerrain(ServerLevel level, AABB bounds) {
    return Provider.intersectsTerrain(level, bounds);
  }

  // Keep Sable types out of the class verified on the no-Sable path.
  private static final class Provider {
    static Vec3 worldPosition(ServerLevel level, Vec3 position) {
      return Sable.HELPER.projectOutOfSubLevel(level, position);
    }

    static boolean intersectsTerrain(ServerLevel level, AABB bounds) {
      var ships = SubLevelContainer.getContainer(level);
      return ships != null
          && ships.queryIntersecting(new BoundingBox3d(bounds)).iterator().hasNext();
    }
  }
}
