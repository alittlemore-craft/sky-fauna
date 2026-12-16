package io.github.alittlemorecraft.sky_fauna;

import java.util.ArrayDeque;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingEvent;

public final class WhaleWalking {
  private final SkyWhale whale;
  // Movement packets refer to the interpolated client pose, a few ticks behind the server.
  private final ArrayDeque<WhaleBack.Frame> frames = new ArrayDeque<>();

  WhaleWalking(SkyWhale whale) {
    this.whale = whale;
  }

  private WhaleBack.Frame sample() {
    var delta = whale.position().subtract(whale.xo, whale.yo, whale.zo);
    double time = (whale.level().getGameTime() + whale.getId() * 37L) / 20.0;
    return WhaleBack.of(whale.getVariant())
        .frame(
            whale.position(),
            whale.getYRot(),
            whale.getScale(),
            time,
            delta,
            Mth.wrapDegrees(whale.getYRot() - whale.yRotO));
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

  private static List<SkyWhale> nearby(Player player, Vec3 delta) {
    return player
        .level()
        .getEntitiesOfClass(
            SkyWhale.class,
            player.getBoundingBox().expandTowards(delta).inflate(20, 20, 20),
            SkyWhale::isAlive);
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
      if (!footing(player).supported(whale.walking.current(), player.position(), .003)) continue;
      var drift = whale.position().subtract(whale.xo, whale.yo, whale.zo);
      if (drift.horizontalDistanceSqr() <= 1)
        player.addDeltaMovement(new Vec3(drift.x, 0, drift.z));
      return;
    }
  }

  public static boolean hasSupport(Player player) {
    if (!eligible(player)) return false;
    for (var whale : nearby(player, Vec3.ZERO)) {
      for (var frame : whale.walking.frames) {
        if (footing(player).supported(frame, player.position(), .18)) return true;
      }
    }
    return false;
  }

  void tick() {
    if (!whale.isAlive()) {
      frames.clear();
      return;
    }
    var previous = frames.peekFirst();
    WhaleBack.Frame current = null;
    for (var player : whale.level().players()) {
      if (player.distanceToSqr(whale) > 32 * 32 || !eligible(player)) continue;
      if (current == null) current = sample();
      if (previous == null
          || previous.back() != current.back()
          || !simulatesMovement(player)
          || (!player.onGround() && player.getDeltaMovement().y > 0)) continue;
      var delta = footing(player).carry(previous, current, player.position(), player.onGround());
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
    if (current == null || whale.level().isClientSide) frames.clear();
    if (current != null) frames.addFirst(current);
    if (frames.size() > 10) frames.removeLast();
  }

  private WhaleBack.Frame current() {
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
      if (!player.level().isClientSide && movement.y < 0 && hasSupport(player))
        return new Vec3(movement.x, 0, movement.z);
      return movement;
    }
    for (var whale : nearby(player, movement)) {
      var frame = whale.walking.current();
      var result = footing(player).move(frame, player.position(), movement);
      if (result != movement) {
        if (result.y != movement.y
            && !player.level().noCollision(player, player.getBoundingBox().move(result)))
          return movement;
        return result;
      }
    }
    return movement;
  }
}
