package rotp.addons.tusk.util;

public final class ExecutionAnimationClock {
    private int latest = -1;
    private float previous = -1.0F;
    private float current = -1.0F;

    public boolean active() {
        return this.latest >= 0;
    }

    public void sync(int age) {
        if (age < 0) {
            this.latest = -1;
            this.previous = this.current = -1.0F;
        } else {
            if (this.latest < 0 || age < this.latest) {
                this.previous = this.current = (float)age;
            }

            this.latest = age;
        }
    }

    public void tick(float rate) {
        if (this.active()) {
            this.previous = this.current;
            this.current = Math.min(MountedExecutionAnimation.END, this.current + Math.max(0.0F, rate));
        }
    }

    public float sample(float partial) {
        return this.previous + (this.current - this.previous) * Math.max(0.0F, Math.min(1.0F, partial));
    }
}
