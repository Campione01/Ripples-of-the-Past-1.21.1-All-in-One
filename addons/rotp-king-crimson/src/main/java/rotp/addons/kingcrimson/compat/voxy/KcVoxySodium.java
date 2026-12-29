package rotp.addons.kingcrimson.compat.voxy;

import com.mojang.blaze3d.systems.RenderSystem;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.ChunkRenderListIterable;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.SortedRenderLists;
import net.minecraft.client.Minecraft;
import org.joml.FrustumIntersection;
import org.joml.Quaternionf;
import rotp.core.api.client.render.ClientRenderCompatibility;

/** Links the empty-list helper before the first frame that can suppress sections. */
public final class KcVoxySodium {
    private static ChunkRenderListIterable empty;

    private KcVoxySodium() {}

    static boolean prepare() {
        if (empty != null) {
            return true;
        }
        try {
            empty = SortedRenderLists.empty();
            if (empty == null) {
                throw new IllegalStateException("Sodium returned no empty render list");
            }
            return true;
        } catch (RuntimeException | LinkageError failure) {
            String owner = "net/caffeinemc/mods/sodium/client/render/chunk/lists/SortedRenderLists";
            KcVoxyStatus.unavailable(new KcVoxyHostHooks.Problem(KcVoxyHostHooks.FAR, owner, "empty",
                    "()L" + owner + ";", failure.toString()));
            return false;
        }
    }

    public static ChunkRenderListIterable sections(ChunkRenderListIterable original) {
        return empty != null && KcVoxyFar.live() ? empty : original;
    }

    // GameRenderer's culling projection, with the final angle. Only Sodium's section search receives it.
    public static FrustumIntersection chargeView(FrustumIntersection original) {
        double angle = KcVoxyFar.chargeFov;
        if (angle == 0.0 || ClientRenderCompatibility.isIrisShadowPass()) return original;
        var renderer = Minecraft.getInstance().gameRenderer;
        var projection = renderer.getProjectionMatrix(angle);
        if (projection.m11() >= RenderSystem.getProjectionMatrix().m11()) return original;
        return new FrustumIntersection(projection.rotate(renderer.getMainCamera().rotation().conjugate(new Quaternionf())));
    }
}
