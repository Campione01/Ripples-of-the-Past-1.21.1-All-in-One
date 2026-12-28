package rotp.addons.twoh.client.mixin.env;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;

/** The round shadow under a body, as its renderer has it: how wide in blocks, and how dark. */
@Mixin(EntityRenderer.class)
public interface EntityShadowAccess {
    @Invoker("getShadowRadius")
    float twoh$shadowRadius(Entity entity);

    @Accessor("shadowStrength")
    float twoh$shadowStrength();
}
