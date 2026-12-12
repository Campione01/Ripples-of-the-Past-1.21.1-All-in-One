package rotp.addons.spin.power;

import java.util.Comparator;
import java.util.Optional;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.entity.GyroTeacherEntity;

public final class SpinTeachers {
    public static final double RANGE = 8.0D;
    public static final TagKey<EntityType<?>> TYPES =
            TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath(SpinAddon.MOD_ID, "spin_teachers"));

    private SpinTeachers() {}

    public static boolean canTeach(LivingEntity teacher, LivingEntity pupil) {
        return teacher != pupil && teacher.level() == pupil.level() && teacher.isAlive() && !teacher.isSpectator()
                && (teacher instanceof GyroTeacherEntity || teacher.getType().is(TYPES))
                && teacher.distanceToSqr(pupil) <= RANGE * RANGE;
    }

    public static Optional<LivingEntity> nearest(LivingEntity pupil) {
        return pupil.level().getEntitiesOfClass(LivingEntity.class, pupil.getBoundingBox().inflate(RANGE),
                teacher -> canTeach(teacher, pupil)).stream().min(Comparator.comparingDouble(pupil::distanceToSqr));
    }
}
