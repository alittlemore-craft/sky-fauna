package io.github.alittlemorecraft.sky_fauna;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

final class WhaleTail {
  private static final Map<Player, Integer> WAKE_READY = new WeakHashMap<>();
  private static final int WINDUP = 24;
  // The nearest packet step to a 15-block rise under normal gravity and air drag.
  static final double LAUNCH_SPEED = 1.693;
  static final double GIANT_SPEED = 5.33255;
  private final SkyWhale whale;
  private int nextFlick;
  private int warnedAt = -1;

  WhaleTail(SkyWhale whale) {
    this.whale = whale;
  }

  void tick(WhaleBack.Frame previous, WhaleBack.Frame frame, Iterable<WhaleBack.Frame> history) {
    if (!(whale.level() instanceof ServerLevel level) || !whale.isAlive() || whale.isNoAi()) return;
    int now = whale.tickCount;
    double stroke = frame.strokeHeight() - previous.strokeHeight();
    boolean falling = stroke < -.015;
    if (falling && now % 3 == 0) {
      for (int side : new int[] {-1, 1}) {
        var puff = frame.flukes(side * 2.5, 0, 1);
        level.sendParticles(ParticleTypes.CLOUD, puff.x, puff.y, puff.z, 3, 1, .1, .6, .035);
      }
    }
    if (warnedAt >= 0 && now - warnedAt > 100) warnedAt = -1;
    boolean flick = warnedAt >= 0 && now - warnedAt >= WINDUP && stroke > .015;
    boolean rider = false;
    int range = WhaleSize.riderRangeSqr(whale.giantTrial());
    for (var player : level.players()) {
      if (!player.isAlive()
          || player.distanceToSqr(whale) > range
          || player.isPassenger()
          || player.isSpectator()
          || player.getAbilities().flying) continue;
      if (!player.onGround()) {
        if (falling && inWake(frame, player.getBoundingBox().getCenter())) lift(player);
        continue;
      }
      if (frame.relative(player.position()).z < 1 || !standingOnTail(player, history)) continue;
      rider = true;
      if (flick) {
        var travel = player.getKnownMovement();
        boolean giant = whale.sizeClass() == WhaleSize.GIANT;
        player.setDeltaMovement(travel.x, giant ? GIANT_SPEED : LAUNCH_SPEED, travel.z);
        // Waiting for hurtMarked would apply gravity before the client gets its first step.
        var launch = new ClientboundSetEntityMotionPacket(player);
        level.getChunkSource().broadcastAndSend(player, launch);
        if (giant) PacketDistributor.sendToPlayer(player, new GiantLaunch());
      }
    }
    if (flick || !rider) warnedAt = -1;
    if (rider && falling && warnedAt < 0 && now >= nextFlick) {
      nextFlick = now + 80;
      if (whale.getRandom().nextInt(3) == 0) warnedAt = now;
    }
    if (warnedAt >= 0 && now % 3 == 0) {
      var center = frame.flukes(0, 1, -4);
      level.sendParticles(ParticleTypes.CRIT, center.x, center.y, center.z, 4, .55, .25, .6, .12);
      for (int side : new int[] {-1, 1}) {
        var point = frame.lobe(side).add(0, 1, 0);
        level.sendParticles(ParticleTypes.CRIT, point.x, point.y, point.z, 4, .45, .25, .45, .12);
      }
    }
  }

  private static boolean standingOnTail(Player player, Iterable<WhaleBack.Frame> history) {
    var feet = new WhaleFooting(player.getBbWidth() * .5, player.getBbHeight(), player.maxUpStep());
    for (var frame : history) {
      int part = feet.support(frame, player.position(), .18);
      if (part >= 0) return frame.tail(part);
    }
    return false;
  }

  static boolean inWake(WhaleBack.Frame frame, Vec3 point) {
    var relative = frame.relative(point).sub(frame.relative(frame.flukes(0, 0, 0)));
    return relative.z >= 1
        && relative.z <= 9
        && Math.abs(relative.x) <= 5
        && relative.y > -2
        && relative.y < 5;
  }

  private static void lift(Player player) {
    if (player.tickCount < WAKE_READY.getOrDefault(player, 0)) return;
    if (player.isFallFlying()) {
      if (!player.getItemBySlot(EquipmentSlot.CHEST).canElytraFly(player)) return;
      var velocity = player.getKnownMovement();
      if (velocity.y >= .65) return;
      player.setDeltaMovement(velocity.x, Math.min(.65, velocity.y + .72), velocity.z);
      player.hurtMarked = true;
    } else if (!Gliders.catchWake(player)) return;
    WAKE_READY.put(player, player.tickCount + 120);
  }

  // Endurance 0.5.0 owns wing tiers, stamina, dive state and synchronization.
  private static final class Gliders {
    private static @Nullable Method catchWake = lookup();

    private static @Nullable Method lookup() {
      if (!ModList.get().isLoaded("endurance")) return null;
      try {
        return Class.forName("io.github.alittlemorecraft.endurance.movement.glider.GliderFlight")
            .getMethod("catchWhaleWake", Player.class);
      } catch (NoSuchMethodException | ClassNotFoundException olderRelease) {
        return null;
      }
    }

    static boolean catchWake(Player player) {
      if (catchWake == null) return false;
      try {
        return Boolean.TRUE.equals(catchWake.invoke(null, player));
      } catch (ReflectiveOperationException failure) {
        LogUtils.getLogger().warn("Disabling whale updrafts for incompatible Endurance", failure);
        catchWake = null;
        return false;
      }
    }
  }
}
