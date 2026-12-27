package io.github.alittlemorecraft.sky_fauna;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingEvent;

public final class WhaleWalking {
  private final SkyWhale whale;
  private WhaleBack trial;
  private long trialSeed;
  // Movement packets refer to the interpolated client pose, a few ticks behind the server.
  private final ArrayDeque<WhaleBack.Frame> frames = new ArrayDeque<>();
  private final Map<Integer, Jump> jumps = new HashMap<>();

  private record Jump(int part, int expires) {}

  private record Stride(int tick, int part, Vec3 local) {}

  private final Map<Integer, ArrayDeque<Stride>> strides = new HashMap<>();

  WhaleWalking(SkyWhale whale) {
    this.whale = whale;
  }

  WhaleBack back() {
    if (!whale.giantTrial()) return WhaleBack.of(whale.getVariant(), whale.sizeClass());
    long seed = whale.appearanceSeed();
    if (trial == null || seed != trialSeed) {
      trial = WhaleBack.trial(whale.getVariant(), seed);
      trialSeed = seed;
    }
    return trial;
  }

  private WhaleBack.Frame sample() {
    return sample(whale.position(), whale.getYRot(), 0);
  }

  WhaleBack.Frame render(float partialTick) {
    return sample(
        whale.getPosition(partialTick),
        Mth.rotLerp(partialTick, whale.yRotO, whale.getYRot()),
        partialTick);
  }

  private WhaleBack.Frame sample(Vec3 position, float yaw, float partialTick) {
    var delta = whale.position().subtract(whale.xo, whale.yo, whale.zo);
    double time = (whale.level().getGameTime() + whale.getId() * 37L + (double) partialTick) / 20.0;
    return back()
        .frame(
            position,
            yaw,
            whale.getScale(),
            time,
            delta,
            Mth.wrapDegrees(whale.getYRot() - whale.yRotO),
            whale.songProgress(partialTick),
            whale.breathProgress(partialTick));
  }

  private static boolean eligible(Player player) {
    return player.isAlive()
        && !player.noPhysics
        && !player.isSpectator()
        && !player.isPassenger()
        && !player.getAbilities().flying
        && !player.isSleeping();
  }

  // Remote players already send their absolute position, including movement of the support.
  private static boolean simulatesMovement(Player player) {
    return player.level().isClientSide
        ? player.isLocalPlayer()
        : !(player instanceof ServerPlayer) || player instanceof FakePlayer;
  }

  static List<SkyWhale> nearby(Player player, Vec3 delta) {
    return WhaleSurfaces.nearby(player.level(), player.getBoundingBox().expandTowards(delta));
  }

  private static WhaleFooting footing(Player player) {
    return new WhaleFooting(player.getBbWidth() * .5, player.getBbHeight(), player.maxUpStep());
  }

  static void jump(LivingEvent.LivingJumpEvent event) {
    if (!(event.getEntity() instanceof Player player)
        || !player.onGround()
        || !eligible(player)
        || !simulatesMovement(player)) return;
    for (var whale : nearby(player, Vec3.ZERO)) {
      int part = footing(player).support(whale.walking.current(), player.position(), .003);
      if (part < 0) continue;
      whale.walking.jumps.put(player.getId(), new Jump(part, whale.tickCount + 20));
      return;
    }
  }

  public static boolean crossesHull(ServerPlayer player, AABB before, Vec3 target) {
    if (!eligible(player)) return false;
    var start = before.getBottomCenter();
    if (start.distanceToSqr(target) < 1e-10) return false;
    var bounds = before.expandTowards(target.subtract(start));
    for (var whale : WhaleSurfaces.nearby(player.level(), bounds)) {
      if (footing(player).blocksPacket(whale.walking.frames, start, target)) return true;
    }
    return false;
  }

  public static double waterDepth(Player player, Vec3 point) {
    if (player.isPassenger() || player.isSpectator()) return 0;
    for (var whale : nearby(player, Vec3.ZERO)) {
      if (!whale.giantTrial()) continue;
      double depth = whale.walking.current().waterDepth(point);
      if (depth > 0) return depth;
    }
    return 0;
  }

  public static double immersion(Player player) {
    if (player.isPassenger() || player.isSpectator()) return 0;
    double depth = 0;
    for (var whale : nearby(player, Vec3.ZERO)) {
      if (!whale.giantTrial()) continue;
      depth =
          Math.max(depth, footing(player).immersion(whale.walking.current(), player.position()));
    }
    return depth;
  }

  public static boolean submergedCamera(Player player, Vec3 point, float partialTick) {
    if (player.isPassenger() || player.isSpectator()) return false;
    for (var whale : nearby(player, Vec3.ZERO))
      if (whale.giantTrial() && whale.walking.render(partialTick).waterDepth(point) > 0)
        return true;
    return false;
  }

  public static boolean freeToSurface(Player player, Vec3 offset) {
    if (!eligible(player)) return true;
    for (var whale : nearby(player, offset)) {
      if (!whale.giantTrial()) continue;
      var frame = whale.walking.current();
      var swimmer = footing(player);
      if (swimmer.immersion(frame, player.position()) > 0
          && !swimmer.freeToSurface(frame, player.position().add(offset))) return false;
    }
    return true;
  }

  public static boolean hasSupport(Player player) {
    if (!eligible(player)) return false;
    for (var whale : nearby(player, Vec3.ZERO)) {
      for (var frame : whale.walking.frames)
        if (footing(player).supported(frame, player.position(), .18)) return true;
    }
    return false;
  }

  void tick() {
    if (!jumps.isEmpty()) jumps.values().removeIf(jump -> jump.expires() < whale.tickCount);
    if (!whale.isAlive()) {
      frames.clear();
      jumps.clear();
      return;
    }
    var previous = frames.peekFirst();
    WhaleBack.Frame current = null;
    int range = WhaleSize.riderRangeSqr(whale.giantTrial());
    for (var player : whale.level().players()) {
      if (player.distanceToSqr(whale) > range
          || (!eligible(player) && !whale.level().isClientSide)) {
        jumps.remove(player.getId());
        continue;
      }
      if (current == null) current = sample();
      if (previous == null
          || previous.back() != current.back()
          || !simulatesMovement(player)
          || !eligible(player)) {
        jumps.remove(player.getId());
        continue;
      }
      var delta = displacement(player, previous, current);
      if (delta.lengthSqr() < 1e-14 || delta.lengthSqr() > 36) continue;
      var box = player.getBoundingBox();
      var level = player.level();
      var allowed =
          Entity.collideBoundingBox(
              player,
              delta,
              box,
              level,
              level.getEntityCollisions(player, box.expandTowards(delta)));
      player.setPos(player.position().add(allowed));
    }
    if (current == null) frames.clear();
    if (!strides.isEmpty())
      strides
          .values()
          .removeIf(history -> history.isEmpty() || history.getLast().tick() + 6 < whale.tickCount);
    if (current != null) frames.addFirst(current);
    if (frames.size() > 10) frames.removeLast();
    if (current != null
        && previous != null
        && current.back() == previous.back()
        && !whale.level().isClientSide) whale.tail.tick(previous, current, frames);
  }

  private Vec3 displacement(Player player, WhaleBack.Frame previous, WhaleBack.Frame current) {
    var jump = jumps.get(player.getId());
    var footing = footing(player);
    if (jump != null) {
      if (!player.onGround()
          && !player.isFallFlying()
          && !player.isInWater()
          && !player.onClimbable()) {
        var shift = footing.jumpMotion(previous, current, jump.part(), player.position());
        if (shift != null) return shift;
        var drift = whale.position().subtract(whale.xo, whale.yo, whale.zo);
        if (drift.horizontalDistanceSqr() <= 1)
          player.addDeltaMovement(new Vec3(drift.x, 0, drift.z));
      }
      jumps.remove(player.getId());
    }
    return footing.carry(previous, current, player.position(), player.onGround());
  }

  // The remote player's packets can still put them on an earlier step of the whale.
  private int support(Player player) {
    var footing = footing(player);
    for (var frame : frames) {
      if (frame.back() != frames.getFirst().back()) break;
      int part = footing.support(frame, player.position(), .25);
      if (part >= 0 || player.isLocalPlayer()) return part;
    }
    return -1;
  }

  // Keep the observer's model on the interpolated surface without moving the network hitbox.
  public static double renderLift(Player player, float partialTick) {
    if (player.isLocalPlayer()
        || !player.onGround()
        || !player.isAlive()
        || player.isSpectator()
        || player.isPassenger()
        || player.isSleeping()
        || player.getAbilities().flying) return 0;
    for (var whale : nearby(player, Vec3.ZERO)) {
      if (whale.walking.support(player) < 0) continue;
      var feet =
          new Vec3(player.xOld, player.yOld, player.zOld).lerp(player.position(), partialTick);
      return footing(player).renderLift(whale.walking.render(partialTick), feet);
    }
    return 0;
  }

  public static float stride(Player player, float vanilla) {
    if (!player.onGround() || player.isPassenger() || player.isSpectator()) return vanilla;
    for (var whale : nearby(player, Vec3.ZERO)) {
      var history = whale.walking.frames;
      if (history.size() < 2) continue;
      var current = history.getFirst();
      int part = whale.walking.support(player);
      if (part < 0) continue;
      // Remote players interpolate absolute positions. The local travel step already
      // excludes carry when the whale tick ran before the player's old position was set.
      float stride =
          player.isLocalPlayer()
              ? (player.xxa == 0 && player.zza == 0 ? 0 : vanilla)
              : whale.walking.remoteStride(player, current, part);
      if (stride == 0 && player.walkAnimation.speed() < .02F) player.walkAnimation.setSpeed(0);
      return stride;
    }
    return vanilla;
  }

  // The whale and rider interpolate separate packet streams. Measure travel over several
  // frames so one late update cannot turn a planted foot into an apparent step.
  private float remoteStride(Player player, WhaleBack.Frame frame, int part) {
    var samples = strides.computeIfAbsent(player.getId(), id -> new ArrayDeque<>());
    int now = whale.tickCount;
    if (!samples.isEmpty()
        && (samples.getLast().part() != part || samples.getLast().tick() < now - 1))
      samples.clear();
    if (!samples.isEmpty() && samples.getLast().tick() == now) samples.removeLast();
    samples.addLast(new Stride(now, part, frame.local(part, player.position())));
    while (samples.size() > 5) samples.removeFirst();
    var start = samples.getFirst();
    if (now - start.tick() < 3) return 0;
    var travel = player.position().subtract(frame.world(part, start.local())).horizontalDistance();
    return travel <= .18 ? 0 : (float) (travel / (now - start.tick()));
  }

  void reset() {
    trial = null;
    frames.clear();
    jumps.clear();
    strides.clear();
  }

  WhaleBack.Frame current() {
    if (frames.isEmpty()) frames.addFirst(sample());
    return frames.getFirst();
  }

  public static boolean obstructsPose(Player player, Pose pose) {
    if (!eligible(player) || !simulatesMovement(player)) return false;
    var size = player.getDimensions(pose);
    if (size.height() <= player.getBbHeight()) return false;
    for (var whale : nearby(player, Vec3.ZERO)) {
      var frame = whale.walking.current();
      if (footing(player).supported(frame, player.position(), .003)
          && frame.contact(player.position(), size.width() * .5, size.height(), .003).ceiling
              < -.003) return true;
    }
    return false;
  }

  public static boolean edgeSupported(Player player, double dx, double dz, float step) {
    if (!eligible(player)) return false;
    if (!simulatesMovement(player)) return hasSupport(player);
    var target = player.position().add(dx, 0, dz);
    for (var whale : nearby(player, Vec3.ZERO)) {
      var frame = whale.walking.current();
      if (footing(player).supported(frame, target, step)) return true;
    }
    return false;
  }

  public static Vec3 collide(Player player, Vec3 movement) {
    if (!eligible(player) || movement.lengthSqr() == 0) return movement;
    if (!simulatesMovement(player)) {
      // ServerPlayer.doTick applies gravity between packets. Preserve verified footing
      // without adding another horizontal displacement to the reported position.
      if (!player.level().isClientSide
          && movement.y < 0
          && !player.isInWater()
          && hasSupport(player)) return new Vec3(movement.x, 0, movement.z);
      return movement;
    }
    var result = movement;
    for (var whale : nearby(player, movement)) {
      var frame = whale.walking.current();
      result = footing(player).move(frame, player.position(), result);
    }
    if (result != movement
        && !player.level().noCollision(player, player.getBoundingBox().move(result))) {
      return Vec3.ZERO;
    }
    return result;
  }
}
