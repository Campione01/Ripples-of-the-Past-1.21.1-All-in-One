package rotp.addons.twoh.client.selfoverwrite;

import static rotp.addons.twoh.selfoverwrite.SelfOverwriteMoment.smooth;

import java.util.List;

import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.client.canonfx.CanonRandom;
import rotp.addons.twoh.client.canonfx.bolt.real.ElectricColours;
import rotp.addons.twoh.client.canonfx.bolt.real.ElectricSink;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteMoment;

/**
 * The light of the act, violet black as the Stand's aura: while it charges, it wells up from under the hand and dark dust is
 * drawn into the palm; at the write a little of it flies off. (The star is RealTrueHit's.) Nothing of it bends the body.
 * Pure functions of time into an {@link ElectricSink}, so that the tests can record them; positions in the world, colours
 * linear, times ticks.
 */
final class SelfOverwriteLight {
    static final float[] LITE = ElectricColours.hexUnit(SelfOverwriteHandView.LITE);
    static final float[] INK = ElectricColours.hexLinear(SelfOverwriteHandView.INK);

    static final float MOTE_TICKS = 11.0F;
    static final float MOTE_EVERY_TICKS = 1.1F;
    static final float MOTE_FIRST_TICK = 2.0F;
    static final int DUST_COUNT = 10;
    /** RealTrueHit's scale the star is drawn at; a {@link Look} makes that picture smaller as a whole. */
    static final float STAR_SCALE = 0.65F;
    /** How much brighter the light behind the user's own hand is while the one on their palm flares. */
    static final float OWN_FLARE = 0.3F;
    /** Violet is seen as light only while it is weak, and the aura is no lamp: so much of what gold would give. */
    private static final float GLOW_SHARE = 0.5F;
    private static final float LAMP_SHARE = 0.35F;
    /** The dark round a line of light, 0 to 1. */
    private static final float DARK_ROUND = 0.5F;
    private static final double DUST_DRAG = 0.86;

    private SelfOverwriteLight() {}

    /** A point of the line of light along the hand, in blocks from the palm (right, up, out), with its strength there. */
    record RimPoint(double x, double y, double z, float strength) {}

    /**
     * Where the light is.
     *
     * @param palm  its middle
     * @param right unit axes of what the hand lies on: to its right as seen from before it, up, and out of it
     * @param size  1 for a body of a player's size; every length of the picture is multiplied by it
     */
    record Place(Vec3 palm, Vec3 right, Vec3 up, Vec3 out, double size) {
        Vec3 at(double x, double y, double z) {
            return palm.add(right.scale(x * size)).add(up.scale(y * size)).add(out.scale(z * size));
        }

        Place movedTo(Vec3 newPalm) {
            return new Place(newPalm, right, up, out, size);
        }
    }

    /**
     * How strong the parts are in one view of the act.
     *
     * @param core      the round glow at the palm
     * @param rim       the line of light along the hand
     * @param rimWidth  its glow's width, as a multiple
     * @param reach     how far away the drawn-in dust begins, as a multiple
     * @param dust      the size of a speck of dust, as a multiple
     * @param star      the size of the star at the write, as a multiple; 0 for none
     * @param starLift  how far out of the chest the star stands, in blocks
     */
    record Look(float core, float rim, float rimWidth, float reach, float dust, float star, float starLift) {}

    /** Seen by others and by the user from outside; no hand on the chest. */
    static final Look OUTSIDE = new Look(0.45F, 1.0F, 1.0F, 1.0F, 1.0F, 0.67F, 0.05F);
    static final Look NO_HAND = new Look(0.6F, 0.0F, 1.0F, 1.0F, 1.0F, 0.67F, 0.05F);
    /** The user's own eyes: no star, the light on their palm flares instead. */
    static final Look OWN_EYES = new Look(0.0F, 0.65F, 1.4F, 0.6F, 0.55F, 0.0F, 0.0F);
    /** The Stand's fist, from outside and before the user's own eyes. */
    static final Look FIST = new Look(0.0F, 0.0F, 1.0F, 1.0F, 1.0F, 0.67F, 0.05F);
    static final Look FIST_OWN_EYES = new Look(0.0F, 0.0F, 1.0F, 0.6F, 0.7F, 0.46F, 0.0F);

    /**
     * The charge at this moment.
     *
     * @param light the light's strength where it is drawn: 0 to 1 (outside it waits for the hand, {@link #whenLaid}), over
     *              1 only in a flare
     * @param lamp  where the light falls on the surroundings from
     */
    static void charge(ElectricSink out, SelfOverwriteAct act, SelfOverwriteMoment moment, float light, Place place,
                       List<RimPoint> rim, Look look, Vec3 lamp, long seed) {
        if (light > 0.0F) {
            double s = place.size();
            if (look.core() > 0.0F) {
                glow(out, place.palm(), (0.040F + 0.030F * light) * s, LITE, (0.9F + 3.3F * light) * look.core() * GLOW_SHARE);
            }
            float swell = (float) Math.pow(light, 1.3) * look.rim();
            for (int j = 0; j + 1 < rim.size() && look.rim() > 0.0F; j++) {
                RimPoint a = rim.get(j);
                RimPoint b = rim.get(j + 1);
                float flicker = 1.0F + 0.12F * (float) Math.sin(moment.ticks() * 0.9F + j * 1.7F);
                line(out, place.at(a.x(), a.y(), a.z()), place.at(b.x(), b.y(), b.z()), 0.9F * swell * flicker, 0.022 * s,
                        (0.05F * look.rim() + 1.02F * swell) * flicker, (0.030 + 0.022 * light) * look.rimWidth() * s,
                        a.strength(), b.strength());
            }
            out.light(lamp.x, lamp.y, lamp.z, LITE[0], LITE[1], LITE[2], (0.15F + 1.05F * light) * LAMP_SHARE, 0.35F, 2.2F);
        }
        motes(out, act, moment, place, look, seed);
    }

    /** Outside, the light shows as soon as the hand is on the chest to hide its middle. */
    static float whenLaid(SelfOverwriteAct act, SelfOverwriteMoment moment) {
        return moment.light() * smooth((moment.clipTicks() - act.laidTick() + 2.0F) / 3.0F);
    }

    /** Dark dust with a violet glint, drawn into the palm; the last of it arrives before the write. */
    private static void motes(ElectricSink out, SelfOverwriteAct act, SelfOverwriteMoment moment, Place place, Look look,
                              long seed) {
        float t = moment.ticks();
        for (int i = (int) Math.max(0.0, Math.ceil((t - MOTE_FIRST_TICK - MOTE_TICKS) / MOTE_EVERY_TICKS)); ; i++) {
            float born = MOTE_FIRST_TICK + i * MOTE_EVERY_TICKS;
            if (born > moment.clipTicks() || born + MOTE_TICKS > act.chargeTicks()) {
                return;
            }
            float x = (t - born) / MOTE_TICKS;
            if (x >= 1.0F) {
                continue;
            }
            CanonRandom random = new CanonRandom(seed * 1000003L + i * 7919L + 17L);
            double angle = 2.0 * Math.PI * random.f();
            double radius = (0.30 + 0.26 * random.f()) * look.reach();
            double turn = (0.7 + 0.7 * random.f()) * (i % 2 == 0 ? -1.0 : 1.0);
            double ahead = 0.05 + 0.16 * random.f();
            double left = 1.0 - Math.pow(x, 1.7);
            angle += turn * x;
            float strength = smooth(x * 4.0F) * (1.0F - smooth((x - 0.85F) / 0.15F)) * moment.fade();
            double size = (0.008 + 0.006 * random.f()) * look.dust() * place.size();
            Vec3 p = place.at(Math.cos(angle) * radius * left, Math.sin(angle) * radius * left, ahead * left);
            out.flake(p.x, p.y, p.z, (float) size, (float) (angle * 2.0), INK[0], INK[1], INK[2], 0.85F * strength, 0.02F, true);
            out.flakeGlow(p.x, p.y, p.z, (float) (0.7 * size), (float) (angle * 2.0), LITE[0], LITE[1], LITE[2], 0.9F * strength);
        }
    }

    /** What the write leaves: dust that flies off and sinks. */
    static void written(ElectricSink out, SelfOverwriteMoment moment, Look look, Place place, long seed) {
        float age = moment.sinceWrite();
        if (age < 0.0F) {
            return;
        }
        double s = place.size();
        for (int j = 0; j < DUST_COUNT; j++) {
            CanonRandom random = new CanonRandom(seed * 6151L + j * 104729L + 3L);
            double angle = 2.0 * Math.PI * (j + random.f()) / DUST_COUNT;
            double speed = 0.045 + 0.06 * random.f();
            double forward = 0.25 + 0.6 * random.f();
            float life = SelfOverwriteMoment.DUST_TICKS - 7.0F + 7.0F * random.f();
            float x = age / life;
            if (x >= 1.0F) {
                continue;
            }
            double run = speed * (1.0 - Math.pow(DUST_DRAG, age)) / (1.0 - DUST_DRAG);
            double sunk = 0.0011 * age * age;
            Vec3 p = place.at(Math.cos(angle) * run, Math.sin(angle) * run * 0.8 + 0.12 * run - sunk, 0.04 + forward * run);
            float size = (float) ((0.009 + 0.007 * random.f()) * look.dust() * s);
            float turned = (float) (angle + (0.2 + 0.3 * random.f()) * age);
            float left = 1.0F - smooth((x - 0.45F) / 0.55F);
            out.flake(p.x, p.y, p.z, size, turned, INK[0], INK[1], INK[2], 0.9F * left, 0.02F, true);
            out.flakeGlow(p.x, p.y, p.z, size * 0.7F, turned, LITE[0], LITE[1], LITE[2],
                    1.1F * left * (float) Math.pow(1.0 - x, 1.5));
        }
    }

    private static void glow(ElectricSink out, Vec3 at, double radius, float[] colour, float intensity) {
        out.glow(at.x, at.y, at.z, (float) radius, colour[0], colour[1], colour[2], intensity);
    }

    private static void line(ElectricSink out, Vec3 a, Vec3 b, float core, double coreWidth, float glow, double glowWidth,
                             float from, float to) {
        out.ribbon(a.x, a.y, a.z, b.x, b.y, b.z, LITE[0], LITE[1], LITE[2], core, (float) coreWidth, LITE[0], LITE[1], LITE[2], glow,
                (float) glowWidth, INK[0], INK[1], INK[2], DARK_ROUND, from, to);
    }
}
