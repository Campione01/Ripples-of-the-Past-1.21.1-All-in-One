package rotp.addons.softandwet.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetTuning;
import rotp.addons.softandwet.encasement.Encasement;
import rotp.addons.softandwet.entity.EncasementBubbleEntity;
import rotp.addons.softandwet.ladder.BubbleLadders;
import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.ModGamerules;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(SoftAndWetAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ProtectionGameTests {
    @GameTest(template = "empty", batch = "sw_encasement_interaction")
    public static void t19RightClickAndPrecisePop(GameTestHelper helper) {
        FakePlayer user = player(helper, sceneOrigin(helper));
        StandPower power = grantStand(helper, user);
        try {
            EncasementBubbleEntity older = placeBubble(helper, user);
            EncasementBubbleEntity bubble = placeBubble(helper, user);
            helper.assertTrue(older.isRemoved(), "A second placed encasement did not pop the first");
            helper.assertTrue(bubble.interact(user, InteractionHand.MAIN_HAND) == InteractionResult.CONSUME
                            && Encasement.isEncased(user) && bubble.isFriendly(),
                    "The owner could not enter the placed bubble by right-clicking it");
            helper.assertTrue(NativeGifts.level(user, NativeGift.JUMP) == 2 && !user.hasEffect(MobEffects.JUMP),
                    "Friendly encasement did not grant a jump of level II by nature");

            press(helper, power, "bubble_pop_one", InputMethod.HOLD);
            helper.assertFalse(bubble.isRemoved(), "Precise Pop fired before release");
            AbilityInput.keyRelease((short) 20, user);
            helper.assertTrue(bubble.isRemoved() && !Encasement.isEncased(user),
                    "Releasing Precise Pop while aiming at the owner's encasement did not free the occupant");
        }
        finally {
            Encasement.popOwned(user);
            user.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "sw_encasement_protection")
    public static void t19FriendlyEnvironmentalProtection(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = sceneOrigin(helper);
        Mob friendly = spawn(helper, EntityType.PIG, pos);
        BlockState original = level.getBlockState(pos);
        try {
            helper.assertTrue(Encasement.encaseSelf(friendly), "Could not self-encase the simulated creature");
            float health = friendly.getHealth();
            friendly.causeFallDamage(12, 1, friendly.damageSources().fall());
            helper.assertTrue(friendly.getHealth() == health && Encasement.isEncased(friendly),
                    "A friendly encasement did not stop fall damage");

            level.setBlockAndUpdate(pos, Blocks.POWDER_SNOW.defaultBlockState());
            friendly.setTicksFrozen(80);
            level.tickNonPassenger(friendly);
            helper.assertTrue(friendly.isInPowderSnow && friendly.getTicksFrozen() == 0,
                    "A friendly encasement did not keep its occupant from freezing in powder snow");

            level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState());
            friendly.moveTo(Vec3.atBottomCenterOf(pos));
            friendly.setDeltaMovement(Vec3.ZERO);
            friendly.setAirSupply(40);
            level.tickNonPassenger(friendly);
            helper.assertTrue(friendly.isEyeInFluid(FluidTags.WATER) && friendly.getAirSupply() == 44,
                    "A submerged friendly occupant did not recover four air per tick");
        }
        finally {
            Encasement.popOwned(friendly);
            friendly.discard();
            level.setBlockAndUpdate(pos, original);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "sw_encasement_contact")
    public static void t19MobContactBossImmunityAndExpiry(GameTestHelper helper) {
        BlockPos pos = sceneOrigin(helper);
        Mob user = spawn(helper, EntityType.PIG, pos);
        grantStand(helper, user);
        Mob creature = spawn(helper, EntityType.PIG, pos.east(3));
        Mob boss = spawn(helper, EntityType.ELDER_GUARDIAN, pos.east(3));
        try {
            EncasementBubbleEntity bubble = placeBubble(helper, user);
            boss.moveTo(bubble.position());
            helper.assertTrue(boss.getBbWidth() < 2 && boss.getBbHeight() < 2
                            && boss.getBoundingBox().intersects(bubble.getBoundingBox()),
                    "Boss fixture did not meet the normal contact geometry");
            bubble.tick();
            helper.assertTrue(bubble.isPlaced() && !Encasement.isEncased(boss)
                            && !Encasement.encaseHostile(user, boss),
                    "An otherwise eligible boss was encased");
            boss.discard();

            creature.moveTo(bubble.position());
            bubble.tick();
            helper.assertTrue(bubble.getOccupant() == creature && !bubble.isFriendly()
                            && Encasement.isEncased(creature),
                    "A normal living creature was not encased on contact");
            for (int tick = 0; tick < 99; tick++) {
                bubble.tick();
            }
            helper.assertTrue(Encasement.isEncased(creature), "Hostile creature bubble expired before tick 100");
            bubble.tick();
            helper.assertTrue(bubble.isRemoved() && !Encasement.isEncased(creature),
                    "The 100-tick hostile bubble did not pop on expiry");
        }
        finally {
            Encasement.popOwned(user);
            boss.discard();
            creature.discard();
            user.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "sw_encasement_damage")
    public static void t19BreakDamageSharpWeaponsAndArrow(GameTestHelper helper) {
        BlockPos pos = sceneOrigin(helper);
        Mob user = spawn(helper, EntityType.PIG, pos);
        Mob lightHit = spawn(helper, EntityType.PIG, pos.east(1));
        Mob heavyHit = spawn(helper, EntityType.PIG, pos.east(2));
        Mob swordHit = spawn(helper, EntityType.PIG, pos.east(3));
        Mob arrowHit = spawn(helper, EntityType.PIG, pos.east(4));
        Arrow arrow = EntityType.ARROW.create(helper.getLevel());
        helper.assertTrue(arrow != null, "Could not create test arrow");
        try {
            helper.assertTrue(Encasement.encaseHostile(user, lightHit) && Encasement.encaseHostile(user, heavyHit)
                            && Encasement.encaseHostile(user, swordHit) && Encasement.encaseHostile(user, arrowHit),
                    "Could not wrap the four damage fixtures");
            lightHit.hurt(lightHit.damageSources().generic(), 3.0F);
            heavyHit.hurt(heavyHit.damageSources().generic(), 4.0F);
            user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
            swordHit.hurt(swordHit.damageSources().mobAttack(user), 1.0F);
            arrowHit.hurt(arrowHit.damageSources().arrow(arrow, user), 1.0F);
            helper.assertTrue(Encasement.isEncased(lightHit), "Three blunt damage popped the bubble");
            helper.assertFalse(Encasement.isEncased(heavyHit), "Four blunt damage did not pop the bubble");
            helper.assertFalse(Encasement.isEncased(swordHit), "A low-damage sword hit did not pop the bubble");
            helper.assertFalse(Encasement.isEncased(arrowHit), "A low-damage arrow hit did not pop the bubble");
        }
        finally {
            Encasement.popOwned(user);
            List.of(lightHit, heavyHit, swordHit, arrowHit, user).forEach(Mob::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "sw_ladder_cadence")
    public static void t21TenBlocksEverySixTicksAndClear(GameTestHelper helper) {
        FakePlayer user = player(helper, sceneOrigin(helper));
        user.setXRot(-90);
        StandPower power = grantStand(helper, user);
        try {
            var type = SoftAndWetAddon.SOFT_AND_WET.get();
            power.setResolveLevel(2);
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(type.summon(user, power), "Could not summon Soft and Wet for the ladder action");
            StandEntity stand = power.getSummonedStandEntity();
            helper.assertTrue(stand != null, "The ladder user had no summoned Stand");
            stand.summonLockTicks = 0;
            LivingComponentAction action = LivingComponentAction.getComponent(stand);
            BubbleLadders.Trail trail = BubbleLadders.Trail.start(user);
            press(helper, power, "bubble_ladder", InputMethod.CLICK);
            List<Integer> placementTicks = new ArrayList<>();
            int previous = 0;
            for (int tick = 0; tick < 72; tick++) {
                action.tick();
                int count = countScaffolds(helper.getLevel(), trail);
                if (count != previous) {
                    helper.assertTrue(count == previous + 1, "Multiple ladder blocks appeared on one tick");
                    if (previous == 0) {
                        helper.assertTrue(isScaffold(helper.getLevel(), user.blockPosition()),
                                "Upward Bubble Ladder left the user's feet without a scaffold");
                    }
                    helper.assertTrue(isScaffold(helper.getLevel(), trail.position(previous)),
                            "Ladder did not place its next block along the initial aim");
                    placementTicks.add(tick);
                    previous = count;
                }
            }
            helper.assertTrue(placementTicks.size() == 10 && !isScaffold(helper.getLevel(), trail.position(10)),
                    "One ladder action did not stop at exactly ten blocks");
            for (int step = 1; step < placementTicks.size(); step++) {
                helper.assertTrue(placementTicks.get(step) - placementTicks.get(step - 1) == 6,
                        "Ladder blocks were not spaced six action ticks apart");
            }
            press(helper, power, "bubble_ladder_clear", InputMethod.CLICK);
            helper.assertTrue(countScaffolds(helper.getLevel(), trail) == 0,
                    "Ladder Clear left the user's scaffold blocks in place");
        }
        finally {
            BubbleLadders.clearOwned(user);
            SoftAndWetAddon.SOFT_AND_WET.get().forceUnsummon(user, power);
            user.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "sw_ladder_permission")
    public static void t21AirExceptionAndReplacementPermission(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = sceneOrigin(helper);
        FakePlayer user = player(helper, pos);
        user.setXRot(-90);
        BubbleLadders.Trail trail = BubbleLadders.Trail.start(user);
        BlockPos air = trail.position(0);
        BlockPos plants = trail.position(2);
        BlockState originalFooting = level.getBlockState(plants.below());
        BlockState originalPlants = level.getBlockState(plants);
        GameRules.BooleanValue breaking = level.getGameRules().getRule(ModGamerules.BREAK_BLOCKS);
        boolean originallyEnabled = breaking.get();
        try {
            helper.assertTrue(level.getBlockState(air).isAir() && level.mayInteract(user, air),
                    "Air placement fixture is obstructed or protected");
            level.setBlockAndUpdate(plants.below(), Blocks.GRASS_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(plants, Blocks.SHORT_GRASS.defaultBlockState());
            helper.assertTrue(level.getBlockState(plants).canBeReplaced() && level.mayInteract(user, plants),
                    "Replacement fixture is not an otherwise-permitted replaceable block");
            breaking.set(false, level.getServer());
            helper.assertTrue(BubbleLadders.place(user, trail, 0) && isScaffold(level, air),
                    "The world edit rule blocked placement into permitted air");
            helper.assertTrue(!BubbleLadders.place(user, trail, 2) && level.getBlockState(plants).is(Blocks.SHORT_GRASS),
                    "Ladder replaced grass while the world edit rule was off");
            breaking.set(true, level.getServer());
            helper.assertTrue(BubbleLadders.place(user, trail, 2) && isScaffold(level, plants),
                    "Ladder did not replace otherwise-permitted grass with world edits enabled");
        }
        finally {
            breaking.set(originallyEnabled, level.getServer());
            BubbleLadders.clearOwned(user);
            level.setBlockAndUpdate(plants.below(), originalFooting);
            level.setBlockAndUpdate(plants, originalPlants);
            user.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "sw_ladder_landing")
    public static void t21LandingClimbAndCrouch(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos start = sceneOrigin(helper);
        Mob user = spawn(helper, EntityType.PIG, start);
        user.setXRot(-90);
        BlockPos scaffold = BubbleLadders.Trail.start(user).position(0);
        BlockPos stone = scaffold.east(2);
        BlockState original = level.getBlockState(stone);
        Mob cushioned = spawn(helper, EntityType.PIG, scaffold.above(2));
        Mob control = spawn(helper, EntityType.PIG, stone.above(2));
        try {
            helper.assertTrue(BubbleLadders.place(user, 0), "Could not place the landing platform");
            level.setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
            float cushionedHealth = cushioned.getHealth();
            float controlHealth = control.getHealth();
            drop(cushioned);
            drop(control);
            helper.assertTrue(cushioned.onGround() && cushioned.getHealth() == cushionedHealth,
                    "The ladder platform did not catch and cushion the falling creature");
            helper.assertTrue(control.onGround() && control.getHealth() < controlHealth,
                    "The stone control did not land and take fall damage");
            BlockState state = level.getBlockState(scaffold);
            helper.assertTrue(state.getBlock().getSpeedFactor() == 0.7F,
                    "The ladder platform lacks its walking speed multiplier");
            cushioned.setShiftKeyDown(true);
            helper.assertTrue(state.getCollisionShape(level, scaffold, CollisionContext.of(cushioned)).isEmpty(),
                    "Crouching did not let the occupant drop through the scaffold");
            cushioned.setShiftKeyDown(false);
            cushioned.moveTo(Vec3.atBottomCenterOf(scaffold));
            helper.assertTrue(cushioned.onClimbable(), "The scaffold did not act as a climbable block");
            cushioned.setShiftKeyDown(true);
            helper.assertFalse(cushioned.onClimbable(), "Crouching remained attached to the ladder");
        }
        finally {
            BubbleLadders.clearOwned(user);
            level.setBlockAndUpdate(stone, original);
            List.of(cushioned, control, user).forEach(Mob::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "sw_ladder_expiry", timeoutTicks = 420)
    public static void t21ExpiresAfter400Ticks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos start = sceneOrigin(helper);
        Mob user = spawn(helper, EntityType.PIG, start);
        user.setXRot(-90);
        BlockPos scaffold = BubbleLadders.Trail.start(user).position(0);
        UUID owner = user.getUUID();
        helper.assertTrue(BubbleLadders.place(user, 0), "Could not place the expiry fixture");
        user.discard();
        helper.runAfterDelay(398, () -> helper.assertTrue(isScaffold(level, scaffold),
                "The scaffold expired before its 400-tick lifetime"));
        helper.runAfterDelay(401, () -> {
            try {
                helper.assertTrue(level.getBlockState(scaffold).isAir(), "The scaffold outlived its 400-tick timer");
            }
            finally {
                BubbleLadders.clearOwned(level, owner);
            }
            helper.succeed();
        });
    }

    // The placed bubble is 1.2 blocks wide for a user of size 1; the user's body size scales it.
    @GameTest(template = "empty", batch = "sw_encasement_size")
    public static void aPlacedBubbleIsAsWideAsTheUsersBodySize(GameTestHelper helper) {
        FakePlayer user = player(helper, sceneOrigin(helper));
        grantStand(helper, user);
        try {
            for (double size : new double[] {0.5D, 1.0D, 2.0D}) {
                user.getAttribute(Attributes.SCALE).setBaseValue(size);
                double expected = SoftAndWetTuning.ENCASE_PLACED_SIZE * Math.pow(size, 0.75D);
                double width = placeBubble(helper, user).getBoundingBox().getXsize();
                helper.assertTrue(Math.abs(width - expected) < 1.0E-3D,
                        "At size " + size + " the placed bubble must be " + expected + " wide, it is " + width);
            }
        }
        finally {
            Encasement.popOwned(user);
            user.discard();
        }
        helper.succeed();
    }

    private static BlockPos sceneOrigin(GameTestHelper helper) {
        BlockPos template = helper.absolutePos(BlockPos.ZERO);
        ChunkPos chunk = new ChunkPos(template);
        return new BlockPos(chunk.getMinBlockX() + 8, template.getY() + 8, chunk.getMinBlockZ() + 8);
    }

    private static FakePlayer player(GameTestHelper helper, BlockPos pos) {
        ServerLevel level = helper.getLevel();
        FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "SoftWetTest"));
        player.moveTo(Vec3.atBottomCenterOf(pos));
        player.setYRot(0);
        player.setXRot(0);
        helper.assertTrue(level.addFreshEntity(player), "Could not add the mock player to its test level");
        return player;
    }

    private static <T extends Mob> T spawn(GameTestHelper helper, EntityType<T> type, BlockPos pos) {
        T entity = type.create(helper.getLevel());
        helper.assertTrue(entity != null, "Could not create fixture " + type);
        entity.removeFreeWill();
        entity.setNoGravity(true);
        entity.moveTo(Vec3.atBottomCenterOf(pos));
        entity.setYRot(0);
        entity.setXRot(0);
        helper.assertTrue(helper.getLevel().addFreshEntity(entity), "Could not add fixture " + type);
        return entity;
    }

    private static StandPower grantStand(GameTestHelper helper, LivingEntity holder) {
        StandPower power = PowerClass.STAND.attachGet(holder);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(SoftAndWetAddon.SOFT_AND_WET.get()))
                        .status() == StandPowerTransitions.Status.APPLIED,
                "Could not grant Soft and Wet to the mock user");
        return power;
    }

    private static EncasementBubbleEntity placeBubble(GameTestHelper helper, LivingEntity user) {
        EncasementBubbleEntity bubble = Encasement.place(user);
        helper.assertTrue(bubble != null, "Could not place an encasement fixture");
        return bubble;
    }

    private static void press(GameTestHelper helper, StandPower power, String name, InputMethod method) {
        Ability ability = power.getAbility(name);
        helper.assertTrue(ability != null && ability.checkConditions(power).isPositive(), "Ability is unavailable: " + name);
        BufferingState result = BufferingState.clickCanBuffer();
        var payload = new FriendlyByteBuf(Unpooled.buffer());
        try {
            AbilityInput.keyPress((short) 20, ability, power.getUser(), payload, method, 0, result, ability.abilityId);
        }
        finally {
            payload.release();
        }
        helper.assertTrue(result.isActionSuccess, "Ability did not start: " + name);
    }

    private static void drop(Mob entity) {
        entity.fallDistance = 12;
        entity.setDeltaMovement(0, -2, 0);
        entity.move(MoverType.SELF, entity.getDeltaMovement());
    }

    private static int countScaffolds(ServerLevel level, BubbleLadders.Trail trail) {
        int count = 0;
        for (int step = 0; step < 10; step++) {
            if (isScaffold(level, trail.position(step))) {
                count++;
            }
        }
        return count;
    }

    private static boolean isScaffold(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).is(SoftAndWetAddon.BUBBLE_SCAFFOLD.get());
    }
}
