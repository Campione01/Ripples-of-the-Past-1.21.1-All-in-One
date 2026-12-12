package rotp.addons.bnrwk;

import javax.annotation.Nullable;

import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import rotp.addons.bnrwk.entity.ClockBombEntity;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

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
            return PIN_CAP;
        }
        if (move == Move.ENTITY_BOMB && !hasEntityTarget(user)) {
            return NO_ENTITY_TARGET;
        }
        return super.checkSpecificConditions(context);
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
            if (perform(moveAbility.move, level, stand, user)) {
                StandAbilityStamina.consume(ability, power, moveAbility.move.stamina, false);
                if (moveAbility.chargesAtPlacement()) {
                    moveAbility.setCooldownOnUse(power);
                }
            }
        }
    }

    static boolean perform(Move move, ServerLevel level, StandEntity stand, LivingEntity user) {
        if (usesPinCap(move) && atPinCap(user)) {
            fail(stand);
            return false;
        }
        return switch (move) {
            case PLANT_BOMB -> plantBomb(level, stand, user);
            case BOMB_THROW -> {
                bombThrow(level, stand, user);
                yield true;
            }
            case SMOKE_BOMB -> {
                smokeBomb(level, stand, user);
                yield true;
            }
            case ITEM_BOMB -> itemBomb(level, stand, user);
            case ENTITY_BOMB -> entityBomb(level, stand, user);
        };
    }

    private static void fail(StandEntity stand) {
        stand.playSound(SoundEvents.DISPENSER_FAIL, 0.8F, 1.2F);
    }

    private static boolean plantBomb(ServerLevel level, StandEntity stand, LivingEntity user) {
        Vec3 eye = stand.getEyePosition(1.0F);
        BombUtil.Touch touch = BombUtil.touch(level, user, eye, BombUtil.aimFromStand(level, user, eye, PLANT_REACH), PLANT_REACH);
        if (touch == null || BombUtil.isProtectedCarrier(touch.entity())) {
            return false;
        }
        ClockBombEntity bomb = new ClockBombEntity(level);
        bomb.setOwner(user);
        bomb.configure(PLANT_DAMAGE, PLANT_RADIUS, FUSE_TICKS, false);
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
        Vec3 origin = stand.getEyePosition(1.0F);
        Vec3 look = user.getViewVector(1.0F);
        for (int i = 0; i < THROW_PELLETS; i++) {
            Vec3 dir = look.add(rand.nextGaussian() * 0.1, rand.nextGaussian() * 0.1, rand.nextGaussian() * 0.1).normalize();
            ClockBombEntity bomb = new ClockBombEntity(level);
            bomb.setOwner(user);
            bomb.configure(THROW_DAMAGE, THROW_RADIUS, FUSE_TICKS, false);
            bomb.setPos(origin.x, origin.y - 0.15, origin.z);
            bomb.launch(dir.scale(1.5 * (0.9 + rand.nextDouble() * 0.2)));
            level.addFreshEntity(bomb);
        }
        stand.playSound(BnrwkAddon.THROW.get(), 1.0F, 1.0F);
    }

    private static void smokeBomb(ServerLevel level, StandEntity stand, LivingEntity user) {
        Vec3 start = stand.getEyePosition(1.0F);
        Vec3 look = BombUtil.aimFromStand(level, user, start, SMOKE_RANGE);
        BombUtil.Touch touch = BombUtil.touch(level, user, start, look, SMOKE_RANGE);
        Vec3 center = touch != null
                ? touch.pos().add(touch.face().getStepX() * 0.5, touch.face().getStepY() * 0.5 + 0.8, touch.face().getStepZ() * 0.5)
                : start.add(look.scale(SMOKE_RANGE));
        AreaEffectCloud cloud = new AreaEffectCloud(level, center.x, center.y, center.z);
        cloud.setOwner(user);
        cloud.setParticle(ParticleTypes.LARGE_SMOKE);
        cloud.setRadius(SMOKE_CLOUD_RADIUS);
        cloud.setDuration(110);
        cloud.setWaitTime(0);
        cloud.setRadiusPerTick(-0.012F);
        level.addFreshEntity(cloud);
        RandomSource rand = level.getRandom();
        for (int i = 0; i < SMOKE_PINS; i++) {
            Vec3 offset = new Vec3(rand.nextGaussian(), rand.nextGaussian() * 0.5, rand.nextGaussian()).scale(1.71F);
            ClockBombEntity pin = new ClockBombEntity(level);
            pin.setOwner(user);
            pin.configure(SMOKE_PIN_DAMAGE, SMOKE_PIN_RADIUS, 35 + rand.nextInt(60), true);
            pin.stickAt(center.add(offset), Direction.getRandom(rand));
            level.addFreshEntity(pin);
        }
        stand.playSound(BnrwkAddon.SMOKE.get(), 1.0F, 1.0F);
    }

    @Nullable
    private static ItemStack itemToArm(LivingEntity user) {
        InteractionHand hand = !user.getMainHandItem().isEmpty() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        ItemStack held = user.getItemInHand(hand);
        return held.isEmpty() || BombUtil.isProtected(held) ? null : held;
    }

    private static boolean itemBomb(ServerLevel level, StandEntity stand, LivingEntity user) {
        ItemStack held = itemToArm(user);
        if (held == null) {
            fail(stand);
            return false;
        }
        ItemStack single = held.copyWithCount(1);
        Vec3 start = stand.getEyePosition(1.0F);
        Vec3 look = user.getViewVector(1.0F);
        ItemEntity item = new ItemEntity(level, start.x, start.y - 0.2, start.z, single);
        item.setDeltaMovement(look.scale(0.9).add(0, 0.12, 0));
        item.setPickUpDelay(15);
        if (!level.addFreshEntity(item)) {
            fail(stand);
            return false;
        }
        ClockBombEntity bomb = new ClockBombEntity(level);
        bomb.setOwner(user);
        bomb.configure(ITEM_DAMAGE, ITEM_RADIUS, FUSE_TICKS, false);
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

    @Nullable
    private static BombUtil.Touch entityTarget(LivingEntity user) {
        BombUtil.Touch touch = BombUtil.touchEntity(user.level(), user, user.getEyePosition(1.0F),
                user.getViewVector(1.0F), ENTITY_RANGE);
        return touch != null && !BombUtil.isProtectedCarrier(touch.entity()) ? touch : null;
    }

    private static boolean hasEntityTarget(LivingEntity user) {
        if (entityTarget(user) != null) {
            return true;
        }
        // A press can deliver its aim before the user's new rotation. The perform still checks the actual eye ray.
        Entity aimed = LivingComponentAction.getAimTarget(user).getEntity();
        return aimed != null && aimed.isAlive() && !aimed.isSpectator() && !BombUtil.isProtectedCarrier(aimed)
                && aimed.getBoundingBox().inflate(0.35).distanceToSqr(user.getEyePosition(1.0F)) <= ENTITY_RANGE * ENTITY_RANGE;
    }

    private static boolean entityBomb(ServerLevel level, StandEntity stand, LivingEntity user) {
        BombUtil.Touch touch = entityTarget(user);
        if (touch == null) {
            fail(stand);
            ConditionCheck.sendActionFailedMessage(null, NO_ENTITY_TARGET, user);
            return false;
        }
        ClockBombEntity bomb = new ClockBombEntity(level);
        bomb.setOwner(user);
        bomb.configure(ENTITY_DAMAGE, ENTITY_RADIUS, FUSE_TICKS, false);
        bomb.attachTo(touch.entity(), touch.pos(), touch.face());
        if (!level.addFreshEntity(bomb)) {
            return false;
        }
        stand.playSound(BnrwkAddon.PLANT.get(), 1.0F, 1.0F);
        return true;
    }
}
