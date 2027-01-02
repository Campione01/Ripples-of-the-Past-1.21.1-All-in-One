package rotp.addons.frosttraveler.ability;

import rotp.core.api.interplay.Elements;
import net.minecraft.world.damagesource.DamageTypes;
import java.util.Optional;

import rotp.core.api.stand.StandUserSize;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.standarrow.StandArrowItem;
import rotp.core.modcompat.ModInteractionUtil;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.HitResultUtil;
import rotp.core.util.functions.DamageUtil;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.impl.stands.crazydiamond.CrazyDEyeOfEnderInsideEntity;
import rotp.core.api.stand.StandStaminaCostFactors;
import rotp.core.api.world.FinishedChunks;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;

import rotp.addons.frosttraveler.FrostTravelerAddon;
import rotp.addons.frosttraveler.FrostTravelerTags;
import rotp.addons.frosttraveler.ability.CreamStandActionAbility.Operation;
import rotp.addons.frosttraveler.item.CreamSprayerItem;
import rotp.addons.frosttraveler.item.DisguiseData;
import rotp.addons.frosttraveler.item.SprayerData;
import rotp.addons.frosttraveler.network.AttackStrengthResetPayload;
import rotp.addons.frosttraveler.particle.MeatParticleOptions;
import rotp.addons.frosttraveler.state.CreamOngoingEffects;
import rotp.addons.frosttraveler.state.CreamStarterService;
import rotp.addons.frosttraveler.state.CreamStarterState;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.StructureTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Fox;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.neoforge.common.EffectCures;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class CreamOperations {
    public static final double TARGET_RANGE = 4.5D;
    private static final double DEFORM_RANGE = 3.0D;
    public static final double FILL_RANGE = 3.0D;
    public static final float SELF_HEAL_STAMINA = 8.0F;
    public static final int SELF_HEAL_AMMO = 5;
    public static final float SELF_HEAL_AMOUNT = 0.25F;
    public static final int SELF_HEAL_MAX_TICKS = 60;
    public static final float ITEM_INJECTION_STAMINA = 100.0F;
    public static final int DISGUISE_ITEM_AMMO = 50;
    private static final TagKey<Item> STAND_PROOF = TagKey.create(
            Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));

    private CreamOperations() {}

    private static double reach(Player player, double blocks) {
        return blocks * StandUserSize.stand(player).reachScale();
    }

    public static boolean canBegin(
            Player player, Operation operation) {
        // 1.16 give_cs had no condition: pressed with the Stand away, it
        // summons it.
        if (operation == Operation.GIVE) {
            return true;
        }
        // 1.16 PutItemAction asked for power.isActive() after the press had
        // summoned the Stand and needed no Cream Starter, so pressed with the
        // Stand away it summoned it and went on. The other actions need the
        // sprayer, which only exists with the Stand out: 1.16 unsummoned the
        // Stand again after their refused press (afterClick), as here.
        if (operation == Operation.ITEM_INJECTION) {
            return canInjectOffhandItem(player);
        }
        if (!FrostTravelerAddon.isActiveUser(player)) {
            return false;
        }
        CreamStarterState state =
                CreamStarterService.state(player);
        ItemStack held =
                CreamStarterService.heldOwnedSprayer(player);
        return switch (operation) {
            case GIVE -> true;
            case SWITCH -> !held.isEmpty();
            case PUT_EFFECT, HEAL -> sprayCheck(player, operation, held).isPositive();
            case DEFORM ->
                    !held.isEmpty()
                            && findDeformDestination(player) != null;
            case ITEM_FILL, ENTITY_FILL ->
                    !held.isEmpty()
                            && state.ammo()
                                    < CreamStarterState.MAX_AMMO;
            case DEFENSE ->
                    !held.isEmpty()
                            && impairmentTarget(player) instanceof LivingEntity target
                            && standMayTarget(player, target);
            case DISGUISE_ITEM ->
                    CreamStarterService.isOwnedSprayer(
                                    player,
                                    player.getMainHandItem())
                            && player.getOffhandItem().isEmpty()
                            && state.ammo() >= DISGUISE_ITEM_AMMO;
            case ITEM_INJECTION ->
                    canInjectOffhandItem(player);
        };
    }

    public static boolean hasMeatSource(Player player) {
        for (int slot = 0;
                slot < player.getInventory().getContainerSize();
                slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if ((stack.is(FrostTravelerTags.EXCELLENT_MEAT)
                    || stack.is(FrostTravelerTags.GOOD_MEAT)
                    || stack.is(FrostTravelerTags.MID_MEAT)
                    || stack.is(FrostTravelerTags.BAD_MEAT))
                    && !isStandProof(stack)) {
                return true;
            }
        }
        return false;
    }

    public static void switchMode(Player player) {
        ItemStack sprayer =
                CreamStarterService.heldOwnedSprayer(player);
        if (!FrostTravelerAddon.isActiveUser(player)
                || sprayer.isEmpty()) {
            return;
        }
        CreamStarterState state =
                CreamStarterService.state(player);
        state.toggleMode();
        CreamStarterService.syncStateToStack(
                player, sprayer);
    }

    private static ItemStack oppositeHand(Player player, ItemStack sprayer) {
        return sprayer == player.getMainHandItem() ? player.getOffhandItem() : player.getMainHandItem();
    }

    static ConditionCheck sprayCheck(Player player, Operation operation, ItemStack sprayer) {
        if (sprayer.isEmpty() || !FrostTravelerAddon.isActiveUser(player)) {
            return ConditionCheck.createNegative("no_cream");
        }
        int ammo = player.level().isClientSide() ? sprayer.get(FrostTravelerAddon.SPRAYER_DATA).ammo()
                : CreamStarterService.state(player).ammo();
        if (ammo < (operation == Operation.HEAL ? SELF_HEAL_AMMO : 1)) {
            return ConditionCheck.createNegative("no_meat");
        }
        if (operation == Operation.PUT_EFFECT) {
            ItemStack other = oppositeHand(player, sprayer);
            return other.is(Items.POTION) && !isStandProof(other)
                    && other.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).hasEffects()
                    ? ConditionCheck.POSITIVE : ConditionCheck.createNegative(Component.translatableWithFallback(
                            "rotp_zcs.condition.potion", "Hold a drinkable potion in your other hand"));
        }
        if (player.getHealth() >= player.getMaxHealth()) {
            return ConditionCheck.createNegative("full_health");
        }
        StandPower power = StandPower.get(player);
        float cost = StandStaminaCostFactors.apply(power.getAbility(FrostTravelerAddon.CS_HEAL_NAME),
                power, SELF_HEAL_STAMINA, false);
        return power.isStaminaInfinite() || power.getStamina() >= power.getStaminaCostShare(cost)
                ? ConditionCheck.POSITIVE : ConditionCheck.createNegative("not_enough_stamina");
    }

    /** Check both hands again after the windup. Commit the dose and bottle together, once. */
    public static void loadPotion(Player player) {
        ItemStack sprayer = CreamStarterService.heldOwnedSprayer(player);
        if (!sprayCheck(player, Operation.PUT_EFFECT, sprayer).isPositive()) {
            return;
        }
        ItemStack other = oppositeHand(player, sprayer);
        CreamStarterService.state(player).infuse(other.get(DataComponents.POTION_CONTENTS));
        other.shrink(1);
        ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
        if (!player.getInventory().add(bottle)) {
            player.spawnAtLocation(bottle);
        }
        CreamStarterService.syncStateToStack(player, sprayer);
    }

    /** Pay immediately so the last affordable graft ends the hold in this tick. */
    public static boolean selfHealTick(Player player, StandEntity stand, EntityActionType ability) {
        ItemStack sprayer = CreamStarterService.heldOwnedSprayer(player);
        if (!sprayCheck(player, Operation.HEAL, sprayer).isPositive()) {
            return false;
        }
        StandPower power = StandPower.get(player);
        StandAbilityStamina.consume(ability, power, SELF_HEAL_STAMINA, false);
        CreamStarterService.state(player).consumeAmmo(SELF_HEAL_AMMO);
        CreamStarterService.syncStateToStack(player, sprayer);
        power.addExp(0.1F);
        player.heal(SELF_HEAL_AMOUNT);
        player.level().playSound(null, stand.blockPosition(), FrostTravelerAddon.CS_SHOT.get(),
                SoundSource.PLAYERS, 1.0F, 1.0F);
        return sprayCheck(player, Operation.HEAL, sprayer).isPositive();
    }

    public static boolean fillFromItem(Player player) {
        CreamStarterState state =
                CreamStarterService.state(player);
        ItemStack sprayer =
                CreamStarterService.heldOwnedSprayer(player);
        if (!FrostTravelerAddon.isActiveUser(player)
                || sprayer.isEmpty()
                || state.ammo() >= CreamStarterState.MAX_AMMO) {
            return false;
        }
        return consumeFirst(player, FrostTravelerTags.EXCELLENT_MEAT, 240)
                || consumeFirst(player, FrostTravelerTags.GOOD_MEAT, 80)
                || consumeFirst(player, FrostTravelerTags.MID_MEAT, 60)
                || consumeFirst(player, FrostTravelerTags.BAD_MEAT, 30);
    }

    private static boolean consumeFirst(
            Player player, TagKey<Item> tag, int amount) {
        CreamStarterState state =
                CreamStarterService.state(player);
        for (int slot = 0;
                slot < player.getInventory().getContainerSize();
                slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (!stack.isEmpty() && stack.is(tag) && !isStandProof(stack)) {
                stack.shrink(1);
                state.setAmmo(state.ammo() + amount);
                syncHeld(player);
                return true;
            }
        }
        return false;
    }

    public static boolean fillFromEntity(Player player) {
        CreamStarterState state =
                CreamStarterService.state(player);
        ItemStack sprayer =
                CreamStarterService.heldOwnedSprayer(player);
        if (!FrostTravelerAddon.isActiveUser(player)
                || sprayer.isEmpty()
                || state.ammo() >= CreamStarterState.MAX_AMMO) {
            return false;
        }
        LivingEntity controller = FrostTravelerAddon.controller(player);
        double range = reach(player, FILL_RANGE);
        ActionTarget clipped = HitResultUtil.clip(
                player.getEyePosition(),
                player.getLookAngle(),
                range,
                range,
                player.level(),
                entity -> entity != player && entity != controller,
                player,
                0.0D,
                // 1.16 FillingEntities: JojoModUtil.rayTrace with the OUTLINE block mode, so grass, a flower or a
                // torch in front is a block hit and not the miss that fills from the user
                ClipContext.Block.OUTLINE);
        LivingEntity target;
        if (clipped == null || clipped.isEmpty(player.level())) {
            target = player;
        } else if (HitResultUtil.isTargetWithinRange(
                clipped, player, player.level(), range, range)
                && clipped.getMainEntity() instanceof LivingEntity living
                && living.isAlive()) {
            target = living;
        } else {
            return false;
        }
        if (target != null
                && target.getType().is(
                        FrostTravelerTags.NO_MEATABLE)) {
            return false;
        }
        // 1.16 FillingEntities.fillEntities: under 0.5 health adds nothing.
        int amount = Math.round(target.getHealth());
        int rawAmmo = state.ammo() + amount;
        state.setAmmo(rawAmmo);
        CreamStarterService.syncStateToStack(player, sprayer);
        if (rawAmmo <= CreamStarterState.MAX_AMMO
                && player.getRandom().nextFloat() < 0.3F) {
            Player attacker = target != player ? player : null;
            Elements.hurtAs(target, DamageTypes.GENERIC, 1.0F, attacker, attacker);
        }
        return true;
    }

    /** Recheck the original opening and the full landing volume at perform time. */
    public static boolean deform(Player player, DeformEntry entry) {
        DeformLanding landing = deformDestination(player, entry);
        if (landing == null) {
            return false;
        }
        Vec3 feet = landing.feet();
        player.setPose(landing.pose());
        player.teleportTo(feet.x, feet.y, feet.z);
        return true;
    }

    public static boolean impairTarget(Player player) {
        Impairment impairment = findImpairment(player);
        if (impairment == null) {
            return false;
        }
        // 1.16 DeformTargetAction: ambient, visible and showIcon all false.
        if (impairment.blind()) {
            CreamOngoingEffects.apply(impairment.target(), player, new MobEffectInstance(
                    MobEffects.BLINDNESS, 60, 0, false, false, false));
        } else if (impairment.slow()) {
            CreamOngoingEffects.apply(impairment.target(), player, new MobEffectInstance(
                    MobEffects.MOVEMENT_SLOWDOWN, 60, 2, false, false, false));
        }
        player.level().playSound(
                null,
                impairment.target().blockPosition(),
                FrostTravelerAddon.CS_SHOT.get(),
                player.getSoundSource(),
                1.0F,
                1.0F);
        spawnImpairmentParticle(player, impairment.target());
        cooldownSprayer(player);
        // 1.16 cs_def was swingHand() without withUserPunch: going off swung
        // the main arm and reset the attack strength on both sides.
        player.swing(InteractionHand.MAIN_HAND, true);
        player.resetAttackStrengthTicker();
        if (player instanceof ServerPlayer serverPlayer) {
            PacketDistributor.sendToPlayer(
                    serverPlayer, AttackStrengthResetPayload.INSTANCE);
        }
        return true;
    }

    public static boolean createDisguiseItem(Player player) {
        CreamStarterState state =
                CreamStarterService.state(player);
        ItemStack main = player.getMainHandItem();
        if (!CreamStarterService.isOwnedSprayer(player, main)
                || !player.getOffhandItem().isEmpty()
                || state.ammo() < DISGUISE_ITEM_AMMO) {
            return false;
        }
        if (!state.consumeAmmo(DISGUISE_ITEM_AMMO)) {
            return false;
        }
        ItemStack mask = new ItemStack(
                FrostTravelerAddon.MEAT_DGS_ITEM.get());
        mask.set(
                FrostTravelerAddon.DISGUISE_DATA,
                DisguiseData.blank(player.getUUID()));
        player.setItemInHand(
                net.minecraft.world.InteractionHand.OFF_HAND,
                mask);
        syncHeld(player);
        return true;
    }

    /**
     * 1.16 PutItemAction.standPerform: the offhand item goes into the entity its task holds. The stamina is the
     * action's, paid at the perform whatever this does (CreamStandActionAbility).
     */
    public static boolean injectOffhandItem(
            Player player, LivingEntity target) {
        ItemStack item = player.getOffhandItem();
        if (!FrostTravelerAddon.isActiveUser(player)
                || item.isEmpty()
                || !isInjectableItem(item)
                || target == null
                || !target.isAlive()
                || target.getType().is(
                        FrostTravelerTags.NO_MEATABLE)
                || !applyItemEffect(target, item, player)) {
            return false;
        }
        item.shrink(1);
        player.level().playSound(
                null,
                player.blockPosition(),
                FrostTravelerAddon.CS_SHOT.get(),
                player.getSoundSource(),
                1.0F,
                1.0F);
        return true;
    }

    // 1.16 PutItemAction checked no stamina: staminaCost(100) was only paid at the perform.
    private static boolean canInjectOffhandItem(Player player) {
        ItemStack item = player.getOffhandItem();
        LivingEntity target = injectionTarget(player);
        return !item.isEmpty()
                && isInjectableItem(item)
                && target != null
                && !target.getType().is(
                        FrostTravelerTags.NO_MEATABLE)
                && standMayTarget(player, target);
    }

    /**
     * 1.16 StandEntityAction.checkStandTarget, which refused an ENTITY target silently, on the press and on every
     * held tick, unless StandEntity.canAttack let the Stand attack it. cs_item's press had summoned the Stand first,
     * so with the Stand away the same rules are asked of its user: no friendly fire, not an animal riding with the
     * user, not the user's own tamed animal.
     */
    public static boolean standMayTarget(
            Player player, LivingEntity target) {
        StandEntity stand = FrostTravelerAddon.controller(player);
        if (stand != null) {
            return stand.canAttackEntity(target);
        }
        if (target == player
                || !DamageUtil.isNotFriendlyFire(
                        player, StandUtil.getStandUser(target))) {
            return false;
        }
        if (target instanceof Animal) {
            if (target.isPassengerOfSameVehicle(player)) {
                return false;
            }
            if (target instanceof TamableAnimal tameable
                    && tameable.getOwner() == player) {
                return false;
            }
        }
        return true;
    }

    /** The entity cs_item is pressed at. */
    public static LivingEntity injectionTarget(Player player) {
        return findLivingTarget(player, reach(player, TARGET_RANGE));
    }

    /** The entity cs_def is pressed at. */
    public static LivingEntity impairmentTarget(Player player) {
        Impairment impairment = findImpairment(player);
        return impairment != null ? impairment.target() : null;
    }

    /**
     * 1.16 PutItemAction.onTaskStopped released the main-hand item whenever the task stopped, fired or not: the
     * Cream Starter's releaseUsing put it on cooldown.
     */
    public static void releaseMainHandSprayer(Player player) {
        if (CreamStarterService.isOwnedSprayer(
                player, player.getMainHandItem())) {
            cooldownSprayer(player);
        }
    }

    private static void cooldownSprayer(Player player) {
        player.getCooldowns().addCooldown(
                FrostTravelerAddon.CREAM_STARTER_ITEM.get(),
                CreamSprayerItem.RELEASE_COOLDOWN);
        ItemStack stack =
                CreamStarterService.heldOwnedSprayer(player);
        SprayerData data = stack.get(
                FrostTravelerAddon.SPRAYER_DATA);
        if (data != null) {
            stack.set(
                    FrostTravelerAddon.SPRAYER_DATA,
                    data.withTransformationTicks(0));
        }
    }

    private static void spawnImpairmentParticle(
            Player player, LivingEntity target) {
        if (!(player.level()
                instanceof ServerLevel serverLevel)) {
            return;
        }
        Vec3 start = player.getEyePosition();
        Vec3 delta = target.getBoundingBox()
                .getCenter()
                .subtract(start);
        serverLevel.sendParticles(
                new MeatParticleOptions(player.getUUID()),
                player.getX(),
                player.getY()
                        + player.getBbHeight() * 0.625D,
                player.getZ(),
                0,
                delta.x,
                delta.y,
                delta.z,
                1.0D);
    }

    private static DeformLanding findDeformDestination(Player player) {
        return deformDestination(player, deformSource(player));
    }

    /** A top or bottom hit on a horizontal-only opening needs the user's facing at the press. */
    public record DeformEntry(BlockHitResult hit, Direction through) {
        boolean matches(ActionTarget target) {
            return hit.getBlockPos().equals(target.getBlockPos()) && hit.getDirection() == target.getFace();
        }
    }

    public static DeformEntry deformSource(Player player) {
        BlockHitResult hit = FrostTravelerAddon.isActiveUser(player) ? aimedBlock(player) : null;
        if (hit == null) {
            return null;
        }
        Direction face = hit.getDirection();
        BlockState state = player.level().getBlockState(hit.getBlockPos());
        Direction through = face.getAxis().isVertical() && !state.is(FrostTravelerTags.VERTICAL)
                ? player.getDirection()
                : face.getOpposite();
        return new DeformEntry(hit, through);
    }

    /**
     * The block the user looks at within reach, the target 1.16 cs_deform checked. That was the vanilla crosshair
     * target: a pickable entity before the block (within the entity reach, or past it, which vanilla makes a miss)
     * took its place, and a BLOCK action refused the press without a message.
     */
    public static BlockHitResult aimedBlock(Player player) {
        if (!(player.pick(reach(player, DEFORM_RANGE), 1.0F, false)
                        instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        Vec3 eye = player.getEyePosition();
        double blockDistance = Math.sqrt(
                eye.distanceToSqr(hit.getLocation()));
        return HitResultUtil.clipMultipleEntities(
                        eye,
                        player.getLookAngle(),
                        blockDistance,
                        player.level(),
                        player,
                        null,
                        0.0D,
                        0.0D).isEmpty()
                ? hit
                : null;
    }

    public record DeformLanding(Vec3 feet, Pose pose) {}

    private static final Pose[] DEFORM_POSES = {Pose.STANDING, Pose.CROUCHING, Pose.SWIMMING};

    /** Check the line to the pressed opening even if the camera is now pointed elsewhere. */
    private static boolean canReachDeformEntry(Player player, BlockHitResult hit) {
        Vec3 eye = player.getEyePosition();
        Vec3 toEntry = hit.getLocation().subtract(eye);
        if (toEntry.lengthSqr() > Mth.square(reach(player, DEFORM_RANGE))) {
            return false;
        }
        BlockHitResult obstruction = player.level().clip(new ClipContext(
                eye, hit.getLocation(), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return (obstruction.getType() == HitResult.Type.MISS || obstruction.getBlockPos().equals(hit.getBlockPos()))
                && HitResultUtil.clipMultipleEntities(eye, toEntry, toEntry.length(), player.level(), player,
                        null, 0.0D, 0.0D).isEmpty();
    }

    /** Validate the entire body in its actual landing pose. */
    public static DeformLanding deformDestination(
            Player player, DeformEntry entry) {
        Level level = player.level();
        if (entry == null || !FrostTravelerAddon.isActiveUser(player)) {
            return null;
        }
        BlockPos source = entry.hit().getBlockPos();
        Direction through = entry.through();
        if (!level.hasChunkAt(source) || !level.getBlockState(source).is(through.getAxis().isHorizontal()
                ? FrostTravelerTags.HORIZONTAL : FrostTravelerTags.VERTICAL)
                || !canReachDeformEntry(player, entry.hit())) {
            return null;
        }
        Vec3 exit = Vec3.atBottomCenterOf(source.relative(through));
        if (through.getAxis().isHorizontal()) {
            // Preserve the one-block drop through a high opening and the half-block lift over a fence.
            // Sweep the actual footprint so slabs and other partial blocks support the same feet we check below.
            double lift = 0.5D;
            AABB body = player.getDimensions(Pose.STANDING).makeBoundingBox(exit.add(0, lift, 0));
            AABB sole = new AABB(body.minX, body.minY, body.minZ, body.maxX, body.minY + 1.0E-4D, body.maxZ);
            if (!loaded(level, sole)) {
                return null;
            }
            // A top slab can block the raised start while leaving a clear passage underneath.
            if (level.getBlockCollisions(player, sole).iterator().hasNext()) {
                sole = sole.move(0, -lift, 0);
                lift = 0.0D;
                if (level.getBlockCollisions(player, sole).iterator().hasNext()) {
                    return null;
                }
            }
            double fall = -1.0D - lift;
            AABB sweep = sole.expandTowards(0, fall, 0);
            if (!loaded(level, sweep)) {
                return null;
            }
            double drop = Shapes.collide(Direction.Axis.Y, sole, level.getBlockCollisions(player, sweep), fall);
            exit = exit.add(0, lift + drop, 0);
        }
        for (Pose pose : DEFORM_POSES) {
            var dimensions = player.getDimensions(pose);
            Vec3 feet = through == Direction.DOWN
                    ? Vec3.atBottomCenterOf(source).subtract(0, dimensions.height(), 0)
                    : exit;
            AABB box = dimensions.makeBoundingBox(feet).deflate(1.0E-7D);
            if (loaded(level, box) && level.noCollision(player, box)) {
                return new DeformLanding(feet, pose);
            }
        }
        return null;
    }

    private static boolean loaded(Level level, AABB box) {
        BlockPos min = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockPos max = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
        return level.isInWorldBounds(min) && level.isInWorldBounds(max)
                && FinishedChunks.areReadyForCollision(level, min, max);
    }

    private static Impairment findImpairment(Player player) {
        double range = reach(player, TARGET_RANGE);
        LivingEntity target =
                findLivingTarget(player, range);
        if (target == null) {
            return null;
        }
        Vec3 start = player.getEyePosition();
        Vec3 end = start.add(
                player.getLookAngle().scale(range));
        Vec3 hit = target.getBoundingBox()
                .clip(start, end)
                .orElse(target.getBoundingBox().getCenter());
        double eyeY = target.getY() + target.getEyeHeight();
        Vec3 targetToPlayer = player.getEyePosition()
                .subtract(target.getEyePosition())
                .normalize();
        boolean blind = Math.abs(hit.y - eyeY) < 0.35D
                && target.getLookAngle()
                        .dot(targetToPlayer) > 0.5D;
        boolean slow =
                Math.abs(hit.y - (target.getY() + 0.25D))
                        < 0.5D;
        return blind || slow
                ? new Impairment(target, blind, slow)
                : null;
    }

    private static LivingEntity findLivingTarget(
            Player player, double range) {
        ActionTarget clipped = HitResultUtil.clip(
                player.getEyePosition(),
                player.getLookAngle(),
                range,
                range,
                player.level(),
                entity -> entity instanceof LivingEntity
                        && entity != player,
                player,
                0.0D);
        if (clipped == null
                || clipped.isEmpty(player.level())
                || !HitResultUtil.isTargetWithinRange(
                        clipped,
                        player,
                        player.level(),
                        range,
                        range)) {
            return null;
        }
        return clipped.getMainEntity()
                instanceof LivingEntity target
                && target.isAlive()
                ? target
                : null;
    }

    private static void syncHeld(Player player) {
        CreamStarterService.syncStateToStack(
                player,
                CreamStarterService.heldOwnedSprayer(player));
    }

    private static boolean applyItemEffect(
            LivingEntity target,
            ItemStack item,
            LivingEntity user) {
        if (item.is(Items.CHORUS_FRUIT)) {
            chorusFruitTeleport(target, user);
        } else if (item.is(Items.ENDER_EYE)) {
            // 1.16 ITEM_ACTION fired on the item alone: without a
            // stronghold the eye is still used up.
            enderEyeFlight(target, item, user);
        } else if (item.is(Items.SNOWBALL)) {
            CreamOngoingEffects.apply(target, user, new MobEffectInstance(
                    ModStatusEffects.FREEZE, 40, 0));
        } else if (item.is(Items.SNOW)) {
            CreamOngoingEffects.apply(target, user, new MobEffectInstance(
                    ModStatusEffects.FREEZE, 80, 0));
        } else if (item.is(Items.SNOW_BLOCK)) {
            CreamOngoingEffects.apply(target, user, new MobEffectInstance(
                    ModStatusEffects.FREEZE, 120, 1));
        } else if (item.is(Items.ICE)) {
            CreamOngoingEffects.apply(target, user, new MobEffectInstance(
                    ModStatusEffects.FREEZE, 200, 1));
        } else if (item.is(Items.PACKED_ICE)) {
            CreamOngoingEffects.apply(target, user, new MobEffectInstance(
                    ModStatusEffects.FREEZE, 200, 2));
        } else if (item.is(Items.BLUE_ICE)) {
            CreamOngoingEffects.apply(target, user, new MobEffectInstance(
                    ModStatusEffects.FREEZE, 200, 3));
        } else if (item.is(Items.FIRE_CHARGE)) {
            CreamOngoingEffects.ignite(target, user, 5 * 20);
        } else if (item.is(Items.BLAZE_POWDER)) {
            CreamOngoingEffects.ignite(target, user, 10 * 20);
        } else if (item.is(Items.LAVA_BUCKET)
                || item.is(Items.BLAZE_ROD)) {
            CreamOngoingEffects.ignite(target, user, 20 * 20);
        } else if (item.is(Items.GLOWSTONE_DUST)) {
            CreamOngoingEffects.apply(target, user, new MobEffectInstance(
                    MobEffects.GLOWING, 100, 0));
        } else if (item.is(Items.SPECTRAL_ARROW)) {
            CreamOngoingEffects.apply(target, user, new MobEffectInstance(
                    MobEffects.GLOWING, 200, 0));
        } else if (item.is(Items.GLOWSTONE)) {
            CreamOngoingEffects.apply(target, user, new MobEffectInstance(
                    MobEffects.GLOWING, 400, 0));
        } else if (item.is(Items.MILK_BUCKET)) {
            target.removeEffectsCuredBy(EffectCures.MILK);
        } else if (item.getItem() instanceof StandArrowItem) {
            return pierceWithStandArrow(target, item, user);
        } else {
            PotionContents potion =
                    item.get(DataComponents.POTION_CONTENTS);
            if (potion != null && potion.hasEffects()) {
                potion.forEachEffect(effect ->
                        target.addEffect(
                                new MobEffectInstance(effect)));
            } else if (item.get(DataComponents.FOOD) != null) {
                target.eat(
                        target.level(), item.copyWithCount(1));
                if (item.is(Items.ENCHANTED_GOLDEN_APPLE)) {
                    VampirismData
                            .startCuringFromEnchantedGoldenApple(
                                    target);
                }
            } else {
                return false;
            }
        }
        return true;
    }

    private static boolean isStandProof(ItemStack stack) {
        return stack.is(STAND_PROOF);
    }

    private static boolean isInjectableItem(ItemStack item) {
        if (isStandProof(item)) {
            return false;
        }
        PotionContents potion =
                item.get(DataComponents.POTION_CONTENTS);
        return item.is(Items.CHORUS_FRUIT)
                || item.is(Items.ENDER_EYE)
                || item.is(Items.SNOWBALL)
                || item.is(Items.SNOW)
                || item.is(Items.SNOW_BLOCK)
                || item.is(Items.ICE)
                || item.is(Items.PACKED_ICE)
                || item.is(Items.BLUE_ICE)
                || item.is(Items.FIRE_CHARGE)
                || item.is(Items.BLAZE_POWDER)
                || item.is(Items.BLAZE_ROD)
                || item.is(Items.LAVA_BUCKET)
                || item.is(Items.GLOWSTONE_DUST)
                || item.is(Items.SPECTRAL_ARROW)
                || item.is(Items.GLOWSTONE)
                || item.is(Items.MILK_BUCKET)
                || item.getItem() instanceof StandArrowItem
                || potion != null && potion.hasEffects()
                || item.get(DataComponents.FOOD) != null;
    }

    private static void chorusFruitTeleport(
            LivingEntity target, LivingEntity user) {
        if (ModInteractionUtil.isEntityEnderman(target)) {
            target.heal(6.0F);
            return;
        }
        double previousX = target.getX();
        double previousY = target.getY();
        double previousZ = target.getZ();
        for (int attempt = 0; attempt < 16; attempt++) {
            double y = Mth.clamp(
                    target.getY()
                            + target.getRandom().nextInt(16)
                            - 8.0D,
                    target.level().getMinBuildHeight(),
                    target.level().getMaxBuildHeight() - 1.0D);
            Vec3 middle = target.position().add(
                    user.getLookAngle().scale(12.0D));
            double x = middle.x
                    + (target.getRandom().nextDouble() - 0.5D)
                            * 8.0D;
            double z = middle.z
                    + (target.getRandom().nextDouble() - 0.5D)
                            * 8.0D;
            if (target.isPassenger()) {
                target.stopRiding();
            }
            EntityTeleportEvent.ChorusFruit event =
                    EventHooks.onChorusFruitTeleport(
                            target, x, y, z);
            if (!event.isCanceled()
                    && target.randomTeleport(
                            event.getTargetX(),
                            event.getTargetY(),
                            event.getTargetZ(),
                            true)) {
                float yaw = target.getRandom().nextFloat() * 360.0F;
                target.setYRot(yaw);
                target.yRotO = yaw;
                var sound = target instanceof Fox
                        ? SoundEvents.FOX_TELEPORT
                        : SoundEvents.CHORUS_FRUIT_TELEPORT;
                target.level().playSound(
                        null,
                        previousX,
                        previousY,
                        previousZ,
                        sound,
                        SoundSource.PLAYERS,
                        1.0F,
                        1.0F);
                target.playSound(sound, 1.0F, 1.0F);
                break;
            }
        }
    }

    private static void enderEyeFlight(
            LivingEntity target,
            ItemStack item,
            LivingEntity user) {
        if (!(target.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        BlockPos stronghold = serverLevel.findNearestMapStructure(
                StructureTags.EYE_OF_ENDER_LOCATED,
                target.blockPosition(),
                100,
                false);
        if (stronghold == null) {
            return;
        }
        CrazyDEyeOfEnderInsideEntity eye =
                new CrazyDEyeOfEnderInsideEntity(
                        serverLevel, target);
        eye.setItem(item.copyWithCount(1));
        eye.signalTo(stronghold);
        playEnderEyeLaunch(serverLevel, target);
        serverLevel.levelEvent(
                null, 1003, target.blockPosition(), 0);
        serverLevel.addFreshEntity(eye);
        if (target instanceof ServerPlayer serverPlayer) {
            CriteriaTriggers.USED_ENDER_EYE.trigger(
                    serverPlayer, stronghold);
        }
        if (user instanceof ServerPlayer serverPlayer) {
            CriteriaTriggers.USED_ENDER_EYE.trigger(
                    serverPlayer, stronghold);
        }
    }

    /** 1.16 PutItemAction.enderEyeFlight: the vanilla ender eye throw's sound, pitched by the target's random. */
    public static void playEnderEyeLaunch(
            ServerLevel serverLevel, LivingEntity target) {
        serverLevel.playSound(
                null,
                target.getX(),
                target.getY(),
                target.getZ(),
                SoundEvents.ENDER_EYE_LAUNCH,
                SoundSource.NEUTRAL,
                0.5F,
                0.4F / (target.getRandom().nextFloat() * 0.4F + 0.8F));
    }

    private static boolean pierceWithStandArrow(
            LivingEntity target,
            ItemStack item,
            LivingEntity user) {
        if (target.level().isClientSide()
                || rotp.core.powersystem
                        .standpower.StandUtil
                        .isEntityStandUser(target)) {
            return false;
        }
        boolean pierced = StandArrowItem.onPiercedByArrow(
                target,
                item,
                target.level(),
                Optional.ofNullable(user));
        if (pierced && !StandArrowItem.isInvulnerable(target)) {
            StandArrowItem.dealDamageFromArrow(
                    target,
                    item,
                    user,
                    user,
                    false,
                    false);
        }
        if (pierced
                && target.level()
                        instanceof ServerLevel serverLevel) {
            ItemStack saved = item.copy();
            item.hurtAndBreak(
                    1,
                    serverLevel,
                    target,
                    broken -> StandArrowItem.onBreakArrow(
                            serverLevel,
                            target,
                            null,
                            null,
                            broken,
                            saved));
        }
        return pierced;
    }

    private record Impairment(
            LivingEntity target, boolean blind, boolean slow) {}
}
