package rotp.addons.twoh.client.overwrite.looks.mixin;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** What a renderer hangs on its entity. */
@Mixin(EntityRenderer.class)
public interface LookTag {
    @Invoker("shouldShowName")
    boolean twoh$showsName(Entity being);

    @Invoker("renderNameTag")
    void twoh$drawName(Entity being, Component name, PoseStack pose, MultiBufferSource buffers, int light, float partialTick);

    @Invoker("renderLeash")
    void twoh$drawLeash(Entity being, float partialTick, PoseStack pose, MultiBufferSource buffers, Entity holder);
}
