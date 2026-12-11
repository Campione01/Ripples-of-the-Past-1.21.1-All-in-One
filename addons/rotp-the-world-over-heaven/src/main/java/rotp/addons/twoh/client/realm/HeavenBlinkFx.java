package rotp.addons.twoh.client.realm;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The Stand's blink to each target's face (REALM-FX.md 4.4): a white slit closing where it left, one opening and closing
 * where it lands, a little dust, and the Stand put on its new place at once so it never seems to slide there. The floor's
 * part (the streak, the landing ripple, the target's ring) is {@link HeavenFloorMarks}'.
 */
@OnlyIn(Dist.CLIENT)
final class HeavenBlinkFx {
    private static final float SLIT_HEIGHT = 2.5F;
    private static final float OLD_TICKS = 4.0F;
    private static final float NEW_TICKS = 2.0F;
    private static final int GOLD = 0xF4C95D;

    private record Slit(Vec3 at, long startNanos, float ticks, boolean opening) {}

    private static final List<Slit> SLITS = new ArrayList<>();

    private HeavenBlinkFx() {}

    static void clear() {
        SLITS.clear();
    }

    static void onBlink(int standId, Vec3 from, Vec3 to) {
        long now = System.nanoTime();
        SLITS.add(new Slit(from, now, OLD_TICKS, false));
        SLITS.add(new Slit(to, now, NEW_TICKS, true));
        while (SLITS.size() > 16) SLITS.remove(0);
        HeavenMotes.burst(from, 5, 2.0F, 12);
        ClientLevel level = Minecraft.getInstance().level;
        Entity stand = level == null ? null : level.getEntity(standId);
        if (stand != null) {
            // no interpolation from the old place: the blink is instant
            stand.moveTo(to.x, to.y, to.z, stand.getYRot(), stand.getXRot());
            stand.setOldPosAndRot();
            stand.xOld = to.x;
            stand.yOld = to.y;
            stand.zOld = to.z;
        }
    }

    static void render(MultiBufferSource.BufferSource buffers, PoseStack.Pose pose, Vec3 camera) {
        if (SLITS.isEmpty()) return;
        long now = System.nanoTime();
        RenderType type = RenderType.eyes(HeavenRealm.MOTE);
        VertexConsumer out = buffers.getBuffer(type);
        for (int i = SLITS.size() - 1; i >= 0; i--) {
            Slit s = SLITS.get(i);
            float t = (now - s.startNanos()) / 5.0E7F / s.ticks();
            if (t >= 1.0F) {
                SLITS.remove(i);
                continue;
            }
            // texel widths in hard steps: closing 2, 2, 1, 1; opening 1, 2, then closing as above
            float texels;
            if (s.opening()) {
                texels = t < 0.25F ? 1.0F : (t < 0.5F ? 2.0F : (t < 0.75F ? 1.0F : 0.5F));
            } else {
                texels = t < 0.5F ? 2.0F : (t < 0.85F ? 1.0F : 0.5F);
            }
            float w = texels / 16.0F;
            float x = (float) (s.at().x - camera.x);
            float y = (float) (s.at().y - camera.y);
            float z = (float) (s.at().z - camera.z);
            HeavenDraw.column(out, pose, x, y, z, w, SLIT_HEIGHT, 0xFFFFFF, 1.0F);
            HeavenDraw.column(out, pose, x, y - 0.0625F, z, w * 3.0F, SLIT_HEIGHT + 0.125F, GOLD, 0.22F);
        }
        buffers.endBatch(type);
    }
}
