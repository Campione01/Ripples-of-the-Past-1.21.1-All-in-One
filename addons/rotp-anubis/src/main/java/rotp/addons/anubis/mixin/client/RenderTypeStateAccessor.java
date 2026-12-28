package rotp.addons.anubis.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.client.renderer.RenderType;

/** First of three steps to the picture a render type draws with; the game keeps each to itself. */
@Mixin(targets = "net.minecraft.client.renderer.RenderType$CompositeRenderType")
public interface RenderTypeStateAccessor {
    @Invoker("state")
    RenderType.CompositeState anubis$state();
}
