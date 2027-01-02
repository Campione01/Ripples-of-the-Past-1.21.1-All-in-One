package rotp.addons.bnrwk;

import javax.annotation.Nullable;

import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import rotp.addons.bnrwk.InventoryItemBombAbility.ArmResult;
import rotp.addons.bnrwk.entity.ClockBombEntity;
import rotp.core.api.stand.StandUserSize;
import rotp.core.config.client.PlayerClientBroadcastedSettings;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.subsystems.target.ActionTargetRange;

/** The donor's five StandEntityActions: one standPerform at the first perform tick, then its staminaCost. */
public final class BnrwkAbility extends StandEntityAbility {
    public enum Move {
        PLANT_BOMB("bnrwk_plant_bomb", 100, 6, 30, 0),
        BOMB_THROW("bnrwk_bomb_throw", 200, 8, 100, 1),
        SMOKE_BOMB("bnrwk_smoke_bomb", 300, 10, 240, 2),
        ITEM_BOMB("bnrwk_item_bomb", 120, 6, 60, 1),
        ENTITY_BOMB("bnrwk_entity_bomb", 150, 6, 60, 1);

        public final String id;
        public final float stamina;
        public final int perform;
        public final int cooldown;
        public final int resolve;

        Move(String id, float stamina, int perform, int cooldown, int resolve) {
            this.id = id;
            this.stamina = stamina;
            this.perform = perform;
            this.cooldown = cooldown;
            this.resolve = resolve;
        }
    }

    public static final float PLANT_DAMAGE = 18.0F;
    public static final float PLANT_RADIUS = 3.2F;
    public static final double PLANT_REACH = 4.0;
    public static final int FUSE_TICKS = 100;
    public static final int THROW_PELLETS = 6;
    public static final float THROW_DAMAGE = 8.0F;
    public static final float THROW_RADIUS = 2.4F;
    public static final int SMOKE_PINS = 14;
    public static final float SMOKE_PIN_DAMAGE = 4.5F;
    public static final float SMOKE_PIN_RADIUS = 1.9F;
    public static final float SMOKE_CLOUD_RADIUS = 3.8F;
    public static final double SMOKE_RANGE = 12.0;
    public static final float ITEM_DAMAGE = 14.0F;
    public static final float ITEM_RADIUS = 3.0F;
    public static final float ENTITY_DAMAGE = 8.0F;
    public static final float ENTITY_RADIUS = 2.2F;
    public static final double ENTITY_RANGE = 3.5;

    private static final ConditionCheck PIN_CAP = ConditionCheck.createNegative(
            Component.translatable("action.rotp_bnrwk.bnrwk_plant_bomb.pin_cap"));
    private static final ConditionCheck NO_ITEM = ConditionCheck.createNegative(
            Component.translatable("action.rotp_bnrwk.bnrwk_item_bomb.no_item"));
    private static final ConditionCheck NO_ENTITY_TARGET = ConditionCheck.createNegative(
            Component.translatable("action.rotp_bnrwk.bnrwk_entity_bomb.no_target"));

    private final Move move;

    public BnrwkAbility(AbilityType<?> type, AbilityId id, Move move) {
        super(type, id, ability -> new Action((BnrwkAbility) ability));
        this.move = move;
        resolveLevelToUnlock(move.resolve);
        cooldown(0, move.cooldown, 0);
        setDefaultPhaseLength(ActionPhase.PERFORM, move.perform);
    }

    public Move move() {
        return move;
    }

    @Override
    public float getStaminaCost(Power<?> context) {
        return move.stamina;
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        if (!chargesAtPlacement()) {
            return super.checkSpecificConditions(context);
        }
        LivingEntity user = context.getUser();
        if (user == null) {
            return ConditionCheck.NEGATIVE;
        }
        if (move == Move.ITEM_BOMB && itemToArm(user) == null) {
            return NO_ITEM;
        }
        if (usesPinCap(move) && atPinCap(user)) {
            StandEntity stand = context instanceof StandPower power ? power.getSummonedStandEntity() : null;
            BombUtil.Touch hit = stand != null ? target(move, stand, user) : null;
            if (hit == null || hit.hand() == null) return PIN_CAP;
        }
        if (move == Move.ENTITY_BOMB && !hasEntityTarget(user)) {
            return NO_ENTITY_TARGET;
        }
        return super.checkSpecificConditions(context);
    }

    /**
     * Over an own item in a container screen the Item Bomb slot is the inventory move. Only the client knows where the
     * mouse is; its press names both moves, and the server checks the chosen one and the selected slot.
     */
    @Override
    public Ability replaceWithSubAbility(Power<?> context, AvailableAbilities abilities) {
        if (move == Move.ITEM_BOMB && context instanceof StandPower power && power.getSummonedStandEntity() != null
                && context.getUser() instanceof Player user && user.level().isClientSide()
                && InventoryItemBombAbility.hoveredSlot(user) != null) {
            return power.getAbility(InventoryItemBombAbility.ID);
        }
        return super.replaceWithSubAbility(context, abilities);
    }

    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod inputMethod) {
        return !chargesAtPlacement();
    }

    private boolean chargesAtPlacement() {
        return usesPinCap(move) || move == Move.ITEM_BOMB;
    }

    private static boolean usesPinCap(Move move) {
        return move == Move.PLANT_BOMB || move == Move.ENTITY_BOMB;
    }

    private static boolean atPinCap(LivingEntity user) {
        return BombUtil.countPlanted(user.level(), user) >= BombUtil.MAX_PLANTED_BOMBS;
    }

    private enum Placement { FAILED, MOVE, HELD_ITEM }

    private static final class Action extends EntityActionInstance {
        private final BnrwkAbility moveAbility;

        Action(BnrwkAbility ability) {
            super(ability);
            this.moveAbility = ability;
        }

        @Override
        public void actionPerformStart() {
            if (!(level() instanceof ServerLevel level) || !(getPerformer() instanceof StandEntity stand)) {
                return;
            }
            LivingEntity user = getPowerUser();
            if (user == null) {
                return;
            }
            StandPower power = StandPower.get(user);
            Placement placed = place(moveAbility.move, level, stand, user);
            if (placed == Placement.HELD_ITEM) {
                var item = power.getAbility(InventoryItemBombAbility.ID);
                StandAbilityStamina.consume(item, power, Move.ITEM_BOMB.stamina, false);
                item.setCooldownOnUse(power);
            }
            else if (placed == Placement.MOVE) {
                StandAbilityStamina.consume(ability, power, moveAbility.move.stamina, false);
                if (moveAbility.chargesAtPlacement()) {
                    moveAbility.setCooldownOnUse(power);
                }
            }
        }
    }

    private static boolean canTouchItems(LivingEntity user) {
        StandPower power = StandPower.get(user);
        return power != null && power.getAbility(InventoryItemBombAbility.ID) instanceof InventoryItemBombAbility item
                && item.isAbilityUnlocked(power);
    }

    @Nullable
    private static BombUtil.Touch target(Move move, StandEntity stand, LivingEntity user) {
        return switch (move) {
            case PLANT_BOMB -> BombUtil.plantTarget(user.level(), user, stand.getEyePosition(1),
                    PLANT_REACH * StandUserSize.stand(user).reachScale(), canTouchItems(user));
            case ENTITY_BOMB -> entityTarget(user);
            default -> null;
        };
    }

    static boolean perform(Move move, ServerLevel level, StandEntity stand, LivingEntity user) {
        return place(move, level, stand, user) != Placement.FAILED;
    }

    private static Placement place(Move move, ServerLevel level, StandEntity stand, LivingEntity user) {
        BombUtil.Touch hit = target(move, stand, user);
        if (hit != null && hit.hand() != null && hit.entity() instanceof LivingEntity carrier) {
            StandPower power = StandPower.get(user);
            if (!(power.getAbility(InventoryItemBombAbility.ID) instanceof InventoryItemBombAbility item)
                    || (power.isAbilityOnCooldown(item.name()) && !PlayerClientBroadcastedSettings.isNoStandAbilityCooldownEnabled(power))) {
                fail(stand);
                return Placement.FAILED;
            }
            ArmResult result = item.armHeld(level, user, carrier, hit.hand());
            if (result == ArmResult.REFUSED) {
                fail(stand);
                return Placement.FAILED;
            }
            if (result == ArmResult.ARMED) {
                stand.playSound(BnrwkAddon.PLANT.get(), 1.0F, 1.1F);
                return Placement.HELD_ITEM;
            }
            // The exposed grip was reached, but its item cannot be separated or is protected.
            // Keep that contact point on the carrier and apply the original move's cap and cost.
        }
        if (usesPinCap(move) && atPinCap(user)) {
            fail(stand);
            return Placement.FAILED;
        }
        boolean placed = switch (move) {
            case PLANT_BOMB -> plantBomb(level, stand, user, hit);
            case BOMB_THROW -> {
                bombThrow(level, stand, user);
                yield true;
            }
            case SMOKE_BOMB -> {
                smokeBomb(level, stand, user);
                yield true;
            }
            case ITEM_BOMB -> itemBomb(level, stand, user);
            case ENTITY_BOMB -> entityBomb(level, stand, user, hit);
        };
        return placed ? Placement.MOVE : Placement.FAILED;
    }

    private static void fail(StandEntity stand) {
        stand.playSound(SoundEvents.DISPENSER_FAIL, 0.8F, 1.2F);
    }

    private static boolean plantBomb(ServerLevel level, StandEntity stand, LivingEntity user, @Nullable BombUtil.Touch touch) {
        if (touch == null || BombUtil.isProtectedCarrier(touch.entity())) {
            return false;
        }
        ClockBombEntity bomb = new ClockBombEntity(level);
        bomb.setOwner(user);
        bomb.configure(PLANT_DAMAGE, PLANT_RADIUS * StandUserSize.moveSizeScale(user), FUSE_TICKS, false);
        if (touch.entity() != null) {
            bomb.attachTo(touch.entity(), touch.pos(), touch.face());
        }
        else {
            bomb.stickAt(touch.pos(), touch.face());
        }
        if (!level.addFreshEntity(bomb)) {
            return false;
        }
        stand.playSound(BnrwkAddon.PLANT.get(), 1.0F, 1.0F);
        return true;
    }

    private static void bombThrow(ServerLevel level, StandEntity stand, LivingEntity user) {
        RandomSource rand = level.getRandom();
        float radius = THROW_RADIUS * StandUserSize.moveSizeScale(user);
        Vec3 origin = stand.getEyePosition(1.0F);
        Vec3 look = ActionTargetRange.standLooker(stand, user).getViewVector(1.0F);
        for (int i = 0; i < THROW_PELLETS; i++) {
            Vec3 dir = look.add(rand.nextGaussian() * 0.1, rand.nextGaussian() * 0.1, rand.nextGaussian() * 0.1).normalize();
            ClockBombEntity bomb = new ClockBombEntity(level);
            bomb.setOwner(user);
            bomb.configure(THROW_DAMAGE, radius, FUSE_TICKS, false);
            bomb.setPos(origin.x, origin.y - 0.15, origin.z);
            bomb.launch(dir.scale(1.5 * (0.9 + rand.nextDouble() * 0.2)));
            level.addFreshEntity(bomb);
        }
        stand.playSound(BnrwkAddon.THROW.get(), 1.0F, 1.0F);
    }

    private static void smokeBomb(ServerLevel level, StandEntity stand, LivingEntity user) {
        float size = StandUserSize.moveSizeScale(user);
        double range = SMOKE_RANGE * StandUserSize.stand(user).rangeScale();
        Vec3 start = stand.getEyePosition(1.0F);
        Vec3 look = BombUtil.aimFromStand(level, user, start, range);
        BombUtil.Touch touch = BombUtil.touch(level, user, start, look, range);
        Vec3 center = touch != null
                ? touch.pos().add(touch.face().getStepX() * 0.5, touch.face().getStepY() * 0.5 + 0.8, touch.face().getStepZ() * 0.5)
                : start.add(look.scale(range));
        AreaEffectCloud cloud = new AreaEffectCloud(level, center.x, center.y, center.z);
        cloud.setOwner(user);
        cloud.setParticle(ParticleTypes.LARGE_SMOKE);
        cloud.setRadius(SMOKE_CLOUD_RADIUS * size);
        cloud.setDuration(110);
        cloud.setWaitTime(0);
        cloud.setRadiusPerTick(-0.012F * size);
        level.addFreshEntity(cloud);
        RandomSource rand = level.getRandom();
        for (int i = 0; i < SMOKE_PINS; i++) {
            Vec3 offset = new Vec3(rand.nextGaussian(), rand.nextGaussian() * 0.5, rand.nextGaussian()).scale(1.71F * size);
            ClockBombEntity pin = new ClockBombEntity(level);
            pin.setOwner(user);
            pin.configure(SMOKE_PIN_DAMAGE, SMOKE_PIN_RADIUS * size, 35 + rand.nextInt(60), true);
            pin.stickAt(center.add(offset), Direction.getRandom(rand));
            level.addFreshEntity(pin);
        }
        stand.playSound(BnrwkAddon.SMOKE.get(), 1.0F, 1.0F);
    }

    // The blast takes the item, and its damage does not depend on it, so tools, weapons and armour are left alone.
    @Nullable
    private static ItemStack itemToArm(LivingEntity user) {
        InteractionHand hand = !user.getMainHandItem().isEmpty() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        ItemStack held = user.getItemInHand(hand);
        return held.isEmpty() || BombUtil.isProtected(held) || held.has(DataComponents.MAX_DAMAGE) ? null : held;
    }

    private static boolean itemBomb(ServerLevel level, StandEntity stand, LivingEntity user) {
        ItemStack held = itemToArm(user);
        if (held == null) {
            fail(stand);
            return false;
        }
        ItemStack single = held.copyWithCount(1);
        Vec3 start = stand.getEyePosition(1.0F);
        Vec3 look = ActionTargetRange.standLooker(stand, user).getViewVector(1.0F);
        ItemEntity item = new ItemEntity(level, start.x, start.y - 0.2, start.z, single);
        item.setDeltaMovement(look.scale(0.9).add(0, 0.12, 0));
        item.setPickUpDelay(15);
        if (!level.addFreshEntity(item)) {
            fail(stand);
            return false;
        }
        ClockBombEntity bomb = new ClockBombEntity(level);
        bomb.setOwner(user);
        bomb.configure(ITEM_DAMAGE, ITEM_RADIUS * StandUserSize.moveSizeScale(user), FUSE_TICKS, false);
        bomb.attachTo(item, item.position().add(0, item.getBbHeight() * 0.5, 0), Direction.UP);
        // A refused pin must leave neither an unarmed drop nor a missing inventory item.
        if (!level.addFreshEntity(bomb)) {
            item.discard();
            fail(stand);
            return false;
        }
        if (!(user instanceof Player player && player.getAbilities().instabuild)) {
            held.shrink(1);
        }
        stand.playSound(BnrwkAddon.PLANT.get(), 1.0F, 1.1F);
        return true;
    }

    private static double entityRange(LivingEntity user) {
        return ENTITY_RANGE * StandUserSize.stand(user).reachScale();
    }

    @Nullable
    private static BombUtil.Touch entityTarget(LivingEntity user) {
        LivingEntity looker = ActionTargetRange.standLooker(user);
        BombUtil.Touch touch = BombUtil.touchEntity(user.level(), user, looker.getEyePosition(1.0F),
                looker.getViewVector(1.0F), entityRange(user), canTouchItems(user));
        return touch != null && !BombUtil.isProtectedCarrier(touch.entity()) ? touch : null;
    }

    private static boolean hasEntityTarget(LivingEntity user) {
        if (entityTarget(user) != null) {
            return true;
        }
        // A press can deliver its aim before the user's new rotation. The perform still checks the actual eye ray.
        Entity aimed = LivingComponentAction.getAimTarget(user).getEntity();
        return aimed != null && aimed.isAlive() && !aimed.isSpectator() && !BombUtil.isProtectedCarrier(aimed)
                && aimed.getBoundingBox().inflate(0.35).distanceToSqr(ActionTargetRange.standLooker(user).getEyePosition(1.0F))
                        <= Mth.square(entityRange(user));
    }

    private static boolean entityBomb(ServerLevel level, StandEntity stand, LivingEntity user, @Nullable BombUtil.Touch touch) {
        if (touch == null) {
            fail(stand);
            ConditionCheck.sendActionFailedMessage(null, NO_ENTITY_TARGET, user);
            return false;
        }
        ClockBombEntity bomb = new ClockBombEntity(level);
        bomb.setOwner(user);
        bomb.configure(ENTITY_DAMAGE, ENTITY_RADIUS * StandUserSize.moveSizeScale(user), FUSE_TICKS, false);
        bomb.attachTo(touch.entity(), touch.pos(), touch.face());
        if (!level.addFreshEntity(bomb)) {
            return false;
        }
        stand.playSound(BnrwkAddon.PLANT.get(), 1.0F, 1.0F);
        return true;
    }
}
