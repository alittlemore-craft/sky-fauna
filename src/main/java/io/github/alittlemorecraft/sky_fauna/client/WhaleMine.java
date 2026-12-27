package io.github.alittlemorecraft.sky_fauna.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.alittlemorecraft.sky_fauna.WhaleProp;
import net.minecraft.client.model.MinecartModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.neoforged.neoforge.client.model.data.ModelData;

final class WhaleMine {
  private static final ResourceLocation TEXTURE =
      ResourceLocation.withDefaultNamespace("textures/entity/minecart.png");
  private final MinecartModel<Minecart> cart;
  private final BlockRenderDispatcher blocks;

  WhaleMine(EntityRendererProvider.Context context) {
    cart = new MinecartModel<>(context.bakeLayer(ModelLayers.MINECART));
    blocks = context.getBlockRenderDispatcher();
  }

  void render(
      WhaleProp prop, PoseStack poses, MultiBufferSource buffers, int light, float plantScale) {
    poses.pushPose();
    poses.translate(prop.base().x, prop.base().y, prop.base().z);
    if (prop.kind() == WhaleProp.Kind.DEAD_BUSH) poses.scale(plantScale, plantScale, plantScale);
    if (prop.kind() == WhaleProp.Kind.MINECART) {
      // Flat rail height plus MinecartRenderer's model offset.
      poses.translate(0, 7.0 / 16, 0);
      poses.scale(-1, -1, 1);
      cart.renderToBuffer(
          poses, buffers.getBuffer(cart.renderType(TEXTURE)), light, OverlayTexture.NO_OVERLAY);
    } else {
      poses.translate(-.5, 0, -.5);
      var state =
          prop.kind() == WhaleProp.Kind.RAIL
              ? Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, RailShape.EAST_WEST)
              : Blocks.DEAD_BUSH.defaultBlockState();
      blocks.renderSingleBlock(
          state, poses, buffers, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
    }
    poses.popPose();
  }
}
