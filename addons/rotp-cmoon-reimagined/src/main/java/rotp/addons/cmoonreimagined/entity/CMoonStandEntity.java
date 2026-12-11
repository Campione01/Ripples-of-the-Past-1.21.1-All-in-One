package rotp.addons.cmoonreimagined.entity;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import rotp.addons.cmoonreimagined.CMoonAddon;
import rotp.core.api.gravity.DirectionalGravityApi;
import rotp.core.api.gravity.DirectionalGravitySource;
import rotp.core.api.stand.WorldEffects;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;

public final class CMoonStandEntity extends StandEntity
        implements DirectionalGravitySource {
    private static final ResourceLocation GRAVITY_SOURCE_ID =
            ResourceLocation.fromNamespaceAndPath(
                    "cmoon_rm", "c_moon");
    private static final int GRAVITY_PRIORITY = 100;
    private static final ResourceLocation GRAVITY_STRENGTH_ID = CMoonAddon.id("gravity_shift_strength");
    private static final WorldEffects.Bounds GRAVITY_STRENGTH_BOUNDS = new WorldEffects.Bounds(0.0D, 1.0D);
    private static final EntityDataAccessor<Integer>
            GRAVITY_DIRECTION = SynchedEntityData.defineId(
                    CMoonStandEntity.class,
                    EntityDataSerializers.INT);

    // The owner's rule of 2026-11-05: a changed gravity goes on through a recall, bound to the removed entity, until the
    // next summon takes it over, a press on the variation key ends it or its user dies, leaves, changes level or loses the Stand.
    public static final class Recalled {
        CMoonStandEntity stand;
        private GravityShift active;
    }

    private static final class GravityShift {
        private final String id = UUID.randomUUID().toString();
        private CMoonStandEntity source;
        private double strength = 1.0D;

        private GravityShift(CMoonStandEntity source) {
            this.source = source;
        }

        private boolean alterStrength(LivingEntity owner, double value) {
            AttributeInstance gravity = owner.getAttribute(Attributes.GRAVITY);
            if (gravity == null) {
                return false;
            }
            gravity.removeModifier(GRAVITY_STRENGTH_ID);
            if (value != 1.0D) {
                gravity.addTransientModifier(new AttributeModifier(
                        GRAVITY_STRENGTH_ID, value - 1.0D, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
            strength = value;
            return true;
        }
    }

    private LivingEntity boundGravityTarget;
    private Direction boundGravityDirection = Direction.DOWN;
    private boolean carryEnded;

    public CMoonStandEntity(
            EntityType<? extends CMoonStandEntity> type,
            Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(
            SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(
                GRAVITY_DIRECTION,
                Direction.DOWN.get3DDataValue());
    }

    public Direction getGravityDirection() {
        return Direction.from3DDataValue(
                entityData.get(GRAVITY_DIRECTION));
    }

    @Override
    public Direction gravityDirection(Entity entity) {
        return entity == boundGravityTarget && (!isRemoved() || userStillHolds(boundGravityTarget))
                ? getGravityDirection()
                : Direction.DOWN;
    }

    // Once it has failed it stays failed: a way back to this level must not bring the gravity back.
    private boolean userStillHolds(LivingEntity user) {
        if (carryEnded) {
            return false;
        }
        StandPower power = StandPower.get(user);
        carryEnded = !(user.isAlive()
                && !user.isRemoved()
                && user.level() == level()
                && power != null
                && power.hasPower()
                && power.getPowerType() == CMoonAddon.C_MOON.get());
        if (carryEnded) {
            clearPublishedGravity(user);
        }
        return !carryEnded;
    }

    public void setGravityDirection(Direction direction) {
        if (!level().isClientSide()
                && direction != null
                && (direction == Direction.DOWN
                        || direction.getAxis().isHorizontal())) {
            entityData.set(
                    GRAVITY_DIRECTION,
                    direction.get3DDataValue(),
                    true);
            reconcileGravityBinding(getUser());
        }
    }

    /** Ends the gravity this Stand changed for its user, whether the Stand is out or recalled; false when there was none. */
    public static boolean endGravityOf(LivingEntity user) {
        boolean ended = false;
        StandPower power = StandPower.get(user);
        if (power != null && power.getSummonedStandEntity() instanceof CMoonStandEntity stand) {
            ended = stand.endGravity(user);
        }
        Recalled carry = user.getExistingDataOrNull(CMoonAddon.RECALLED_STAND);
        if (carry != null && carry.stand != null) {
            ended |= carry.stand.endGravity(user);
        }
        return ended;
    }

    private boolean endGravity(LivingEntity owner) {
        boolean ended = getGravityDirection() != Direction.DOWN;
        if (ended) {
            setGravityDirection(Direction.DOWN);
        }
        Recalled carry = owner.getExistingDataOrNull(CMoonAddon.RECALLED_STAND);
        if (carry != null && carry.stand == this) {
            carry.stand = null;
        }
        return ended;
    }

    /** Lists Gravity Shift's user-only bindings. An ordinary recall keeps the same occurrence. */
    public static List<WorldEffects.Effect> listWorldEffects(ServerLevel level) {
        List<WorldEffects.Effect> effects = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (!(entity instanceof LivingEntity owner) || !owner.isAlive() || owner.isRemoved()) {
                continue;
            }
            Recalled carry = owner.getExistingDataOrNull(CMoonAddon.RECALLED_STAND);
            GravityShift shift = carry == null ? null : carry.active;
            if (shift == null || shift.source.level() != level || shift.source.gravityDirection(owner) == Direction.DOWN) {
                continue;
            }
            effects.add(new WorldEffects.Effect(shift.id, owner, WorldEffects.Type.GRAVITY,
                    Component.translatable("cmoon_rm.ability.gravity_change"),
                    new WorldEffects.Magnitude(shift.strength, "multiplier"), GRAVITY_STRENGTH_BOUNDS,
                    by -> shift.source.endGravity(owner),
                    (by, strength) -> shift.alterStrength(owner, strength)));
        }
        return effects;
    }

    public static void onGravityOwnerLeftLevel(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof LivingEntity owner) {
            Recalled carry = owner.getExistingDataOrNull(CMoonAddon.RECALLED_STAND);
            if (carry != null && carry.active != null) {
                carry.active.source.carryEnded = true;
                carry.active.source.clearPublishedGravity(owner);
            }
        }
    }

    @Override
    public void setUserAndPower(
            LivingEntity user, StandPower power) {
        clearGravityBinding();
        super.setUserAndPower(user, power);
        if (user != null
                && !level().isClientSide()
                && user.hasData(CMoonAddon.RECALLED_STAND)) {
            takeOverRecalled(user);
        }
        reconcileGravityBinding(user);
    }

    private void takeOverRecalled(LivingEntity user) {
        Recalled carry = user.getData(CMoonAddon.RECALLED_STAND);
        CMoonStandEntity recalled = carry.stand;
        carry.stand = null;
        if (recalled == null || recalled == this) {
            return;
        }
        if (recalled.getUser() == user
                && recalled.level() == level()
                && recalled.userStillHolds(user)) {
            if (carry.active != null && carry.active.source == recalled) {
                carry.active.source = this;
            }
            entityData.set(
                    GRAVITY_DIRECTION,
                    recalled.entityData.get(GRAVITY_DIRECTION),
                    true);
            // this one's binding replaces it under the same source id
            recalled.boundGravityTarget = null;
        }
        else {
            recalled.clearGravityBinding();
        }
    }

    @Override
    public void onSyncedDataUpdated(
            EntityDataAccessor<?> dataAccessor) {
        super.onSyncedDataUpdated(dataAccessor);
        reconcileGravityBinding(getUser());
    }

    @Override
    public void tick() {
        super.tick();
        if (isRemoved()) {
            clearGravityBinding();
        }
        else {
            reconcileGravityBinding(getUser());
        }
    }

    @Override
    public void remove(Entity.RemovalReason reason) {
        if (!level().isClientSide()
                && boundGravityTarget != null
                && userStillHolds(boundGravityTarget)) {
            boundGravityTarget.getData(CMoonAddon.RECALLED_STAND).stand = this;
        }
        else {
            clearGravityBinding();
        }
        super.remove(reason);
    }

    private void reconcileGravityBinding(LivingEntity user) {
        Direction direction = getGravityDirection();
        if (boundGravityTarget != user
                || direction == Direction.DOWN) {
            clearGravityBinding();
        }
        if (user == null || direction == Direction.DOWN) {
            return;
        }
        if (boundGravityTarget == null) {
            boundGravityTarget = user;
            boundGravityDirection = direction;
            DirectionalGravityApi.bind(
                    user,
                    GRAVITY_SOURCE_ID,
                    GRAVITY_PRIORITY,
                    this);
            if (!level().isClientSide()) {
                publishGravity(user);
            }
        }
        else if (boundGravityDirection != direction) {
            boundGravityDirection = direction;
            DirectionalGravityApi.directionChanged(
                    user, GRAVITY_SOURCE_ID, this);
        }
    }

    private void clearGravityBinding() {
        if (boundGravityTarget != null) {
            if (!level().isClientSide()) {
                clearPublishedGravity(boundGravityTarget);
            }
            DirectionalGravityApi.unbind(
                    boundGravityTarget,
                    GRAVITY_SOURCE_ID,
                    this);
            boundGravityTarget = null;
        }
        boundGravityDirection = Direction.DOWN;
    }

    private void publishGravity(LivingEntity user) {
        Recalled carry = user.getData(CMoonAddon.RECALLED_STAND);
        if (carry.active == null || carry.active.source != this) {
            if (carry.active != null) {
                carry.active.source.clearPublishedGravity(user);
            }
            carry.active = new GravityShift(this);
        }
    }

    private void clearPublishedGravity(LivingEntity user) {
        Recalled carry = user.getExistingDataOrNull(CMoonAddon.RECALLED_STAND);
        if (carry != null && carry.active != null && carry.active.source == this) {
            if (carry.active.strength != 1.0D) {
                carry.active.alterStrength(user, 1.0D);
            }
            carry.active = null;
        }
    }
}
