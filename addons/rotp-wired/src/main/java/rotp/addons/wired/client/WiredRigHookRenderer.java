package rotp.addons.wired.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.wired.WiredHook;
import rotp.core.client.ClientGlobals;
import rotp.core.client.util.functions.ClientUtil;

final class WiredRigHookRenderer extends EntityRenderer<WiredHook> {
    // Centre of the top crosspiece in wired_hook.geo.json, measured from the model pivot.
    private static final double EYE_OFFSET = 5.0 / 16.0;

    WiredRigHookRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0;
    }

    @Override
    public ResourceLocation getTextureLocation(WiredHook hook) {
        return WiredRig.HOOK;
    }

    @Override
    public boolean shouldRender(WiredHook hook, Frustum frustum, double x, double y, double z) {
        if (super.shouldRender(hook, frustum, x, y, z)) {
            return true;
        }
        Vec3 from = hook.getOriginPoint(1.0F);
        return from != null && frustum.isVisible(new AABB(from, hook.position()).inflate(0.5));
    }

    @Override
    public void render(WiredHook hook, float yaw, float partialTick, PoseStack stack,
            MultiBufferSource buffers, int light) {
        if (!ClientGlobals.canSeeStands || WiredRig.parts == null) {
            return;
        }
        Vec3 base = hook.getPosition(partialTick);
        Vec3 centre = centre(hook, partialTick);
        Vec3 from = origin(hook, partialTick);
        Vec3 axis = axis(hook, partialTick, centre, from);
        stack.pushPose();
        try {
            stack.translate(0.0, centre.y - base.y, 0.0);
            stack.mulPose(Axis.YP.rotation((float) Math.atan2(axis.x, axis.z)));
            stack.mulPose(Axis.XP.rotation((float) Math.atan2(axis.horizontalDistance(), axis.y)));
            stack.mulPose(Axis.YP.rotationDegrees(hook.slot() == 0 ? -18 : 18));
            WiredRig.parts.hook().render(stack,
                    buffers.getBuffer(RenderType.entityCutoutNoCull(WiredRig.HOOK)),
                    light, OverlayTexture.NO_OVERLAY);
        }
        finally {
            stack.popPose();
        }
        // The remote leg belongs to this entity even outside the owner's tracking range.
        if (from != null && (hook.remote() || !(hook.user() instanceof Player))) {
            WiredRigWire.draw(stack, buffers, from.subtract(base),
                    centre.subtract(axis.scale(EYE_OFFSET)).subtract(base), light,
                    hook.reeling(), hook.tickCount + partialTick);
        }
        super.render(hook, yaw, partialTick, stack, buffers, light);
    }

    static Vec3 eye(WiredHook hook, float partialTick) {
        Vec3 centre = centre(hook, partialTick);
        Vec3 axis = axis(hook, partialTick, centre, origin(hook, partialTick));
        return centre.subtract(axis.scale(EYE_OFFSET));
    }

    private static Vec3 origin(WiredHook hook, float partialTick) {
        return hook.getOriginPoint(ClientUtil.partialTickOfOther(hook.user(), partialTick));
    }

    private static Vec3 centre(WiredHook hook, float partialTick) {
        return hook.getPosition(partialTick).add(0, hook.getBbHeight() * 0.5, 0);
    }

    private static Vec3 axis(WiredHook hook, float partialTick, Vec3 centre, Vec3 origin) {
        if (origin != null && centre.distanceToSqr(origin) > 1.0E-7) {
            return centre.subtract(origin).normalize();
        }
        return hook.getViewVector(partialTick);
    }
}
