package rotp.addons.twoh.overwrite.past;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.monster.Zoglin;
import rotp.addons.twoh.overwrite.growth.GrowthOverwrite;

/**
 * How old a being is, as far as its kind keeps that.
 *
 * @param ticks below 0 how long it takes until it is grown, above 0 how long until it can have young again; always 0 for a
 *              kind that only knows young and grown
 */
record PastAge(boolean young, int ticks) {
    static final PastAge GROWN = new PastAge(false, 0);
    static final Codec<PastAge> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.fieldOf("young").forGetter(PastAge::young),
            Codec.INT.optionalFieldOf("ticks", 0).forGetter(PastAge::ticks)
    ).apply(instance, PastAge::new));

    /** Whether it is not so yet and its kind can be; a frog that is young is a tadpole. */
    static boolean canBecome(Mob mob, boolean young) {
        return GrowthOverwrite.canApply(mob, young ? "baby" : "adult");
    }

    static PastAge of(Mob mob) {
        return new PastAge(mob.isBaby(), mob instanceof AgeableMob ageable ? ageable.getAge() : 0);
    }

    static PastAge newborn(Mob mob) {
        return new PastAge(true, mob instanceof AgeableMob ? AgeableMob.BABY_START_AGE : 0);
    }

    void put(Mob mob) {
        if (mob instanceof AgeableMob ageable) {
            ageable.setAge(ticks);
            return;
        }
        mob.setBaby(young);
        // The game makes a zoglin weak when it becomes young, and leaves it weak when it is grown again.
        AttributeInstance attack = young || !(mob instanceof Zoglin) ? null : mob.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attack != null) attack.setBaseValue(DefaultAttributes.getSupplier(EntityType.ZOGLIN).getBaseValue(Attributes.ATTACK_DAMAGE));
    }

    /** What time has made of it. */
    PastAge after(long elapsedTicks) {
        if (ticks == 0) return this;
        long now = ticks < 0 ? Math.min(0, ticks + elapsedTicks) : Math.max(0, ticks - elapsedTicks);
        return new PastAge(now < 0, (int) now);
    }

    /** Whether it has neither changed its age by other means since nor had young. */
    boolean isStill(PastAge present) {
        return present.young == young && (ticks > 0 || present.ticks <= 0);
    }
}
