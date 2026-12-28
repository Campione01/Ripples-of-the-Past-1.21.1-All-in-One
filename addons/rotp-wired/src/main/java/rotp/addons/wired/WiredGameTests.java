package rotp.addons.wired;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(WiredAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WiredGameTests {
    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_controls")
    public static void summonBothLinesHoldAndRecall(GameTestHelper helper) {
        LivingEntity user = helper.spawnWithNoFreeWill(EntityType.COW, 8, 4, 5);
        user.setNoGravity(true);
        user.setYRot(0);
        user.setXRot(0);
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(WiredAddon.WIRED.get());
        helper.assertTrue(WiredAddon.WIRED.get().summon(user, power), "Wired did not summon");
        WiredData data = WiredData.of(user);
        helper.runAfterDelay(1, () -> {
            helper.assertTrue(data.active() && !data.deployed(0) && !data.deployed(1), "Unexpected initial hooks");
            for (String name : new String[]{"wired_hook", "wired_hook_right"}) {
                power.getAbility(name).onKeyPress(user.level(), user, null, InputMethod.CLICK, 0, BufferingState.clickOnly());
            }
            WiredHook left = data.hook(0);
            WiredHook right = data.hook(1);
            helper.assertTrue(left != null && right != null && left != right, "Casting one side displaced the other");
            var held = power.getAbility("wired_reel_right").onKeyPress(user.level(), user, null,
                    InputMethod.HOLD, 0, BufferingState.clickOnly());
            helper.assertTrue(held != null && right.reeling() && !left.reeling(), "Wrong reel engaged");
            held.onKeyRelease(user);
            helper.assertFalse(right.reeling(), "Reel continued after key release");
            WiredAddon.WIRED.get().unsummon(user, power);
            helper.assertTrue(left.isRemoved() && right.isRemoved() && !data.active(), "Recall left a line in the world");
            helper.succeed();
        });
    }

    // A release a time stop withholds (core pin 10 calls onKeyReleaseBlocked instead) left the reel winding with no
    // key held until the line was gone.
    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_controls")
    public static void aWithheldReleaseStillStopsTheReel(GameTestHelper helper) {
        LivingEntity user = helper.spawnWithNoFreeWill(EntityType.COW, 8, 4, 5);
        user.setNoGravity(true);
        user.setYRot(0);
        user.setXRot(0);
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(WiredAddon.WIRED.get());
        helper.assertTrue(WiredAddon.WIRED.get().summon(user, power), "Wired did not summon");
        WiredData data = WiredData.of(user);
        helper.runAfterDelay(1, () -> {
            power.getAbility("wired_hook").onKeyPress(user.level(), user, null, InputMethod.CLICK, 0,
                    BufferingState.clickOnly());
            WiredHook hook = data.hook(0);
            var held = AbilityInput.keyPressMob(power.getAbility("wired_reel"), user, null, InputMethod.HOLD);
            helper.assertTrue(hook != null && held != null && hook.reeling() && data.held(0),
                    "The reel did not engage");
            var server = helper.getLevel().getServer();
            var stop = TimeFlowFields.add(server, new TimeFlowFields.Field(WiredAddon.id("reel_test"),
                    TimeFlowFields.Scope.area(user.level().dimension(), user.chunkPosition(), 0),
                    TimeFlowFields.STILL_RATE, entity -> entity == user));
            try {
                helper.assertTrue(EntityTimeRates.isPersonallyFrozen(user), "The reel user was not frozen");
                AbilityInput.keyRelease(held.keyId, user);
            }
            finally {
                TimeFlowFields.remove(server, stop);
            }
            helper.assertFalse(user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).heldKeys.containsKey(held.keyId),
                    "The reel key stayed held");
            helper.assertTrue(!hook.reeling() && !data.held(0), "A withheld release left the reel winding");
            helper.assertTrue(data.hook(0) == hook && hook.isAlive(), "Releasing the reel lost the hook");
            WiredAddon.WIRED.get().unsummon(user, power);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_controls")
    public static void waterAimCastsThenVariationReleases(GameTestHelper helper) {
        LivingEntity user = helper.spawnWithNoFreeWill(EntityType.PIG, 7, 6, 7);
        user.setNoGravity(true);
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(WiredAddon.WIRED.get());
        WiredAddon.WIRED.get().summon(user, power);
        helper.runAfterDelay(1, () -> {
            WiredData data = WiredData.of(user);
            BlockPos dish = new BlockPos(7, 4, 7);
            helper.setBlock(dish.below(), Blocks.STONE);
            helper.setBlock(dish, WiredAddon.PLATTER.get());
            Vec3 center = Vec3.atBottomCenterOf(dish);
            helper.spawnItem(Items.FEATHER, center.add(6, 1, 0));
            ItemEntity sample = helper.spawnItem(Items.FEATHER, center.add(0, 3.0 / 16, 0));
            sample.setThrower(user);
            WiredPortal.itemTick(new EntityTickEvent.Post(sample));
            helper.assertTrue(data.exit() != null, "Matching bait should open the placed platter");
            user.setXRot(90);
            power.getAbility("wired_hook").onKeyPress(user.level(), user, null,
                    InputMethod.CLICK, 0, BufferingState.clickOnly());
            WiredHook hook = data.hook(0);
            helper.assertTrue(hook != null && hook.remote(), "Looking into the dish used the mouth instead");
            power.getAbility("wired_slap").onKeyPress(user.level(), user, null,
                    InputMethod.CLICK, 0, BufferingState.clickOnly());
            helper.assertTrue(hook.isRemoved() && !data.deployed(0), "Variation failed to release a remote hook");
            WiredAddon.WIRED.get().unsummon(user, power);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_controls")
    public static void nextBaitUsesStandExperience(GameTestHelper helper) {
        var user = helper.spawnWithNoFreeWill(EntityType.PIG, 6, 4, 6);
        var power = PowerClass.STAND.attachGet(user);
        power.setStand(WiredAddon.WIRED.get());
        helper.runAfterDelay(2, () -> {
            var skills = power.getCurTypeData();
            helper.assertTrue(skills.isSkillUnlocked("wired_bait_items") && !skills.getAllSkills().containsKey("wired_pot"),
                    "Loose bait should start unlocked without a free platter skill");
            helper.assertFalse(skills.isSkillUnlocked("wired_next_bait"), "Resolve bypassed the bait tree");
            skills.setExp(25, power);
            helper.assertTrue(skills.unlockSkill(power, "wired_next_bait") && skills.getExp() == 0,
                    "The switch did not cost exactly 25 Stand XP");
            helper.succeed();
        });
    }
}
