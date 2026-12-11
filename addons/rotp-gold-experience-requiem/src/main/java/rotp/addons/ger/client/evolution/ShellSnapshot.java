package rotp.addons.ger.client.evolution;

import java.util.ArrayList;
import java.util.List;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * Gold Experience's shell as the last frame before the shatter drew it: every face of every visible cube, in world
 * space, with its UVs on the skin texture in use (DESIGN-ger-evo.md 5.4).
 */
final class ShellSnapshot {
    /** Corners in the order of vanilla's polygon: (u2, v1), (u1, v1), (u1, v2), (u2, v2). */
    record Face(Vec3[] corners, float[] uv, Vector3f normal) {}

    final ResourceLocation texture;
    final List<Face> faces;

    private ShellSnapshot(ResourceLocation texture, List<Face> faces) {
        this.texture = texture;
        this.faces = faces;
    }

    /** {@code pose} is the model's pose stack in the renderer (camera-relative), {@code camera} the camera's position. */
    static ShellSnapshot capture(Model model, PoseStack pose, Vec3 camera, ResourceLocation texture) {
        ModelPart root = ((Model_1_21_2plus) model).jojo_ripples$root();
        PoseStack stack = new PoseStack();
        stack.last().pose().set(pose.last().pose());
        stack.last().normal().set(pose.last().normal());
        List<Face> faces = new ArrayList<>();
        root.visit(stack, (partPose, path, index, cube) -> {
            if (!visible(root, path)) {
                return;
            }
            Matrix4f matrix = partPose.pose();
            for (ModelPart.Polygon polygon : cube.polygons) {
                Vec3[] corners = new Vec3[4];
                float[] uv = new float[8];
                for (int i = 0; i < 4; i++) {
                    ModelPart.Vertex vertex = polygon.vertices[i];
                    Vector3f p = matrix.transformPosition(vertex.pos.x() / 16.0F, vertex.pos.y() / 16.0F,
                            vertex.pos.z() / 16.0F, new Vector3f());
                    corners[i] = new Vec3(camera.x + p.x(), camera.y + p.y(), camera.z + p.z());
                    uv[i * 2] = vertex.u;
                    uv[i * 2 + 1] = vertex.v;
                }
                Vector3f normal = partPose.normal().transform(new Vector3f(polygon.normal));
                faces.add(new Face(corners, uv, normal.normalize()));
            }
        });
        return new ShellSnapshot(texture, List.copyOf(faces));
    }

    private static boolean visible(ModelPart root, String path) {
        ModelPart part = root;
        if (!part.visible) {
            return false;
        }
        for (String name : path.split("/")) {
            if (name.isEmpty()) {
                continue;
            }
            if (!part.hasChild(name)) {
                return false;
            }
            part = part.getChild(name);
            if (!part.visible || part.skipDraw) {
                return false;
            }
        }
        return true;
    }
}
