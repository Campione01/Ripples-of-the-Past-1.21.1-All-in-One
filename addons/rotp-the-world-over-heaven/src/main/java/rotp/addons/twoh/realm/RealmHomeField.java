package rotp.addons.twoh.realm;

import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohRealm;
import rotp.core.api.stand.StandSkillWalls;
import rotp.core.api.stand.StandStaminaCostFactors;
import rotp.core.api.timestop.TimeStopLifecycleEvent;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTargetRange;
import rotp.core.subsystems.target.StandPrecisionRay;

public final class RealmHomeField {
    private static final ResourceLocation HOME_FIELD = TheWorldOverHeavenAddon.id("realm_home_field");
    private static final ResourceLocation MANUAL_SPEED = TheWorldOverHeavenAddon.id("realm_manual_speed");
    private static final Set<String> STEP_ATTACKS = Set.of(
            "punch", "punch2", "barrage", "heavy_punch", "heavy_charged", "takedown", "rush_attack");
    private static final double STEP_DISTANCE = 1.2;
    /** Stands held in front of their target for the attack that stepped them there (server thread only). */
    private static final Map<StandEntity, Hold> HOLDS = new WeakHashMap<>();

    private record Hold(EntityActionInstance action, LivingEntity target) {}

    private RealmHomeField() {}

    public static void register() {
        StandStaminaCostFactors.register(HOME_FIELD,
                (ability, power, baseCost, ticking) -> infiniteStamina(power.getUser()) ? 0.0F : 1.0F);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, RealmHomeField::waiveTimeStopUpkeep);
        NeoForge.EVENT_BUS.addListener(RealmHomeField::updateManualSpeed);
        NeoForge.EVENT_BUS.addListener(RealmHomeField::holdStep);
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event ->
                HOLDS.keySet().removeIf(stand -> stand.getServer() == event.getServer()));
    }

    public static boolean active(LivingEntity holder) {
        return holder instanceof ServerPlayer caster && TwohConfig.enabled() && TwohRealm.settings().homeField()
                && TheWorldOverHeavenAddon.isTwoh(caster) && TwohRealm.isInOwnRealm(caster);
    }

    public static double soulRegenFactor(LivingEntity holder) {
        return holder instanceof ServerPlayer caster && active(caster)
                ? TwohRealm.settings().soulRegenFactor() * RealmEvolution.soulRegenMultiplier(caster)
                : 1.0;
    }

    public static int cooldownFactor(LivingEntity holder) {
        return active(holder) ? TwohRealm.settings().cooldownFactor() : 1;
    }

    public static boolean infiniteStamina(LivingEntity holder) {
        return active(holder) && TwohRealm.settings().infiniteStamina();
    }

    public static boolean unboundRange(StandEntity stand) {
        return stand.getUser() instanceof ServerPlayer caster && active(caster) && TwohRealm.settings().unboundRange()
                && TheWorldOverHeavenAddon.STAND_ID.equals(stand.getStandType())
                && TwohRealm.isInsideOwnRealm(caster, stand);
    }

    public static double auraReduction(LivingEntity holder) {
        return active(holder) ? TwohRealm.settings().auraReduction() : TwohConfig.value(TwohConfig.AURA_ARMOR_REDUCTION);
    }

    public static boolean auraBlocksStandDamage(LivingEntity holder) {
        return active(holder) ? TwohRealm.settings().auraBlocksStandDamage()
                : TwohConfig.value(TwohConfig.AURA_ARMOR_BLOCK_STAND_DAMAGE);
    }

    public static void tick(ServerPlayer caster) {
        if (!infiniteStamina(caster)) {
            return;
        }
        StandPower power = StandPower.get(caster);
        if (power != null && power.getStamina() < power.getMaxStamina()) {
            power.setStamina(power.getMaxStamina());
        }
    }

    private static void waiveTimeStopUpkeep(TimeStopLifecycleEvent.PreStart event) {
        var instance = event.getInstance();
        if (instance.staminaCostTick() > 0.0F
                && event.getLevel().getEntity(instance.userId()) instanceof ServerPlayer caster
                && infiniteStamina(caster)) {
            event.setInstance(instance.withStaminaCostTick(0.0F));
        }
    }

    private static void updateManualSpeed(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof StandEntity stand) || stand.level().isClientSide()
                || !TheWorldOverHeavenAddon.STAND_ID.equals(stand.getStandType())) {
            return;
        }
        var speed = stand.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) {
            return;
        }
        var existing = speed.getModifier(MANUAL_SPEED);
        double factor = 1.0;
        if (stand.isManuallyControlled() && stand.getUser() instanceof ServerPlayer caster
                && active(caster) && TwohRealm.isInsideOwnRealm(caster, stand)) {
            factor = TwohRealm.settings().remoteSpeedFactor();
        }
        if (factor == 1.0) {
            if (existing != null) {
                speed.removeModifier(MANUAL_SPEED);
            }
        } else if (existing == null || existing.amount() != factor - 1.0) {
            speed.addOrUpdateTransientModifier(new AttributeModifier(
                    MANUAL_SPEED, factor - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    /** Call once when an attack starts on the server, before its first strike. */
    public static ActionTarget stepOnAttackStart(ServerPlayer caster, StandEntity stand, StandEntityAbility ability) {
        return stepOnAttackStart(caster, stand, ability, null);
    }

    /** As above; with {@code action}, the Stand then stays in front of its target until that action ends. */
    public static ActionTarget stepOnAttackStart(ServerPlayer caster, StandEntity stand, StandEntityAbility ability,
                                                 @Nullable EntityActionInstance action) {
        if (!active(caster) || !TwohRealm.settings().instantStep() || stand.getUser() != caster || !stand.isAlive()
                || !TheWorldOverHeavenAddon.STAND_ID.equals(stand.getStandType())
                || !TheWorldOverHeavenAddon.STAND_ID.equals(ability.getAbilityId().powerTypeId())
                || !STEP_ATTACKS.contains(ability.getAbilityId().nameInMoveset())
                || !TwohRealm.isInsideOwnRealm(caster, stand)) {
            return ActionTarget.EMPTY;
        }
        var arena = TwohRealm.ownArena(caster);
        if (arena.isEmpty()) {
            return ActionTarget.EMPTY;
        }
        // as far as the core's own aim reaches here: kept to the arena and to the chunks the realm has loaded
        LivingEntity looker = ActionTargetRange.standLooker(stand, caster);
        double reach = RealmReach.aimReach(looker, arena.get().centre().x, arena.get().centre().z, arena.get().radius());
        boolean wallsHideEntities = StandSkillWalls.wallsHideEntities(caster.serverLevel(), ability);
        var aim = StandPrecisionRay.crosshair(looker, stand, reach, false, wallsHideEntities,
                entity -> entity instanceof LivingEntity target && TwohRealm.isInsideOwnRealm(caster, target)
                        && ability.canTargetEntityForAiming(stand, target));
        if (!(aim.getMainEntity() instanceof LivingEntity target)) {
            return ActionTarget.EMPTY;
        }
        if (!TwohRealm.blink(caster, stand, target, inFrontOf(target, stand))) {
            return ActionTarget.EMPTY;
        }
        if (action != null) HOLDS.put(stand, new Hold(action, target));
        return aim;
    }

    /** Where a step puts the Stand: before the target's face, level with its feet or its eyes. */
    public static Vec3 inFrontOf(LivingEntity target, StandEntity stand) {
        Vec3 inFront = Vec3.directionFromRotation(0, target.getYHeadRot()).scale(STEP_DISTANCE);
        double feetY = Math.max(target.getY(), target.getEyeY() - stand.getEyeHeight());
        return new Vec3(target.getX(), feetY, target.getZ()).add(inFront);
    }

    /** The target {@code action} stepped its Stand to, while the Stand is held there, when the core's pick has none. */
    public static ActionTarget heldTarget(StandEntity stand, EntityActionInstance action, ActionTarget picked) {
        if (HOLDS.isEmpty() || picked != null && picked.getType() == ActionTarget.TargetType.ENTITY) return picked;
        Hold hold = HOLDS.get(stand);
        return hold != null && hold.action() == action && hold.target().isAlive() ? new ActionTarget(hold.target()) : picked;
    }

    // after the Stand's own tick, which put a following Stand back at its user's offset
    private static void holdStep(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof StandEntity stand) || stand.level().isClientSide() || HOLDS.isEmpty()) {
            return;
        }
        Hold hold = HOLDS.get(stand);
        if (hold == null) return;
        LivingEntity target = hold.target();
        if (stand.getCurStandAction() != hold.action() || !stand.isAlive() || !target.isAlive()
                || target.level() != stand.level() || !(stand.getUser() instanceof ServerPlayer caster)
                || !active(caster) || !TwohRealm.isInsideOwnRealm(caster, target)) {
            HOLDS.remove(stand);
            return;
        }
        Vec3 spot = inFrontOf(target, stand);
        if (stand.position().distanceToSqr(spot) > 1.0E-4
                && stand.level().noCollision(stand, stand.getBoundingBox().move(spot.subtract(stand.position())))) {
            stand.teleportTo(spot.x, spot.y, spot.z);
            stand.setDeltaMovement(Vec3.ZERO);
        }
        stand.lookAtPos(target.getEyePosition(), true);
    }
}
