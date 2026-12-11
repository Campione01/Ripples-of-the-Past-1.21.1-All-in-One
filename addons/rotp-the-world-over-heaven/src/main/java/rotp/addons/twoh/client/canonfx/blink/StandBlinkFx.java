package rotp.addons.twoh.client.canonfx.blink;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.core.api.client.render.StandMaterialTint;
import rotp.core.api.client.render.StandMaterialTintPolicies;
import rotp.core.api.client.render.StandMaterialTintQuery;
import rotp.core.client.entityrender.stand.StandEntityRenderer;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The Stand's blink (ADDENDUM-51, CANON-FX.md 14: the grab that blinks to a target up to 15 blocks off and back), drawn
 * the way the add-on's own Stand blink already looks (the realm's: a white slit with a gold rim, the Stand put on its
 * new place at once) plus the gold flicker and short afterimage the addendum asks for. Where the Stand leaves: the slit
 * closes over 4 ticks and the Stand's gold afterimage fades out in hard steps over the same 4; where it lands: the slit
 * opens and closes over 2 ticks and the Stand itself is flushed gold for 2. Shown only to those who can see the Stand.
 * Classic only: the time-stop blink it copies has no realistic version, so the realistic switch does not touch it.
 * Render thread only.
 */
@OnlyIn(Dist.CLIENT)
public final class StandBlinkFx {
    /** One blink of a Stand, from where it left to where it landed (the backend's stand-blink event, two per grab). */
    public record Event(int standId, Vec3 from, Vec3 to) {}

    public static final int GOLD = 0xF4C95D;
    public static final float LEAVE_TICKS = 4.0F;
    public static final float LAND_TICKS = 2.0F;
    public static final float FLUSH_TICKS = 2.0F;
    /** The afterimage's opacity in each of its four ticks (hard steps, as the pixel style wants). */
    static final float[] GHOST_ALPHA = {0.6F, 0.4F, 0.25F, 0.12F};
    /** How far toward gold the afterimage's colours go, and the landed Stand's in each of its two ticks. */
    static final float GHOST_GOLD = 0.65F;
    static final float[] FLUSH_GOLD = {0.5F, 0.25F};
    private static final float SLIT_EXTRA = 0.5F;
    private static final float TICK_NANOS = 5.0E7F;
    private static final int MAX = 16;

    private record Slit(Vec3 at, float height, long start, float ticks, boolean opening) {}

    private record Ghost(int standId, Vec3 at, float bodyYaw, float headYaw, long start) {}

    private static final List<Slit> SLITS = new ArrayList<>();
    private static final List<Ghost> GHOSTS = new ArrayList<>();
    private static final Int2LongOpenHashMap FLUSH = new Int2LongOpenHashMap();
    @Nullable private static Entity tinting;
    private static float tintGold;
    @Nullable private static GhostBuffers ghostBuffers;

    private StandBlinkFx() {}

    /** Registers the gold tint with the core's Stand renderer (client setup). */
    public static void register() {
        StandMaterialTintPolicies.register(TheWorldOverHeavenAddon.id("stand_blink"), StandBlinkFx::tint);
    }

    /** The backend's stand-blink event (its payload is mapped to this by the client hooks when it lands). */
    public static void accept(Event e) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        Entity stand = level.getEntity(e.standId());
        long now = System.nanoTime();
        float height = (stand != null ? stand.getBbHeight() : 2.0F) + SLIT_EXTRA;
        if (stand != null && seen(stand)) {
            SLITS.add(new Slit(e.from(), height, now, LEAVE_TICKS, false));
            SLITS.add(new Slit(e.to(), height, now, LAND_TICKS, true));
            if (stand instanceof StandEntity body) {
                GHOSTS.add(new Ghost(e.standId(), e.from(), body.yBodyRot, body.yHeadRot, now));
            }
            FLUSH.put(e.standId(), now);
            while (SLITS.size() > MAX) SLITS.remove(0);
            while (GHOSTS.size() > MAX / 2) GHOSTS.remove(0);
        }
        if (stand != null) {
            // no interpolation from the old place: the blink is instant (as the realm's)
            stand.moveTo(e.to().x, e.to().y, e.to().z, stand.getYRot(), stand.getXRot());
            stand.setOldPosAndRot();
            stand.xOld = e.to().x;
            stand.yOld = e.to().y;
            stand.zOld = e.to().z;
        }
    }

    /** Whether this client draws the Stand at all (the core hides Stands from those who cannot see them). */
    static boolean seen(Entity stand) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null || !stand.isInvisibleTo(mc.player);
    }

    /** The core's tint query: the afterimage being drawn, or a Stand that just landed. */
    @Nullable
    static StandMaterialTint tint(StandMaterialTintQuery query) {
        if (tinting != null && query.stand() == tinting) {
            float k = tintGold;
            return argb -> toGold(argb, k);
        }
        if (FLUSH.isEmpty()) {
            return null;
        }
        long start = FLUSH.getOrDefault(query.stand().getId(), Long.MIN_VALUE);
        if (start == Long.MIN_VALUE) {
            return null;
        }
        int tick = (int) ((System.nanoTime() - start) / TICK_NANOS);
        if (tick >= FLUSH_TICKS || tick < 0) {
            FLUSH.remove(query.stand().getId());
            return null;
        }
        float k = FLUSH_GOLD[tick];
        return argb -> toGold(argb, k);
    }

    /** A colour moved {@code k} of the way to gold, its alpha kept. */
    static int toGold(int argb, float k) {
        int a = argb >>> 24;
        int r = Math.round(((argb >> 16) & 255) * (1.0F - k) + ((GOLD >> 16) & 255) * k);
        int g = Math.round(((argb >> 8) & 255) * (1.0F - k) + ((GOLD >> 8) & 255) * k);
        int b = Math.round((argb & 255) * (1.0F - k) + (GOLD & 255) * k);
        return a << 24 | r << 16 | g << 8 | b;
    }

    /** The afterimage's opacity {@code ticks} after the blink, or 0 once it is gone. */
    static float ghostAlpha(float ticks) {
        int i = (int) Math.floor(ticks);
        return i < 0 || i >= GHOST_ALPHA.length ? 0.0F : GHOST_ALPHA[i];
    }

    /** The slit's width in texels {@code t} (0-1) through it: closing 2, 2, 1, ½; opening 1, 2, 1, ½ (the realm's). */
    static float slitTexels(float t, boolean opening) {
        if (opening) {
            return t < 0.25F ? 1.0F : (t < 0.5F ? 2.0F : (t < 0.75F ? 1.0F : 0.5F));
        }
        return t < 0.5F ? 2.0F : (t < 0.85F ? 1.0F : 0.5F);
    }

    /** AFTER_ENTITIES: each afterimage, the Stand drawn once more where it left, gold and fading. */
    public static void renderGhosts(PoseStack poseStack, Vec3 camera, float partial) {
        if (GHOSTS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            GHOSTS.clear();
            return;
        }
        if (ghostBuffers == null) {
            ghostBuffers = new GhostBuffers();
        }
        long now = System.nanoTime();
        Iterator<Ghost> it = GHOSTS.iterator();
        while (it.hasNext()) {
            Ghost g = it.next();
            float alpha = ghostAlpha((now - g.start()) / TICK_NANOS);
            Entity e = level.getEntity(g.standId());
            if (alpha <= 0.0F || !(e instanceof StandEntity stand) || !seen(stand)) {
                it.remove();
                continue;
            }
            EntityRenderer<? super Entity> renderer = mc.getEntityRenderDispatcher().getRenderer(stand);
            if (!(renderer instanceof StandEntityRenderer<?, ?, ?> standRenderer)) {
                continue;
            }
            drawGhost(standRenderer, stand, g, alpha, poseStack, camera, partial, level);
        }
        ghostBuffers.end();
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void drawGhost(StandEntityRenderer<?, ?, ?> renderer, StandEntity stand, Ghost g, float alpha,
                                  PoseStack poseStack, Vec3 camera, float partial, ClientLevel level) {
        float prevAlpha = stand.modelAlpha.prevValue;
        float valueAlpha = stand.modelAlpha.value;
        float bodyO = stand.yBodyRotO;
        float body = stand.yBodyRot;
        float headO = stand.yHeadRotO;
        float head = stand.yHeadRot;
        poseStack.pushPose();
        try {
            poseStack.translate(g.at().x - camera.x, g.at().y - camera.y, g.at().z - camera.z);
            stand.modelAlpha.prevValue = alpha;
            stand.modelAlpha.value = alpha;
            stand.yBodyRotO = g.bodyYaw();
            stand.yBodyRot = g.bodyYaw();
            stand.yHeadRotO = g.headYaw();
            stand.yHeadRot = g.headYaw();
            tinting = stand;
            tintGold = GHOST_GOLD;
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(g.at().add(0.0, stand.getBbHeight() * 0.5, 0.0)));
            ((StandEntityRenderer) renderer).renderAfterimage(stand, g.bodyYaw(), partial, poseStack, ghostBuffers, light);
        } finally {
            tinting = null;
            stand.modelAlpha.prevValue = prevAlpha;
            stand.modelAlpha.value = valueAlpha;
            stand.yBodyRotO = bodyO;
            stand.yBodyRot = body;
            stand.yHeadRotO = headO;
            stand.yHeadRot = head;
            poseStack.popPose();
        }
    }

    /** AFTER_PARTICLES, with the other classic effects: the slits, white with a gold rim, additive. */
    public static void renderSlits(FxDraw.Ctx ctx) {
        if (SLITS.isEmpty()) {
            return;
        }
        long now = System.nanoTime();
        VertexConsumer out = ctx.additive();
        for (int i = SLITS.size() - 1; i >= 0; i--) {
            Slit s = SLITS.get(i);
            float t = (now - s.start()) / TICK_NANOS / s.ticks();
            if (t >= 1.0F || t < 0.0F) {
                SLITS.remove(i);
                continue;
            }
            float w = slitTexels(t, s.opening()) * FxDraw.PX;
            float x = ctx.rx(s.at().x);
            float y = ctx.ry(s.at().y);
            float z = ctx.rz(s.at().z);
            column(out, ctx, x, y, z, w, s.height(), FxDraw.premultiply(0xFFFFFF, 1.0F));
            column(out, ctx, x, y - FxDraw.PX, z, w * 3.0F, s.height() + 2.0F * FxDraw.PX, FxDraw.premultiply(GOLD, 0.22F));
        }
    }

    /** An upright strip turned to the camera about the vertical, {@code width} wide. */
    private static void column(VertexConsumer out, FxDraw.Ctx ctx, float x, float y0, float z, float width, float height,
                               int argb) {
        float len = (float) Math.sqrt(x * x + z * z);
        float rx = len < 1.0E-4F ? 1.0F : -z / len;
        float rz = len < 1.0E-4F ? 0.0F : x / len;
        float hx = rx * width * 0.5F;
        float hz = rz * width * 0.5F;
        float y1 = y0 + height;
        FxDraw.quad(out, ctx.pose(), x - hx, y1, z - hz, x - hx, y0, z - hz, x + hx, y0, z + hz, x + hx, y1, z + hz, argb,
                0, 1, 0);
    }

    public static void clear() {
        SLITS.clear();
        GHOSTS.clear();
        FLUSH.clear();
        tinting = null;
    }
}
