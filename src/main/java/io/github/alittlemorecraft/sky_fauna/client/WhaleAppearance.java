package io.github.alittlemorecraft.sky_fauna.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import io.github.alittlemorecraft.sky_fauna.SkyWhale;
import io.github.alittlemorecraft.sky_fauna.WhaleBody;
import io.github.alittlemorecraft.sky_fauna.WhaleSize;
import io.github.alittlemorecraft.sky_fauna.WhaleSwim;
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
import net.minecraft.client.renderer.texture.MipmapGenerator;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.FastColor;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

@EventBusSubscriber(modid = "sky_fauna", value = Dist.CLIENT)
public final class WhaleAppearance
    extends SimplePreparableReloadListener<Map<WhaleAppearance.Form, WhaleAppearance.Prepared>> {
  record Form(WhaleVariant variant, long seed) {
    ResourceLocation texture() {
      String suffix = seed == 0 ? "" : "_trial_" + seed;
      return id("textures/entity/whales/" + variant.id() + suffix + ".png");
    }
  }

  private static volatile Map<Form, Artwork> artwork = Map.of();

  @SubscribeEvent
  public static void register(RegisterClientReloadListenersEvent event) {
    event.registerReloadListener(new WhaleAppearance());
  }

  static Artwork get(SkyWhale whale) {
    return artwork.get(
        new Form(whale.getVariant(), whale.giantTrial() ? whale.appearanceSeed() : 0));
  }

  @Override
  protected Map<Form, Prepared> prepare(ResourceManager resources, ProfilerFiller profiler) {
    try {
      var layouts = readJson(resources, id("whales/material_layout.json"));
      for (var form : WhaleVariant.values()) {
        if (!form.providerInstalled()) layouts.remove(form.id());
      }
      var vanilla = Minecraft.getInstance().getVanillaPackResources().asProvider();
      var materials =
          WhaleTextureComposer.loadMaterials(
              layouts, id -> readPixels(resources, id), id -> readPixels(vanilla, id));
      var swimming = new HashMap<String, WhaleSwim>();
      var prepared = new HashMap<Form, Prepared>();
      for (var variant : WhaleVariant.values()) {
        if (!variant.providerInstalled()) continue;
        var layout = layouts.getAsJsonObject(variant.id());
        String family = variant.swimClip();
        if (!swimming.containsKey(family))
          swimming.put(
              family,
              WhaleSwim.read(
                  readJson(resources, id("animations/whales/" + family + ".animation.json"))));
        var geometry = readJson(resources, id("geo/whales/" + variant.id() + ".geo.json"));
        var pixels = WhaleTextureComposer.compose(variant.id(), geometry, layout, materials);
        var meshes = new EnumMap<WhaleSize, WhaleMesh.Bone>(WhaleSize.class);
        for (var size : WhaleSize.values()) {
          var model = WhaleBody.shape(geometry, layout, size);
          WhaleTextureComposer.trees(model, pixels, materials, size);
          meshes.put(size, WhaleMesh.bake(model));
        }
        var swim = swimming.get(family);
        prepared.put(new Form(variant, 0), new Prepared(meshes, swim, pixels));
        // Preview individuals have a finite set of shapes. Bake them during resource reload
        // so the first frame of a passing whale never generates terrain or packs its atlas.
        if (variant == WhaleVariant.STONE || variant == WhaleVariant.CHERRY) {
          for (long seed : WhaleSize.TRIAL_SEEDS) {
            var trial = WhaleBody.shape(geometry, layout, WhaleSize.GIANT, seed);
            var atlas = WhaleTextureComposer.compose(variant.id(), geometry, layout, materials);
            WhaleTextureComposer.trees(trial, atlas, materials, WhaleSize.GIANT);
            var mesh = Map.of(WhaleSize.GIANT, WhaleMesh.bake(trial));
            prepared.put(new Form(variant, seed), new Prepared(mesh, swim.forTrial(), atlas));
          }
        }
      }
      return Map.copyOf(prepared);
    } catch (IOException failure) {
      throw new UncheckedIOException("Cannot load ecological whale artwork", failure);
    }
  }

  @Override
  protected void apply(
      Map<Form, Prepared> prepared, ResourceManager resources, ProfilerFiller profiler) {
    var textures = Minecraft.getInstance().getTextureManager();
    var result = new HashMap<Form, Artwork>();
    var replacements = new HashMap<ResourceLocation, DynamicTexture>();
    try {
      for (var entry : prepared.entrySet()) {
        var form = entry.getKey();
        var value = entry.getValue();
        var texture = form.texture();
        replacements.put(texture, bakeTexture(value.pixels(), form.seed() != 0));
        result.put(form, new Artwork(value.mesh(), value.swim(), texture));
      }
    } catch (RuntimeException failure) {
      replacements.values().forEach(DynamicTexture::close);
      throw failure;
    }
    replacements.forEach(textures::register);
    for (var old : artwork.values()) {
      if (!replacements.containsKey(old.texture())) textures.release(old.texture());
    }
    artwork = Map.copyOf(result);
  }

  private static DynamicTexture bakeTexture(Pixels pixels, boolean habitat) {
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
      int levels = habitat ? Math.min(4, Minecraft.getInstance().options.mipmapLevels().get()) : 0;
      if (levels == 0) return new DynamicTexture(image);
      // Entity render types reset filtering on every bind. Keep the same
      // minification as terrain while retaining sharp pixels at arm's length.
      var texture =
          new DynamicTexture(image) {
            @Override
            public void setFilter(boolean blur, boolean mipmap) {
              super.setFilter(false, true);
            }
          };
      var chain = MipmapGenerator.generateMipLevels(new NativeImage[] {image}, levels);
      try {
        TextureUtil.prepareImage(texture.getId(), levels, image.getWidth(), image.getHeight());
        for (int i = 0; i < chain.length; i++) chain[i].upload(i, 0, 0, false);
        texture.setFilter(false, true);
      } catch (RuntimeException failure) {
        texture.releaseId();
        throw failure;
      } finally {
        for (int i = 1; i < chain.length; i++) chain[i].close();
      }
      return texture;
    } catch (RuntimeException failure) {
      image.close();
      throw failure;
    }
  }

  private static ResourceLocation id(String path) {
    return ResourceLocation.fromNamespaceAndPath("sky_fauna", path);
  }

  private static JsonObject readJson(ResourceProvider resources, ResourceLocation id)
      throws IOException {
    try (var reader = new InputStreamReader(resources.open(id), StandardCharsets.UTF_8)) {
      return JsonParser.parseReader(reader).getAsJsonObject();
    }
  }

  private static Pixels readPixels(ResourceProvider resources, String material) throws IOException {
    var location = ResourceLocation.parse(material);
    var texture = location.withPath("textures/" + location.getPath() + ".png");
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
      var sheet = new Pixels(image.getWidth(), image.getHeight(), pixels);
      if (!material.endsWith("_leaves") || sheet.width() < 32) return sheet;
      var model = location.withPath("models/" + location.getPath() + ".json");
      var definition = resources.getResource(model);
      if (definition.isEmpty()
          || !definition
              .get()
              .sourcePackId()
              .equals(resources.getResourceOrThrow(texture).sourcePackId())) return sheet;
      var json = readJson(resources, model);
      return json.has("parent")
          ? WhaleTextureComposer.blockFace(sheet, json.get("parent").getAsString())
          : sheet;
    }
  }

  record Artwork(Map<WhaleSize, WhaleMesh.Bone> mesh, WhaleSwim swim, ResourceLocation texture) {}

  record Prepared(Map<WhaleSize, WhaleMesh.Bone> mesh, WhaleSwim swim, Pixels pixels) {}
}
