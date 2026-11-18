package rotp.core.client.cosmos;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL32;
import org.lwjgl.system.MemoryStack;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.MeshData;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.Direction;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The camera-centred box a cosmos stands on under a shader pack: drawn through the pack's entity program after the entities, at a
 * fixed depth of its own just under the pack's sky (see {@link CosmosShellDepth}), so that Stands, players and plates stay in front
 * of it. A pack that declares the effect's marker draws the cosmos on its pixels; on the general route the pack shades it as a dark
 * wall, and the effect moves its depth before the composites ({@link CosmosDepthMask}) and paints the cosmos over the final image
 * where it still shows ({@link CosmosFinalPaint}).
 */
@OnlyIn(Dist.CLIENT)
public final class CosmosVoidShell {
    /** Half the box's edge: far past anything near, inside the pack's far plane. */
    public static final float HALF_EDGE = 512.0F;
    /** Room for one shell's vertices. */
    public static final int BUFFER_BYTES = 64 * 1024;

    /** One of the box's 24 corners, four to a face in {@link Direction} order, facing the camera from inside. */
    public record Corner(float x, float y, float z, int face, int texU, int texV, int nx, int ny, int nz) {}

    private CosmosVoidShell() {}

    public static List<Corner> corners(float halfEdge) {
        var corners = new ArrayList<Corner>(24);
        for (Direction face : Direction.values()) {
            int nx = -face.getStepX();
            int ny = -face.getStepY();
            int nz = -face.getStepZ();
            int ux = nx == 0 ? 1 : 0;
            int uz = 1 - ux;
            // V = inward normal cross U; the four corners then face the camera from inside.
            int vx = ny * uz;
            int vy = nz * ux - nx * uz;
            int vz = -ny * ux;
            for (int corner = 0; corner < 4; corner++) {
                int texU = corner == 1 || corner == 2 ? 1 : 0;
                int texV = corner >= 2 ? 1 : 0;
                float u = texU == 0 ? -halfEdge : halfEdge;
                float v = texV == 0 ? -halfEdge : halfEdge;
                corners.add(new Corner(-nx * halfEdge + ux * u + vx * v, -ny * halfEdge + vy * v,
                        -nz * halfEdge + uz * u + vz * v, face.ordinal(), texU, texV, nx, ny, nz));
            }
        }
        return List.copyOf(corners);
    }

    /**
     * Runs {@code draw} inside the render type's state and puts back the program and texture there were: a pack's shared entity
     * source defers its real flush, and a shell's depth must be written now.
     */
    public static <T> T inRenderState(RenderType type, Supplier<T> draw) {
        ShaderInstance previousShader = RenderSystem.getShader();
        int previousTexture = RenderSystem.getShaderTexture(0);
        try {
            type.setupRenderState();
            return draw.get();
        } finally {
            try {
                BufferUploader.reset();
            } finally {
                try {
                    type.clearRenderState();
                } finally {
                    RenderSystem.setShaderTexture(0, previousTexture);
                    RenderSystem.setShader(() -> previousShader);
                }
            }
        }
    }

    /** Draws a shell mesh with the current program: the cube's rays stay, its depth is {@code depth} everywhere. */
    public static void drawAtDepth(MeshData mesh, float depth) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var range = stack.mallocDouble(2);
            GL11.glGetDoublev(GL11.GL_DEPTH_RANGE, range);
            boolean clamp = GL11.glIsEnabled(GL32.GL_DEPTH_CLAMP);
            try {
                GL11.glEnable(GL32.GL_DEPTH_CLAMP);
                GL11.glDepthRange(depth, depth);
                BufferUploader.drawWithShader(mesh);
            } finally {
                GL11.glDepthRange(range.get(0), range.get(1));
                if (!clamp) GL11.glDisable(GL32.GL_DEPTH_CLAMP);
            }
        }
    }
}
