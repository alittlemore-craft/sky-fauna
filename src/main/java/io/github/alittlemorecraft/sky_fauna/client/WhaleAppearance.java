package io.github.alittlemorecraft.sky_fauna.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import io.github.alittlemorecraft.sky_fauna.WhaleVariant;
import io.github.alittlemorecraft.sky_fauna.client.WhaleTextureComposer.Pixels;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.FastColor;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

@EventBusSubscriber(modid = "sky_fauna", value = Dist.CLIENT)
public final class WhaleAppearance
    extends SimplePreparableReloadListener<Map<WhaleVariant, WhaleAppearance.Prepared>> {
  private static final Map<String, String> VANILLA_EQUIVALENTS =
      Map.ofEntries(
          Map.entry("natures_spirit:block/white_chalk", "calcite"),
          Map.entry("betterend:block/aurora_crystal", "amethyst_block"),
          Map.entry("betterend:block/crystal_moss_side", "moss_block"),
          Map.entry("betterend:block/crystal_moss_top", "moss_block"),
          Map.entry("betterend:block/end_moss_top", "moss_block"),
          Map.entry("betterend:block/flavolite", "end_stone"),
          Map.entry("betterend:block/violecite", "purple_terracotta"),
          Map.entry("betterend:block/mossy_glowshroom_cap", "warped_wart_block"),
          Map.entry("betterend:block/mossy_glowshroom_cap_transition", "warped_wart_block"),
          Map.entry("betterend:block/mossy_glowshroom_hymenophore_1", "shroomlight"),
          Map.entry("betterend:block/mossy_glowshroom_log_side", "warped_stem"),
          Map.entry("betterend:block/mossy_glowshroom_log_top", "warped_stem_top"));
  private static volatile Map<WhaleVariant, Artwork> artwork = Map.of();

  @SubscribeEvent
  public static void register(RegisterClientReloadListenersEvent event) {
    event.registerReloadListener(new WhaleAppearance());
  }

  static Artwork get(WhaleVariant variant) {
    return artwork.get(variant);
  }

  @Override
  protected Map<WhaleVariant, Prepared> prepare(
      ResourceManager resources, ProfilerFiller profiler) {
    try {
      var layouts = readJson(resources, id("whales/material_layout.json"));
      var materials = new HashMap<String, Pixels>();
      var swimming = new HashMap<String, WhaleSwim>();
      var prepared = new EnumMap<WhaleVariant, Prepared>(WhaleVariant.class);
      for (var variant : WhaleVariant.values()) {
        var layout = layouts.getAsJsonObject(variant.id());
        for (var texture : WhaleTextureComposer.requiredTextureIds(layout)) {
          if (!materials.containsKey(texture))
            materials.put(texture, readPixels(resources, texture));
        }
        String family =
            switch (variant) {
              case CLOUD, SNOW -> "cloud";
              case MOSS, ROOTED, FUNGAL, REEF, END_FUNGAL -> "reef";
              default -> "mineral";
            };
        if (!swimming.containsKey(family))
          swimming.put(
              family,
              WhaleSwim.read(
                  readJson(resources, id("animations/whales/" + family + ".animation.json"))));
        var geometry = readJson(resources, id("geo/whales/" + variant.id() + ".geo.json"));
        var pixels = WhaleTextureComposer.compose(variant.id(), geometry, layout, materials);
        prepared.put(variant, new Prepared(WhaleMesh.bake(geometry), swimming.get(family), pixels));
      }
      return Map.copyOf(prepared);
    } catch (IOException failure) {
      throw new UncheckedIOException("Cannot load ecological whale artwork", failure);
    }
  }

  @Override
  protected void apply(
      Map<WhaleVariant, Prepared> prepared, ResourceManager resources, ProfilerFiller profiler) {
    var textures = Minecraft.getInstance().getTextureManager();
    var result = new EnumMap<WhaleVariant, Artwork>(WhaleVariant.class);
    var replacements = new EnumMap<WhaleVariant, DynamicTexture>(WhaleVariant.class);
    try {
      for (var entry : prepared.entrySet()) {
        var variant = entry.getKey();
        var value = entry.getValue();
        var texture = id("textures/entity/whales/" + variant.id() + ".png");
        replacements.put(variant, bakeTexture(value.pixels()));
        result.put(variant, new Artwork(value.mesh(), value.swim(), texture));
      }
    } catch (RuntimeException failure) {
      replacements.values().forEach(DynamicTexture::close);
      throw failure;
    }
    replacements.forEach(
        (variant, replacement) -> textures.register(result.get(variant).texture(), replacement));
    artwork = Map.copyOf(result);
  }

  private static DynamicTexture bakeTexture(Pixels pixels) {
    NativeImage image = new NativeImage(pixels.width(), pixels.height(), false);
    try {
      for (int y = 0; y < pixels.height(); y++) {
        for (int x = 0; x < pixels.width(); x++) {
          int color = pixels.get(x, y);
          image.setPixelRGBA(
              x,
              y,
              FastColor.ABGR32.color(
                  color >>> 24, color & 255, (color >>> 8) & 255, (color >>> 16) & 255));
        }
      }
      return new DynamicTexture(image);
    } catch (RuntimeException failure) {
      image.close();
      throw failure;
    }
  }

  private static ResourceLocation id(String path) {
    return ResourceLocation.fromNamespaceAndPath("sky_fauna", path);
  }

  private static JsonObject readJson(ResourceManager resources, ResourceLocation id)
      throws IOException {
    try (var reader = new InputStreamReader(resources.open(id), StandardCharsets.UTF_8)) {
      return JsonParser.parseReader(reader).getAsJsonObject();
    }
  }

  private static Pixels readPixels(ResourceManager resources, String material) throws IOException {
    var location = ResourceLocation.parse(material);
    var texture = location.withPath("textures/" + location.getPath() + ".png");
    var fallback = VANILLA_EQUIVALENTS.get(material);
    if (fallback != null && resources.getResource(texture).isEmpty())
      texture = ResourceLocation.withDefaultNamespace("textures/block/" + fallback + ".png");
    try (var input = resources.open(texture);
        NativeImage image = NativeImage.read(input)) {
      int[] pixels = new int[Math.multiplyExact(image.getWidth(), image.getHeight())];
      for (int y = 0; y < image.getHeight(); y++) {
        for (int x = 0; x < image.getWidth(); x++) {
          int color = image.getPixelRGBA(x, y);
          pixels[y * image.getWidth() + x] =
              (FastColor.ABGR32.alpha(color) << 24)
                  | (FastColor.ABGR32.red(color) << 16)
                  | (FastColor.ABGR32.green(color) << 8)
                  | FastColor.ABGR32.blue(color);
        }
      }
      return new Pixels(image.getWidth(), image.getHeight(), pixels);
    }
  }

  record Artwork(WhaleMesh.Bone mesh, WhaleSwim swim, ResourceLocation texture) {}

  record Prepared(WhaleMesh.Bone mesh, WhaleSwim swim, Pixels pixels) {}
}
