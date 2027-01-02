package rotp.addons.twoh.overwrite;

import java.util.List;
import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteStates.StateRecord;
import rotp.core.api.world.FinishedChunks;
import virtuoel.pehkui.api.ScaleModifiers;
import virtuoel.pehkui.api.ScaleRegistries;
import virtuoel.pehkui.api.ScaleType;
import virtuoel.pehkui.api.ScaleTypes;
import virtuoel.pehkui.api.TypedScaleModifier;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

/** The inscribed size is a Pehkui contribution independent of other stands and persistent in the overwrite ledger. */
public final class BodyScaleOverwrite {
    private static final ResourceLocation OPERATION = id("attr/scale");
    public static final ResourceLocation NATIVE_SCALE = ResourceLocation.withDefaultNamespace("generic.scale");
    static final ResourceLocation SCALE_ID = id("overwrite_body_scale");
    // The same size through two entries differs by the rounding of a float.
    private static final double NO_GROWTH = 1 + 1.0E-6;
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

    static boolean is(OverwriteOperationDefinition definition) {
        return definition.handler() == Handler.ATTRIBUTE && OPERATION.equals(definition.id());
    }

    static boolean is(StateRecord record) {
        return record.handler() == Handler.ATTRIBUTE && OPERATION.equals(record.operation());
    }

    static boolean isNativeScale(StateRecord record) {
        return record.handler() == Handler.ATTR_SET && NATIVE_SCALE.toString().equals(record.option());
    }

    /** The factor of the inscribed size, which stands beside the native scale attribute; 1 without one. */
    public static double inscribed(LivingEntity target) {
        return type.getScaleData(target).getScale();
    }

    static float effectiveFactor(LivingEntity target, ResourceLocation operation) {
        if (OPERATION.equals(operation)) return type.getScaleData(target).getScale();
        // The attribute editor writes an additive delta. Keep all other live modifiers in its baseline.
        var instance = RegistryAttributes.instance(target, NATIVE_SCALE);
        if (instance == null) return 1;
        return (float) (instance.getValue() / RegistryAttributes.baseline(instance).getValue());
    }

    static float factor(double percent) {
        return (float) (1 + percent / 100);
    }

    public static boolean canFit(LivingEntity target, OverwriteOperationDefinition definition, String option, double magnitude) {
        if (!AttributeWrites.attributes(definition, option).contains(NATIVE_SCALE)) return true;
        return RegistryAttributes.instance(target, NATIVE_SCALE) != null && landing(target,
                AttributeWrites.resulting(target, NATIVE_SCALE, definition, magnitude) / size(target)) != null;
    }

    private static boolean writesSize(StateRecord record) {
        return AttributeWrites.attributes(record).contains(NATIVE_SCALE);
    }

    private static double size(LivingEntity target) {
        return AttributeWrites.current(target, NATIVE_SCALE);
    }

    /** The size the being will have with this record in place of whatever stands; its natural one for null. */
    private static double size(LivingEntity target, @Nullable StateRecord record) {
        return record == null ? AttributeWrites.natural(target, NATIVE_SCALE) : AttributeWrites.with(target, NATIVE_SCALE, record);
    }

    static boolean prepareWrite(LivingEntity target, StateRecord record) {
        return !writesSize(record) || prepareRatio(target, size(target, record) / size(target));
    }

    /** Whether there is room for the natural size, if it is one of these attributes; moves the body there. */
    static boolean prepareEnd(LivingEntity target, List<ResourceLocation> attributes) {
        return !attributes.contains(NATIVE_SCALE) || prepareRatio(target, size(target, null) / size(target));
    }

    /** Makes room before the size goes back to what returns, or to the natural one. It goes back even without room. */
    static void prepareRestore(LivingEntity target, StateRecord old, List<StateRecord> returning) {
        if (writesSize(old)) {
            var previous = returning.stream().filter(BodyScaleOverwrite::writesSize).findFirst().orElse(null);
            prepareRatio(target, size(target, previous) / size(target));
        }
    }

    static void attach(LivingEntity target, StateRecord record) {
        type.getScaleData(target).setScale(factor(record.magnitude()));
    }

    static void detach(LivingEntity target) {
        if (OverwriteStates.records(target).stream().noneMatch(BodyScaleOverwrite::is)) {
            type.getScaleData(target).resetScale();
        }
    }

    /** Undoing a shrink can relocate the body. A dismount may also move it, so don't predict a mounted growth. */
    @Nullable
    static Vec3 restoreLanding(LivingEntity target, StateRecord record) {
        if (!writesSize(record)) return target.position();
        var previous = AttributeWrites.under(record, NATIVE_SCALE);
        double ratio = size(target, previous != null && OverwriteStates.active(target, previous) ? previous : null) / size(target);
        return ratio > NO_GROWTH && target.isPassenger() ? null : landing(target, ratio);
    }

    private static boolean prepareRatio(LivingEntity target, double ratio) {
        if (ratio <= NO_GROWTH) return true;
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
        if (ratio <= NO_GROWTH) return feet;
        // The live hitbox already includes Pehkui's other contributions and the current pose.
        AABB box = target.getBoundingBox();
        double halfWidth = box.getXsize() * ratio / 2;
        double halfDepth = box.getZsize() * ratio / 2;
        double height = box.getYsize() * ratio;
        AABB footprint = new AABB(-halfWidth, 0, -halfDepth, halfWidth, height, halfDepth);
        AABB grown = footprint.move(feet);
        if (level.getWorldBorder().isWithinBounds(grown)
                && grown.minY >= level.getMinBuildHeight() && grown.maxY <= level.getMaxBuildHeight()
                && FinishedChunks.areReadyForCollision(level, BlockPos.containing(grown.minX, grown.minY, grown.minZ),
                        BlockPos.containing(grown.maxX, grown.maxY, grown.maxZ))
                && level.noBlockCollision(target, grown)) {
            return feet;
        }
        return PositionLanding.find(level, feet, footprint, target, target.getVehicle(), List.of());
    }
}
