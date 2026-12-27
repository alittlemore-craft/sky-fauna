package io.github.alittlemorecraft.sky_fauna.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.alittlemorecraft.sky_fauna.SkyWhale;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

public final class WhaleRenderer extends EntityRenderer<SkyWhale> {
  private final WhaleMine mine;

  public WhaleRenderer(EntityRendererProvider.Context context) {
    super(context);
    shadowRadius = 3;
    mine = new WhaleMine(context);
  }

  @Override
  public ResourceLocation getTextureLocation(SkyWhale whale) {
    var artwork = WhaleAppearance.get(whale);
    return artwork == null ? MissingTextureAtlasSprite.getLocation() : artwork.texture();
  }

  @Override
  public boolean shouldRender(SkyWhale whale, Frustum frustum, double x, double y, double z) {
    // The carcass appears on the lethal tick, before the living entity finishes its death timer.
    return !whale.isDeadOrDying() && super.shouldRender(whale, frustum, x, y, z);
  }

  @Override
  public void render(
      SkyWhale whale,
      float yaw,
      float tick,
      PoseStack poses,
      MultiBufferSource buffers,
      int light) {
    var artwork = WhaleAppearance.get(whale);
    if (artwork != null) {
      var vertices = buffers.getBuffer(RenderType.entityCutoutNoCull(artwork.texture()));
      var motion = whale.position().subtract(whale.xo, whale.yo, whale.zo);
      double turn = Mth.wrapDegrees(whale.getYRot() - whale.yRotO);
      double age = (whale.level().getGameTime() + whale.getId() * 37L + (double) tick) / 20;
      var frame =
          artwork
              .swim()
              .frame(
                  age,
                  motion.horizontalDistance(),
                  motion.y,
                  turn,
                  whale.songProgress(tick),
                  whale.breathProgress(tick));
      int overlay = OverlayTexture.pack(OverlayTexture.u(0), OverlayTexture.v(whale.hurtTime > 0));
      poses.pushPose();
      poses.mulPose(Axis.YP.rotationDegrees(180 - yaw));
      float size = whale.getScale();
      poses.scale(size, size, size);
      var sizeClass = whale.sizeClass();
      var mesh = artwork.mesh().get(sizeClass);
      mesh.render(poses, vertices, artwork.swim(), frame, light, overlay);
      if (whale.giantTrial()) {
        var water = buffers.getBuffer(RenderType.entityTranslucent(artwork.texture()));
        mesh.renderWater(poses, water, artwork.swim(), frame, light, overlay);
      }
      mesh.renderMine(
          poses,
          buffers,
          artwork.swim(),
          frame,
          mine,
          light,
          1 / (whale.giantTrial() ? size : sizeClass.factor()));
      poses.popPose();
    }
    super.render(whale, yaw, tick, poses, buffers, light);
  }
}
