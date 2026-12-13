package io.github.alittlemorecraft.sky_fauna;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class WhaleRemains {
  static final Vec3 PIVOT = new Vec3(0.5, 1.5, 0.5);
  static final double SETTLE_DISTANCE = 0.65;
  static final double MAX_PITCH = Math.toRadians(2.5);
  private static final List<BlockPos> OFFSETS =
      List.of(
          BlockPos.ZERO,
          new BlockPos(0, 3, 0),
          new BlockPos(0, 6, 0),
          new BlockPos(5, 2, 0),
          new BlockPos(-5, 2, 0),
          new BlockPos(0, 2, 5),
          new BlockPos(0, 2, -5),
          new BlockPos(0, -4, 0));
  private static final List<BlockPos> MEAT =
      List.of(
          new BlockPos(2, 1, -6),
          new BlockPos(-2, 1, -4),
          new BlockPos(4, 2, -2),
          new BlockPos(-2, 1, 2),
          new BlockPos(2, 1, 4),
          new BlockPos(-2, 1, 6));
  private static final List<BlockPos> BLUBBER =
      List.of(new BlockPos(-4, 1, -6), new BlockPos(5, 0, 0), new BlockPos(0, 2, 6));

  private WhaleRemains() {}

  static void spawn(ServerLevel level, Vec3 centre, float yaw) {
    var states = skeleton();
    var rotation =
        switch (Direction.fromYRot(yaw)) {
          case SOUTH -> Rotation.CLOCKWISE_180;
          case EAST -> Rotation.CLOCKWISE_90;
          case WEST -> Rotation.COUNTERCLOCKWISE_90;
          default -> Rotation.NONE;
        };
    if (SableFauna.available()) {
      double angle = Math.PI - Math.toRadians(yaw);
      for (var offset : OFFSETS) {
        var candidate = centre.add(offset.getX(), offset.getY(), offset.getZ());
        if (!clearSweep(level, candidate, angle, states)) continue;
        try {
          if (SableWhaleRemains.place(level, candidate, angle, rotation, states)) return;
        } catch (LinkageError incompatibleSable) {
          LogUtils.getLogger()
              .warn(
                  "Unable to use Sable for this whale skeleton; placing fixed remains",
                  incompatibleSable);
          break;
        }
      }
    }
    recover(level, fixedAnchor(centre), rotated(states, rotation));
  }

  static BlockPos fixedAnchor(Vec3 centre) {
    return BlockPos.containing(centre.x(), centre.y() - PIVOT.y() + 0.5, centre.z());
  }

  static Map<BlockPos, BlockState> rotated(Map<BlockPos, BlockState> states, Rotation rotation) {
    if (rotation == Rotation.NONE) return states;
    var rotated = new LinkedHashMap<BlockPos, BlockState>();
    states.forEach(
        (offset, state) -> {
          var rotatedState = state;
          if (state.hasProperty(RotatedPillarBlock.AXIS)) {
            var axis = state.getValue(RotatedPillarBlock.AXIS);
            var direction = Direction.get(Direction.AxisDirection.POSITIVE, axis);
            rotatedState =
                state.setValue(RotatedPillarBlock.AXIS, rotation.rotate(direction).getAxis());
          }
          rotated.put(offset.rotate(rotation), rotatedState);
        });
    return rotated;
  }

  static boolean recover(ServerLevel level, BlockPos position, Map<BlockPos, BlockState> states) {
    var origin = safeHeight(level, position, states);
    if (!loaded(level, origin)) return false;
    if (placeNear(level, origin, states) || placeNear(level, origin, compact(states))) return true;
    // The entire reserved space can be occupied, for example in a ship's hold.
    for (var state : states.values())
      Block.popResource(level, origin, new ItemStack(state.getBlock()));
    return true;
  }

  private static BlockPos safeHeight(
      ServerLevel level, BlockPos pos, Map<BlockPos, BlockState> states) {
    int low = 0;
    int high = 0;
    for (var offset : states.keySet()) {
      low = Math.min(low, offset.getY());
      high = Math.max(high, offset.getY());
    }
    return pos.atY(
        Mth.clamp(
            pos.getY(), level.getMinBuildHeight() - low, level.getMaxBuildHeight() - high - 1));
  }

  private static boolean placeNear(
      ServerLevel level, BlockPos origin, Map<BlockPos, BlockState> states) {
    origin = safeHeight(level, origin, states);
    for (var offset : OFFSETS) {
      var candidate = origin.offset(offset);
      if (!clear(level, candidate, states)) continue;
      if (placeFixed(level, candidate, states)) return true;
    }
    return false;
  }

  private static boolean clear(
      ServerLevel level, BlockPos origin, Map<BlockPos, BlockState> states) {
    for (var offset : states.keySet()) {
      if (!clear(level, new AABB(origin.offset(offset)))) return false;
    }
    return true;
  }

  private static boolean clearSweep(
      ServerLevel level, Vec3 centre, double angle, Map<BlockPos, BlockState> states) {
    double sinYaw = Math.sin(angle);
    double cosYaw = Math.cos(angle);
    double halfWidth = (Math.abs(cosYaw) + Math.abs(sinYaw)) * 0.5;
    double sinPitch = Math.sin(MAX_PITCH);
    double cosineLoss = 1 - Math.cos(MAX_PITCH);
    for (var offset : states.keySet()) {
      double x = offset.getX();
      double y = offset.getY() + 0.5 - PIVOT.y();
      double z = offset.getZ();
      // Bound every corner for either sign of pitch, and include the full downward travel.
      double pitchY = (Math.abs(z) + 0.5) * sinPitch + (Math.abs(y) + 0.5) * cosineLoss;
      double pitchZ = (Math.abs(y) + 0.5) * sinPitch + (Math.abs(z) + 0.5) * cosineLoss;
      double worldX = centre.x() + x * cosYaw + z * sinYaw;
      double worldY = centre.y() + y;
      double worldZ = centre.z() + z * cosYaw - x * sinYaw;
      double extentX = halfWidth + Math.abs(sinYaw) * pitchZ;
      double extentZ = halfWidth + Math.abs(cosYaw) * pitchZ;
      var swept =
          new AABB(
              worldX - extentX,
              worldY - 0.5 - pitchY - SETTLE_DISTANCE,
              worldZ - extentZ,
              worldX + extentX,
              worldY + 0.5 + pitchY,
              worldZ + extentZ);
      if (!clear(level, swept)) return false;
    }
    return true;
  }

  private static boolean clear(ServerLevel level, AABB bounds) {
    var interior = bounds.deflate(1e-6);
    for (var position :
        BlockPos.betweenClosed(
            BlockPos.containing(interior.minX, interior.minY, interior.minZ),
            BlockPos.containing(interior.maxX, interior.maxY, interior.maxZ))) {
      if (!loaded(level, position)
          || !level.isInWorldBounds(position)
          || !level.getWorldBorder().isWithinBounds(position)
          || !level.getBlockState(position).isAir()) return false;
    }
    return level
            .getEntities((Entity) null, bounds, entity -> entity.isAlive() && entity.blocksBuilding)
            .isEmpty()
        && (!SableFauna.available() || !SableFauna.intersectsTerrain(level, bounds));
  }

  private static boolean loaded(ServerLevel level, BlockPos pos) {
    return level
        .getChunkSource()
        .hasChunk(
            SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
  }

  static boolean placeFixed(ServerLevel level, BlockPos origin, Map<BlockPos, BlockState> states) {
    var placed = new ArrayList<BlockPos>();
    for (var entry : states.entrySet()) {
      var pos = origin.offset(entry.getKey());
      if (!level.getBlockState(pos).isAir()
          || !level.setBlock(pos, entry.getValue(), Block.UPDATE_ALL)) {
        for (var previous : placed.reversed()) {
          if (level.getBlockState(previous).equals(states.get(previous.subtract(origin))))
            level.setBlock(previous, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        return false;
      }
      placed.add(pos);
    }
    return true;
  }

  private static Map<BlockPos, BlockState> compact(Map<BlockPos, BlockState> states) {
    var result = new LinkedHashMap<BlockPos, BlockState>();
    int index = 0;
    for (var state : states.values()) {
      result.put(new BlockPos(index % 5 - 2, index / 25, index / 5 % 5 - 2), state);
      index++;
    }
    return result;
  }

  private static Map<BlockPos, BlockState> skeleton() {
    var states = new LinkedHashMap<BlockPos, BlockState>();
    WhaleCarcassShape.create()
        .forEach(
            (pos, axis) ->
                states.put(
                    pos,
                    Blocks.BONE_BLOCK.defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis)));

    var intact = FaunaMaterials.WHALE_BONE_BLOCK.get().defaultBlockState();
    var cracked = FaunaMaterials.CRACKED_WHALE_BONE_BLOCK.get().defaultBlockState();
    for (int z : new int[] {-9, -8, -7}) {
      states.put(new BlockPos(0, 3, z), intact);
    }
    for (int z : new int[] {-4, 0, 4}) {
      states.put(new BlockPos(0, 3, z), cracked);
    }
    var meat = FaunaMaterials.WHALE_MEAT_BLOCK.get().defaultBlockState();
    var blubber = FaunaMaterials.WHALE_BLUBBER_BLOCK.get().defaultBlockState();
    MEAT.forEach(pos -> states.put(pos, meat));
    BLUBBER.forEach(pos -> states.put(pos, blubber));
    return states;
  }
}
