package io.github.alittlemorecraft.sky_fauna.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.alittlemorecraft.sky_fauna.WhaleProp;
import io.github.alittlemorecraft.sky_fauna.WhaleSwim;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class WhaleMesh {
  private WhaleMesh() {}

  static Bone bake(JsonObject json) {
    var geometry = json.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
    Map<String, Bone> bones = new LinkedHashMap<>();
    for (var value : geometry.getAsJsonArray("bones")) {
      var raw = value.getAsJsonObject();
      String name = raw.get("name").getAsString();
      var faces = new ArrayList<Face>();
      var cubes = raw.getAsJsonArray("cubes");
      boolean sway = name.startsWith("flora") && !cubes.isEmpty();
      for (var cube : cubes) {
        var shape = cube.getAsJsonObject();
        sway &= shape.getAsJsonArray("size").get(2).getAsFloat() == 0;
        addCube(faces, shape);
      }
      bones.put(
          name,
          new Bone(
              name,
              point(raw.getAsJsonArray("pivot")),
              sway,
              List.copyOf(faces),
              WhaleProp.read(raw),
              new ArrayList<>()));
    }
    for (var value : geometry.getAsJsonArray("bones")) {
      var raw = value.getAsJsonObject();
      if (raw.has("parent")) {
        bones
            .get(raw.get("parent").getAsString())
            .children()
            .add(bones.get(raw.get("name").getAsString()));
      }
    }
    return bones.get("body");
  }

  private static void addCube(List<Face> faces, JsonObject cube) {
    var origin = point(cube.getAsJsonArray("origin"));
    var size = cube.getAsJsonArray("size");
    float width = size.get(0).getAsFloat() / 16;
    float height = size.get(1).getAsFloat() / 16;
    float depth = size.get(2).getAsFloat() / 16;
    var pivot = cube.has("pivot") ? point(cube.getAsJsonArray("pivot")) : new Vector3f();
    var rotation = new Quaternionf();
    if (cube.has("rotation")) rotation = quaternion(rawVector(cube.getAsJsonArray("rotation")));
    var uv = cube.get("uv");

    for (var side : Side.values()) {
      if (uv.isJsonObject() && !uv.getAsJsonObject().has(side.direction.getName())) continue;
      // The cutout renderer draws both sides. A second mirrored face would fight for depth.
      if (depth == 0
          && side == Side.NORTH
          && uv.isJsonObject()
          && uv.getAsJsonObject().has("south")) continue;
      int[] rectangle = WhaleTextureComposer.face(cube, side.direction.getName());
      var corners = new Vertex[4];
      for (int corner = 0; corner < corners.length; corner++) {
        int mask = side.corners[corner];
        var location =
            new Vector3f(
                origin.x - ((mask & 1) == 0 ? width : 0),
                origin.y + ((mask & 2) == 0 ? 0 : height),
                origin.z + ((mask & 4) == 0 ? 0 : depth));
        rotation.transform(location.sub(pivot)).add(pivot);
        float u =
            (float) (rectangle[0] + (corner == 0 || corner == 3 ? rectangle[2] : 0))
                / WhaleTextureComposer.SIZE;
        float v =
            (float) (rectangle[1] + (corner >= 2 ? rectangle[3] : 0)) / WhaleTextureComposer.SIZE;
        corners[corner] = new Vertex(location, u, v);
      }
      var normal = rotation.transform(side.direction.step());
      faces.add(new Face(corners, normal));
    }
  }

  private static Vector3f rawVector(JsonArray values) {
    return new Vector3f(
        values.get(0).getAsFloat(), values.get(1).getAsFloat(), values.get(2).getAsFloat());
  }

  private static Vector3f point(JsonArray values) {
    return rawVector(values).mul(-1F / 16, 1F / 16, 1F / 16);
  }

  private static Quaternionf quaternion(Vector3f angles) {
    return new Quaternionf()
        .rotationZYX(
            angles.z * Mth.DEG_TO_RAD, -angles.y * Mth.DEG_TO_RAD, -angles.x * Mth.DEG_TO_RAD);
  }

  // These corner cycles preserve the original face orientation and outward winding.
  private enum Side {
    WEST(Direction.WEST, 6, 2, 0, 4),
    EAST(Direction.EAST, 3, 7, 5, 1),
    NORTH(Direction.NORTH, 2, 3, 1, 0),
    SOUTH(Direction.SOUTH, 7, 6, 4, 5),
    UP(Direction.UP, 6, 7, 3, 2),
    DOWN(Direction.DOWN, 0, 1, 5, 4);

    final Direction direction;
    final int[] corners;

    Side(Direction direction, int... corners) {
      this.direction = direction;
      this.corners = corners;
    }
  }

  record Bone(
      String name,
      Vector3f pivot,
      boolean sway,
      List<Face> faces,
      List<WhaleProp> props,
      List<Bone> children) {
    // Emit native models after finishing the whale's vertex buffer. Changing
    // render types during the face traversal would invalidate that buffer.
    void renderMine(
        PoseStack poses,
        MultiBufferSource buffers,
        WhaleSwim animation,
        WhaleSwim.Frame frame,
        WhaleMine mine,
        int light) {
      if (props.isEmpty()) return;
      poses.pushPose();
      applyPose(poses, animation.pose(name, frame));
      for (var prop : props) mine.render(prop, poses, buffers, light);
      for (var child : children) child.renderMine(poses, buffers, animation, frame, mine, light);
      poses.popPose();
    }

    private void applyPose(PoseStack poses, WhaleSwim.Pose bone) {
      poses.translate(pivot.x, pivot.y, pivot.z);
      if (bone != null) {
        var rotation = quaternion(bone.rotation());
        var scale = bone.scale();
        if (sway) {
          // Tilt the vertical axis only. The entire root line stays fixed at pivot height.
          var up = rotation.transform(new Vector3f(0, scale.y, 0));
          poses.mulPose(new Matrix4f().m10(up.x).m11(up.y).m12(up.z));
        } else {
          poses.mulPose(rotation);
          poses.scale(scale.x, scale.y, scale.z);
        }
      }
      poses.translate(-pivot.x, -pivot.y, -pivot.z);
    }

    void render(
        PoseStack poses,
        VertexConsumer vertices,
        WhaleSwim animation,
        WhaleSwim.Frame frame,
        int light,
        int overlay) {
      var bone = animation.pose(name, frame);
      // The blink tracks hide open lids with zero height.
      if (bone != null && bone.scale().y == 0) return;
      poses.pushPose();
      applyPose(poses, bone);
      var pose = poses.last();
      for (var face : faces) face.draw(pose, vertices, light, overlay);
      for (var child : children) child.render(poses, vertices, animation, frame, light, overlay);
      poses.popPose();
    }
  }

  private record Vertex(Vector3f point, float u, float v) {}

  private record Face(Vertex[] corners, Vector3f normal) {
    void draw(PoseStack.Pose pose, VertexConsumer vertices, int light, int overlay) {
      for (var corner : corners) {
        var point = corner.point();
        vertices
            .addVertex(pose, point.x, point.y, point.z)
            .setColor(-1)
            .setUv(corner.u(), corner.v())
            .setOverlay(overlay)
            .setLight(light)
            .setNormal(pose, normal.x, normal.y, normal.z);
      }
    }
  }
}
