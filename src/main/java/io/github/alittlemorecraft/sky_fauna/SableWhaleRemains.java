package io.github.alittlemorecraft.sky_fauna;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.FixedConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelObserver;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.neoforge.event.ForgeSableSubLevelContainerReadyEvent;
import dev.ryanhcode.sable.physics.impl.none.StaticPhysicsPipeline;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import io.github.alittlemorecraft.sky_fauna.WhaleRemainsStorage.Placement;
import io.github.alittlemorecraft.sky_fauna.WhaleRemainsStorage.Suspension;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;

public final class SableWhaleRemains {
  private static final Map<SubLevel, PhysicsConstraintHandle> ANCHORS = new HashMap<>();
  private static final Set<SubLevel> CHECKED_PLOTS = new HashSet<>();
  private static final Set<ConstraintJointAxis> SUSPENSION_LOCKS =
      Set.of(
          ConstraintJointAxis.LINEAR_X,
          ConstraintJointAxis.LINEAR_Z,
          ConstraintJointAxis.ANGULAR_Y,
          ConstraintJointAxis.ANGULAR_Z);
  private static final String NAME = "sky_fauna:fresh_whale_remains";

  private SableWhaleRemains() {}

  static void register() {
    NeoForge.EVENT_BUS.addListener(SableWhaleRemains::onContainerReady);
    NeoForge.EVENT_BUS.addListener(SableWhaleRemains::onLevelUnload);
  }

  private static void onLevelUnload(LevelEvent.Unload event) {
    ANCHORS.keySet().removeIf(remains -> remains.getLevel() == event.getLevel());
    CHECKED_PLOTS.removeIf(remains -> remains.getLevel() == event.getLevel());
  }

  private static void onContainerReady(ForgeSableSubLevelContainerReadyEvent event) {
    if (event.getLevel() instanceof ServerLevel level) {
      event
          .getContainer()
          .addObserver(
              new SubLevelObserver() {
                @Override
                public void onSubLevelRemoved(SubLevel sublevel, SubLevelRemovalReason reason) {
                  ANCHORS.remove(sublevel);
                  CHECKED_PLOTS.remove(sublevel);
                  if (reason == SubLevelRemovalReason.REMOVED && NAME.equals(sublevel.getName()))
                    WhaleRemainsStorage.get(level).forget(sublevel.getUniqueId());
                }
              });
    }
  }

  static void update(ServerLevel level) {
    var container = SubLevelContainer.getContainer(level);
    if (container == null || container.physicsSystem() == null) return;
    var pipeline = container.physicsSystem().getPipeline();
    var storage = WhaleRemainsStorage.find(level);
    if (storage == null) return;
    storage
        .entries()
        .forEach(
            (id, saved) -> {
              if (!(container.getSubLevel(id) instanceof ServerSubLevel remains)
                  || remains.isRemoved()) return;
              if (saved.recovered()) {
                if (!hasAttachments(remains, saved.blocks()))
                  container.removeSubLevel(remains, SubLevelRemovalReason.REMOVED);
                else remains.setName("sky_fauna:recovered_whale_plot");
                storage.forget(id);
                return;
              }
              anchor(pipeline, remains, saved.placement().suspension());
              if (CHECKED_PLOTS.add(remains) && hasAttachments(remains, saved.blocks()))
                storage.retainPlot(id);
              var origin = remains.getPlot().getCenterBlock();
              var blocks = new LinkedHashMap<BlockPos, BlockState>();
              saved
                  .blocks()
                  .forEach(
                      (offset, original) -> {
                        var state = level.getBlockState(origin.offset(offset));
                        if (state.is(original.getBlock())) blocks.put(offset, state);
                      });
              storage.update(id, saved.placement(), blocks);
            });
  }

  public static void trackSplit(
      ServerLevel level, BlockPos reference, Iterable<BlockPos> positions, ServerSubLevel child) {
    var parentId = child.getSplitFromSubLevel();
    if (parentId == null) return;
    var storage = WhaleRemainsStorage.find(level);
    if (storage == null) return;
    var saved = storage.find(parentId);
    if (saved == null || saved.recovered()) return;
    var container = SubLevelContainer.getContainer(level);
    if (container == null) return;
    var parent = container.getSubLevel(parentId);
    if (parent == null) return;

    var parentOrigin = parent.getPlot().getCenterBlock();
    var childOrigin = child.getPlot().getCenterBlock();
    var remaining = new LinkedHashMap<>(saved.blocks());
    var moved = new LinkedHashMap<BlockPos, BlockState>();
    for (var position : positions) {
      var parentOffset = position.subtract(parentOrigin);
      var original = remaining.get(parentOffset);
      if (original == null) continue;
      var childOffset = position.subtract(reference);
      var state = level.getBlockState(childOrigin.offset(childOffset));
      if (state.is(original.getBlock())) {
        remaining.remove(parentOffset);
        moved.put(childOffset, state);
      }
    }
    if (moved.isEmpty()) return;
    var parentPlacement = saved.placement();
    var rotation = parentPlacement.rotation();
    var childAnchor =
        parentPlacement.anchor().offset(reference.subtract(parentOrigin).rotate(rotation));
    // Keep detached pieces suspended at their split pose. Their recovery cells still share the
    // parent grid.
    storage.update(parentId, parentPlacement, remaining);
    storage.update(child.getUniqueId(), new Placement(childAnchor, rotation, null), moved);
    child.setName(NAME);
    if (saved.retainPlot()) storage.retainPlot(child.getUniqueId());
    if (container.physicsSystem() != null)
      anchor(container.physicsSystem().getPipeline(), child, null);
  }

  private static boolean anchor(
      PhysicsPipeline pipeline, ServerSubLevel remains, @Nullable Suspension suspension) {
    if (pipeline instanceof StaticPhysicsPipeline) return true;
    var current = ANCHORS.get(remains);
    if (current != null && current.isValid()) return true;
    var origin = remains.getPlot().getCenterBlock();
    var local = new Vector3d(origin.getX(), origin.getY(), origin.getZ());
    // Sable can change the center of mass as pieces are harvested. Attach in plot coordinates.
    PhysicsConstraintHandle handle;
    if (suspension == null) {
      var pose = remains.logicalPose();
      var world = pose.transformPosition(local, new Vector3d());
      handle =
          pipeline.addConstraint(
              null,
              remains,
              new FixedConstraintConfiguration(world, local, new Quaterniond(pose.orientation())));
    } else {
      var pivot = WhaleRemains.PIVOT;
      local.add(pivot.x(), pivot.y(), pivot.z());
      var centre = suspension.centre();
      var world = new Vector3d(centre.x(), centre.y(), centre.z());
      var orientation = new Quaterniond().rotationY(suspension.angle());
      var joint =
          pipeline.addConstraint(
              null,
              remains,
              new GenericConstraintConfiguration(
                  world, local, orientation, new Quaterniond(), SUSPENSION_LOCKS));
      if (joint == null) return false;
      joint.setLimit(ConstraintJointAxis.LINEAR_Y, -WhaleRemains.SETTLE_DISTANCE, 0);
      joint.setLimit(
          ConstraintJointAxis.ANGULAR_X, -WhaleRemains.MAX_PITCH, WhaleRemains.MAX_PITCH);
      handle = joint;
    }
    if (handle == null) return false;
    ANCHORS.put(remains, handle);
    pipeline.resetVelocity(remains);
    return true;
  }

  public static void trackAttachment(ServerSubLevel remains, BlockPos position, BlockState state) {
    if (!NAME.equals(remains.getName()) || state.isAir()) return;
    var storage = WhaleRemainsStorage.find(remains.getLevel());
    if (storage == null) return;
    var id = remains.getUniqueId();
    var saved = storage.find(id);
    if (saved == null || saved.recovered() || saved.retainPlot()) return;
    var original = saved.blocks().get(position.subtract(remains.getPlot().getCenterBlock()));
    if (original == null || !state.is(original.getBlock())) storage.retainPlot(id);
  }

  private static boolean hasAttachments(ServerSubLevel remains, Map<BlockPos, BlockState> bones) {
    var plot = remains.getPlot();
    var origin = plot.getCenterBlock();
    if (!plot.getContraptions().isEmpty()) return true;
    for (var holder : plot.getLoadedChunks()) {
      var chunk = holder.getChunk();
      if (!chunk.getBlockEntitiesPos().isEmpty()) return true;
      boolean[] extra = {false};
      chunk.findBlocks(
          state -> !state.isAir(),
          (position, state) -> {
            var expected = bones.get(position.subtract(origin));
            if (expected == null || !state.is(expected.getBlock())) extra[0] = true;
          });
      if (extra[0]) return true;
    }
    return false;
  }

  static boolean place(
      ServerLevel level,
      Vec3 centre,
      double angle,
      Rotation rotation,
      Map<BlockPos, BlockState> states) {
    var container = SubLevelContainer.getContainer(level);
    if (container == null || container.physicsSystem() == null) return false;
    var pose = new Pose3d();
    pose.position().set(centre.x(), centre.y(), centre.z());
    var orientation = new Quaterniond().rotationY(angle);
    pose.orientation().set(orientation);
    ServerSubLevel remains = null;
    try {
      remains = (ServerSubLevel) container.allocateNewSubLevel(pose);
      var origin = remains.getPlot().getCenterBlock();
      remains.setName(NAME);
      states.keySet().stream()
          .map(relative -> new ChunkPos(origin.offset(relative)))
          .distinct()
          .forEach(remains.getPlot()::newEmptyChunk);
      for (var entry : states.entrySet()) {
        if (!level.setBlock(origin.offset(entry.getKey()), entry.getValue(), Block.UPDATE_ALL))
          throw new IllegalStateException("Cannot place a fresh whale bone in its reserved plot");
      }
      var pivot = WhaleRemains.PIVOT;
      var massCentre =
          new Vector3d(remains.getMassTracker().getCenterOfMass())
              .sub(origin.getX() + pivot.x(), origin.getY() + pivot.y(), origin.getZ() + pivot.z())
              .rotate(orientation)
              .add(centre.x(), centre.y(), centre.z());
      remains.logicalPose().position().set(massCentre);
      remains.logicalPose().orientation().set(orientation);
      var pipeline = container.physicsSystem().getPipeline();
      pipeline.teleport(remains, massCentre, orientation);
      remains.updateLastPose();
      remains.updateBoundingBox();
      remains.forceUpdateGlobalBounds();
      var suspension = new Suspension(centre, angle);
      if (!anchor(pipeline, remains, suspension)) {
        throw new IllegalStateException("Cannot hold fresh whale remains over their death site");
      }
      var placement = new Placement(WhaleRemains.fixedAnchor(centre), rotation, suspension);
      WhaleRemainsStorage.get(level).update(remains.getUniqueId(), placement, states);
      CHECKED_PLOTS.add(remains);
      return true;
    } catch (RuntimeException | LinkageError failure) {
      if (remains != null) {
        try {
          container.removeSubLevel(remains, SubLevelRemovalReason.REMOVED);
        } catch (RuntimeException | LinkageError cleanup) {
          // The plot may still contain harvestable blocks. Avoid spawning a duplicate.
          failure.addSuppressed(cleanup);
          LogUtils.getLogger().error("Could not remove a partial whale skeleton", failure);
          return true;
        }
      }
      LogUtils.getLogger().warn("Using fixed remains after a Sable assembly failed", failure);
      return false;
    }
  }
}
