package io.github.alittlemorecraft.sky_fauna;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;
import org.jetbrains.annotations.Nullable;

public final class SkyWhale extends FlyingMob {
  public static final String VARIANT_TAG = "WhaleVariant";
  public static final String PREVIEW_TAG = "aeroscapes_reimagine.whale_preview";
  private static final String OLD_VARIANT_TAG = "AeroscapesWhaleVariety";
  private static final String DISTANT_TICKS_TAG = "WhaleDistantTicks";
  public static final int DISTANT_GRACE_TICKS = 2400;
  private static final EntityDataAccessor<Integer> FORM =
      SynchedEntityData.defineId(SkyWhale.class, EntityDataSerializers.INT);
  private static final EntityDataAccessor<Boolean> EFFORT =
      SynchedEntityData.defineId(SkyWhale.class, EntityDataSerializers.BOOLEAN);
  private static final int RETREAT_TICKS = 100;
  private static final int PROBE_INTERVAL = 6;
  private static final float TURN_STEP = 12;
  private static final int[] DIVERSION_ANGLES = {25, -25, 55, -55, 100, -100, 160, -160};
  private static final double CRUISE_SPEED = 0.18;
  private static final double RETREAT_SPEED = 0.38;
  private final AerialHitPart[] parts = new AerialHitPart[WhaleAnatomy.HIT_SECTIONS.size()];
  private float routeHeading = Float.NaN;
  private double routeAltitude = Double.NaN;
  private int nextTurn;
  private @Nullable Vec3 escortTarget;
  private @Nullable Vec3 escortVelocity;
  private @Nullable Vec3 retreatOrigin;
  private int retreatUntil;
  private Vec3 flight = Vec3.ZERO;
  private int probeAt;
  private int turnDirection = 1;
  private int distantTicks;
  private float lastEffort = .55F;
  private float swimEffort = .55F;

  public SkyWhale(EntityType<? extends SkyWhale> type, Level level) {
    super(type, level);
    for (int index = 0; index < parts.length; index++) parts[index] = new AerialHitPart(this);
    setId(ENTITY_COUNTER.getAndAdd(parts.length + 1) + 1);
    setNoGravity(true);
  }

  public static AttributeSupplier.Builder createAttributes() {
    return createMobAttributes().add(Attributes.MAX_HEALTH, 120);
  }

  @Override
  protected void defineSynchedData(SynchedEntityData.Builder builder) {
    super.defineSynchedData(builder);
    builder.define(FORM, WhaleVariant.STONE.ordinal());
    builder.define(EFFORT, false);
  }

  public WhaleVariant getVariant() {
    return WhaleVariant.fromIndex(entityData.get(FORM));
  }

  public void setVariant(WhaleVariant form) {
    entityData.set(FORM, form.ordinal());
  }

  public float swimEffort(float partialTick) {
    return Mth.lerp(partialTick, lastEffort, swimEffort);
  }

  public void setEscortTarget(@Nullable Vec3 target) {
    if ((escortTarget == null) != (target == null)) probeAt = tickCount;
    escortTarget = target;
  }

  public void setEscortVelocity(@Nullable Vec3 velocity) {
    escortVelocity = velocity;
    if (velocity != null) escortTarget = null;
    probeAt = tickCount;
  }

  public @Nullable Vec3 escortTarget() {
    return escortTarget;
  }

  public boolean isRetreating() {
    return retreatOrigin != null && tickCount < retreatUntil;
  }

  public boolean countsAsEncounter() {
    return isAlive() && !getTags().contains(PREVIEW_TAG);
  }

  @Override
  public void setId(int id) {
    super.setId(id);
    for (int index = 0; index < parts.length; index++) parts[index].setId(id + 1 + index);
  }

  @Override
  public boolean isMultipartEntity() {
    return true;
  }

  @Override
  public PartEntity<?>[] getParts() {
    return parts;
  }

  @Override
  public void onAddedToLevel() {
    super.onAddedToLevel();
    positionParts();
  }

  @Override
  public void tick() {
    super.tick();
    positionParts();
    lastEffort = swimEffort;
    swimEffort = Mth.approach(swimEffort, entityData.get(EFFORT) ? 1 : .55F, .03F);
  }

  private void positionParts() {
    var targets = WhaleAnatomy.hitBounds(position(), getYRot(), getScale());
    for (int index = 0; index < parts.length; index++) parts[index].place(targets.get(index));
  }

  @Override
  protected void customServerAiStep() {
    if (!(level() instanceof ServerLevel level) || !isAlive()) return;
    if (!Float.isFinite(routeHeading)) routeHeading = getYRot();
    if (!Double.isFinite(routeAltitude)) routeAltitude = getY();
    boolean retreating = isRetreating();
    if (!retreating && escortVelocity != null) {
      steerEscort(level, escortVelocity);
      return;
    }
    Vec3 goal =
        retreating && retreatOrigin != null
            ? position().subtract(retreatOrigin)
            : escortDirection();
    boolean effort = retreating || goal != null && goal.lengthSqr() > 144;
    entityData.set(EFFORT, effort);
    if (goal == null && tickCount >= nextTurn) {
      nextTurn = tickCount + 160 + random.nextInt(140);
      routeHeading += random.nextFloat() * 36 - 18;
    }
    if (tickCount >= probeAt || !canTickAfter(level, flight)) {
      probeAt = tickCount + PROBE_INTERVAL;
      steer(level, goal, effort);
    }
    setDeltaMovement(flight);
  }

  private void steerEscort(ServerLevel level, Vec3 velocity) {
    entityData.set(EFFORT, velocity.lengthSqr() > CRUISE_SPEED * CRUISE_SPEED);
    float heading =
        velocity.horizontalDistanceSqr() > .00001
            ? (float) Math.toDegrees(Math.atan2(-velocity.x, velocity.z))
            : getYRot();
    heading = Mth.approachDegrees(getYRot(), heading, 3F);
    flight = hasCourseClearance(level, heading, velocity, 2) ? velocity : Vec3.ZERO;
    setDeltaMovement(flight);
    if (flight.lengthSqr() > .00001) face(heading);
  }

  private @Nullable Vec3 escortDirection() {
    if (escortTarget == null) return null;
    Vec3 direction = escortTarget.subtract(position());
    return direction.lengthSqr() > 36 ? direction : null;
  }

  private void steer(ServerLevel level, @Nullable Vec3 goal, boolean effort) {
    float wanted =
        goal != null && goal.horizontalDistanceSqr() > 0.01
            ? (float) Math.toDegrees(Math.atan2(-goal.x, goal.z))
            : routeHeading;
    double rise = Mth.clamp((routeAltitude - getY()) * 0.05, -0.07, 0.07);
    if (goal != null) rise = Mth.clamp(goal.y * 0.025, -0.10, 0.10);
    if (tryCourse(level, wanted, rise, effort, false)) return;
    for (int angle : DIVERSION_ANGLES) {
      if (tryCourse(level, getYRot() + angle, rise, effort, true)) {
        if (goal == null) routeHeading = getYRot() + angle * 0.75F;
        return;
      }
    }
    if (tryCourse(level, getYRot(), 0.12, false, true)
        || tryCourse(level, getYRot(), -0.12, false, true)) return;
    flight = Vec3.ZERO;
    if (!tryTurn(level)) {
      turnDirection = -turnDirection;
      tryTurn(level);
    }
  }

  private boolean tryCourse(
      ServerLevel level, float wanted, double rise, boolean effort, boolean diversion) {
    float heading = Mth.approachDegrees(getYRot(), wanted, TURN_STEP);
    Vec3 direction = Vec3.directionFromRotation(0, heading);
    double speed = effort ? RETREAT_SPEED : CRUISE_SPEED;
    Vec3 velocity = direction.scale(speed).add(0, rise, 0);
    if (diversion
        && !hasFlightClearance(
            level, position().add(Vec3.directionFromRotation(0, wanted).scale(3)), wanted))
      return false;
    if (!hasCourseClearance(level, heading, velocity, PROBE_INTERVAL + 2)) return false;
    flight = velocity;
    face(heading);
    return true;
  }

  private boolean tryTurn(ServerLevel level) {
    float heading = getYRot() + TURN_STEP * turnDirection;
    if (!hasCourseClearance(level, heading, Vec3.ZERO, 0)) return false;
    face(heading);
    return true;
  }

  private void face(float heading) {
    setYRot(heading);
    setYBodyRot(heading);
    setYHeadRot(heading);
  }

  private boolean hasCourseClearance(
      ServerLevel level, float heading, Vec3 velocity, int lookAheadTicks) {
    Vec3 sweep = velocity.scale(lookAheadTicks);
    if (!canTickAfter(level, velocity) || !canTickAfter(level, sweep)) return false;
    float halfway = Mth.rotLerp(.5F, getYRot(), heading);
    if (!hasFlightClearance(level, position(), halfway)) return false;
    var sections = WhaleAnatomy.clearance(getVariant(), position(), heading, getScale());
    for (AABB section : sections)
      if (!Whales.clear(level, this, section.expandTowards(sweep))) return false;
    return true;
  }

  private boolean canTickAfter(ServerLevel level, Vec3 step) {
    // A loaded chunk can be visible while its entities are outside simulation distance.
    return level.isPositionEntityTicking(BlockPos.containing(position().add(step)));
  }

  public boolean hasFlightClearance(ServerLevel level, Vec3 position, float heading) {
    return hasFlightClearance(level, position, heading, getVariant());
  }

  public boolean hasFlightClearance(
      ServerLevel level, Vec3 position, float heading, WhaleVariant form) {
    var current = WhaleAnatomy.clearance(form, position, heading, getScale());
    for (AABB section : current) if (!Whales.clear(level, this, section)) return false;
    return true;
  }

  public AABB clearanceBounds() {
    return clearanceBounds(position(), getYRot());
  }

  public AABB clearanceBounds(Vec3 position, float heading) {
    AABB bounds = getBoundingBox().move(position.subtract(this.position()));
    for (AABB section : WhaleAnatomy.clearance(getVariant(), position, heading, getScale()))
      bounds = bounds.minmax(section);
    return bounds;
  }

  @Override
  public AABB getBoundingBoxForCulling() {
    return clearanceBounds();
  }

  @Override
  public boolean shouldRenderAtSqrDistance(double distance) {
    double range = 192 * getViewScale();
    return distance < range * range;
  }

  @Override
  public boolean hurt(DamageSource source, float damage) {
    boolean struck = super.hurt(source, damage);
    if (struck && isAlive() && !level().isClientSide && source.getSourcePosition() != null) {
      retreatOrigin = source.getSourcePosition();
      retreatUntil = tickCount + RETREAT_TICKS;
      probeAt = tickCount;
    }
    return struck;
  }

  @Override
  public void die(DamageSource source) {
    boolean aliveBeforeDeath = !dead;
    super.die(source);
    if (aliveBeforeDeath
        && dead
        && level() instanceof ServerLevel server
        && !getTags().contains(PREVIEW_TAG)) Whales.spawnRemains(server, this);
  }

  @Override
  public void checkDespawn() {
    if (isPersistenceRequired()
        || requiresCustomPersistence()
        || getTags().contains(PREVIEW_TAG)
        || !(level() instanceof ServerLevel server)
        || Whales.despawnRadius(server) < 0) {
      distantTicks = 0;
      return;
    }
    var nearest = level().getNearestPlayer(this, -1);
    if (nearest == null) return;
    double radius = Whales.despawnRadius(server);
    if (distanceToSqr(nearest) <= radius * radius) distantTicks = 0;
    else if (++distantTicks >= DISTANT_GRACE_TICKS) discard();
  }

  @Override
  protected Component getTypeName() {
    return Component.translatable(getType().getDescriptionId() + "." + getVariant().id());
  }

  @Override
  protected SoundEvent getAmbientSound() {
    return Whales.AMBIENT.get();
  }

  @Override
  protected SoundEvent getHurtSound(DamageSource source) {
    return Whales.HURT.get();
  }

  @Override
  protected SoundEvent getDeathSound() {
    return Whales.DEATH.get();
  }

  @Override
  public int getAmbientSoundInterval() {
    return 650;
  }

  @Override
  protected float getSoundVolume() {
    return 6.0F;
  }

  @Override
  public void addAdditionalSaveData(CompoundTag tag) {
    super.addAdditionalSaveData(tag);
    tag.putString(VARIANT_TAG, getVariant().id());
    tag.putInt(DISTANT_TICKS_TAG, distantTicks);
  }

  @Override
  public void readAdditionalSaveData(CompoundTag tag) {
    super.readAdditionalSaveData(tag);
    setVariant(
        WhaleVariant.fromId(
            tag.getString(tag.contains(VARIANT_TAG) ? VARIANT_TAG : OLD_VARIANT_TAG)));
    distantTicks =
        Mth.clamp(
            tag.contains(DISTANT_TICKS_TAG)
                ? tag.getInt(DISTANT_TICKS_TAG)
                : tag.getCompound("NeoForgeData").getInt("aeroscapesWhaleDistantTicks"),
            0,
            DISTANT_GRACE_TICKS);
    getPersistentData().remove("aeroscapesWhaleDistantTicks");
    if (getPersistentData().hasUUID("aeroscapes_reimagine:whale_preview")) {
      addTag(PREVIEW_TAG);
      setSilent(false);
    }
  }
}
