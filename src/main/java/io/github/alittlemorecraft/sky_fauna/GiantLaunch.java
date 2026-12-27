package io.github.alittlemorecraft.sky_fauna;

import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Vanilla motion packets clip velocity to 3.9 blocks/tick. Only the rider simulates the toss.
record GiantLaunch() implements CustomPacketPayload {
  private static final Type<GiantLaunch> TYPE =
      new Type<>(ResourceLocation.fromNamespaceAndPath(SkyFaunaMod.ID, "giant_launch"));

  static void register(RegisterPayloadHandlersEvent event) {
    event
        .registrar("1")
        .playToClient(
            TYPE,
            StreamCodec.unit(new GiantLaunch()),
            (message, context) -> {
              var player = context.player();
              var motion = player.getDeltaMovement();
              player.setDeltaMovement(motion.x, WhaleTail.GIANT_SPEED, motion.z);
            });
  }

  @Override
  public Type<GiantLaunch> type() {
    return TYPE;
  }
}
