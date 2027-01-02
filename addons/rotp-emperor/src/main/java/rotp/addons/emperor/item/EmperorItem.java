package rotp.addons.emperor.item;

import java.util.Comparator;

import rotp.core.api.entity.TargetContacts;
import rotp.core.api.item.LivingHandUseBlockers;
import rotp.core.api.stand.StandUserSize;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.resolve.ResolveModeEffect;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;
import rotp.core.util.functions.JojoModUtil;

import rotp.addons.emperor.EmperorAddon;
import rotp.addons.emperor.action.EmperorShotAction;
import rotp.addons.emperor.ability.EmperorGuideAbility;
import rotp.addons.emperor.entity.EmperorBulletEntity;
import rotp.addons.emperor.entity.EmperorStandEntity;
import rotp.addons.emperor.stand.EmperorStandType;
import rotp.addons.emperor.state.EmperorFireRules;
import rotp.addons.emperor.state.EmperorMode;
import rotp.addons.emperor.state.GuidedBulletEffect;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class EmperorItem extends Item {
    public static final int USE_DURATION =
            EmperorFireRules.USE_DURATION;
    public static final int NORMAL_COOLDOWN =
            EmperorFireRules.NORMAL_COOLDOWN;
    public static final int BURST_COOLDOWN =
            EmperorFireRules.BURST_COOLDOWN;
    public static final float NORMAL_STAMINA =
            EmperorFireRules.NORMAL_STAMINA;
    public static final float BURST_STAMINA =
            EmperorFireRules.BURST_STAMINA;
    public static final float RESOLVE_COST_MULTIPLIER =
            EmperorFireRules.RESOLVE_COST_MULTIPLIER;
    public static final float BULLET_SPEED =
            EmperorFireRules.BULLET_SPEED;
    public static final double AUTO_TARGET_HORIZONTAL =
            EmperorFireRules.AUTO_TARGET_HORIZONTAL;
    public static final double AUTO_TARGET_VERTICAL =
            EmperorFireRules.AUTO_TARGET_VERTICAL;

    public EmperorItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(
            Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!isActiveOwnedGun(player, stack)
                || player.getCooldowns().isOnCooldown(this)) {
            return InteractionResultHolder.fail(stack);
        }
        GuidedBulletEffect flight = EmperorAddon.modeState(player).flight();
        // A guided sequence or a piloted shot in flight leaves the gun no other shot.
        if (flight.busy()) {
            return InteractionResultHolder.fail(stack);
        }
        boolean burst = StandManualInput.isShiftHeld(player);
        ConditionCheck shot = checkShot(player, burst);
        if (!shot.isPositive()) {
            ConditionCheck.sendActionFailedMessage(null, shot, player);
            return InteractionResultHolder.fail(stack);
        }
        if (flight.guided()) {
            String name = burst
                    ? EmperorAddon.GUIDED_BURST_NAME : EmperorAddon.GUIDE_NAME;
            if (StandPower.get(player).getAbility(name) instanceof EmperorGuideAbility guide && guide.start(player)) {
                return InteractionResultHolder.consume(stack);
            }
            return InteractionResultHolder.fail(stack);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void onUseTick(
            Level level,
            LivingEntity entity,
            ItemStack stack,
            int remainingTicks) {
        if (level.isClientSide()
                || !(entity instanceof Player player)
                || !isActiveOwnedGun(player, stack)
                || EmperorAddon.modeState(player).flight().busy()) {
            return;
        }
        // Vanilla asks this only as the use begins.
        if (!LivingHandUseBlockers.canUseHand(player, player.getUsedItemHand())) {
            player.releaseUsingItem();
            return;
        }

        boolean burst = StandManualInput.isShiftHeld(player);
        int cadence = remainingTicks % 13;
        boolean shotTick = EmperorFireRules.isShotTick(
                burst, remainingTicks);

        boolean fired = shotTick && fireServer(player, burst);
        if (fired) {
            EmperorShotAction.play(player, burst);
        }
        if ((!burst && fired) || (burst && cadence == 1)) {
            player.releaseUsingItem();
        }
    }

    @Override
    public void releaseUsing(
            ItemStack stack,
            Level level,
            LivingEntity entity,
            int remainingTicks) {
        if (!level.isClientSide()
                && entity instanceof Player player) {
            player.getCooldowns().addCooldown(
                    this,
                    EmperorFireRules.cooldown(
                            StandManualInput.isShiftHeld(player)));
        }
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BOW;
    }

    @Override
    public int getUseDuration(
            ItemStack stack, LivingEntity entity) {
        return USE_DURATION;
    }

    @Override
    public void inventoryTick(
            ItemStack stack,
            Level level,
            Entity entity,
            int itemSlot,
            boolean isSelected) {
        // PlayerTickEvent.Post moves an unheld gun after a hotbar change.
        if (!level.isClientSide()
                && entity instanceof Player player
                && EmperorAddon.controller(player) == null) {
            stack.setCount(0);
        }
    }

    public static boolean isOwnedGunInHand(Player player) {
        return player.getMainHandItem().is(
                        EmperorAddon.EMPEROR_ITEM.get())
                || player.getOffhandItem().is(
                        EmperorAddon.EMPEROR_ITEM.get());
    }

    public static boolean isActiveOwnedGun(
            Player player, ItemStack stack) {
        return stack.is(EmperorAddon.EMPEROR_ITEM.get())
                && EmperorAddon.controller(player) != null
                && (player.getMainHandItem() == stack
                        || player.getOffhandItem() == stack);
    }

    public static void enforceOwnedGun(Player player) {
        if (player.level().isClientSide()) {
            return;
        }
        EmperorStandEntity controller =
                EmperorAddon.controller(player);
        if (controller == null) {
            purgeAll(player);
            return;
        }

        ItemStack keep = player.getMainHandItem().is(
                EmperorAddon.EMPEROR_ITEM.get())
                ? player.getMainHandItem()
                : player.getOffhandItem().is(
                        EmperorAddon.EMPEROR_ITEM.get())
                        ? player.getOffhandItem()
                        : ItemStack.EMPTY;
        if (keep.isEmpty()) {
            InteractionHand hand = EmperorStandType.gunHand(player);
            if (hand != null && hasUnheldGun(player)) {
                player.setItemInHand(hand, new ItemStack(EmperorAddon.EMPEROR_ITEM.get()));
                purgeExcept(player, player.getItemInHand(hand));
                return;
            }
            StandPower power = StandPower.get(player);
            if (power != null
                    && power.getPowerType()
                            == EmperorAddon.THE_EMPEROR.get()) {
                EmperorAddon.THE_EMPEROR.get()
                        .forceUnsummon(player, power);
            } else {
                purgeAll(player);
            }
            return;
        }
        purgeExcept(player, keep);
    }

    private static boolean hasUnheldGun(Player player) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (player.getInventory().getItem(i).is(EmperorAddon.EMPEROR_ITEM.get())) {
                return true;
            }
        }
        return player.containerMenu != null
                && player.containerMenu.getCarried().is(EmperorAddon.EMPEROR_ITEM.get());
    }

    public static void purgeAll(Player player) {
        purgeExcept(player, ItemStack.EMPTY);
    }

    private static void purgeExcept(
            Player player, ItemStack keep) {
        for (int i = 0;
                i < player.getInventory().getContainerSize();
                i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack != keep
                    && stack.is(EmperorAddon.EMPEROR_ITEM.get())) {
                player.getInventory().setItem(i, ItemStack.EMPTY);
            }
        }
        if (player.containerMenu != null) {
            for (Slot slot : player.containerMenu.slots) {
                ItemStack stack = slot.getItem();
                if (stack != keep
                        && stack.is(
                                EmperorAddon.EMPEROR_ITEM.get())) {
                    slot.set(ItemStack.EMPTY);
                }
            }
            ItemStack carried = player.containerMenu.getCarried();
            if (carried != keep
                    && carried.is(EmperorAddon.EMPEROR_ITEM.get())) {
                player.containerMenu.setCarried(ItemStack.EMPTY);
            }
        }
    }

    private static boolean fireServer(
            Player player, boolean burst) {
        StandPower power = StandPower.get(player);
        EmperorStandEntity controller =
                EmperorAddon.controller(player);
        if (power == null
                || power.getPowerType()
                        != EmperorAddon.THE_EMPEROR.get()
                || controller == null) {
            return false;
        }

        boolean resolve = player.hasEffect(ModStatusEffects.RESOLVE);
        if (!payForShot(player, power, burst)) {
            return false;
        }

        StandStats stats = power.getPowerType().getStandStats();
        float speed = EmperorFireRules.shotSpeed(stats.getBaseAttackSpeed());
        EmperorBulletEntity bullet =
                new EmperorBulletEntity(player, player.level());
        bullet.setBaseDamage(EmperorFireRules.shotDamage(
                burst, resolve, stats.getBasePower()));
        // Gun temporarily bypasses a saved lock. None disables only automatic selection.
        LivingEntity target = EmperorAddon.modeState(player).mode() == EmperorMode.GUN
                ? null : controller.getTargetEntity();
        if (target == null) {
            target = autoTarget(player);
        }
        bullet.setTargetEntity(target);
        bullet.shootFromRotation(player, speed, 0.0F);
        player.level().addFreshEntity(bullet);
        player.level().playSound(
                null,
                player.blockPosition(),
                EmperorAddon.EMP_SHOT.get(),
                player.getSoundSource(),
                1.0F,
                1.0F);
        return true;
    }

    public static ConditionCheck checkShot(Player player, boolean burst) {
        return canPayForShot(StandPower.get(player), shotCost(player, burst))
                ? ConditionCheck.POSITIVE : ConditionCheck.createNegative("not_enough_stamina");
    }

    private static float shotCost(Player player, boolean burst) {
        return EmperorFireRules.staminaCost(burst, player.hasEffect(ModStatusEffects.RESOLVE));
    }

    private static boolean canPayForShot(StandPower power, float cost) {
        // Resolve keeps the gun's original threshold and accepts a partial debit above it.
        float threshold = ResolveModeEffect.getResolveEffectLvl(power.getUser()) >= 0
                ? cost : power.getStaminaCostShare(cost);
        return power.isStaminaInfinite() || power.getStamina() >= threshold;
    }

    /** Recheck each bullet at firing time. The direct debit applies the Stand's share itself. */
    public static boolean payForShot(Player player, StandPower power, boolean burst) {
        float cost = shotCost(player, burst);
        return canPayForShot(power, cost) && power.consumeStamina(cost);
    }

    private static LivingEntity autoTarget(Player player) {
        EmperorMode mode = EmperorAddon.modeState(player).mode();
        if (mode == EmperorMode.NONE || mode == EmperorMode.GUN) {
            return null;
        }
        // Keep 1.16's wider horizontal band alongside the taller 1.21.1 search.
        double size = StandUserSize.stand(player).rangeScale();
        var legacy = player.getBoundingBox().inflate(
                AUTO_TARGET_HORIZONTAL * size, AUTO_TARGET_VERTICAL * size, AUTO_TARGET_HORIZONTAL * size);
        var current = player.getBoundingBox().inflate(
                EmperorAddon.MAX_RANGE * size, 3.0D * size, EmperorAddon.MAX_RANGE * size);
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        return TargetContacts.partContacts(player.level(), legacy.minmax(current), eye,
                        (contact, body) -> body instanceof LivingEntity target
                                && (contact == body || contact.isPickable())
                                && (legacy.intersects(contact.getBoundingBox()) || current.intersects(contact.getBoundingBox()))
                                && canAutoTarget(player, target, mode))
                .stream()
                .max(Comparator.comparingDouble(hit -> {
                    Vec3 direction = hit.contact().getBoundingBox()
                            .getCenter()
                            .subtract(eye);
                    return direction.lengthSqr() > 1.0E-7D
                            ? look.dot(direction.normalize())
                            : -1.0D;
                }))
                .map(hit -> (LivingEntity) hit.owner())
                .orElse(null);
    }

    private static boolean canAutoTarget(
            Player player,
            LivingEntity target,
            EmperorMode mode) {
        // 1.3 EmperorItem also skipped spectators
        if (!target.isAlive()
                || target == player
                || target.isSpectator()
                || target.isAlliedTo(player)
                || target instanceof StandEntity stand && stand.getUser() == player
                || target instanceof EmperorStandEntity
                || !JojoModUtil.canHarm(player, target)) {
            return false;
        }
        return switch (mode) {
            case NONE, GUN -> false;
            case HOSTILE -> target instanceof Monster;
            case PLAYERS_AND_STANDS ->
                target instanceof Player
                        || target instanceof StandEntity;
            case ANY_LIVING -> true;
        };
    }
}
