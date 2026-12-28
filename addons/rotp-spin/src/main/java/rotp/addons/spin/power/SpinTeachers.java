package rotp.addons.spin.power;

import java.util.Comparator;
import java.util.Optional;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.config.SpinConfig;
import rotp.addons.spin.entity.SpinMasterEntity;

public final class SpinTeachers {
    public static final TagKey<EntityType<?>> TYPES =
            TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath(SpinAddon.MOD_ID, "spin_teachers"));

    private SpinTeachers() {}

    public static boolean canTeach(LivingEntity teacher, LivingEntity pupil) {
        double range = SpinConfig.MASTER_TEACHING_RANGE.get();
        return teacher != pupil && teacher.level() == pupil.level() && teacher.isAlive() && !teacher.isSpectator()
                && (teacher instanceof SpinMasterEntity || teacher.getType().is(TYPES))
                && teacher.distanceToSqr(pupil) <= range * range;
    }

    public static Optional<LivingEntity> nearest(LivingEntity pupil) {
        return pupil.level().getEntitiesOfClass(LivingEntity.class, pupil.getBoundingBox().inflate(SpinConfig.MASTER_TEACHING_RANGE.get()),
                teacher -> canTeach(teacher, pupil)).stream().min(Comparator.comparingDouble(pupil::distanceToSqr));
    }
}
