package io.github.alittlemorecraft.sky_fauna;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;

final class WhaleRemainsStorage extends SavedData {
  private static final Factory<WhaleRemainsStorage> FACTORY =
      new Factory<>(WhaleRemainsStorage::new, WhaleRemainsStorage::load);
  private final Map<UUID, Carcass> entries = new HashMap<>();

  record Suspension(Vec3 centre, double angle) {}

  record Placement(BlockPos anchor, Rotation rotation, @Nullable Suspension suspension) {}

  record Carcass(
      Placement placement,
      Map<BlockPos, BlockState> blocks,
      boolean recovered,
      boolean retainPlot) {}

  static WhaleRemainsStorage get(ServerLevel level) {
    return level.getDataStorage().computeIfAbsent(FACTORY, "sky_fauna_whale_remains");
  }

  static WhaleRemainsStorage find(ServerLevel level) {
    return level.getDataStorage().get(FACTORY, "sky_fauna_whale_remains");
  }

  static void tick(LevelTickEvent.Post event) {
    if (!(event.getLevel() instanceof ServerLevel level)) return;
    if (SableFauna.available()) {
      SableWhaleRemains.update(level);
    } else {
      var storage = find(level);
      if (storage != null) storage.recover(level);
    }
  }

  Map<UUID, Carcass> entries() {
    return Map.copyOf(entries);
  }

  Carcass find(UUID id) {
    return entries.get(id);
  }

  void update(UUID id, Placement placement, Map<BlockPos, BlockState> blocks) {
    var previous = entries.get(id);
    var carcass =
        new Carcass(
            placement, Map.copyOf(blocks), false, previous != null && previous.retainPlot());
    if (!carcass.equals(entries.put(id, carcass))) setDirty();
  }

  void retainPlot(UUID id) {
    var saved = entries.get(id);
    if (saved != null && !saved.retainPlot()) {
      entries.put(id, new Carcass(saved.placement(), saved.blocks(), saved.recovered(), true));
      setDirty();
    }
  }

  void forget(UUID id) {
    if (entries.remove(id) != null) setDirty();
  }

  private void recover(ServerLevel level) {
    entries.replaceAll(
        (id, carcass) -> {
          if (carcass.recovered() || carcass.retainPlot()) return carcass;
          var placement = carcass.placement();
          if (!carcass.blocks().isEmpty()
              && !WhaleRemains.recover(
                  level,
                  placement.anchor(),
                  WhaleRemains.rotated(carcass.blocks(), placement.rotation()))) return carcass;
          // Retire the optional provider's copy if it is restored after this recovery.
          setDirty();
          return new Carcass(placement, carcass.blocks(), true, false);
        });
  }

  private static WhaleRemainsStorage load(CompoundTag data, HolderLookup.Provider registries) {
    var storage = new WhaleRemainsStorage();
    var list = data.getList("carcasses", Tag.TAG_COMPOUND);
    for (int index = 0; index < list.size(); index++) {
      var tag = list.getCompound(index);
      if (!tag.hasUUID("id")) continue;
      var blocks = new LinkedHashMap<BlockPos, BlockState>();
      var blockTags = tag.getList("blocks", Tag.TAG_COMPOUND);
      for (int blockIndex = 0; blockIndex < blockTags.size(); blockIndex++) {
        var saved = blockTags.getCompound(blockIndex);
        var state =
            NbtUtils.readBlockState(
                registries.lookupOrThrow(Registries.BLOCK), saved.getCompound("state"));
        if (!state.isAir()) blocks.put(BlockPos.of(saved.getLong("offset")), state);
      }
      storage.entries.put(
          tag.getUUID("id"),
          new Carcass(
              readPlacement(tag),
              Map.copyOf(blocks),
              tag.getBoolean("recovered"),
              tag.getBoolean("retainPlot")));
    }
    return storage;
  }

  private static Placement readPlacement(CompoundTag tag) {
    var anchor = BlockPos.of(tag.getLong("anchor"));
    // Legacy snapshots already contain world-oriented positions and states.
    var rotations = Rotation.values();
    int turns = tag.getInt("recovery_rotation");
    var rotation = turns >= 0 && turns < rotations.length ? rotations[turns] : Rotation.NONE;
    Suspension suspension = null;
    var saved = tag.getCompound("suspension");
    if (saved.contains("x", Tag.TAG_DOUBLE)
        && saved.contains("y", Tag.TAG_DOUBLE)
        && saved.contains("z", Tag.TAG_DOUBLE)
        && saved.contains("angle", Tag.TAG_DOUBLE)) {
      var centre = new Vec3(saved.getDouble("x"), saved.getDouble("y"), saved.getDouble("z"));
      double angle = saved.getDouble("angle");
      if (Double.isFinite(centre.x())
          && Double.isFinite(centre.y())
          && Double.isFinite(centre.z())
          && Double.isFinite(angle)) suspension = new Suspension(centre, angle);
    }
    return new Placement(anchor, rotation, suspension);
  }

  @Override
  public CompoundTag save(CompoundTag data, HolderLookup.Provider registries) {
    var list = new ListTag();
    entries.forEach(
        (id, carcass) -> {
          var tag = new CompoundTag();
          tag.putUUID("id", id);
          var placement = carcass.placement();
          tag.putLong("anchor", placement.anchor().asLong());
          tag.putInt("recovery_rotation", placement.rotation().ordinal());
          if (placement.suspension() != null) {
            var suspension = placement.suspension();
            var saved = new CompoundTag();
            saved.putDouble("x", suspension.centre().x());
            saved.putDouble("y", suspension.centre().y());
            saved.putDouble("z", suspension.centre().z());
            saved.putDouble("angle", suspension.angle());
            tag.put("suspension", saved);
          }
          tag.putBoolean("recovered", carcass.recovered());
          tag.putBoolean("retainPlot", carcass.retainPlot());
          var blocks = new ListTag();
          carcass
              .blocks()
              .forEach(
                  (offset, state) -> {
                    var block = new CompoundTag();
                    block.putLong("offset", offset.asLong());
                    block.put("state", NbtUtils.writeBlockState(state));
                    blocks.add(block);
                  });
          tag.put("blocks", blocks);
          list.add(tag);
        });
    data.put("carcasses", list);
    return data;
  }
}
