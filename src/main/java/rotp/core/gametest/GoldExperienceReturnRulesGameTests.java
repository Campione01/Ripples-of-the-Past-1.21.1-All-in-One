package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;

import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderView;
import rotp.core.api.creature.OwnerCombatMemory;
import rotp.core.api.creature.Relation;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.creature.CreatureOrderState;
import rotp.core.subsystems.creature.OrderEngine;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GoldExperienceReturnRulesGameTests {
    private static final String SAVES = "jojo_ripples_ge_return_saves";
    private static final String SAFETY = "jojo_ripples_ge_return_safety";
    private static final String OWNERSHIP = "jojo_ripples_ge_return_ownership";
    private static final String FIXTURES = "jojo_ripples_ge_return_fixtures";

    private static final String TARGET = "touch_return_target";
    private static final String CHOSEN = "touch_return_entity";
    private static final String TRAP = "touch_return_trap";

    private GoldExperienceReturnRulesGameTests() {}

    @GameTest(template = "empty", batch = SAVES)
    public static void savedTimedReturnKeepsItsTimer(GameTestHelper helper) {
        Scene s = water(helper, 192);
        s.impose(GoldExperienceOrders.TIMED_RETURN.get(), OrderParam.ticks(3), 3);
        s.tick();
        s.reload(GoldExperienceOrders.TIMED_RETURN.get());
        s.tick();
        helper.assertTrue(s.form.isAlive() && !s.hasWater(), "Reload shortened the original timer");
        s.tick();
        helper.assertTrue(s.hasWater(), "The remaining timer did not run after reload");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = SAVES)
    public static void savedTargetReturnStillUsesAttackContact(GameTestHelper helper) {
        Scene s = water(helper, 193);
        Mob target = s.scene.mob(EntityType.COW, s.scene.at(0, 4), false);
        s.attack(target);
        CreatureOrderType variant = s.variant(TARGET);
        s.impose(variant, OrderParam.ticks(20), 20);
        s.reload(variant);
        s.tick();
        helper.assertTrue(s.form.isAlive(), "The saved target variant ignored the contact distance");
        target.setPos(s.form.position());
        s.tick();
        helper.assertTrue(s.hasWater(), "The saved target variant did not restore its contact behavior");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = SAVES)
    public static void savedChosenReturnStillUsesTheChosenEntity(GameTestHelper helper) {
        Scene s = water(helper, 194);
        Mob target = s.scene.mob(EntityType.COW, s.scene.at(0, 4), false);
        CreatureOrderType variant = s.variant(CHOSEN);
        s.impose(variant, OrderParam.entity(target), 20);
        s.reload(variant);
        s.scene.mob(EntityType.PIG, s.form.position(), false);
        s.tick();
        helper.assertTrue(s.form.isAlive(), "The saved chosen variant used a different touching entity");
        target.setPos(s.form.position());
        s.tick();
        helper.assertTrue(s.hasWater(), "The saved chosen variant lost its entity or contact behavior");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = SAVES)
    public static void savedTrapReturnStillUsesHostileContact(GameTestHelper helper) {
        Scene s = water(helper, 195);
        Mob hostile = s.scene.mob(EntityType.ZOMBIE, s.scene.at(0, 4), false);
        hostile.setTarget(s.owner);
        CreatureOrderType variant = s.variant(TRAP);
        s.impose(variant, OrderParam.ticks(20), 20);
        s.reload(variant);
        s.trapTick(2);
        helper.assertTrue(s.form.isAlive(), "The saved trap ignored the contact distance");
        hostile.setPos(s.form.position());
        s.trapTick(4);
        helper.assertTrue(s.hasWater(), "The saved trap did not restore its contact behavior");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = SAVES)
    public static void targetReturnExpiresWithoutAnAttackTarget(GameTestHelper helper) {
        Scene s = water(helper, 196);
        s.impose(s.variant(TARGET), OrderParam.ticks(2), 2);
        s.tick();
        helper.assertTrue(s.form.isAlive(), "The target variant ended before its timer expired");
        s.tick();
        helper.assertTrue(s.hasWater(), "The target variant did not use its fallback timer");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = SAVES)
    public static void trapReturnExpiresWithoutHostileContact(GameTestHelper helper) {
        Scene s = water(helper, 197);
        s.impose(s.variant(TRAP), OrderParam.ticks(2), 2);
        s.trapTick(2);
        helper.assertTrue(s.form.isAlive(), "The trap ended before its timer expired");
        s.trapTick(3);
        helper.assertTrue(s.hasWater(), "The trap did not use its fallback timer");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = SAFETY)
    public static void trapIgnoresFriendsTeammatesAndProtectedPlayers(GameTestHelper helper) {
        Scene s = water(helper, 192);
        s.impose(s.variant(TRAP), OrderParam.ticks(40), 40);
        Mob friend = s.scene.tamed(EntityType.WOLF, s.owner, s.form.position(), false);
        s.markFight(friend);
        helper.assertTrue(CreatureBonds.relation(s.form, friend) == Relation.FRIEND, "Fixture needs a bonded friend");
        s.trapTick(2);
        helper.assertTrue(s.form.isAlive(), "A bonded friend triggered the trap");
        friend.setPos(s.scene.at(-4, 0));

        var teammate = s.scene.player("TrapTeammate", s.form.position());
        s.scene.team("return_trap", true, s.owner, teammate);
        s.markFight(teammate);
        helper.assertTrue(s.owner.canHarmPlayer(teammate) && s.owner.isAlliedTo(teammate),
                "Fixture needs a teammate with friendly fire enabled");
        s.trapTick(4);
        helper.assertTrue(s.form.isAlive(), "A teammate with friendly fire enabled triggered the trap");
        teammate.setPos(s.scene.at(-4, 0));

        var stranger = s.scene.player("TrapProtected", s.form.position());
        s.markFight(stranger);
        helper.assertTrue(CreatureBonds.relation(s.form, stranger) == Relation.HOSTILE,
                "Fixture needs a hostile player before withdrawing PvP permission");
        s.owner.pvp = false;
        s.trapTick(6);
        helper.assertTrue(s.form.isAlive(), "A player the creator could not harm triggered the trap");
        s.owner.pvp = true;
        s.trapTick(8);
        helper.assertTrue(s.hasWater(), "The same hostile player did not trigger the trap once harm was allowed");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = SAFETY)
    public static void cancellingTimedReturnDoesNotUseItsSource(GameTestHelper helper) {
        Scene s = water(helper, 193);
        s.impose(GoldExperienceOrders.TIMED_RETURN.get(), OrderParam.ticks(1), 1);
        helper.assertTrue(CreatureOrders.cancel(s.owner, s.form, GoldExperienceOrders.TIMED_RETURN.getId()),
                "The active timer was not cancelled");
        s.tick();
        helper.assertTrue(s.form.isAlive() && !s.hasWater(), "Cancelling an order used its source");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = SAFETY)
    public static void deathWithTimedReturnDropsTheOriginalItem(GameTestHelper helper) {
        ItemStack source = namedWaterBucket();
        Scene s = scene(helper, 194, source);
        s.impose(GoldExperienceOrders.TIMED_RETURN.get(), OrderParam.ticks(60), 60);
        s.form.setHealth(0);
        s.power.userStandEffects.tick();
        helper.runAfterDelay(25, () -> s.assertIntact(source, "Death"));
    }

    @GameTest(template = "empty", batch = SAFETY)
    public static void recallWithTimedReturnDoesNotUseItsSource(GameTestHelper helper) {
        Scene s = water(helper, 195);
        s.impose(GoldExperienceOrders.TIMED_RETURN.get(), OrderParam.ticks(60), 60);
        helper.assertTrue(CreatureOrders.issue(s.owner, s.form, CoreOrders.RECALL.get(), OrderParam.NONE).isOrdered(),
                "Recall was refused");
        s.tick();
        helper.assertTrue(s.form.isAlive() && !s.hasWater(), "Recall used the source of its lifeform");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = SAFETY)
    public static void manualReversionWithTimedReturnDropsTheOriginalItem(GameTestHelper helper) {
        ItemStack source = namedWaterBucket();
        Scene s = scene(helper, 196, source);
        s.impose(GoldExperienceOrders.TIMED_RETURN.get(), OrderParam.ticks(60), 60);
        s.record.remove();
        s.power.userStandEffects.tick();
        helper.runAfterDelay(25, () -> s.assertIntact(source, "Manual reversion"));
    }

    @GameTest(template = "empty", batch = SAFETY)
    public static void vetoedWaterPlacementDropsTheOriginalItem(GameTestHelper helper) {
        ItemStack source = namedWaterBucket();
        Scene s = scene(helper, 197, source);
        List<BlockPos> vetoes = new ArrayList<>();
        s.scene.listen(BlockEvent.EntityPlaceEvent.class, event -> {
            if (event.getLevel() == s.scene.level && event.getPos().equals(s.origin)) {
                vetoes.add(event.getPos());
                event.setCanceled(true);
            }
        });
        s.expire();
        helper.assertTrue(vetoes.size() == 1, "Placement did not reach the NeoForge veto");
        helper.assertTrue(!s.hasWater(), "A vetoed placement left water behind");
        helper.runAfterDelay(25, () -> s.assertIntact(source, "Placement veto"));
    }

    @GameTest(template = "empty", batch = SAFETY)
    public static void offlineCreatorGriefVetoDropsTheOriginalItem(GameTestHelper helper) {
        ItemStack source = namedWaterBucket();
        Scene s = scene(helper, 198, source);
        List<EntityMobGriefingEvent> vetoes = new ArrayList<>();
        s.scene.listen(EntityMobGriefingEvent.class, event -> {
            if (event.getEntity() == s.form) {
                vetoes.add(event);
                event.setCanGrief(false);
            }
        });
        s.owner.discard();
        helper.assertTrue(CreatureBonds.ownerEntity(s.scene.level, s.owner.getUUID()) == null,
                "Fixture still resolves the creator as online");
        s.expire();
        helper.assertTrue(!vetoes.isEmpty() && !s.hasWater(), "The unseen creator bypassed the lifeform griefing veto");
        helper.runAfterDelay(25, () -> s.assertIntact(source, "Griefing veto"));
    }

    @GameTest(template = "empty", batch = SAFETY)
    public static void touchEffectUsesTheTouchedEntityOverTheAttackTarget(GameTestHelper helper) {
        ItemStack potion = Items.POTION.getDefaultInstance();
        potion.set(DataComponents.POTION_CONTENTS, new PotionContents(Potions.SWIFTNESS));
        Scene s = scene(helper, 199, potion);
        Mob attacked = s.scene.mob(EntityType.COW, s.scene.at(0, 5), false);
        Mob touched = s.scene.mob(EntityType.PIG, s.form.position(), false);
        s.attack(attacked);
        s.impose(s.variant(CHOSEN), OrderParam.entity(touched), 20);
        s.tick();
        helper.assertTrue(touched.hasEffect(MobEffects.MOVEMENT_SPEED) && !attacked.hasEffect(MobEffects.MOVEMENT_SPEED),
                "The touch effect did not prioritize the touched entity over the attack target");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = OWNERSHIP)
    public static void returnExplosionCreditsItsCreatorAndRespectsPvpOff(GameTestHelper helper) {
        Scene s = scene(helper, 192, new ItemStack(Items.TNT));
        var player = s.scene.player("BlastProtected", s.scene.at(0, 1));
        Mob cow = s.scene.mob(EntityType.COW, s.scene.at(1, 0), false);
        List<Explosion> explosions = new ArrayList<>();
        s.scene.listen(ExplosionEvent.Start.class, event -> {
            if (event.getLevel() == s.scene.level && s.area().contains(event.getExplosion().center())) {
                explosions.add(event.getExplosion());
            }
        });
        float health = player.getHealth();
        s.withPvp(player, false, s::expire);
        helper.assertTrue(explosions.size() == 1 && explosions.getFirst().getIndirectSourceEntity() == s.owner
                && explosions.getFirst().damageSource.getEntity() == s.owner,
                "The explosion did not credit its creator");
        helper.assertTrue(cow.getHealth() < cow.getMaxHealth(), "The blast did not damage the nearby test mob");
        helper.assertTrue(player.getHealth() == health, "The creator's explosion damaged a player with PvP off");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = OWNERSHIP)
    public static void returnArrowRespectsPvpOff(GameTestHelper helper) {
        checkArrowHit(helper, 193, false);
    }

    @GameTest(template = "empty", batch = OWNERSHIP)
    public static void returnArrowCanHitAPlayerWithPvpOn(GameTestHelper helper) {
        checkArrowHit(helper, 194, true);
    }

    @GameTest(template = "empty", batch = OWNERSHIP)
    public static void offlineCreatorExplosionHasNoOwner(GameTestHelper helper) {
        Scene s = scene(helper, 195, new ItemStack(Items.TNT));
        Mob cow = s.scene.mob(EntityType.COW, s.scene.at(1, 0), false);
        List<Explosion> explosions = new ArrayList<>();
        s.scene.listen(ExplosionEvent.Start.class, event -> {
            if (event.getLevel() == s.scene.level && s.area().contains(event.getExplosion().center())) {
                explosions.add(event.getExplosion());
            }
        });
        s.owner.discard();
        helper.assertTrue(CreatureBonds.ownerEntity(s.scene.level, s.owner.getUUID()) == null,
                "Fixture still resolves the creator as online");
        s.expire();
        helper.assertTrue(explosions.size() == 1 && explosions.getFirst().getIndirectSourceEntity() == null
                && explosions.getFirst().damageSource.getEntity() == null && cow.getHealth() < cow.getMaxHealth(),
                "An offline creator's explosion did not happen without an owner");
        helper.succeed();
    }

    private static void checkArrowHit(GameTestHelper helper, int lane, boolean pvp) {
        Scene s = scene(helper, lane, new ItemStack(Items.ARROW));
        var player = s.scene.player("ArrowPlayer", s.scene.at(0, 1.5));
        Mob aimedAt = s.scene.mob(EntityType.COW, s.scene.at(0, 5), false);
        s.attack(aimedAt);
        s.expire();
        List<Arrow> arrows = s.scene.level.getEntitiesOfClass(Arrow.class, s.area());
        arrows.forEach(arrow -> s.scene.onClose(arrow::discard));
        helper.assertTrue(arrows.size() == 1 && arrows.getFirst().getOwner() == s.owner,
                "The arrow did not credit its creator");
        Arrow arrow = arrows.getFirst();
        float health = player.getHealth();
        s.withPvp(player, pvp, arrow::tick);
        helper.assertTrue(pvp ? player.getHealth() < health : player.getHealth() == health,
                "The return arrow did not honor the PvP setting " + pvp);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = FIXTURES)
    public static void returnPoursAnItemFluidCapability(GameTestHelper helper) {
        ItemStack source = GoldExperienceReturnFixtures.fluidContainer();
        helper.assertTrue(source.getCapability(Capabilities.FluidHandler.ITEM) != null,
                "The test-only tank has no item fluid capability");
        Scene s = scene(helper, 192, source);
        s.expire();
        helper.assertTrue(s.hasWater(), "The item-fluid capability did not pour water");
        helper.runAfterDelay(25, () -> {
            helper.assertTrue(s.dropped(Items.BOWL.getDefaultInstance()), "The item-fluid capability lost its container");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = FIXTURES)
    public static void returnLaunchesAGenericProjectileItem(GameTestHelper helper) {
        ItemStack source = GoldExperienceReturnFixtures.projectile();
        Scene s = scene(helper, 193, source);
        Mob target = s.scene.mob(EntityType.COW, s.scene.at(0, 5), false);
        s.attack(target);
        s.expire();
        List<Snowball> launched = s.scene.level.getEntitiesOfClass(Snowball.class, s.area());
        launched.forEach(ball -> s.scene.onClose(ball::discard));
        helper.assertTrue(launched.size() == 1 && launched.getFirst().getOwner() == s.owner
                && launched.getFirst().getDeltaMovement().z > 0.5D,
                "The generic ProjectileItem did not launch an owned projectile toward the target");
        helper.succeed();
    }

    private static ItemStack namedWaterBucket() {
        ItemStack stack = Items.WATER_BUCKET.getDefaultInstance();
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Return Fixture"));
        return stack;
    }

    private static Scene water(GameTestHelper helper, int lane) {
        return scene(helper, lane, Items.WATER_BUCKET.getDefaultInstance());
    }

    private static Scene scene(GameTestHelper helper, int lane, ItemStack source) {
        CreatureScene scene = CreatureScene.open(helper, lane);
        var owner = scene.player("ReturnRules" + lane, scene.at(7, 7));
        StandPower power = scene.goldExperience(owner, false);
        Mob form = scene.mob(EntityType.WOLF, scene.at(0, 0), false);
        GECreatedLifeformEffect record = scene.lifeform(power, form);
        record.setSourceItem(source.copy());
        BlockPos origin = form.blockPosition();
        scene.block(origin, Blocks.AIR.defaultBlockState());
        return new Scene(scene, owner, form, power, record, origin);
    }

    private record Scene(CreatureScene scene, CreatureScene.TestPlayer owner, Mob form, StandPower power,
            GECreatedLifeformEffect record, BlockPos origin) {
        AABB area() { return new AABB(origin).inflate(6); }

        CreatureOrderType variant(String id) {
            CreatureOrderType type = CreatureOrders.type(JojoMod.resLoc(id));
            scene.helper.assertTrue(type != null, "Missing touch return order " + id);
            return type;
        }

        void impose(CreatureOrderType type, OrderParam param, int ticks) {
            scene.helper.assertTrue(CreatureOrders.impose(form, type, param, owner.getUUID(),
                    GoldExperienceOrders.PROFILE, ticks, false, false) != null, "Could not start " + type);
        }

        void attack(Mob target) { impose(CoreOrders.ATTACK.get(), OrderParam.entity(target), 100); }

        void markFight(LivingEntity target) {
            OwnerCombatMemory.markFight(owner.getUUID(), target.getUUID(), scene.level.getGameTime());
        }

        void tick() {
            OrderEngine.tick(form);
            power.userStandEffects.tick();
        }

        void trapTick(int tickCount) {
            form.tickCount = tickCount;
            tick();
        }

        void expire() {
            impose(GoldExperienceOrders.TIMED_RETURN.get(), OrderParam.ticks(1), 1);
            tick();
        }

        boolean hasWater() { return scene.level.getFluidState(origin).is(FluidTags.WATER); }

        boolean dropped(ItemStack expected) {
            return scene.level.getEntitiesOfClass(ItemEntity.class, area()).stream()
                    .anyMatch(drop -> ItemStack.isSameItemSameComponents(drop.getItem(), expected));
        }

        void assertIntact(ItemStack source, String end) {
            scene.helper.assertTrue(!hasWater() && dropped(source) && !dropped(Items.BUCKET.getDefaultInstance()),
                    end + " did not leave the exact source item intact");
            scene.helper.succeed();
        }

        void reload(CreatureOrderType variant) {
            var registry = scene.level.registryAccess();
            CreatureOrderState orders = CreatureOrderState.get(form);
            OrderView before = getOrder(variant);
            CompoundTag saved = orders.serializeNBT(registry);
            orders.deserializeNBT(registry, new CompoundTag());
            scene.helper.assertTrue(CreatureOrders.active(form).isEmpty(), "Fixture did not clear the live orders");
            orders.deserializeNBT(registry, saved);
            OrderView after = getOrder(variant);
            scene.helper.assertTrue(after.ticksLeft() == before.ticksLeft() && after.ticksTotal() == before.ticksTotal()
                    && after.param().save().equals(before.param().save()) && after.issuer().equals(before.issuer())
                    && after.profile().equals(before.profile()) && form.isAlive() && !hasWater(),
                    "Reload changed or ran the order " + variant);
        }

        private OrderView getOrder(CreatureOrderType variant) {
            OrderView order = CreatureOrders.active(form).stream().filter(view -> view.id().equals(variant.id()))
                    .findFirst().orElse(null);
            scene.helper.assertTrue(order != null, "Missing active order " + variant.id());
            return order;
        }

        void withPvp(CreatureScene.TestPlayer other, boolean enabled, Runnable action) {
            var server = scene.level.getServer();
            boolean before = server.isPvpAllowed();
            try {
                server.setPvpAllowed(enabled);
                // TestPlayer's team check omits the server switch, so apply it to the two fixtures.
                owner.pvp = enabled;
                other.pvp = enabled;
                action.run();
            }
            finally {
                owner.pvp = true;
                other.pvp = true;
                server.setPvpAllowed(before);
            }
        }
    }
}
