package rotp.addons.twoh.overwrite;

import java.util.List;
import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteStates.StateRecord;
import virtuoel.pehkui.api.ScaleModifiers;
import virtuoel.pehkui.api.ScaleRegistries;
import virtuoel.pehkui.api.ScaleType;
import virtuoel.pehkui.api.ScaleTypes;
import virtuoel.pehkui.api.TypedScaleModifier;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

/** The inscribed size is a Pehkui contribution independent of other stands and persistent in the overwrite ledger. */
public final class BodyScaleOverwrite {
    private static final ResourceLocation OPERATION = id("attr/scale");
    private static final ResourceLocation NATIVE_SCALE = ResourceLocation.withDefaultNamespace("generic.scale");
    static final ResourceLocation SCALE_ID = id("overwrite_body_scale");
    private static ScaleType type;

    private BodyScaleOverwrite() {}

    static void register() {
        var modifier = ScaleRegistries.register(ScaleRegistries.SCALE_MODIFIERS, SCALE_ID,
                new TypedScaleModifier(() -> type, 511.0F));
        type = ScaleRegistries.register(ScaleRegistries.SCALE_TYPES, SCALE_ID, ScaleType.Builder.create()
                .defaultTickDelay(1).defaultMinPositiveScale(0.0625F).defaultMaxPositiveScale(16F)
                .defaultPersistence(false).affectsDimensions().addDependentModifier(modifier)
                .addDependentModifier(ScaleModifiers.BASE_MULTIPLIER)
                .addDependentModifier(ScaleModifiers.BASE_DIVISOR)
                .addDependentModifier(ScaleModifiers.WIDTH_MULTIPLIER)
                .addDependentModifier(ScaleModifiers.HEIGHT_MULTIPLIER)
                .addDependentModifier(ScaleModifiers.MOTION_MULTIPLIER)
                .addDependentModifier(ScaleModifiers.MOTION_DIVISOR)
                .addDependentModifier(ScaleModifiers.REACH_MULTIPLIER)
                .build());
        ScaleTypes.BASE.getDefaultBaseValueModifiers().add(modifier);
    }

    static boolean is(StateRecord record) {
        return record.handler() == Handler.ATTRIBUTE && OPERATION.equals(record.operation());
    }

    private static float factor(double percent) {
        return (float) (1 + percent / 100);
    }

    public static boolean canFit(LivingEntity target, OverwriteOperationDefinition definition, String option, double magnitude) {
        if (definition.handler() == Handler.ATTRIBUTE && OPERATION.equals(definition.id())) {
            return landing(target, (double) factor(magnitude) / type.getScaleData(target).getScale()) != null;
        }
        if (definition.handler() == Handler.ATTR_SET && NATIVE_SCALE.toString().equals(option)) {
            var instance = RegistryAttributes.instance(target, NATIVE_SCALE);
            return instance != null && landing(target, RegistryAttributes.desired(instance, NATIVE_SCALE,
                    definition.attributeInput(), magnitude) / instance.getValue()) != null;
        }
        return true;
    }

    static boolean prepareWrite(LivingEntity target, StateRecord record) {
        if (is(record)) return prepareGrowth(target, factor(record.magnitude()));
        if (record.handler() != Handler.ATTR_SET || !NATIVE_SCALE.toString().equals(record.option())) return true;
        var instance = RegistryAttributes.instance(target, NATIVE_SCALE);
        if (instance == null || record.modifiers().isEmpty()) return false;
        var probe = RegistryAttributes.baseline(instance, NATIVE_SCALE);
        probe.addOrUpdateTransientModifier(new AttributeModifier(ValueOverwrites.modifierId(NATIVE_SCALE),
                record.modifiers().getFirst().amount(), AttributeModifier.Operation.ADD_VALUE));
        return prepareRatio(target, probe.getValue() / instance.getValue());
    }

    static void attach(LivingEntity target, StateRecord record) {
        float next = factor(record.magnitude());
        if (target.level() instanceof ServerLevel level && level.getEntity(target.getUUID()) == target) {
            prepareGrowth(target, next);
        }
        type.getScaleData(target).setScale(next);
    }

    static void detach(LivingEntity target) {
        if (OverwriteStates.records(target).stream().noneMatch(BodyScaleOverwrite::is)) {
            // Restoration must clear our contribution even when no nearby landing is available.
            prepareGrowth(target, 1);
            type.getScaleData(target).resetScale();
        }
    }

    private static boolean prepareGrowth(LivingEntity target, float next) {
        return prepareRatio(target, (double) next / type.getScaleData(target).getScale());
    }

    private static boolean prepareRatio(LivingEntity target, double ratio) {
        if (ratio <= 1) return true;
        Vec3 feet = landing(target, ratio);
        if (feet == null) return false;
        var level = target.level();
        if (target.isPassenger()) {
            target.stopRiding();
            if (target.isPassenger() || target.level() != level || !target.isAlive()) return false;
            Vec3 dismounted = landing(target, ratio);
            if (dismounted != null) feet = dismounted;
        }
        if (!feet.equals(target.position())) {
            if (target instanceof ServerPlayer player) {
                player.teleportTo(feet.x, feet.y, feet.z);
            } else {
                target.moveTo(feet.x, feet.y, feet.z, target.getYRot(), target.getXRot());
            }
            target.setDeltaMovement(Vec3.ZERO);
        }
        return true;
    }

    @Nullable
    private static Vec3 landing(LivingEntity target, double ratio) {
        if (!(target.level() instanceof ServerLevel level)) return null;
        Vec3 feet = target.position();
        if (ratio <= 1) return feet;
        // The live hitbox already includes Pehkui's other contributions and the current pose.
        AABB box = target.getBoundingBox();
        double halfWidth = box.getXsize() * ratio / 2;
        double halfDepth = box.getZsize() * ratio / 2;
        double height = box.getYsize() * ratio;
        AABB footprint = new AABB(-halfWidth, 0, -halfDepth, halfWidth, height, halfDepth);
        AABB grown = footprint.move(feet);
        if (level.getWorldBorder().isWithinBounds(grown)
                && grown.minY >= level.getMinBuildHeight() && grown.maxY <= level.getMaxBuildHeight()
                && level.hasChunksAt(BlockPos.containing(grown.minX, grown.minY, grown.minZ),
                        BlockPos.containing(grown.maxX, grown.maxY, grown.maxZ))
                && level.noBlockCollision(target, grown)) {
            return feet;
        }
        return PositionLanding.find(level, feet, footprint, target, target.getVehicle(), List.of());
    }
}
