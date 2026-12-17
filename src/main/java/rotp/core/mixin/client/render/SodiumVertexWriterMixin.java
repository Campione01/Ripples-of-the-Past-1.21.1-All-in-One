package rotp.core.mixin.client.render;

import org.spongepowered.asm.mixin.Mixin;

/**
 * Empty: it marks the forwarding vertex consumers whose classes the core's mixin plugin gives Sodium's vertex writer
 * interface after this mixin is applied ({@code SodiumVertexWriterGuard}).
 */
@Mixin(targets = {"rotp.core.client.rendertype.BarrageVertexConsumer", "rotp.core.client.rendertype.SurfaceVertexConsumer",
		"rotp.core.client.rendertype.AlphaVertexConsumer"}, remap = false)
public abstract class SodiumVertexWriterMixin {}
