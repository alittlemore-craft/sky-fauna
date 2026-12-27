package io.github.alittlemorecraft.sky_fauna;

import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;

public final class FaunaEncounters {
  private static Environment environment = new Environment() {};

  /** Optional world-provider rules. Supply the integration before its server starts. */
  public interface Environment {
    default boolean openBelowSurface(Holder<Biome> biome) {
      return false;
    }

    default boolean excludesEncounter(ServerLevel level, AABB bounds) {
      return false;
    }
  }

  public static void useEnvironment(Environment integration) {
    environment = Objects.requireNonNull(integration);
  }

  public static double forwardAngle(double randomAngle, float observerYaw) {
    return Math.toRadians(observerYaw + 90.0) + (randomAngle - Math.PI) / 3.0;
  }

  private static final int ENCOUNTER_INTERVAL = 600;
  private static final int PLACEMENT_ATTEMPTS = 3;
  private static final int CALF_RARITY = 5;

  private FaunaEncounters() {}

  public static void tick(LevelTickEvent.Post event) {
    if (!(event.getLevel() instanceof ServerLevel level)
        || level.getGameTime() % ENCOUNTER_INTERVAL != ENCOUNTER_INTERVAL / 2
        || !enabled(level)
        || level.players().isEmpty()) return;
    var random = level.getRandom();
    int roll = random.nextInt(8);
    if (roll > 1) return;
    var player = level.players().get(random.nextInt(level.players().size()));
    spawnNear(level, player, random, roll == 1);
  }

  private static boolean enabled(ServerLevel level) {
    return level.dimension() == Level.OVERWORLD
        && level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)
        && level.getServer().isSpawningAnimals();
  }

  public static int spawnNear(
      ServerLevel level, ServerPlayer player, RandomSource random, boolean colony) {
    if (!enabled(level) || !player.isAlive() || player.isSpectator()) return 0;
    Vec3 observer = worldPosition(level, player.position());
    Vec3 aim =
        worldPosition(level, player.position().add(Vec3.directionFromRotation(0, player.getYRot())))
            .subtract(observer);
    float observerYaw = (float) Math.toDegrees(Math.atan2(-aim.x, aim.z));
    var players = level.getServer().getPlayerList();
    int chunks =
        Math.min(
            Math.min(players.getSimulationDistance(), players.getViewDistance()),
            player.requestedViewDistance());
    int maximumDistance = Math.clamp(chunks * 16 - 8, 30, 70);
    int minimumDistance = Math.max(26, maximumDistance - 18);
    Class<? extends Mob> species = colony ? CloudJelly.class : SkyRay.class;
    if (!level.getEntitiesOfClass(species, new AABB(observer, observer).inflate(112)).isEmpty())
      return 0;
    for (int attempt = 0; attempt < PLACEMENT_ATTEMPTS; attempt++) {
      double angle = forwardAngle(random.nextDouble() * Math.TAU, observerYaw);
      double distance = minimumDistance + random.nextDouble() * (maximumDistance - minimumDistance);
      Vec3 center =
          observer.add(
              Math.cos(angle) * distance, 12 + random.nextInt(13), Math.sin(angle) * distance);
      if (!level.getEntitiesOfClass(species, new AABB(center, center).inflate(96)).isEmpty())
        continue;
      float heading = random.nextFloat() * 360;
      int placed =
          colony ? colony(level, center, heading, random) : ray(level, center, heading, random);
      if (placed > 0) return placed;
    }
    return 0;
  }

  private static Vec3 worldPosition(ServerLevel level, Vec3 position) {
    return SableFauna.available() ? SableFauna.worldPosition(level, position) : position;
  }

  private static int ray(ServerLevel level, Vec3 center, float heading, RandomSource random) {
    var ray = AeroFauna.SKY_RAY.get().create(level);
    if (ray == null) return 0;
    ray.moveTo(center.x, center.y, center.z, heading, 0);
    if (!site(level, ray.clearanceBounds()) || !add(level, ray)) return 0;
    ray.formation.join(ray, 0);
    boolean calf = random.nextInt(CALF_RARITY) == 0 && addCalf(level, ray, random);
    int placed = calf ? 2 : 1;
    var forward = Vec3.directionFromRotation(0, heading);
    for (int slot = 1; slot <= 2; slot++) {
      var follower = AeroFauna.SKY_RAY.get().create(level);
      if (follower == null) break;
      int lane = calf ? slot + 1 : slot;
      var at = center.add(FaunaFormation.lane(forward, lane, 0, 17));
      follower.moveTo(at.x, at.y, at.z, heading, 0);
      follower.formation.join(ray, lane);
      if (site(level, follower.clearanceBounds(), ray) && add(level, follower)) placed++;
    }
    return placed;
  }

  private static boolean addCalf(ServerLevel level, SkyRay adult, RandomSource random) {
    var calf = AeroFauna.SKY_RAY.get().create(level);
    if (calf == null) return false;
    calf.followAsCalf(adult);
    float heading = adult.getYRot();
    Vec3 forward = Vec3.directionFromRotation(0, heading);
    Vec3 side = new Vec3(forward.z, 0, -forward.x).scale(random.nextBoolean() ? 8 : -8);
    Vec3 trail = adult.position().subtract(forward.scale(10)).add(0, -1, 0);
    for (Vec3 position : new Vec3[] {trail.add(side), trail.subtract(side)}) {
      calf.moveTo(position.x, position.y, position.z, heading, 0);
      calf.setYBodyRot(heading);
      calf.setYHeadRot(heading);
      AABB bounds = calf.clearanceBounds();
      if (!bounds.intersects(adult.clearanceBounds().inflate(1))
          && site(level, bounds, adult)
          && add(level, calf)) return true;
    }
    return false;
  }

  private static int colony(ServerLevel level, Vec3 center, float heading, RandomSource random) {
    // Each colony has a larger bell with small companions; giants occur in one in 1,000 rolls.
    int roll = random.nextInt(1000);
    float diameter =
        roll == 0
            ? 12 + random.nextFloat() * 4
            : roll <= 80 ? 6 + random.nextFloat() * 3 : 3 + random.nextFloat() * 2;
    var larger = jelly(level, center, heading, diameter, random);
    if (larger == null || !site(level, larger.clearanceBounds().minmax(larger.getBoundingBox())))
      return 0;
    var small = companion(level, center, heading, random, larger);
    if (small == null || !add(level, larger)) return 0;
    larger.formation.join(larger, 0);
    small.formation.join(larger, 1);
    if (!add(level, small)) {
      larger.discard();
      return 0;
    }
    int target = 3 + random.nextInt(3);
    int placed = 2;
    for (int index = 2; index < target; index++) {
      var member = companion(level, center, heading, random, larger);
      if (member == null) continue;
      member.formation.join(larger, placed);
      if (add(level, member)) placed++;
    }
    return placed;
  }

  private static @Nullable CloudJelly companion(
      ServerLevel level, Vec3 center, float heading, RandomSource random, CloudJelly larger) {
    for (int attempt = 0; attempt < PLACEMENT_ATTEMPTS; attempt++) {
      double angle = random.nextDouble() * Math.TAU;
      double distance = 14 + random.nextDouble() * 4;
      var bell =
          center.add(Math.cos(angle) * distance, random.nextInt(7) - 3, Math.sin(angle) * distance);
      var small = jelly(level, bell, heading, 1 + random.nextFloat(), random);
      if (small != null) {
        var bounds = small.clearanceBounds().minmax(small.getBoundingBox());
        if (!bounds.intersects(larger.clearanceBounds().minmax(larger.getBoundingBox()))
            && site(level, bounds)) return small;
      }
    }
    return null;
  }

  private static @Nullable CloudJelly jelly(
      ServerLevel level, Vec3 bell, float heading, float diameter, RandomSource random) {
    var jelly = AeroFauna.CLOUD_JELLY.get().create(level);
    if (jelly != null) {
      jelly.setForm(net.minecraft.Util.getRandom(CloudJellyAnatomy.Form.values(), random));
      jelly.initSize(diameter);
      jelly.moveTo(bell.x, bell.y - jelly.getBbHeight(), bell.z, heading, 0);
      jelly.setDriftHeading(heading);
    }
    return jelly;
  }

  private static boolean add(ServerLevel level, Mob mob) {
    if (!EventHooks.checkSpawnPosition(mob, level, MobSpawnType.NATURAL)) return false;
    EventHooks.finalizeMobSpawn(
        mob, level, level.getCurrentDifficultyAt(mob.blockPosition()), MobSpawnType.NATURAL, null);
    return level.addFreshEntity(mob);
  }

  private static boolean site(ServerLevel level, AABB bounds) {
    return site(level, bounds, null);
  }

  private static boolean site(ServerLevel level, AABB bounds, @Nullable SkyRay parent) {
    var center = BlockPos.containing(bounds.getCenter());
    var chunk = level.getChunkSource().getChunkNow(center.getX() >> 4, center.getZ() >> 4);
    if (chunk == null
        || !level.isNaturalSpawningAllowed(center)
        || !level.areEntitiesLoaded(ChunkPos.asLong(center))) return false;
    // The empty biome includes clear air between stacked islands, beneath the column's heightmap.
    if (chunk.getHeight(Heightmap.Types.WORLD_SURFACE, center.getX(), center.getZ())
            > bounds.minY - 12
        && !environment.openBelowSurface(
            chunk.getNoiseBiome(center.getX() >> 2, center.getY() >> 2, center.getZ() >> 2)))
      return false;
    return clear(level, bounds)
        && !environment.excludesEncounter(level, bounds)
        && level.getEntitiesOfClass(CloudJelly.class, bounds.inflate(42)).stream()
            .noneMatch(jelly -> jelly.clearanceBounds().inflate(2).intersects(bounds))
        && level.getEntitiesOfClass(SkyRay.class, bounds.inflate(8), ray -> ray != parent).isEmpty()
        && level.players().stream()
            .filter(player -> player.isAlive() && !player.isSpectator())
            .noneMatch(
                player ->
                    bounds.distanceToSqr(worldPosition(level, player.position())) < 24.0 * 24.0);
  }

  /**
   * Includes the space around the visible animal and the neighbor chunks used by collision probes.
   */
  public static boolean clear(ServerLevel level, AABB body) {
    AABB bounds = body.inflate(0.5);
    if (bounds.minY < level.getMinBuildHeight()
        || bounds.maxY > level.getMaxBuildHeight()
        || !level.getWorldBorder().isWithinBounds(bounds)) return false;
    for (int x = SectionPos.blockToSectionCoord(Mth.floor(bounds.minX) - 1);
        x <= SectionPos.blockToSectionCoord(Mth.ceil(bounds.maxX) + 1);
        x++) {
      for (int z = SectionPos.blockToSectionCoord(Mth.floor(bounds.minZ) - 1);
          z <= SectionPos.blockToSectionCoord(Mth.ceil(bounds.maxZ) + 1);
          z++) {
        if (level.getChunkSource().getChunkNow(x, z) == null) return false;
      }
    }
    return (!SableFauna.available() || !SableFauna.intersectsTerrain(level, bounds))
        && level.noCollision(bounds)
        && !level.containsAnyLiquid(bounds);
  }
}
