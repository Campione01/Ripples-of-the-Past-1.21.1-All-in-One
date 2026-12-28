package rotp.addons.twoh.client.canonfx.overwrite.lasting;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.overwrite.real.AuraFlames;
import rotp.addons.twoh.client.canonfx.overwrite.real.FlameStance;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;

/**
 * A write that is being charged. On oneself the tongues of the Stand's aura grow with it and stand once it is ready; at
 * anybody else a little of its light gathers before the breast, and the ground under them darkens. Let go or broken off it
 * falls back within {@link #FALLS_TICKS}. Who charges what, and how far it is, is ChargeRings'.
 */
@OnlyIn(Dist.CLIENT)
public final class RealCharge extends LastingItem {
    public static final RealCharge INSTANCE = new RealCharge();
    /** So many ticks after its end the last of a charge is gone; what is written flares up meanwhile. */
    public static final int FALLS_TICKS = 4;
    /** So many of the nearest targets have the dark ground, which fills much of the screen; the light at the breast has every one. */
    private static final int DARK_GROUNDS = 8;
    /** The rays of light before the breast: beside one another, and how high they lick, in blocks. */
    private static final float[] RAY_ACROSS = {-0.10F, 0.0F, 0.10F};
    private static final float[] RAY_HIGH = {0.36F, 0.55F, 0.36F};
    private static final float RAY_WIDE = 0.15F;
    private static final float PLAYER_HEIGHT = 1.8F;

    private final Tongues tongues = new Tongues();
    private Source source = partial -> List.of();

    /**
     * One target of a running charge, in one frame.
     *
     * @param body     null for a block
     * @param chest    where the light gathers, in the world; {@code feet} where it touches the ground
     * @param width    in blocks, as is the height
     * @param level    0 to 1: how far the charge is, or was when it ended
     * @param fade     1 while it lasts, then down to 0
     * @param onItself its own user charges it for themself
     */
    public record Target(@Nullable Entity body, Vec3 chest, Vec3 feet, float width, float height, float level, float fade,
            boolean onItself) {}

    /** ChargeRings: the targets to be seen now. */
    public interface Source {
        List<Target> targets(float partial);
    }

    private RealCharge() {
        super(RealFx.Item.CHARGE);
    }

    public void from(Source source) {
        this.source = source;
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return !source.targets(0.0F).isEmpty();
    }

    @Override
    public boolean stands(int entityId, float partial) {
        for (Target target : source.targets(partial)) {
            if (target.onItself() && target.body() != null && target.body().getId() == entityId) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void collect(RealFxFrame frame) {
        tongues.begin(frame.now());
        List<Target> others = new ArrayList<>();
        for (Target target : source.targets(frame.partial())) {
            if (target.onItself() && target.body() != null) {
                AuraFlames.stand(frame, target.body(), stance(target, AuraFlames.auraIsUp(target.body().getId())));
            } else {
                others.add(target);
            }
        }
        others.sort(Comparator.comparingDouble(target -> target.chest().distanceToSqr(frame.camera())));
        for (int rank = 0; rank < others.size(); rank++) {
            gathers(frame, others.get(rank), rank < DARK_GROUNDS);
        }
        tongues.draw(frame.batch());
    }

    /** The targets to be seen in this frame, for either style. */
    public List<Target> targets(float partial) {
        return source.targets(partial);
    }

    /** How the flame stands on whoever charges for themself; {@code auraIsUp}: the Stand's aura burns on them besides. */
    public static FlameStance stance(Target target, boolean auraIsUp) {
        float k = smooth(target.level());
        // the aura that is up grows from what it is, and goes back to it
        float longer = auraIsUp ? 1.0F + 0.30F * k * target.fade() : 0.45F + 0.85F * k;
        float fuller = auraIsUp ? 1.0F + 0.10F * k * target.fade() : 0.75F + 0.35F * k;
        float strength = (0.20F + 0.65F * k) * smooth(8.0F * target.level()) * target.fade();
        return FlameStance.of(strength).withLength(longer).withWidth(fuller).withBreath(0.75F * k * target.fade());
    }

    /** @param dark the ground under them darkens as well */
    private void gathers(RealFxFrame frame, Target target, boolean dark) {
        float breath = 0.88F + 0.12F * (float) Math.sin(0.21 * frame.now());
        float much = smooth(target.level()) * target.fade() * breath;
        float round = Math.max(target.width() / 0.6F, 0.7F);
        if (dark) {
            Vec3 feet = target.feet();
            frame.batch().scorch(frame.rx(feet.x), frame.ry(feet.y), frame.rz(feet.z), 1.6F * round, 0.6F, 0.15F * round, 1.25F * round,
                    1.1F, 1.3F, 0.006F * frame.now(), 0.70F * much);
        }
        Vec3 chest = target.chest();
        Vec3 toEye = frame.camera().subtract(chest).multiply(1.0, 0.0, 1.0).normalize();
        Vec3 before = chest.add(toEye.scale(0.5 * target.width() + 0.10));
        Vector3f right = frame.view().right();
        float size = Math.min(target.height() / PLAYER_HEIGHT, 2.5F);
        for (int i = 0; i < RAY_ACROSS.length; i++) {
            float across = size * RAY_ACROSS[i];
            float sway = 0.05F * size * (float) Math.sin(0.17 * frame.now() + 2.1 * i);
            float high = size * RAY_HIGH[i];
            Vector3f root = new Vector3f(frame.rx(before.x), frame.ry(before.y), frame.rz(before.z)).fma(across, right);
            Vector3f mid = new Vector3f(root).add(0.0F, 0.5F * high, 0.0F).fma(sway, right);
            Vector3f tip = new Vector3f(root).add(0.0F, high, 0.0F).fma(across - sway, right);
            tongues.add(root, mid, tip, size * RAY_WIDE, 0.62F * much, 2.3F * i);
        }
    }

    @Override
    public void close() {
        tongues.close();
    }
}
