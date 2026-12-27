package io.github.alittlemorecraft.sky_fauna;

import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;

public final class Whales {
  public static final int ENCOUNTER_INTERVAL = 1200;
  public static final float ENCOUNTER_CHANCE = 0.35F;
  public static final int NEARBY_RADIUS = 192;
  private static final int PLACEMENT_ATTEMPTS = 4;
  private static final DeferredRegister<EntityType<?>> TYPES =
      DeferredRegister.create(Registries.ENTITY_TYPE, SkyFaunaMod.ID);
  private static final DeferredRegister<SoundEvent> SOUNDS =
      DeferredRegister.create(Registries.SOUND_EVENT, SkyFaunaMod.ID);
  public static final DeferredHolder<EntityType<?>, EntityType<SkyWhale>> SKY_WHALE =
      TYPES.register(
          "sky_whale",
          () ->
              EntityType.Builder.of(SkyWhale::new, MobCategory.MISC)
                  .sized(5.8F, 5.2F)
                  .clientTrackingRange(12)
                  .updateInterval(2)
                  .build(SkyFaunaMod.ID + ":sky_whale"));
  public static final DeferredHolder<SoundEvent, SoundEvent> AMBIENT =
      sound("entity.sky_whale.ambient");
  public static final DeferredHolder<SoundEvent, SoundEvent> HURT = sound("entity.sky_whale.hurt");
  public static final DeferredHolder<SoundEvent, SoundEvent> DEATH =
      sound("entity.sky_whale.death");
  private static Environment environment = new Environment() {};
  private static @Nullable RemainsSpawner remainsSpawner;

  /** Optional world-provider rules, installed before a server starts. */
  public interface Environment {
    default boolean enabled(ServerLevel level) {
      return level.dimension() == Level.OVERWORLD
          || level.dimension() == Level.NETHER
          || (level.dimension() == Level.END && WhaleVariant.END_CRYSTAL.providerInstalled());
    }

    default int despawnRadius(ServerLevel level) {
      return 128;
    }

    default int encounterInterval(ServerLevel level) {
      return ENCOUNTER_INTERVAL;
    }

    default float encounterChance(ServerLevel level, ServerPlayer player) {
      return ENCOUNTER_CHANCE;
    }

    default int nearbyCap(ServerLevel level, ServerPlayer player) {
      return 1;
    }

    default int attempts(ServerLevel level) {
      return PLACEMENT_ATTEMPTS;
    }

    default Vec3 observerPosition(ServerLevel level, ServerPlayer player) {
      return player.position();
    }

    default float observerYaw(ServerLevel level, ServerPlayer player) {
      return player.getYRot();
    }

    default Vec3 encounterPosition(
        ServerLevel level, Vec3 observer, float yaw, double distance, RandomSource random) {
      double angle = FaunaEncounters.forwardAngle(random.nextDouble() * Math.TAU, yaw);
      return observer.add(
          Math.cos(angle) * distance, 12 + random.nextInt(13), Math.sin(angle) * distance);
    }

    default @Nullable WhaleVariant variantAt(
        ServerLevel level, BlockPos site, ServerPlayer player) {
      if (!level.isLoaded(site)) return null;
      if (level.dimension() == Level.NETHER) return netherAt(level, site);
      int surface = level.getHeight(Heightmap.Types.WORLD_SURFACE, site.getX(), site.getZ());
      if (surface > site.getY() - 3 || surface <= level.getMinBuildHeight()) return null;
      var biome = level.getBiome(site.atY(surface - 1));
      var local = WhaleVariant.forBiome(biome);
      if (level.dimension() == Level.END) {
        return local != null && local.isEndForm() && local.available(level) ? local : null;
      }
      if (local != null && local.available(level)) return local;
      if (biome.is(Biomes.FROZEN_OCEAN) || biome.is(Biomes.DEEP_FROZEN_OCEAN))
        return WhaleVariant.SNOW;
      if (biome.is(BiomeTags.IS_OCEAN)) return WhaleVariant.REEF;
      if (biome.is(Biomes.DESERT)) return WhaleVariant.SANDSTONE;
      if (biome.is(Biomes.STONY_PEAKS)) return WhaleVariant.GRANITE;
      if (biome.is(BiomeTags.IS_MOUNTAIN) || biome.is(Biomes.SNOWY_PLAINS))
        return WhaleVariant.SNOW;
      if (biome.is(Biomes.MUSHROOM_FIELDS)) return WhaleVariant.FUNGAL;
      if (biome.is(Biomes.FLOWER_FOREST) || biome.is(Biomes.SWAMP)) return WhaleVariant.MOSS;
      if (biome.is(BiomeTags.IS_FOREST) || biome.is(BiomeTags.IS_JUNGLE))
        return WhaleVariant.ROOTED;
      if (biome.is(Biomes.STONY_SHORE)) return WhaleVariant.STONE;
      return player.getRandom().nextBoolean() ? WhaleVariant.STONE : WhaleVariant.CLOUD;
    }

    default boolean excludesEncounter(ServerLevel level, AABB bounds) {
      return false;
    }

    default void encounterAdded(
        ServerLevel level, ServerPlayer player, SkyWhale whale, RandomSource random) {}
  }

  @FunctionalInterface
  public interface RemainsSpawner {
    void spawn(ServerLevel level, Vec3 position, float yaw);
  }

  private Whales() {}

  private static int netherRoof(ServerLevel level) {
    return level.getMinBuildHeight() + level.dimensionType().logicalHeight();
  }

  // The Nether surface height is the roof. Inspect only the loaded column beneath the flight.
  private static @Nullable WhaleVariant netherAt(ServerLevel level, BlockPos site) {
    if (site.getY() >= netherRoof(level)) return null;
    var cursor = site.mutable();
    int floor = Math.max(level.getMinBuildHeight(), site.getY() - 64);
    for (; cursor.getY() >= floor; cursor.move(0, -1, 0)) {
      var state = level.getBlockState(cursor);
      if (state.isAir()) continue;
      var biome = level.getBiome(cursor);
      var form = WhaleVariant.forBiome(biome);
      if (form != null && form.available(level)) return form;
      if (state.getFluidState().is(FluidTags.LAVA) && state.getFluidState().isSource())
        return WhaleVariant.LAVA;
      return biome.is(Biomes.BASALT_DELTAS) ? WhaleVariant.BASALT : null;
    }
    return null;
  }

  public static void register(IEventBus bus) {
    TYPES.register(bus);
    SOUNDS.register(bus);
    bus.addListener(Whales::attributes);
    NeoForge.EVENT_BUS.addListener(Whales::tick);
    NeoForge.EVENT_BUS.addListener(WhaleMusic::hear);
  }

  public static void useEnvironment(Environment integration) {
    environment = Objects.requireNonNull(integration);
  }

  public static void setRemainsSpawner(RemainsSpawner integration) {
    remainsSpawner = Objects.requireNonNull(integration);
  }

  static int despawnRadius(ServerLevel level) {
    return environment.despawnRadius(level);
  }

  static void spawnRemains(ServerLevel level, SkyWhale whale) {
    if (remainsSpawner != null && whale.sizeClass() == WhaleSize.ADULT) {
      remainsSpawner.spawn(level, whale.position(), whale.getYRot());
    } else {
      var centre = whale.position().add(0, whale.getBbHeight() * 0.5, 0);
      WhaleRemains.spawn(level, centre, whale.getYRot(), whale.sizeClass());
    }
  }

  private static DeferredHolder<SoundEvent, SoundEvent> sound(String id) {
    return SOUNDS.register(
        id,
        () ->
            SoundEvent.createVariableRangeEvent(
                ResourceLocation.fromNamespaceAndPath(SkyFaunaMod.ID, id)));
  }

  private static void attributes(EntityAttributeCreationEvent event) {
    event.put(SKY_WHALE.get(), SkyWhale.createAttributes().build());
  }

  private static void tick(LevelTickEvent.Post event) {
    if (!(event.getLevel() instanceof ServerLevel level)
        || !enabled(level)
        || level.players().isEmpty()) return;
    int interval = environment.encounterInterval(level);
    if (interval <= 0 || level.getGameTime() % interval != 0) return;
    var random = level.getRandom();
    var players = level.players().stream().filter(Whales::eligible).toList();
    if (players.isEmpty()) return;
    var player = players.get(random.nextInt(players.size()));
    if (random.nextFloat() < environment.encounterChance(level, player))
      spawnNear(level, player, random);
  }

  public static @Nullable SkyWhale spawnNear(
      ServerLevel level, ServerPlayer player, RandomSource random) {
    if (!enabled(level) || !eligible(player)) return null;
    Vec3 observer = environment.observerPosition(level, player);
    var nearby = new AABB(observer, observer).inflate(NEARBY_RADIUS);
    if (level.getEntitiesOfClass(SkyWhale.class, nearby, SkyWhale::countsAsEncounter).size()
        >= environment.nearbyCap(level, player)) return null;
    var players = level.getServer().getPlayerList();
    int chunks =
        Math.min(
            Math.min(players.getSimulationDistance(), players.getViewDistance()),
            player.requestedViewDistance());
    int maximum = Math.clamp(chunks * 16 - 12, 32, 72);
    int minimum = Math.max(28, maximum - 16);
    var size = encounterSize(random);
    for (int attempt = 0; attempt < environment.attempts(level); attempt++) {
      double distance = minimum + random.nextDouble() * (maximum - minimum);
      Vec3 center =
          environment.encounterPosition(
              level, observer, environment.observerYaw(level, player), distance, random);
      BlockPos site = BlockPos.containing(center);
      if (!level.isLoaded(site)
          || !level.isNaturalSpawningAllowed(site)
          || !level.areEntitiesLoaded(ChunkPos.asLong(site))) continue;
      WhaleVariant variant = environment.variantAt(level, site, player);
      if (variant == null || !variant.available(level)) continue;
      float heading = random.nextFloat() * 360;
      var whale = SKY_WHALE.get().create(level);
      if (whale == null) return null;
      whale.setVariant(variant);
      whale.setSizeClass(size);
      whale.moveTo(center.x, center.y, center.z, heading, 0);
      if (!whale.hasFlightClearance(level, center, heading)
          || environment.excludesEncounter(level, whale.clearanceBounds())) continue;
      if (level.players().stream()
          .filter(Whales::eligible)
          .anyMatch(
              other ->
                  whale.clearanceBounds().distanceToSqr(environment.observerPosition(level, other))
                      < 24 * 24)) continue;
      if (!EventHooks.checkSpawnPosition(whale, level, MobSpawnType.NATURAL)) continue;
      EventHooks.finalizeMobSpawn(
          whale, level, level.getCurrentDifficultyAt(site), MobSpawnType.NATURAL, null);
      if (!level.addFreshEntity(whale)) return null;
      tryAddCalf(level, whale, random);
      environment.encounterAdded(level, player, whale, random);
      return whale;
    }
    return null;
  }

  public static WhaleSize encounterSize(RandomSource random) {
    return random.nextInt(64) == 0 ? WhaleSize.GIANT : WhaleSize.ADULT;
  }

  /** Position a new calf on its parent's normal route before testing spawn clearance. */
  public static void positionCalf(SkyWhale adult, SkyWhale calf, int side) {
    if (adult.sizeClass() != WhaleSize.ADULT || calf.sizeClass() != WhaleSize.CALF)
      throw new IllegalArgumentException("A family needs an adult and a calf");
    if (side != -1 && side != 1) throw new IllegalArgumentException("Invalid flank");
    float yaw = adult.getYRot();
    var pos = WhaleFamily.flank(adult.position(), yaw, side);
    calf.moveTo(pos.x, pos.y, pos.z, yaw, 0);
    calf.family.follow(adult.getUUID(), side);
  }

  public static void tryAddCalf(ServerLevel level, SkyWhale adult, RandomSource random) {
    if (adult.sizeClass() != WhaleSize.ADULT || random.nextInt(5) != 0) return;
    var calf = SKY_WHALE.get().create(level);
    if (calf == null) return;
    calf.setSizeClass(WhaleSize.CALF);
    calf.setVariant(adult.getVariant());
    int first = random.nextBoolean() ? 1 : -1;
    for (int side : new int[] {first, -first}) {
      positionCalf(adult, calf, side);
      var site = calf.blockPosition();
      if (!level.isLoaded(site)
          || !level.isNaturalSpawningAllowed(site)
          || !level.areEntitiesLoaded(ChunkPos.asLong(site))
          || !calf.hasFlightClearance(level, calf.position(), calf.getYRot())
          || !EventHooks.checkSpawnPosition(calf, level, MobSpawnType.NATURAL)) continue;
      var bounds = calf.clearanceBounds();
      if (level.players().stream()
          .filter(Whales::eligible)
          .anyMatch(
              player ->
                  bounds.distanceToSqr(environment.observerPosition(level, player)) < 24 * 24))
        continue;
      EventHooks.finalizeMobSpawn(
          calf, level, level.getCurrentDifficultyAt(site), MobSpawnType.NATURAL, null);
      if (adult.isPersistenceRequired()) calf.setPersistenceRequired();
      level.addFreshEntity(calf);
      return;
    }
  }

  private static boolean eligible(ServerPlayer player) {
    return player.isAlive() && !player.isSpectator();
  }

  private static boolean enabled(ServerLevel level) {
    return environment.enabled(level)
        && level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)
        && level.getServer().isSpawningAnimals();
  }

  static boolean clear(ServerLevel level, SkyWhale whale, AABB bounds) {
    AABB padded = bounds.inflate(0.25);
    if (padded.minY < level.getMinBuildHeight()
        || padded.maxY > level.getMaxBuildHeight()
        || (level.dimension() == Level.NETHER && padded.maxY > netherRoof(level))
        || !level.getWorldBorder().isWithinBounds(padded)) return false;
    boolean air = whale != null && whale.giantTrial();
    int bottom = level.getSectionIndex(Mth.floor(padded.minY));
    int top = level.getSectionIndex(Mth.ceil(padded.maxY) - 1);
    for (int x = SectionPos.blockToSectionCoord(Mth.floor(padded.minX) - 1);
        x <= SectionPos.blockToSectionCoord(Mth.ceil(padded.maxX) + 1);
        x++) {
      for (int z = SectionPos.blockToSectionCoord(Mth.floor(padded.minZ) - 1);
          z <= SectionPos.blockToSectionCoord(Mth.ceil(padded.maxZ) + 1);
          z++) {
        var chunk = level.getChunkSource().getChunkNow(x, z);
        if (chunk == null) return false;
        // Giant bounds span many sections. Only skip the liquid scan if all are empty.
        for (int y = bottom; air && y <= top; y++) {
          air = chunk.getSection(y).hasOnlyAir();
        }
      }
    }
    return level.noCollision(whale, padded)
        && (air || !level.containsAnyLiquid(padded))
        && !environment.excludesEncounter(level, padded);
  }
}
