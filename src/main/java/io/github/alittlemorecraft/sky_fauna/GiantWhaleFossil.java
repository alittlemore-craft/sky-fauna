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
  private static final MapCodec<GiantWhaleFossil> CODEC = simpleCodec(GiantWhaleFossil::new);
  private static final DeferredRegister<StructureType<?>> TYPES =
      DeferredRegister.create(Registries.STRUCTURE_TYPE, SkyFaunaMod.ID);
  private static final DeferredRegister<StructurePieceType> PIECES =
      DeferredRegister.create(Registries.STRUCTURE_PIECE, SkyFaunaMod.ID);
  private static final DeferredHolder<StructureType<?>, StructureType<GiantWhaleFossil>> TYPE =
      TYPES.register(ID, () -> () -> CODEC);
  private static final DeferredHolder<StructurePieceType, StructurePieceType> PIECE =
      PIECES.register(ID, () -> (context, tag) -> new Piece(tag));
  private static final int RELIEF = 6;
  private static volatile BiPredicate<GenerationContext, Integer> siteFilter = (context, y) -> true;

  private GiantWhaleFossil(StructureSettings settings) {
    super(settings);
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
    return TYPE.get();
  }

  @Override
  protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
    var chunk = context.chunkPos();
    int x = chunk.getMiddleBlockX(), z = chunk.getMiddleBlockZ();
    int y = surface(context, x, z);
    if (y < context.heightAccessor().getMinBuildHeight() + RELIEF
        || y + 1 + GiantWhaleShape.HEIGHT >= context.heightAccessor().getMaxBuildHeight()
        || !siteFilter.test(context, y)) return Optional.empty();
    var anchor = new BlockPos(x, y + 1, z);
    var facing = Direction.Plane.HORIZONTAL.getRandomDirection(context.random());
    for (int i = 0; i < 4; i++, facing = facing.getClockWise()) {
      if (!fits(context, anchor, facing)) continue;
      var piece = new Piece(anchor, facing, context.random().nextLong());
      return Optional.of(new GenerationStub(anchor, builder -> builder.addPiece(piece)));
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

  private static boolean fits(GenerationContext context, BlockPos anchor, Direction facing) {
    // Reject most failed starts at the ends before probing all occupied columns.
    for (int z : new int[] {-42, 39, -21, 20}) {
      var pos = anchor.relative(facing, z);
      if (!supported(context, anchor, pos)) return false;
    }
    for (var offset : GiantWhaleShape.FOOTPRINT) {
      var pos = column(anchor, facing, offset);
      if (!supported(context, anchor, pos)) return false;
    }
    return true;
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

    Piece(BlockPos anchor, Direction facing, long seed) {
      super(
          PIECE.get(),
          0,
          BoundingBox.fromCorners(
              anchor
                  .relative(facing, -GiantWhaleShape.LENGTH)
                  .relative(facing.getClockWise(), -GiantWhaleShape.WIDTH)
                  .below(RELIEF),
              anchor
                  .relative(facing, GiantWhaleShape.LENGTH)
                  .relative(facing.getClockWise(), GiantWhaleShape.WIDTH)
                  .above(GiantWhaleShape.HEIGHT)));
      this.anchor = anchor;
      this.facing = facing;
      this.seed = seed;
    }

    Piece(CompoundTag tag) {
      super(PIECE.get(), tag);
      anchor = BlockPos.of(tag.getLong("anchor"));
      facing = Direction.from2DDataValue(tag.getInt("facing"));
      seed = tag.getLong("seed");
    }

    @Override
    protected void addAdditionalSaveData(
        StructurePieceSerializationContext context, CompoundTag tag) {
      tag.putLong("anchor", anchor.asLong());
      tag.putInt("facing", facing.get2DDataValue());
      tag.putLong("seed", seed);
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
      for (var bone : GiantWhaleShape.create(seed)) {
        var pos = column(anchor, facing, bone.pos()).atY(anchor.getY() + bone.pos().getY());
        if (!bounds.isInside(pos)) continue;
        var state = state(bone);
        if (bone.pos().getY() == 0) {
          var foot = pos;
          while (foot.getY() > boundingBox.minY() && level.getBlockState(foot.below()).isAir())
            foot = foot.below();
          if (level.getBlockState(foot.below()).isAir()) continue;
          while (foot.getY() < pos.getY()) {
            level.setBlock(foot, Blocks.BONE_BLOCK.defaultBlockState(), 2);
            foot = foot.above();
          }
        }
        var existing = level.getBlockState(pos);
        if (existing.isAir()
            || existing.is(BlockTags.DIRT)
            || existing.is(BlockTags.BASE_STONE_OVERWORLD)
            || existing.is(BlockTags.SAND)
            || existing.is(BlockTags.TERRACOTTA)
            || existing.is(Blocks.GRAVEL)
            || existing.is(Blocks.SNOW_BLOCK)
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
