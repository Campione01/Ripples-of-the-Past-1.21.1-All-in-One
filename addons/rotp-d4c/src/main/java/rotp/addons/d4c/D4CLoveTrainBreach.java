package rotp.addons.d4c;

import javax.annotation.Nullable;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;

/**
 * SBR chapter 86, "Tusk ACT4 forces the dimensional wall open" (R773, our own addition). Love Train cancels every hit
 * on its user and refuses every harmful effect; what still reaches him was let through by an add-on (Spin's perfect
 * Golden Spin) and is not known here. Where such a hit or harm first meets the user, his wall of light is drawn
 * forced open: a patch of D4C's gold light with a gap pushed open in it, the gap in space behind, and the light's sound.
 */
public final class D4CLoveTrainBreach {
    /** How long a breach stays open after the last crossing; a new one is drawn only after it closed. */
    public static final int OPEN_TICKS = 40;

    private static final String OPEN_UNTIL = "rotp_d4c.love_train.breach_open_until";
    private static final double WALL_HALF_WIDTH = 1.0D;
    private static final double WALL_HALF_HEIGHT = 1.25D;
    private static final double WALL_STEP = 0.25D;
    private static final double GAP_HALF_WIDTH = 0.45D;
    private static final double GAP_HALF_HEIGHT = 0.6D;
    private static final int RIM_POINTS = 20;
    private static final double RIM_SPEED = 0.03D;

    private D4CLoveTrainBreach() {}

    /** Run last: a hit on a Love Train user that is still standing crossed the wall. Damage over time with no one behind it draws nothing. */
    static void onIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity user = event.getEntity();
        Entity from = contactFrom(event.getSource());
        if (!event.isCanceled()
                && from != null
                && event.getAmount() > 0.0F
                && user.level() instanceof ServerLevel level
                && user.hasEffect(D4CAddon.LOVE_TRAIN)) {
            breach(level, user, from);
        }
    }

    /** A harmful effect only lands on a Love Train user when something let it cross. */
    static void onEffectAdded(MobEffectEvent.Added event) {
        LivingEntity user = event.getEntity();
        MobEffectInstance effect = event.getEffectInstance();
        if (event.getOldEffectInstance() == null
                && user.level() instanceof ServerLevel level
                && effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL
                && user.hasEffect(D4CAddon.LOVE_TRAIN)) {
            breach(level, user, event.getEffectSource());
        }
    }

    /**
     * Draws the breach where the contact from {@code from} meets the user's wall, unless one is still open; every
     * crossing keeps it open for OPEN_TICKS. Returns whether a breach was drawn now.
     */
    public static boolean breach(
            ServerLevel level, LivingEntity user, @Nullable Entity from) {
        long now = level.getGameTime();
        long openUntil = user.getPersistentData().getLong(OPEN_UNTIL);
        user.getPersistentData().putLong(OPEN_UNTIL, now + OPEN_TICKS);
        if (now <= openUntil) {
            return false;
        }
        draw(level, user, from);
        return true;
    }

    @Nullable
    private static Entity contactFrom(DamageSource source) {
        return source.getDirectEntity() != null
                ? source.getDirectEntity()
                : source.getEntity();
    }

    private static void draw(
            ServerLevel level, LivingEntity user, @Nullable Entity from) {
        Vec3 centre = user.position().add(0.0D, user.getBbHeight() * 0.5D, 0.0D);
        Vec3 toward = from != null && from != user
                ? from.position().subtract(user.position())
                : user.getLookAngle();
        toward = new Vec3(toward.x, 0.0D, toward.z);
        if (toward.lengthSqr() < 1.0E-6D) {
            toward = new Vec3(0.0D, 0.0D, 1.0D);
        }
        toward = toward.normalize();
        Vec3 side = new Vec3(-toward.z, 0.0D, toward.x);
        Vec3 contact = centre.add(toward.scale(user.getBbWidth() * 0.5D + 0.6D));

        // the patch of the wall of light the contact struck, with the gap already forced into it
        for (double across = -WALL_HALF_WIDTH; across <= WALL_HALF_WIDTH + 1.0E-6D; across += WALL_STEP) {
            for (double up = -WALL_HALF_HEIGHT; up <= WALL_HALF_HEIGHT + 1.0E-6D; up += WALL_STEP) {
                double a = across / GAP_HALF_WIDTH;
                double b = up / GAP_HALF_HEIGHT;
                if (a * a + b * b < 1.0D) {
                    continue;
                }
                Vec3 at = contact.add(side.scale(across)).add(0.0D, up, 0.0D);
                level.sendParticles(D4CAddon.GOLD_LIGHT.get(), at.x, at.y, at.z, 0, 0.0D, 0.0D, 0.0D, 1.0D);
            }
        }
        // the rim of the gap, pushed outwards: the wall being forced open
        for (int index = 0; index < RIM_POINTS; index++) {
            double angle = index * Math.PI * 2.0D / RIM_POINTS;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            Vec3 at = contact.add(side.scale(cos * GAP_HALF_WIDTH)).add(0.0D, sin * GAP_HALF_HEIGHT, 0.0D);
            Vec3 push = side.scale(cos * RIM_SPEED).add(0.0D, sin * RIM_SPEED, 0.0D);
            level.sendParticles(D4CAddon.GOLD_LIGHT.get(), at.x, at.y, at.z, 0, push.x, push.y, push.z, 1.0D);
        }
        // the gap in space behind it, as D4C's own crossings show it
        level.sendParticles(ParticleTypes.PORTAL, contact.x, contact.y, contact.z,
                16, GAP_HALF_WIDTH * 0.4D, GAP_HALF_HEIGHT * 0.4D, GAP_HALF_WIDTH * 0.4D, 0.4D);
        level.playSound(null, contact.x, contact.y, contact.z,
                D4CAddon.D4C_LIGHT.get(), SoundSource.PLAYERS, 1.0F, 0.5F);
    }
}
