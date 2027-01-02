package rotp.addons.twoh.client.canonfx.overwrite.real;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxClock;
import rotp.addons.twoh.client.canonfx.StoppedTime;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealArmor;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealBodyTime;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealCharge;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.refvideo.RefAuraFx;
import rotp.addons.twoh.client.fx.RealAscension;
import rotp.addons.twoh.client.overwrite.fx.FxShapes;

/**
 * The Stand's aura as the overwriting uses it: one flame on a body, however many effects ask for one. The aura itself, a
 * write that lets it flare up and whatever lets it stand there longer hand in what they want while the frame's effects are
 * collected; the last of them, {@link RealOverwrite}, has it drawn. Render thread only; nothing is kept from one frame to
 * the next.
 */
@OnlyIn(Dist.CLIENT)
public final class AuraFlames {
    /** Whether an effect lets the flame stand on this body in this frame. Who says so must call {@link #stand} in it. */
    private interface Claim {
        boolean stands(int entityId, float partial);
    }

    private static final List<Claim> CLAIMS = List.of(RealOverwrite::flares, RealCharge.INSTANCE::stands,
            RealArmor.INSTANCE::stands, RealBodyTime.INSTANCE::stands, RealAscension.INSTANCE::stands);

    /** From here down lie the seeds of the writes that no body stands for. */
    public static final long WRITES_BELOW = -1L << 32;

    private static final class Flame {
        final long seed;
        final Vec3 feet;
        final double height;
        final double width;
        final boolean ownEyes;
        @Nullable RefAuraFx.Body aura;
        final List<FlameStance> stances = new ArrayList<>();
        @Nullable WrittenBody write;
        boolean whole;

        Flame(long seed, Vec3 feet, double height, double width, boolean ownEyes) {
            this.seed = seed;
            this.feet = feet;
            this.height = height;
            this.width = width;
            this.ownEyes = ownEyes;
        }
    }

    private static final Map<Long, Flame> FLAMES = new LinkedHashMap<>();

    private AuraFlames() {}

    /** For the aura's own drawing: something else lets this body's flame stand now, so it hands it in ({@link #aura}). */
    public static boolean claimed(int entityId, float partial) {
        for (Claim claim : CLAIMS) {
            if (claim.stands(entityId, partial)) {
                return true;
            }
        }
        return false;
    }

    /** The aura that is up on this body, instead of being drawn by itself. */
    public static void aura(RefAuraFx.Body aura) {
        flame(aura.seed(), aura.feet(), aura.h(), aura.w(), false).aura = aura;
    }

    /**
     * Whether the aura is up on this body in this frame. Only for an effect that claims the body ({@link #claimed}), while the
     * effects are collected: the aura, which looks through the level's bodies once a frame, has handed in those by then.
     */
    public static boolean auraIsUp(int entityId) {
        Flame flame = FLAMES.get((long) entityId);
        return flame != null && flame.aura != null;
    }

    /** The flame stands like this on a body; on the viewer's own, seen through its eyes, in the picture's lower corners. */
    public static void stand(RealFxFrame frame, Entity body, FlameStance stance) {
        Minecraft mc = Minecraft.getInstance();
        boolean ownEyes = body == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
        Vec3 feet = body.getPosition(FxShapes.drawnTick(body, frame.partial()));
        flame(body.getId(), feet, body.getBbHeight(), body.getBbWidth(), ownEyes).stances.add(stance);
    }

    /**
     * The same where there is no body: a thing in the air, a place.
     *
     * @param seed its own, and none an entity's id or a write's could be: negative, and above {@link #WRITES_BELOW}
     */
    public static void stand(long seed, Vec3 feet, double height, double width, FlameStance stance) {
        flame(seed, feet, height, width, false).stances.add(stance);
    }

    /**
     * A write lets it flare up; of several on one body in one frame the youngest.
     *
     * @param entityId whose body it is, negative where there is none
     * @param whole    false in a crowd: the aura's tongues alone, without those a write adds
     */
    static void write(int entityId, WrittenBody body, boolean ownEyes, boolean whole) {
        long seed = entityId >= 0 ? entityId : WRITES_BELOW - Integer.toUnsignedLong((int) body.seed());
        Flame flame = flame(seed,new Vec3(body.x(), body.y(), body.z()), body.height(), body.width(), ownEyes);
        if (flame.write == null || body.age() < flame.write.age()) {
            flame.write = body;
            flame.whole = whole;
        }
    }

    private static Flame flame(long seed, Vec3 feet, double height, double width, boolean ownEyes) {
        return FLAMES.computeIfAbsent(seed, key -> new Flame(seed, feet, height, width, ownEyes));
    }

    static boolean any() {
        return !FLAMES.isEmpty();
    }

    static void draw(RealFxFrame frame) {
        try {
            double frameNow = FxClock.exact(frame.level(), frame.partial());
            for (Flame flame : FLAMES.values()) {
                Entity body = flame.seed >= 0L ? frame.level().getEntity((int) flame.seed) : null;
                double now = body == null ? frameNow : StoppedTime.now(body, frameNow);
                AuraFlare flare = flame.ownEyes
                        ? AuraFlare.inOwnView(flame.write, flame.stances, flame.seed, now, frame.view().width() / (double) frame.view().height())
                        : AuraFlare.of(flame.write, flame.whole, flame.stances, flame.height, flame.width, flame.seed, now,
                                flame.aura != null && flame.aura.armament(), flame.aura == null ? 0.0F : (float) flame.aura.strength());
                OverwritePasses.flame(frame.batch(), flare, flame.feet.x, flame.feet.y, flame.feet.z, flame.ownEyes);
            }
        } finally {
            FLAMES.clear();
        }
    }

    static void clear() {
        FLAMES.clear();
    }
}
