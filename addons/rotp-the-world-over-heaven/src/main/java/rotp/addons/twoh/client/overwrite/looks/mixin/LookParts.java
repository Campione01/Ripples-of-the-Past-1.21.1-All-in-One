package rotp.addons.twoh.client.overwrite.looks.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** What the game draws around an entity. */
@Mixin(EntityRenderDispatcher.class)
public interface LookParts {
    @Invoker("renderFlame")
    void twoh$drawFlames(PoseStack pose, MultiBufferSource buffers, Entity being, Quaternionf turned);

    @Invoker("renderHitbox")
    static void twoh$drawHitBox(PoseStack pose, VertexConsumer lines, Entity being, float partialTick, float red, float green, float blue) {
        throw new AssertionError();
    }
}
