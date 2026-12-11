package rotp.addons.tusk.client.act1;

import java.util.WeakHashMap;
import net.minecraft.world.entity.LivingEntity;

public final class DrillNailSpin {
    public static final float IDLE_SPEED = 0.7707196F;
    private static final WeakHashMap<LivingEntity, DrillNailSpin.Phase[]> PHASES = new WeakHashMap<>();

    private DrillNailSpin() {
    }

    public static float speed(boolean charging, float chargeTicks) {
        float full = 35.0F;
        return 0.7707196F * (1.0F + (charging ? Math.max(0.0F, Math.min(full, chargeTicks)) / full : 0.0F));
    }

    public static float angle(LivingEntity owner, int slot, float ticks, boolean charging, int chargeTicks) {
        DrillNailSpin.Phase[] phases = PHASES.computeIfAbsent(owner, e -> new DrillNailSpin.Phase[10]);
        int index = Math.max(0, Math.min(9, slot));
        if (phases[index] == null) {
            phases[index] = new DrillNailSpin.Phase();
        }

        return phases[index].sample(ticks, speed(charging, (float)chargeTicks + ticks - (float)Math.floor((double)ticks)));
    }

    public static final class Phase {
        private double angle;
        private float time = Float.NaN;
        private float previousSpeed;

        public float sample(float ticks, float speed) {
            if (!Float.isNaN(this.time) && !(ticks < this.time)) {
                this.angle = this.angle + (double)((ticks - this.time) * (this.previousSpeed + speed)) * 0.5;
            } else {
                this.angle = (double)(ticks * 0.7707196F);
            }

            this.time = ticks;
            this.previousSpeed = speed;
            this.angle %= Math.PI * 2;
            return (float)this.angle;
        }
    }
}
