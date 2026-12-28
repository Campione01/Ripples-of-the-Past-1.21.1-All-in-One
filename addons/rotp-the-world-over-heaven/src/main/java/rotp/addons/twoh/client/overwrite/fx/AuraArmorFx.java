package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.canonfx.HeldClock;
import rotp.addons.twoh.client.canonfx.StoppedTime;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealArmor;
import rotp.addons.twoh.client.overwrite.looks.LookRenderer;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * The blows the Aura Armor has just stopped or weakened, on whichever body was hit, the user or his Stand; {@link RealArmor}
 * says how they look, in either style. The server sends at most one a user per 5 ticks; a hit while the last still shows
 * renews it and keeps the stronger.
 */
public final class AuraArmorFx {
    /** @param clock it stands while a stopped time holds the body */
    private record Flash(long start, boolean blocked, @Nullable Vec3 from, HeldClock clock) {
        double age(int entityId, double now) {
            var level = Minecraft.getInstance().level;
            Entity body = level == null ? null : level.getEntity(entityId);
            return now - start - clock.stood(now, body != null && StoppedTime.holds(body));
        }
    }

    private static final Map<Integer, Flash> FLASHES = new HashMap<>();

    private AuraArmorFx() {}

    static void hit(int entityId, boolean blocked, @Nullable Vec3 from, long now) {
        Flash old = FLASHES.get(entityId);
        boolean live = old != null && old.age(entityId, now) < FxMath.auraTicks(old.blocked());
        Flash flash = new Flash(now, blocked || live && old.blocked(), from != null ? from : live ? old.from() : null, new HeldClock(true));
        // whether time is stopped there already counts from here on
        flash.age(entityId, now);
        FLASHES.put(entityId, flash);
    }

    static void tick(long now) {
        FLASHES.entrySet().removeIf(flash -> flash.getValue().age(flash.getKey(), now) > FxMath.AURA_BLOCKED_TICKS + 1
                || now < flash.getValue().start() - 40);
    }

    static void clear() {
        FLASHES.clear();
    }

    /** Client thread, as is {@link #blows}. */
    public static boolean any() {
        return !FLASHES.isEmpty();
    }

    /** The blows to be seen in this frame; none on the viewer's own body, nor on one who is seen as another thing. */
    public static List<RealArmor.Blow> blows(Vec3 camera, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        List<RealArmor.Blow> out = new ArrayList<>();
        if (mc.level == null) {
            return out;
        }
        long now = mc.level.getGameTime();
        FLASHES.forEach((id, flash) -> {
            Entity e = mc.level.getEntity(id);
            if (e == null || LookRenderer.isSeenAsThing(e) || FxShapes.viewerInside(e)) {
                return;
            }
            Vec3 toViewer = camera.subtract(FxShapes.chest(e, partialTick)).multiply(1, 0, 1);
            Vec3 towards = flash.from() != null ? flash.from() : toViewer;
            if (towards.lengthSqr() >= 1e-6) {
                out.add(new RealArmor.Blow(e, (float) flash.age(id, now + (double) partialTick), flash.blocked(), towards));
            }
        });
        return out;
    }
}
