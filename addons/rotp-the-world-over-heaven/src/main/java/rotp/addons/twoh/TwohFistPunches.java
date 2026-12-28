package rotp.addons.twoh;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.core.api.entity.TargetContacts;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchChargedAbility;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.impl.stands._entitybase.StandMeleeReach;
import rotp.core.impl.stands.theworld.TheWorldHeavyPunchAbility;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

final class TwohFistPunches {
    private static final DeferredRegister<AbilityType<?>> ABILITIES = DeferredRegister.create(
            JojoRegistries.ABILITY_TYPES_REG, TheWorldOverHeavenAddon.MOD_ID);

    static final DeferredHolder<AbilityType<?>, AbilityType<LightAbility>> LIGHT =
            ABILITIES.register("fist_light_punch", id -> new AbilityType<>(id, LightAbility::new));
    static final DeferredHolder<AbilityType<?>, AbilityType<HeavyAbility>> HEAVY =
            ABILITIES.register("fist_heavy_punch", id -> new AbilityType<>(id, HeavyAbility::new));
    static final DeferredHolder<AbilityType<?>, AbilityType<ChargedAbility>> CHARGED =
            ABILITIES.register("fist_charged_punch", id -> new AbilityType<>(id, ChargedAbility::new));

    private TwohFistPunches() {}

    static void register(IEventBus modBus) {
        ABILITIES.register(modBus);
    }

    // Vanilla crosshair selection skips non-pickable drops, which a paid fist can still touch.
    static ActionTarget supplementTarget(StandEntity stand, ActionTarget ordinary) {
        if (ordinary.getType() == ActionTarget.TargetType.ENTITY || !(stand.level() instanceof ServerLevel level)
                || !(stand.getUser() instanceof ServerPlayer owner) || TwohFistErasure.processId(owner) < 0) {
            return ordinary;
        }
        var aiming = stand.aimsWithoutUser() ? stand : owner;
        var from = aiming.getEyePosition();
        var standEye = stand.getEyePosition();
        double reach = StandMeleeReach.baseReach(stand, owner);
        var to = from.add(aiming.getLookAngle().scale(reach + from.distanceTo(standEye)));
        var terrain = TwohRaycast.loadedBlocks(level).clip(
                new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, aiming));
        if (terrain.getType() != HitResult.Type.MISS) {
            to = terrain.getLocation();
        }
        if (from.equals(to)) {
            return ordinary;
        }
        var candidates = TargetContacts.candidates(level, aiming, new AABB(from, to).inflate(1),
                candidate -> TargetContacts.owner(candidate) != stand
                        && (!TargetContacts.owner(candidate).isMultipartEntity() || candidate.isPickable())
                        && candidate.getBoundingBox().distanceToSqr(standEye) <= reach * reach
                        && TwohFistErasure.canEraseTarget(stand, candidate));
        var supplemental = TwohRaycast.clipEntities(candidates, from, to, 0);
        return supplemental == null ? ordinary : new ActionTarget(supplemental.getEntity())
                .withClipPos(java.util.Optional.of(supplemental.getLocation()));
    }

    static final class LightAbility extends StandEntityPunchAbility {
        LightAbility(AbilityType<?> type, AbilityId id) {
            super(type, id, LightAction::new);
        }
    }

    static final class HeavyAbility extends TheWorldHeavyPunchAbility {
        HeavyAbility(AbilityType<?> type, AbilityId id) {
            super(type, id);
            createActionObj = HeavyAction::new;
        }
    }

    static final class ChargedAbility extends StandEntityHeavyPunchChargedAbility {
        ChargedAbility(AbilityType<?> type, AbilityId id) {
            super(type, id);
            createActionObj = ChargedAction::new;
        }
    }

    private static final class LightAction extends StandEntityPunchAbility.StandEntityPunch {
        LightAction(EntityActionType type) {
            super(type);
        }

        @Override
        protected ActionTarget getPunchTarget(StandEntity stand) {
            return supplementTarget(stand, super.getPunchTarget(stand));
        }

        @Override
        protected void hitEntity(ActionTarget target, Level level, StandEntity stand) {
            if (!TwohFistErasure.entityHit(stand, target.getEntity())) {
                super.hitEntity(target, level, stand);
            }
        }

        @Override
        protected void hitBlock(ActionTarget target, Level level, StandEntity stand) {
            if (!TwohFistErasure.blockHit(stand, target.getBlockPos())) {
                super.hitBlock(target, level, stand);
            }
        }
    }

    private static final class HeavyAction extends TheWorldHeavyPunchAbility.TheWorldHeavyPunch {
        HeavyAction(EntityActionType type) {
            super(type);
        }

        @Override
        protected ActionTarget getPunchTarget(StandEntity stand) {
            return supplementTarget(stand, super.getPunchTarget(stand));
        }

        @Override
        protected boolean attemptHeavyPunch(StandEntity stand, Entity target, Entity primaryTarget,
                DamageSource source, float rawDamage, boolean mainTarget) {
            return TwohFistErasure.entityHit(stand, target)
                    || super.attemptHeavyPunch(stand, target, primaryTarget, source, rawDamage, mainTarget);
        }

        @Override
        protected void hitBlock(ActionTarget target, Level level, StandEntity stand,
                DamageSource source, float damage, float radius) {
            if (!TwohFistErasure.blockHit(stand, target.getBlockPos())) {
                super.hitBlock(target, level, stand, source, damage, radius);
            }
        }
    }

    private static final class ChargedAction extends StandEntityHeavyPunchChargedAbility.StandEntityChargedHeavy {
        ChargedAction(EntityActionType type) {
            super(type);
        }

        @Override
        protected ActionTarget getPerformTarget(StandEntity stand) {
            return supplementTarget(stand, super.getPerformTarget(stand));
        }

        @Override
        protected void hitEntity(ActionTarget target, Level level, StandEntity stand,
                DamageSource source, float damage) {
            if (!TwohFistErasure.entityHit(stand, target.getEntity())) {
                super.hitEntity(target, level, stand, source, damage);
            }
        }

        @Override
        protected void hitBlock(ActionTarget target, Level level, StandEntity stand,
                DamageSource source, float damage, float radius) {
            if (!TwohFistErasure.blockHit(stand, target.getBlockPos())) {
                super.hitBlock(target, level, stand, source, damage, radius);
            }
        }
    }
}
