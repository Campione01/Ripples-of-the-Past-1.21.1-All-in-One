package rotp.core.client.cosmos;

import java.util.List;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LightLayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * What a void shell ({@link CosmosVoidShell}) is on the general route while the effect's own cosmos will be painted over it: a wall
 * about as bright as the land that stood there. A pack measures it for its auto exposure before that paint; over a black shell the
 * exposure opened within a second or two until every creature before it was white, and the world flashed when it came back.
 *
 * <p>Only for a frame whose paint is sure to come, and before opaque bodies: without the paint the wall itself is seen, and through
 * half transparent bodies it is seen in any case. A pack that declares the effect's marker gets the shell it knows. Client, render
 * thread.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class CosmosWall {
    private static final int LEAST_BLOCK_LIGHT = 4;
    private static final RenderType TYPE = RenderType.entitySolid(ResourceLocation.withDefaultNamespace("textures/misc/white.png"));

    private CosmosWall() {}

    /** The type {@link #mesh} is drawn with, inside {@link CosmosVoidShell#inRenderState}. */
    public static RenderType type() {
        return TYPE;
    }

    /**
     * The shell's box as a wall, in the light there is at the camera, with no entity id. All six faces take the sun as level ground
     * does, or the exposure would go by where one looks.
     *
     * @param storage gets the vertices and has to outlive the mesh; the caller closes both
     * @param corners see {@link CosmosVoidShell#corners}
     * @param argb its brightness is what a pack measures: 0.17 of white in linear light is right. Packs throw its colour onto the
     *        bodies before it, so it should be near what is painted over it, or grey
     */
    public static MeshData mesh(ByteBufferBuilder storage, List<CosmosVoidShell.Corner> corners, int argb) {
        int light = lightAtCamera();
        return CosmosEntityIds.withEntityId(CosmosEntityIds.NO_ENTITY_ID, captured -> {
            BufferBuilder builder = new BufferBuilder(storage, TYPE.mode(), TYPE.format());
            for (CosmosVoidShell.Corner corner : corners) {
                builder.addVertex(corner.x(), corner.y(), corner.z(), argb, 0.5F, 0.5F, OverlayTexture.NO_OVERLAY, light, 0.0F, 1.0F, 0.0F);
            }
            return builder.buildOrThrow();
        });
    }

    /** The sky light is the true one, also none in a cave: more would let the day in there. */
    private static int lightAtCamera() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) return CosmosEntityIds.FALLBACK_LIGHT;
        BlockPos eye = minecraft.gameRenderer.getMainCamera().getBlockPosition();
        return LightTexture.pack(Math.max(level.getBrightness(LightLayer.BLOCK, eye), LEAST_BLOCK_LIGHT),
                level.getBrightness(LightLayer.SKY, eye));
    }
}
