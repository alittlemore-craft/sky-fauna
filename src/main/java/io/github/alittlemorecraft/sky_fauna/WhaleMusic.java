package io.github.alittlemorecraft.sky_fauna;

import java.util.Comparator;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.VanillaGameEvent;

final class WhaleMusic {
  private static final int RANGE = 48;
  private static final int PHRASE_TICKS = 40;
  private static final Map<ServerPlayer, Phrase> PHRASES = new WeakHashMap<>();

  private WhaleMusic() {}

  static void hear(VanillaGameEvent event) {
    var sound = event.getVanillaEvent();
    if (sound.value() != GameEvent.INSTRUMENT_PLAY.value()
        && sound.value() != GameEvent.NOTE_BLOCK_PLAY.value()) return;
    if (!(event.getLevel() instanceof ServerLevel level)
        || !(event.getCause() instanceof ServerPlayer player)
        || !player.isAlive()
        || player.isSpectator()) return;
    Vec3 source = event.getEventPosition();
    long now = level.getGameTime();
    int delay;
    if (sound.value() == GameEvent.INSTRUMENT_PLAY.value()) {
      if (!player.getUseItem().is(Items.GOAT_HORN)) return;
      PHRASES.remove(player);
      delay = player.getUseItem().getUseDuration(player) + 10;
    } else {
      var state = level.getBlockState(BlockPos.containing(source));
      if (!state.is(Blocks.NOTE_BLOCK) || !state.getValue(NoteBlock.INSTRUMENT).isTunable()) return;
      Phrase first = PHRASES.get(player);
      if (first == null
          || first.dimension() != level.dimension()
          || now - first.start() > PHRASE_TICKS
          || source.distanceToSqr(first.origin()) > 100) {
        PHRASES.put(player, new Phrase(level.dimension(), now, now, source));
        return;
      }
      if (now <= first.last()) return;
      if (first.start() == first.last()) {
        PHRASES.put(player, new Phrase(level.dimension(), first.start(), now, first.origin()));
        return;
      }
      PHRASES.remove(player);
      delay = 25;
    }
    if (SableFauna.available()) source = SableFauna.worldPosition(level, source);
    Vec3 origin = source;
    var nearby =
        level.getEntitiesOfClass(
            SkyWhale.class,
            new AABB(origin, origin).inflate(RANGE),
            whale -> whale.countsAsEncounter() && whale.distanceToSqr(origin) <= RANGE * RANGE);
    if (nearby.stream().anyMatch(whale -> whale.busySinging(now))) return;
    nearby.stream()
        .filter(whale -> whale.canAnswer(now))
        .min(Comparator.comparingDouble(whale -> whale.distanceToSqr(origin)))
        .ifPresent(whale -> whale.listen(player, now + delay));
  }

  private record Phrase(ResourceKey<Level> dimension, long start, long last, Vec3 origin) {}
}
