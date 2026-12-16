package io.github.alittlemorecraft.sky_fauna.client;

import com.google.gson.JsonArray;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.alittlemorecraft.sky_fauna.WhaleSwim;
import io.github.alittlemorecraft.sky_fauna.client.WhaleAttachmentTest.Box;
import io.github.alittlemorecraft.sky_fauna.client.WhaleAttachmentTest.Part;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Bind the support checks in model space to the actual quads sent to Minecraft. */
final class WhaleMeshAudit implements VertexConsumer {
  private record Surface(
      String bone, String owner, Box box, String direction, int[] uv, boolean swaying) {}

  private final WhaleMesh.Bone mesh;
  private final Surface[] surfaces =
      new Surface[WhaleTextureComposer.SIZE * WhaleTextureComposer.SIZE];
  private final Vector3f[] points = {
    new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()
  };
  private final int[] u = new int[4], v = new int[4];
  private final Vector3f point = new Vector3f();
  private final Set<String> failures;
  private final List<Surface> required = new ArrayList<>();
  private final boolean[] seen = new boolean[surfaces.length];
  private Map<String, Matrix4f> transforms;
  private int corner, poses, planes;

  WhaleMeshAudit(
      WhaleMesh.Bone mesh, Map<String, JsonArray> bones, List<Part> parts, Set<String> failures) {
    this.mesh = mesh;
    this.failures = failures;
    for (var part : parts) {
      for (var group : part.groups())
        for (var box : group) {
          var cube = bones.get(part.name()).get(box.index()).getAsJsonObject();
          boolean flat = box.half().z == 0;
          if (flat) planes++;
          for (String side : cube.getAsJsonObject("uv").keySet()) {
            if (flat && side.equals("north")) continue;
            int[] rect = WhaleTextureComposer.face(cube, side);
            int key = key(rect[0], rect[1]);
            if (surfaces[key] != null) throw new AssertionError("Ambiguous UV for " + box.name());
            boolean swaying = flat && part.name().startsWith("flora");
            var surface =
                new Surface(
                    swaying ? part.parent() : part.name(), part.name(), box, side, rect, swaying);
            surfaces[key] = surface;
            required.add(surface);
          }
        }
    }
  }

  private static int key(int x, int y) {
    return x + WhaleTextureComposer.SIZE * y;
  }

  void verify(WhaleSwim swim, WhaleSwim.Frame frame, Map<String, Matrix4f> matrices) {
    transforms = matrices;
    mesh.render(new PoseStack(), this, swim, frame, 0, 0);
    if (corner != 0) throw new AssertionError("Incomplete quad");
    for (var surface : required) {
      int k = key(surface.uv[0], surface.uv[1]);
      if (seen[k] != matrices.containsKey(surface.owner))
        failures.add(surface.box.name() + " wrong visibility " + surface.direction);
      seen[k] = false;
    }
    poses++;
  }

  String summary() {
    return required.size() + " faces, " + planes + " cutouts, " + poses + " poses";
  }

  @Override
  public WhaleMeshAudit addVertex(float x, float y, float z) {
    points[corner].set(x * 16, y * 16, z * 16);
    return this;
  }

  @Override
  public WhaleMeshAudit setUv(float x, float y) {
    u[corner] = Math.round(x * WhaleTextureComposer.SIZE);
    v[corner] = Math.round(y * WhaleTextureComposer.SIZE);
    return this;
  }

  @Override
  public WhaleMeshAudit setNormal(float x, float y, float z) {
    if (++corner == 4) {
      corner = 0;
      int k = key(u[1], v[1]);
      var surface = surfaces[k];
      if (surface == null) throw new AssertionError("Unmapped rendered UV " + u[1] + "," + v[1]);
      if (seen[k]) failures.add(surface.box.name() + " duplicate " + surface.direction);
      seen[k] = true;
      check(surface);
    }
    return this;
  }

  private void check(Surface s) {
    var box = s.box;
    var matrix = transforms.get(s.bone);
    var uv = s.uv;
    // The lower edge of a swaying cutout must follow the substrate at both
    // ends. Affine interpolation then fixes every visible interval in between.
    for (int i = 0; i < 4; i++) {
      boolean right = i == 0 || i == 3, bottom = i >= 2;
      if (u[i] != uv[0] + (right ? uv[2] : 0) || v[i] != uv[1] + (bottom ? uv[3] : 0))
        failures.add(box.name() + " invalid UV " + s.direction);

      int a = right ? 1 : -1, b = bottom ? -1 : 1;
      switch (s.direction) {
        case "south" -> corner(box, a, b, 1);
        case "north" -> corner(box, -a, b, -1);
        case "west" -> corner(box, -1, b, a);
        case "east" -> corner(box, 1, b, -a);
        case "up" -> corner(box, -a, 1, b);
        case "down" -> corner(box, -a, -1, -b);
        default -> throw new AssertionError(s.direction);
      }
      if (s.swaying && !bottom) {
        // The top center still traces the animation, preserving the original sway.
        var center = new Vector3f(box.center()).fma(box.half().y, box.axes()[1]);
        point.sub(center);
        matrix.transformDirection(point);
        point.add(transforms.get(s.owner).transformPosition(center));
      } else matrix.transformPosition(point);
      if (!point.equals(points[i], WhaleAttachmentTest.EPS))
        failures.add(box.name() + " " + s.direction + " corner " + i + " moved off " + s.bone);
    }
  }

  private void corner(Box box, int x, int y, int z) {
    point
        .set(box.center())
        .fma(x * box.half().x, box.axes()[0])
        .fma(y * box.half().y, box.axes()[1])
        .fma(z * box.half().z, box.axes()[2]);
  }

  @Override
  public WhaleMeshAudit setColor(int red, int green, int blue, int alpha) {
    return this;
  }

  @Override
  public WhaleMeshAudit setUv1(int u1, int v1) {
    return this;
  }

  @Override
  public WhaleMeshAudit setUv2(int u2, int v2) {
    return this;
  }
}
