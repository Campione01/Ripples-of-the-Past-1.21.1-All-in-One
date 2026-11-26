package rotp.core.gametest;

import java.util.UUID;

import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderParam;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.creature.CreatureOrderState;
import rotp.core.subsystems.creature.OrderEngine;
import rotp.core.subsystems.mobcontrol.MobControlState;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.ThrownEgg;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GoldExperienceReturnGameTests {
    private static final String EFFECTS = "jojo_ripples_ge_return_effects";
    private static final String TOUCH = "jojo_ripples_ge_return_touch";
    private static final String TIMERS = "jojo_ripples_ge_return_timers";

    @GameTest(template = "empty", batch = EFFECTS)
    public static void timedReturnPoursWater(GameTestHelper helper) {
        ReturnScene s = scene(helper, 192, new ItemStack(Items.WATER_BUCKET));
        s.expire();
        helper.assertTrue(s.scene.level.getFluidState(s.origin()).is(FluidTags.WATER), "Return did not pour water");
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(s.dropped(Items.BUCKET.getDefaultInstance()), "Return did not leave an empty bucket");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = EFFECTS)
    public static void timedReturnDetonatesTnt(GameTestHelper helper) {
        ReturnScene s = scene(helper, 193, new ItemStack(Items.TNT));
        Mob target = s.scene.mob(EntityType.COW, s.scene.at(0, 1), false);
        s.expire();
        helper.assertTrue(target.getHealth() < target.getMaxHealth(), "Return did not detonate TNT immediately");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = EFFECTS)
    public static void timedReturnLightsThreeBlocks(GameTestHelper helper) {
        ReturnScene s = scene(helper, 194, new ItemStack(Items.FLINT_AND_STEEL));
        s.expire();
        BlockPos pos = s.origin();
        helper.assertTrue(s.scene.level.getBlockState(pos.north()).is(Blocks.FIRE)
                && s.scene.level.getBlockState(pos).is(Blocks.FIRE)
                && s.scene.level.getBlockState(pos.south()).is(Blocks.FIRE), "Return did not light the heading line");
        helper.runAfterDelay(30, () -> {
            ItemStack used = Items.FLINT_AND_STEEL.getDefaultInstance();
            used.setDamageValue(1);
            helper.assertTrue(s.dropped(used), "Return did not leave the used flint and steel");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = EFFECTS)
    public static void timedReturnDrinksPotionAtAttackTarget(GameTestHelper helper) {
        ItemStack potion = new ItemStack(Items.POTION);
        potion.set(DataComponents.POTION_CONTENTS, new PotionContents(Potions.SWIFTNESS));
        ReturnScene s = scene(helper, 195, potion);
        Mob target = s.scene.mob(EntityType.COW, s.scene.at(0, 2), false);
        s.attack(target);
        s.expire();
        helper.assertTrue(target.hasEffect(MobEffects.MOVEMENT_SPEED), "Return did not give the attack target the potion");
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(s.dropped(Items.GLASS_BOTTLE.getDefaultInstance()), "Return did not leave a bottle");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = EFFECTS)
    public static void timedReturnLaunchesFirework(GameTestHelper helper) {
        ReturnScene s = scene(helper, 196, new ItemStack(Items.FIREWORK_ROCKET));
        s.expire();
        helper.assertTrue(s.scene.level.getEntitiesOfClass(FireworkRocketEntity.class, s.area()).stream()
                .anyMatch(rocket -> rocket.getOwner() == s.owner && !rocket.isShotAtAngle()),
                "Return did not launch an owned vertical firework");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = EFFECTS)
    public static void timedReturnHatchesSpawnEgg(GameTestHelper helper) {
        ReturnScene s = scene(helper, 197, new ItemStack(Items.PIG_SPAWN_EGG));
        s.expire();
        helper.assertTrue(!s.scene.level.getEntities(EntityType.PIG, s.area(), e -> true).isEmpty(),
                "Return did not hatch a pig");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = EFFECTS)
    public static void timedReturnShootsOwnedArrow(GameTestHelper helper) {
        ReturnScene s = scene(helper, 198, new ItemStack(Items.ARROW));
        Mob target = s.scene.mob(EntityType.COW, s.scene.at(0, 4), false);
        s.attack(target);
        s.expire();
        helper.assertTrue(s.scene.level.getEntitiesOfClass(Arrow.class, s.area()).stream().anyMatch(arrow ->
                arrow.getOwner() == s.owner && arrow.getDeltaMovement().length() > 2.9
                        && arrow.getDeltaMovement().normalize().dot(target.getBoundingBox().getCenter()
                        .subtract(arrow.position()).normalize()) > 0.99), "Return did not shoot the aimed full-speed owned arrow");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = EFFECTS)
    public static void timedReturnBreaksUntargetedEgg(GameTestHelper helper) {
        ReturnScene s = scene(helper, 199, new ItemStack(Items.EGG));
        s.expire();
        helper.assertTrue(s.scene.level.getEntitiesOfClass(ThrownEgg.class, s.area()).isEmpty(), "Return fired an untargeted egg");
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(!s.dropped(Items.EGG.getDefaultInstance()), "Return did not break the untargeted egg");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = TOUCH)
    public static void touchReturnUsesCurrentTarget(GameTestHelper helper) {
        ReturnScene s = scene(helper, 192, new ItemStack(Items.WATER_BUCKET));
        Mob target = s.scene.mob(EntityType.COW, s.scene.at(0, 3), false);
        s.scene.mob(EntityType.PIG, s.scene.at(0, 0), false);
        s.attack(target);
        s.impose(type(helper, "touch_return_target"), OrderParam.ticks(20), 20);
        OrderEngine.tick(s.form);
        helper.assertTrue(s.form.isAlive(), "An entity other than the attack target triggered return");
        target.setPos(s.scene.at(0.97, 0));
        OrderEngine.tick(s.form);
        helper.assertTrue(s.scene.level.getFluidState(s.origin()).is(FluidTags.WATER), "Touching the attack target did not trigger return");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = TOUCH)
    public static void touchReturnFollowsChosenFriend(GameTestHelper helper) {
        ReturnScene s = scene(helper, 193, new ItemStack(Items.WATER_BUCKET));
        s.owner.setPos(s.scene.at(0, 4));
        CreatureOrderType type = type(helper, "touch_return_entity");
        helper.assertTrue(CreatureOrders.issue(s.owner, s.form, type, OrderParam.entity(s.owner)).isOrdered(),
                "Touch Return could not be issued on a friend");
        helper.assertTrue(MobControlState.get(s.form).winner(ControlSlot.MOVE) != null
                && MobControlState.get(s.form).winner(ControlSlot.TARGET) == null, "Chosen friend was attacked or not followed");
        helper.assertTrue(CreatureOrders.active(s.form).getFirst().ticksTotal() ==
                GoldExperienceOrders.maxTicks(GoldExperienceOrders.TIMED_RETURN.getId(), s.power), "Chosen variant used the wrong maximum");
        s.owner.setPos(s.scene.at(0, 0));
        OrderEngine.tick(s.form);
        helper.assertTrue(s.scene.level.getFluidState(s.origin()).is(FluidTags.WATER), "Chosen friend did not trigger return");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = TOUCH)
    public static void touchReturnTrapRequiresHostileContact(GameTestHelper helper) {
        ReturnScene s = scene(helper, 194, new ItemStack(Items.WATER_BUCKET));
        s.scene.mob(EntityType.PIG, s.scene.at(0, 0), false);
        Mob foe = s.scene.mob(EntityType.ZOMBIE, s.scene.at(0, 3), false);
        foe.setTarget(s.owner);
        s.impose(type(helper, "touch_return_trap"), OrderParam.ticks(20), 20);
        s.form.tickCount = 2;
        OrderEngine.tick(s.form);
        helper.assertTrue(s.form.isAlive() && MobControlState.get(s.form).winner(ControlSlot.MOVE) == null,
                "The trap chased or triggered for a neutral or remote entity");
        foe.setPos(s.scene.at(0, 0));
        s.form.tickCount = 3;
        OrderEngine.tick(s.form);
        helper.assertTrue(s.form.isAlive(), "Trap checked again on the intervening tick");
        s.form.tickCount = 4;
        OrderEngine.tick(s.form);
        helper.assertTrue(s.scene.level.getFluidState(s.origin()).is(FluidTags.WATER), "Hostile contact did not trigger the trap");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = TOUCH)
    public static void touchReturnChosenLostWaitsForTimer(GameTestHelper helper) {
        ReturnScene s = scene(helper, 195, new ItemStack(Items.WATER_BUCKET));
        Mob target = s.scene.mob(EntityType.COW, s.scene.at(0, 3), false);
        s.impose(type(helper, "touch_return_entity"), OrderParam.entity(target), 2);
        target.discard();
        OrderEngine.tick(s.form);
        helper.assertTrue(s.form.isAlive() && MobControlState.get(s.form).winner(ControlSlot.MOVE) == null,
                "Lost target either kept being followed or triggered early return");
        OrderEngine.tick(s.form);
        helper.assertTrue(s.scene.level.getFluidState(s.origin()).is(FluidTags.WATER), "Lost target disabled the fallback timer");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = TIMERS)
    public static void expiredUnloadedReturnRunsOnFirstTick(GameTestHelper helper) {
        ReturnScene s = scene(helper, 192, new ItemStack(Items.WATER_BUCKET));
        s.impose(GoldExperienceOrders.TIMED_RETURN.get(), OrderParam.ticks(2), 2);
        CreatureOrderState orders = CreatureOrderState.get(s.form);
        var registries = s.scene.level.registryAccess();
        var saved = orders.serializeNBT(registries);
        orders.deserializeNBT(registries, new net.minecraft.nbt.CompoundTag());
        helper.runAfterDelay(5, () -> {
            orders.deserializeNBT(registries, saved);
            helper.assertTrue(s.form.isAlive() && s.scene.level.getFluidState(s.origin()).isEmpty(), "Return ran during order load");
            OrderEngine.tick(s.form);
            helper.assertTrue(s.scene.level.getFluidState(s.origin()).is(FluidTags.WATER), "Expired saved return did not run on first tick");
            helper.succeed();
        });
    }

    private static CreatureOrderType type(GameTestHelper helper, String id) {
        CreatureOrderType type = CreatureOrders.type(JojoMod.resLoc(id));
        helper.assertTrue(type != null, "Missing touch return order " + id);
        return type;
    }

    private static ReturnScene scene(GameTestHelper helper, int lane, ItemStack source) {
        CreatureScene scene = CreatureScene.open(helper, lane);
        CreatureScene.TestPlayer owner = scene.player("Return" + lane, scene.at(7, 7));
        StandPower power = scene.goldExperience(owner, false);
        Mob form = scene.mob(EntityType.WOLF, scene.at(0, 0), false);
        scene.lifeform(power, form).setSourceItem(source);
        return new ReturnScene(scene, owner, form, power);
    }

    private record ReturnScene(CreatureScene scene, CreatureScene.TestPlayer owner, Mob form, StandPower power) {
        BlockPos origin() { return form.blockPosition(); }
        AABB area() { return new AABB(origin()).inflate(5); }
        boolean dropped(ItemStack expected) {
            return scene.level.getEntitiesOfClass(ItemEntity.class, area()).stream()
                    .anyMatch(drop -> ItemStack.isSameItemSameComponents(drop.getItem(), expected));
        }
        void impose(CreatureOrderType type, OrderParam param, int ticks) {
            CreatureOrders.impose(form, type, param, owner.getUUID(), GoldExperienceOrders.PROFILE, ticks, false, false);
        }
        void attack(Mob target) {
            impose(CoreOrders.ATTACK.get(), OrderParam.entity(target), 100);
        }
        void expire() {
            impose(GoldExperienceOrders.TIMED_RETURN.get(), OrderParam.ticks(1), 1);
            OrderEngine.tick(form);
            power.userStandEffects.tick();
        }
    }
}
