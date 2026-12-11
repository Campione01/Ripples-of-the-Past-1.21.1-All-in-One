package rotp.addons.twoh.client.blackhole;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * The two loops the client plays (BLACKHOLE-FX.md 8): the charge's, on the caster, and the hole's, on the hole. Each is
 * a moving instance whose volume the effect sets by fading; it stops itself once a fade to silence ends. The one-shot
 * sounds (form, consume, collapse, dissipate) are the server's and never played here. Names come from sounds.json; a
 * name it lacks stays silent.
 */
@OnlyIn(Dist.CLIENT)
final class BlackHoleSounds {
    static final ResourceLocation CHARGE = TheWorldOverHeavenAddon.id("twoh.black_hole_charge");
    static final ResourceLocation LOOP = TheWorldOverHeavenAddon.id("twoh.black_hole_loop");
    private static final RandomSource RANDOM = RandomSource.create();

    private BlackHoleSounds() {}

    /** Starts a loop on {@code entity}, or at {@code at} when it has none; null when the sound is not registered. */
    @Nullable
    static Loop start(ResourceLocation event, @Nullable Entity entity, Vec3 at) {
        SoundManager sounds = Minecraft.getInstance().getSoundManager();
        if (sounds.getSoundEvent(event) == null) {
            return null;
        }
        Loop loop = new Loop(SoundEvent.createVariableRangeEvent(event), entity, at);
        sounds.play(loop);
        return loop;
    }

    static final class Loop extends AbstractTickableSoundInstance {
        @Nullable private Entity entity;
        private float level = 1.0F;
        private float goal = 1.0F;
        private float step;
        private boolean stopWhenSilent;

        private Loop(SoundEvent event, @Nullable Entity entity, Vec3 at) {
            super(event, SoundSource.PLAYERS, RANDOM);
            this.entity = entity;
            this.looping = true;
            this.delay = 0;
            this.attenuation = SoundInstance.Attenuation.LINEAR;
            this.relative = false;
            this.volume = 1.0F;
            Vec3 p = entity != null ? entity.position() : at;
            this.x = p.x;
            this.y = p.y;
            this.z = p.z;
        }

        /** Fades to {@code target} over {@code ticks}; {@code thenStop} ends the sound when it reaches silence. */
        void fadeTo(float target, int ticks, boolean thenStop) {
            goal = target;
            step = Math.abs(target - level) / Math.max(1, ticks);
            stopWhenSilent = thenStop;
            if (ticks <= 0) {
                level = target;
            }
        }

        void follow(@Nullable Entity e, Vec3 at) {
            entity = e;
            if (e == null) {
                x = at.x;
                y = at.y;
                z = at.z;
            }
        }

        boolean fadingOut() {
            return stopWhenSilent;
        }

        void stopNow() {
            stop();
        }

        @Override
        public void tick() {
            if (entity != null) {
                if (entity.isRemoved()) {
                    entity = null;
                } else {
                    x = entity.getX();
                    y = entity.getY() + entity.getBbHeight() * 0.5;
                    z = entity.getZ();
                }
            }
            if (level < goal) {
                level = Math.min(goal, level + step);
            } else if (level > goal) {
                level = Math.max(goal, level - step);
            }
            volume = level;
            if (stopWhenSilent && level <= 0.0F) {
                stop();
            }
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }
    }
}
