package io.github.alittlemorecraft.sky_fauna;

import com.mojang.serialization.MapCodec;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class GiantWhaleFossil extends Structure {
  private static final String ID = "giant_whale_fossil";
  private static final String RAY = "giant_sky_ray_fossil";
  private static final String FLYER = "long_necked_flyer_fossil";
  private static final DeferredRegister<StructureType<?>> TYPES =
      DeferredRegister.create(Registries.STRUCTURE_TYPE, SkyFaunaMod.ID);
  private static final DeferredRegister<StructurePieceType> PIECES =
      DeferredRegister.create(Registries.STRUCTURE_PIECE, SkyFaunaMod.ID);
  private static final DeferredHolder<StructureType<?>, StructureType<GiantWhaleFossil>> TYPE =
      registerType(ID);
  private static final DeferredHolder<StructureType<?>, StructureType<GiantWhaleFossil>> RAY_TYPE =
      registerType(RAY);
  private static final DeferredHolder<StructureType<?>, StructureType<GiantWhaleFossil>>
      FLYER_TYPE = registerType(FLYER);

  private static DeferredHolder<StructureType<?>, StructureType<GiantWhaleFossil>> registerType(
      String id) {
    MapCodec<GiantWhaleFossil> codec = simpleCodec(settings -> new GiantWhaleFossil(settings, id));
    return TYPES.register(id, () -> () -> codec);
  }

  private static final DeferredHolder<StructurePieceType, StructurePieceType> PIECE =
      PIECES.register(ID, () -> (context, tag) -> new Piece(tag));
  private static final int RELIEF = 6;
  private static volatile BiPredicate<GenerationContext, Integer> siteFilter = (context, y) -> true;

  private final String species;
  private final FossilShape shape;

  private static FossilShape shape(String species) {
    return switch (species) {
      case RAY -> FossilShape.RAY;
      case FLYER -> FossilShape.FLYER;
      default -> FossilShape.WHALE;
    };
  }

  private GiantWhaleFossil(StructureSettings settings, String species) {
    super(settings);
    this.species = species;
    this.shape = shape(species);
  }

  static void register(IEventBus bus) {
    TYPES.register(bus);
    PIECES.register(bus);
  }

  /**
   * Restrict sites before the footprint check, e.g. to large floating islands. Install once during
   * setup. The second argument is the top occupied Y at the starting chunk's center. The predicate
   * runs on worldgen workers and during searches and must never load chunks.
   */
  public static void setSiteFilter(BiPredicate<GenerationContext, Integer> filter) {
    siteFilter = Objects.requireNonNull(filter);
  }

  @Override
  public StructureType<?> type() {
    return switch (species) {
      case RAY -> RAY_TYPE.get();
      case FLYER -> FLYER_TYPE.get();
      default -> TYPE.get();
    };
  }

  @Override
  protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
    var chunk = context.chunkPos();
    int x = chunk.getMiddleBlockX(), z = chunk.getMiddleBlockZ();
    int y = surface(context, x, z);
    if (y < context.heightAccessor().getMinBuildHeight() + RELIEF
        || y + 1 + shape.height() >= context.heightAccessor().getMaxBuildHeight()
        || !siteFilter.test(context, y)) return Optional.empty();
    var anchor = new BlockPos(x, y + 1, z);
    var facing = Direction.Plane.HORIZONTAL.getRandomDirection(context.random());
    for (int i = 0; i < 4; i++, facing = facing.getClockWise()) {
      int base = foundation(context, anchor, facing);
      if (base == Integer.MIN_VALUE
          || base + shape.height() >= context.heightAccessor().getMaxBuildHeight()) continue;
      var origin = anchor.atY(base);
      var piece = new Piece(origin, facing, context.random().nextLong(), species, shape);
      return Optional.of(new GenerationStub(origin, builder -> builder.addPiece(piece)));
    }
    return Optional.empty();
  }

  private static int surface(GenerationContext context, int x, int z) {
    var generator = context.chunkGenerator();
    var heights = context.heightAccessor();
    var noise = context.randomState();
    int y = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, heights, noise);
    if (y <= generator.getSeaLevel()
        && y != generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, heights, noise))
      return Integer.MIN_VALUE;
    return y - 1;
  }

  private int foundation(GenerationContext context, BlockPos anchor, Direction facing) {
    // Preserve legacy whale placement, including the original early probes and random stream.
    if (shape == FossilShape.WHALE) {
      for (int z : new int[] {-42, 39, -21, 20}) {
        if (!supported(context, anchor, anchor.relative(facing, z))) return Integer.MIN_VALUE;
      }
      for (var offset : shape.footprint()) {
        if (!supported(context, anchor, column(anchor, facing, offset))) return Integer.MIN_VALUE;
      }
      return anchor.getY();
    }
    // Fit the lowest bone in each column above the terrain. Raised ribs can span
    // uneven ground, while each contact point must stay within reach of its foot.
    int base = anchor.getY();
    int limit = base + RELIEF;
    for (var offset : shape.footprint()) {
      var pos = column(anchor, facing, offset);
      int y = surface(context, pos.getX(), pos.getZ());
      if (y < anchor.getY() - RELIEF - 1 || y >= anchor.getY() + RELIEF) return Integer.MIN_VALUE;
      base = Math.max(base, y + 1 - offset.getY());
      if (offset.getY() == 0) limit = Math.min(limit, y + 1 + RELIEF);
      if (base > limit) return Integer.MIN_VALUE;
    }
    return base;
  }

  private static boolean supported(GenerationContext context, BlockPos anchor, BlockPos pos) {
    int top = surface(context, pos.getX(), pos.getZ());
    return top >= anchor.getY() - RELIEF - 1 && top <= anchor.getY() + RELIEF - 1;
  }

  private static BlockPos column(BlockPos anchor, Direction facing, BlockPos offset) {
    return SkyWhaleFallShape.rotate(
        anchor.getX(), anchor.getZ(), offset.getX(), offset.getZ(), facing);
  }

  private static final class Piece extends StructurePiece {
    private final BlockPos anchor;
    private final Direction facing;
    private final long seed;

    private final String species;

    Piece(BlockPos anchor, Direction facing, long seed, String species, FossilShape shape) {
      super(
          PIECE.get(),
          0,
          BoundingBox.fromCorners(
              anchor
                  .relative(facing, -shape.length())
                  .relative(facing.getClockWise(), -shape.width())
                  .below(RELIEF),
              anchor
                  .relative(facing, shape.length())
                  .relative(facing.getClockWise(), shape.width())
                  .above(shape.height())));
      this.anchor = anchor;
      this.facing = facing;
      this.seed = seed;
      this.species = species;
    }

    Piece(CompoundTag tag) {
      super(PIECE.get(), tag);
      anchor = BlockPos.of(tag.getLong("anchor"));
      facing = Direction.from2DDataValue(tag.getInt("facing"));
      seed = tag.getLong("seed");
      species = tag.contains("species") ? tag.getString("species") : ID;
    }

    @Override
    protected void addAdditionalSaveData(
        StructurePieceSerializationContext context, CompoundTag tag) {
      tag.putLong("anchor", anchor.asLong());
      tag.putInt("facing", facing.get2DDataValue());
      tag.putLong("seed", seed);
      if (!ID.equals(species)) tag.putString("species", species);
    }

    @Override
    public void postProcess(
        WorldGenLevel level,
        StructureManager manager,
        ChunkGenerator generator,
        RandomSource random,
        BoundingBox bounds,
        ChunkPos chunk,
        BlockPos pivot) {
      var fossil = shape(species);
      for (var bone : fossil.bones().apply(seed)) {
        var pos = column(anchor, facing, bone.pos()).atY(anchor.getY() + bone.pos().getY());
        if (!bounds.isInside(pos)) continue;
        var state = state(bone);
        var foot = pos;
        if ((ID.equals(species) && bone.pos().getY() == 0)
            || fossil.supports().contains(bone.pos())) {
          while (foot.getY() > boundingBox.minY() && level.getBlockState(foot.below()).isAir())
            foot = foot.below();
          if (level.getBlockState(foot.below()).isAir()) {
            if (ID.equals(species)) continue;
            foot = pos;
          }
        }
        if (!ID.equals(species)
            && level.getBlockState(foot.below()).getBlock() instanceof ChestBlock) continue;
        while (foot.getY() < pos.getY()) {
          level.setBlock(foot, Blocks.BONE_BLOCK.defaultBlockState(), 2);
          foot = foot.above();
        }
        var existing = level.getBlockState(pos);
        if (existing.isAir()
            || existing.is(BlockTags.DIRT)
            || existing.is(BlockTags.BASE_STONE_OVERWORLD)
            || existing.is(BlockTags.SAND)
            || existing.is(BlockTags.TERRACOTTA)
            || existing.is(Blocks.GRAVEL)
            || existing.is(Blocks.SNOW_BLOCK)
            || (!ID.equals(species)
                && (existing.is(Blocks.BASALT)
                    || existing.is(Blocks.SMOOTH_BASALT)
                    || existing.is(Blocks.POINTED_DRIPSTONE)
                    || existing.is(Blocks.SHORT_GRASS)
                    || existing.is(Blocks.TALL_GRASS)))
            || existing.is(Blocks.CLAY)) level.setBlock(pos, state, 2);
      }
    }

    private BlockState state(GiantWhaleShape.Bone bone) {
      return switch (bone.material()) {
        case WHALE_BONE -> FaunaMaterials.WHALE_BONE_BLOCK.get().defaultBlockState();
        case CRACKED_WHALE_BONE ->
            FaunaMaterials.CRACKED_WHALE_BONE_BLOCK.get().defaultBlockState();
        case BONE -> {
          var axis =
              switch (bone.axis()) {
                case X -> facing.getClockWise().getAxis();
                case Y -> Direction.Axis.Y;
                case Z -> facing.getAxis();
              };
          yield Blocks.BONE_BLOCK.defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis);
        }
      };
    }
  }
}
