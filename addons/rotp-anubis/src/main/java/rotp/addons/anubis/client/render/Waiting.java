package rotp.addons.anubis.client.render;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import rotp.addons.anubis.client.render.SwordAlone.Attitude;
import rotp.addons.anubis.ground.LooseBlade;
import rotp.addons.anubis.sound.AnubisSounds;
import rotp.addons.anubis.sword.AntiqueSwordState;

/**
 * What a sword shows while it is there and nobody has it. With its blade out the spirit in it is awake: now and then a light crosses its
 * edge, and at once when somebody comes near; then its stone beats as well. In its scabbard it sleeps, and there is nothing to see.
 */
final class Waiting {
    private static final int LIGHTS_APART_TICKS = 160;
    private static final int LIGHTS_APART_UP_TO_TICKS_MORE = 80;
    private static final float LIGHT_TICKS = 12;

    private static final double NEAR_BLOCKS = 6;
    private static final int ALONE_AGAIN_AFTER_TICKS = 400;
    private static final float STONE_VOLUME = 0.55F;

    private static final int BUBBLES_APART_TICKS = 5;
    private static final int FLAKES = 5;
    private static final int FLAKES_UP_TO_MORE = 2;
    private static final int UNKNOWN = -1;

    private final int lightsApartTicks;
    private int ticks;
    private int awakeSince = UNKNOWN;
    /** When the light last set out for a reason of its own; from there on it comes again and again. */
    private int lightFrom;
    private int stirredAt = UNKNOWN;
    private int aloneForTicks = UNKNOWN;
    private int rustStage = UNKNOWN;

    /** @param number any: not all of them shall shine together */
    Waiting(int number) {
        lightsApartTicks = LIGHTS_APART_TICKS + Math.floorMod(number * 31, LIGHTS_APART_UP_TO_TICKS_MORE + 1);
    }

    /** @param rests whether it has come to its place */
    void tick(LooseBlade blade, boolean rests, Attitude attitude) {
        ticks++;
        if (!rests || !blade.isBare() || !OurModels.livesIn(blade.sword())) {
            awakeSince = UNKNOWN;
        } else if (awakeSince == UNKNOWN) {
            awakeSince = ticks;
            lightFrom = ticks;
        }
        if (isSomebodyNear(blade)) {
            if (awakeSince != UNKNOWN && aloneForTicks >= ALONE_AGAIN_AFTER_TICKS) {
                stirs(blade, attitude);
            }
            aloneForTicks = 0;
        } else {
            // Whoever finds it alone does not know for how long it has been.
            aloneForTicks = aloneForTicks == UNKNOWN ? ALONE_AGAIN_AFTER_TICKS : aloneForTicks + 1;
        }
        if (rests && blade.isBare() && blade.isInWater() && ticks % BUBBLES_APART_TICKS == 0) {
            blade.level().addParticle(ParticleTypes.BUBBLE, blade.getX(), blade.getY() + 0.05, blade.getZ(), 0, 0, 0);
        }
        rusts(blade, attitude);
    }

    private static boolean isSomebodyNear(LooseBlade blade) {
        for (Player player : blade.level().players()) {
            if (!player.isSpectator() && player.closerThan(blade, NEAR_BLOCKS)) {
                return true;
            }
        }
        return false;
    }

    private void stirs(LooseBlade blade, Attitude attitude) {
        stirredAt = ticks;
        lightFrom = ticks;
        SwordAlone.Placed placed = SwordAlone.place(blade.sword(), blade, attitude);
        Vec3 at = placed == null ? blade.position() : placed.inWorld(blade, placed.shape().grip());
        blade.level().playLocalSound(at.x, at.y, at.z, AnubisSounds.GLINT.get(), blade.getSoundSource(), STONE_VOLUME, 1, false);
    }

    /** Some of it falls off whenever it has rusted more. */
    private void rusts(LooseBlade blade, Attitude attitude) {
        int before = rustStage;
        rustStage = AntiqueSwordState.of(blade.sword()).rustStage();
        SwordAlone.Placed placed = before != UNKNOWN && rustStage > before ? SwordAlone.place(blade.sword(), blade, attitude) : null;
        if (placed != null) {
            RandomSource random = blade.level().random;
            for (int i = Grains.few(FLAKES + random.nextInt(FLAKES_UP_TO_MORE + 1)); i > 0; i--) {
                Grains.flake(placed.inWorld(blade, placed.shape().middle(random.nextFloat())), random);
            }
        }
    }

    /** How far a light has got along its edge, 0 to 1; anything else when none runs. */
    float run(float partialTick) {
        return awakeSince == UNKNOWN ? UNKNOWN : Mth.positiveModulo(ticks - lightFrom + partialTick, lightsApartTicks) / LIGHT_TICKS;
    }

    /** How long ago its stone has begun to beat for somebody who came, or less than 0. */
    float stirsTicks(float partialTick) {
        return stirredAt == UNKNOWN ? UNKNOWN : ticks - stirredAt + partialTick;
    }
}
