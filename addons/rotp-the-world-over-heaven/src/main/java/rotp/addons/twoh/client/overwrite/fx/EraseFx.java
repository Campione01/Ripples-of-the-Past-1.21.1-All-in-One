package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;

import rotp.addons.twoh.client.canonfx.refvideo.EraseTwirl;
import rotp.addons.twoh.client.canonfx.refvideo.RefTwirls;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The erase of a living target (ADDENDUM-55 sections 10 to 11.2; gate 06v3 and the coordinator's 03:5x twist), 40
 * ticks: the picture twirls in a small region round the body (RefTwirls and RefTwirlPass on the canon FX side), the
 * body shrinks to the region's centre between ticks 3 and 10 (BodyPass, COLLAPSE) and is then gone; two short purple
 * arcs and a pale violet glow decorate it. Every client that receives the release plays it. The server usually removes
 * the body before the release reaches this client, so the body is the copy kept when it left; with no body on this
 * client the twirl still plays where it stood, at a player's size.
 */
final class EraseFx {
    static final double FALLBACK_HEIGHT = 1.8;
    static final double FALLBACK_WIDTH = 0.6;

    private record Erase(int entityId, @Nullable LivingEntity body, long start) {}

    private final List<Erase> active = new ArrayList<>();

    void start(int entityId, @Nullable LivingEntity body, @Nullable Vec3 fallbackFeet, long now) {
        Vec3 feet = body != null ? body.position() : fallbackFeet;
        if (feet == null) {
            return;
        }
        active.removeIf(e -> e.entityId() == entityId);
        active.add(new Erase(entityId, body, now));
        double h = body != null ? body.getBbHeight() : FALLBACK_HEIGHT;
        double w = body != null ? body.getBbWidth() : FALLBACK_WIDTH;
        RefTwirls.erase(entityId, feet, h, w);
        if (body != null) {
            BodyPass.collapse(entityId, now, feet.add(0, EraseTwirl.CENTRE * h, 0));
        }
    }

    void tick(long now) {
        active.removeIf(e -> now - e.start() > EraseTwirl.ERASE_TICKS + 2 || now < e.start() - 40);
    }

    void clear() {
        active.clear();
    }

    /** The bodies the level no longer holds, drawn collapsing where they stood (after the level's entities). */
    void drawDetached(PoseStack poseStack, MultiBufferSource buffers, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        for (Erase e : active) {
            if (e.body() != null && (e.body().isRemoved() || mc.level.getEntity(e.entityId()) != e.body())) {
                BodyPass.drawDetached(e.body(), poseStack, buffers, partialTick);
            }
        }
    }
}
