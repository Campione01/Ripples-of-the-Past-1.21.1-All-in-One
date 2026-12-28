package rotp.addons.tubularbells;

import static rotp.addons.tubularbells.TubularBellsAddon.BALLOON;
import static rotp.addons.tubularbells.TubularBellsAddon.DOG;
import static rotp.addons.tubularbells.TubularBellsAddon.MOD_ID;
import static rotp.addons.tubularbells.TubularBellsAddon.REVERT;
import static rotp.addons.tubularbells.TubularBellsAddon.STAND;
import static rotp.addons.tubularbells.TubularBellsAddon.STAND_ID;
import static rotp.addons.tubularbells.TubularBellsAddon.SWANS;
import static rotp.addons.tubularbells.TubularBellsAddon.TRAP;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.Relation;
import rotp.core.api.creature.StandCombatControl;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class MobBellGameTests {
    private MobBellGameTests() {}

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID, timeoutTicks = 60)
    public static void hostileDogHuntsTheStandTarget(GameTestHelper helper) {
        Mob user = spawn(helper, EntityType.HUSK, 4, 8);
        Mob enemy = spawn(helper, EntityType.PILLAGER, 9, 8);
        Mob other = spawn(helper, EntityType.HUSK, 5, 6);
        user.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_NUGGET, 2));
        StandPower power = grant(helper, user);
        user.setTarget(enemy);
        think(user);
        helper.assertTrue(power.isSummoned() && !power.isAbilityOnCooldown(DOG.getPath())
                        && user.getMainHandItem().getCount() == 2 && BellActions.inflating(user)
                        && BellState.remainingBreath(user) == 10 && BellState.active(user).isEmpty()
                        && Scent.marked(user) && Scent.target(user, user.position(), 20) == enemy,
                "The installed goal must scent its enemy and start a dog without paying before release");
        float before = enemy.getHealth();
        helper.runAfterDelay(13, () -> {
            List<BalloonEntity> active = BellState.active(user);
            helper.assertTrue(active.size() == 1 && active.getFirst().form() == BalloonForm.DOG
                            && !BellActions.inflating(user) && user.getMainHandItem().getCount() == 1
                            && power.isAbilityOnCooldown(DOG.getPath()),
                    "The husk must pay one nugget and start cooldown when it releases its dog");
        });
        helper.runAfterDelay(42, () -> {
            helper.assertTrue(enemy.getHealth() < before && other.getHealth() == other.getMaxHealth(),
                    "The paid dog missed the scented hostile or hit a nearer bystander");
            helper.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID, timeoutTicks = 30)
    public static void guardTrapsTheOwnersAttackerFirst(GameTestHelper helper) {
        Family family = family(helper);
        Wolf guard = family.guard();
        Mob first = spawn(helper, EntityType.HUSK, 9, 8);
        Mob nearer = spawn(helper, EntityType.HUSK, 5, 7);
        first.setTarget(family.owner());
        nearer.setTarget(family.ally());
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_INGOT));
        StandPower power = grant(helper, guard);
        think(guard);
        helper.assertTrue(guard.getTarget() == null && !power.isSummoned() && guard.getMainHandItem().getCount() == 1
                        && !power.isAbilityOnCooldown(TRAP.getPath()) && BellState.active(guard).isEmpty()
                        && BellActions.inflating(guard) && BellState.remainingBreath(guard) == 10
                        && Scent.target(guard, guard.position(), 20) == first,
                "The idle guard must start a trap for the owner's attacker and retain its breath through recall");
        helper.runAfterDelay(18, () -> {
            List<BalloonEntity> active = BellState.active(guard);
            helper.assertTrue(!power.isSummoned() && !BellActions.inflating(guard) && guard.getMainHandItem().isEmpty()
                            && power.isAbilityOnCooldown(TRAP.getPath()) && active.size() == 1
                            && active.getFirst().form() == BalloonForm.PLATE && active.getFirst().rising()
                            && first.getHealth() == first.getMaxHealth(),
                    "The paid plate must still be rising without hitting anyone after the guard's recall");
        });
        helper.runAfterDelay(26, () -> {
            helper.assertTrue(first.getHealth() < first.getMaxHealth() && nearer.getHealth() == nearer.getMaxHealth(),
                    "The guard's guillotine did not strike the selected attacker");
            family.assertUnhurt(helper);
            helper.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID, timeoutTicks = 60)
    public static void guardDefendsAnAllyAfterRecall(GameTestHelper helper) {
        Family family = family(helper);
        Wolf guard = family.guard();
        Mob enemy = spawn(helper, EntityType.HUSK, 9, 8);
        Mob distant = spawn(helper, EntityType.HUSK, 15, 8);
        enemy.setTarget(family.ally());
        distant.setTarget(family.owner());
        guard.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.IRON_NUGGET));
        StandPower power = grant(helper, guard);
        think(guard);
        helper.assertTrue(guard.getTarget() == null && !power.isSummoned() && guard.getOffhandItem().getCount() == 1
                        && BellActions.inflating(guard) && BellState.remainingBreath(guard) == 10
                        && Scent.target(guard, guard.position(), 20) == enemy,
                "The guard must skip an attacker outside sniff range and keep the ally's defence through recall");
        helper.runAfterDelay(42, () -> {
            helper.assertTrue(guard.getOffhandItem().isEmpty() && power.isAbilityOnCooldown(DOG.getPath())
                            && enemy.getHealth() < enemy.getMaxHealth() && distant.getHealth() == distant.getMaxHealth(),
                    "The ally's attacker escaped the dog or the recalled Stand failed to pay for it");
            family.assertUnhurt(helper);
            helper.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void friendlyOrdersCannotTriggerRandomPicks(GameTestHelper helper) {
        Family family = family(helper);
        Wolf guard = family.guard();
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_INGOT));
        StandPower power = grant(helper, guard);
        for (Mob friend : List.of(family.owner(), family.ally())) {
            MobStandAI.setTargetOverride(guard, STAND_ID, ignored -> friend);
            helper.assertTrue(MobStandAI.target(guard) == friend
                            && MobStandTactics.think(guard, friend, power, true),
                    "Refusing a friendly Stand target must also suppress the generic press");
        }
        MobStandAI.clear(guard, STAND_ID);
        helper.assertTrue(!Scent.marked(guard) && !BellActions.inflating(guard) && BellState.active(guard).isEmpty()
                        && !BellActions.guarding(guard) && guard.getMainHandItem().getCount() == 1,
                "An invalid target spent metal, authorized a shot or set a scent");
        family.assertUnhurt(helper);
        helper.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void randomRollAndThinkRequireMetal(GameTestHelper helper) {
        Mob user = spawn(helper, EntityType.HUSK, 4, 8);
        Mob enemy = spawn(helper, EntityType.PILLAGER, 9, 8);
        helper.assertTrue(!MobStandTactics.suits(STAND_ID, user), "A bare mob rolled an unusable Stand");
        user.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_BARS));
        helper.assertTrue(MobStandTactics.suits(STAND_ID, user) && user.getMainHandItem().getCount() == 1,
                "Trap-only metal must allow the roll without being consumed");
        user.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        StandPower power = grant(helper, user);
        user.setTarget(enemy);
        think(user);
        helper.assertTrue(!Scent.marked(user) && !BellActions.inflating(user) && BellState.active(user).isEmpty(),
                "An empty-handed mob spent stamina on a scent or got a free balloon");
        user.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_NUGGET));
        MobStandAI.setUse(user, STAND_ID, MobStandAI.Use.DENY);
        helper.assertTrue(MobStandTactics.think(user, enemy, power, true) && !Scent.marked(user)
                        && !BellActions.inflating(user), "A denied Stand policy must refuse the whole think");
        MobStandAI.clear(user, STAND_ID);
        helper.setBlock(7, 3, 8, Blocks.STONE);
        think(user);
        helper.assertTrue(!Scent.marked(user) && user.getMainHandItem().getCount() == 1,
                "The goal obtained a fresh scent through a wall");
        helper.setBlock(7, 3, 8, Blocks.AIR);
        power.setAbilityCooldown(DOG.getPath(), 40);
        think(user);
        helper.assertTrue(!Scent.marked(user) && user.getMainHandItem().getCount() == 1,
                "The goal tried a dog while its only usable move was cooling down");
        helper.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void hurtMobDropsItsCushionWhenSafe(GameTestHelper helper) {
        Mob user = spawn(helper, EntityType.HUSK, 6, 8);
        Mob enemy = spawn(helper, EntityType.PILLAGER, 8, 8);
        user.setHealth(3);
        user.setTarget(enemy);
        user.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_NUGGET, 2));
        StandPower power = grant(helper, user);
        think(user);
        helper.assertTrue(BellActions.inflating(user) && BellState.remainingBreath(user) == 5
                        && !BellActions.guarding(user) && !Scent.marked(user) && user.getMainHandItem().getCount() == 2,
                "The retreating mob must finish its breath before raising or paying for the cushion");
        think(user);
        helper.runAfterDelay(7, () -> {
            helper.assertTrue(BellActions.guarding(user) && !BellActions.inflating(user)
                            && user.getMainHandItem().getCount() == 1,
                    "A retreating mob at close range did not finish one cushion");
            think(user);
            helper.assertTrue(BellActions.guarding(user) && !BellActions.inflating(user)
                            && user.getMainHandItem().getCount() == 1,
                    "Holding the cushion restarted inflation or repeatedly charged metal");
            user.setTarget(null);
            MobStandTactics.think(user, null, power, false);
            helper.assertTrue(!BellActions.guarding(user), "The tactic kept the cushion raised after the threat left");
            helper.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void swansSnapOnlyWhenTheFlockCanHit(GameTestHelper helper) {
        Family family = family(helper);
        Mob user = family.guard();
        user.setPos(helper.absoluteVec(new Vec3(1.5, 2, 8.5)));
        Mob enemy = spawn(helper, EntityType.PILLAGER, 10, 8);
        Mob nativeTarget = spawn(helper, EntityType.COW, 5, 5);
        user.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_INGOT));
        StandPower power = grant(helper, user);
        user.setTarget(nativeTarget);
        MobStandAI.setCombat(user, STAND_ID, MobStandAI.Combat.STAND_ONLY);
        MobStandAI.setTargetOverride(user, STAND_ID, ignored -> enemy);
        think(user);
        helper.assertTrue(BellActions.inflating(user) && BellState.remainingBreath(user) == 8
                        && !power.isAbilityOnCooldown(SWANS.getPath()) && BellState.active(user).isEmpty()
                        && user.getMainHandItem().getCount() == 1 && user.getTarget() == nativeTarget
                        && Scent.target(user, user.position(), 20) == enemy,
                "The long shot must start swans on the Stand-only order without changing native aggro");
        helper.runAfterDelay(10, () -> {
            List<BalloonEntity> birds = BellState.active(user);
            helper.assertTrue(birds.size() == 2 && birds.stream().allMatch(b -> b.form() == BalloonForm.SWAN)
                            && user.getMainHandItem().isEmpty() && power.isAbilityOnCooldown(SWANS.getPath()),
                    "The Stand-only order failed to release two swans for one ingot");
            Mob other = spawn(helper, EntityType.HUSK, 9, 7);
            other.setTarget(family.owner());
            birds.getFirst().setPos(enemy.position().add(-1.5, 0.6, 0));
            think(user);
            helper.assertTrue(BellState.active(user).size() == 2, "The distant second bird was wasted");
            birds.getLast().setPos(enemy.position().add(0, 0.6, 1.5));
            helper.assertTrue(MetalReversion.inShardReach(birds.getFirst(), family.owner())
                            && MetalReversion.inShardReach(birds.getFirst(), family.ally()),
                    "The shrapnel fixture must cover the owner and the other wolf");
            Vec3 cluster = other.position();
            other.setPos(helper.absoluteVec(new Vec3(13.5, 2, 4.5)));
            think(user);
            helper.assertTrue(BellState.active(user).size() == 2 && !power.isAbilityOnCooldown(REVERT.getPath()),
                    "The swans must prefer direct hits on a single enemy surrounded by friends");
            other.setPos(cluster);
            think(user);
            helper.assertTrue(power.isAbilityOnCooldown(REVERT.getPath()) && birds.stream().allMatch(BalloonEntity::reverting)
                            && enemy.getHealth() < enemy.getMaxHealth() && other.getHealth() < other.getMaxHealth()
                            && user.getTarget() == nativeTarget && nativeTarget.getHealth() == nativeTarget.getMaxHealth(),
                    "The whole flock could hit the cluster but did not burst on both hostiles");
            family.assertUnhurt(helper);
            MobStandAI.clear(user, STAND_ID);
            helper.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID, timeoutTicks = 60)
    public static void swansIgnoreFormerPreyAfterScentTransfer(GameTestHelper helper) {
        Family family = family(helper);
        Mob user = family.guard();
        user.setPos(helper.absoluteVec(new Vec3(1.5, 2, 8.5)));
        Mob enemy = spawn(helper, EntityType.PILLAGER, 10, 8);
        Mob other = spawn(helper, EntityType.HUSK, 9, 7);
        other.setTarget(family.owner());
        enemy.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        user.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_INGOT));
        StandPower power = grant(helper, user);
        // A wolf's body is smaller than a player's, and so is its shrapnel. The distances here are those of size 1.
        user.getAttribute(Attributes.SCALE).setBaseValue(1 / StandUserSize.stand(user).visualScale());
        user.setTarget(enemy);
        think(user);
        helper.runAfterDelay(10, () -> {
            helper.assertTrue(BellState.active(user).size() == 2 && Scent.target(user, user.position(), 20) == enemy,
                    "The guard must first launch both swans against a living target");
            enemy.setItemSlot(EquipmentSlot.OFFHAND, enemy.getItemBySlot(EquipmentSlot.HEAD));
            enemy.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        });
        helper.runAfterDelay(18, () -> {
            ItemEntity decoy = drop(helper, enemy.getOffhandItem());
            enemy.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
            helper.assertTrue(Scent.itemMarked(user) && Scent.target(user, user.position(), 20) == decoy,
                    "Removing and dropping the helmet did not transfer the original scent");
            List<BalloonEntity> birds = BellState.active(user);
            helper.assertTrue(birds.size() == 2, "The flock vanished before the decoy reached the ground");
            birds.getFirst().setPos(enemy.position().add(-1.5, 0.6, 0));
            birds.getLast().setPos(enemy.position().add(0, 0.6, 1.5));
            think(user);
            helper.assertTrue(Scent.itemMarked(user) && Scent.target(user, user.position(), 20) == decoy
                            && BellState.active(user).size() == 2,
                    "The guard erased the decoy or snapped its flock beside the former prey");
            // Even a later successful sniff must leave this particular flock fooled.
            helper.assertTrue(Scent.tag(user, enemy) && Scent.target(user, user.position(), 20) == enemy
                            && MobStandAI.target(user) == enemy && Scent.isHostile(user, other)
                            && MetalReversion.inShardReach(birds.getFirst(), other),
                    "The new mark must put a valid hostile cluster within reach of the old flock");
            // The idle think above released the guard, and a released mob only re-engages after the dwell: without
            // this the think retreats before the snap is even asked for, whatever the launch scent says.
            user.tickCount += StandCombatControl.DWELL_TICKS;
            helper.assertTrue(!power.isAbilityOnCooldown(REVERT.getPath())
                            && Scent.target(user, user.position(), 36) == enemy
                            && MobStandAI.mayStandStrike(user, enemy) && MobStandAI.mayStandStrike(user, other)
                            && user.getHealth() >= user.getMaxHealth() * StandCombatControl.ENGAGE_HEALTH
                            && birds.stream().allMatch(bird -> bird.form() == BalloonForm.SWAN
                                    && MetalReversion.inShardReach(bird, enemy) && MetalReversion.inShardReach(bird, other)
                                    && Scent.marked(user, bird.scent())
                                    && Scent.target(user, bird.getBoundingBox().getCenter(), 36, bird.scent()) == decoy),
                    "Every recall condition but the launch scent must hold, or the snap is refused for another reason");
            think(user);
            helper.assertTrue(!power.isAbilityOnCooldown(REVERT.getPath()) && BellState.active(user).size() == 2,
                    "The guard snapped swans whose launch scent still points to the helmet");
            helper.runAfterDelay(32, () -> {
                helper.assertTrue(BellState.active(user).isEmpty() && decoy.isAlive() && decoy.getItem().is(Items.IRON_HELMET)
                                && enemy.getHealth() == enemy.getMaxHealth() && other.getHealth() == other.getMaxHealth(),
                        "The transferred scent must spend both swans harmlessly on the dropped helmet");
                family.assertUnhurt(helper);
                helper.succeed();
            });
        });
    }

    // Birds beside the enemy, and the nearest hostile of each one is the enemy even with no scent to follow.
    // The other hostile stands inside their shrapnel reach, so only the flock itself decides about the snap.
    private static final Vec3[] FLOCK_AT = {new Vec3(10.5, 2.6, 9.1), new Vec3(11.1, 2.6, 8.8)};

    private static BalloonEntity launch(GameTestHelper helper, Mob user, BalloonForm form, Vec3 at) {
        BalloonEntity balloon = new BalloonEntity(BALLOON.get(), helper.getLevel());
        balloon.launch(user, form, helper.absoluteVec(at));
        balloon.shape(ItemStack.EMPTY, null, false);
        helper.assertTrue(helper.getLevel().addFreshEntity(balloon), "Cannot add a balloon fixture");
        BellState.track(user, balloon);
        return balloon;
    }

    // The think releases a guard that has nothing else to do, and a released mob only re-engages after the dwell.
    private static boolean snapsTheFlock(Mob user, StandPower power, List<BalloonEntity> flock) {
        user.tickCount += StandCombatControl.DWELL_TICKS;
        think(user);
        return power.isAbilityOnCooldown(REVERT.getPath()) && flock.stream().allMatch(BalloonEntity::reverting);
    }

    private static void clear(List<BalloonEntity> flock) {
        flock.forEach(BalloonEntity::discard);
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void aFlockLaunchedWithoutAScentIsNeverSnapped(GameTestHelper helper) {
        Family family = family(helper);
        Mob user = family.guard();
        user.setPos(helper.absoluteVec(new Vec3(1.5, 2, 8.5)));
        Mob enemy = spawn(helper, EntityType.PILLAGER, 10, 8);
        Mob other = spawn(helper, EntityType.HUSK, 9, 7);
        other.setTarget(family.owner());
        StandPower power = grant(helper, user);
        user.setTarget(enemy);
        List<BalloonEntity> flock = List.of(launch(helper, user, BalloonForm.SWAN, FLOCK_AT[0]),
                launch(helper, user, BalloonForm.SWAN, FLOCK_AT[1]));
        helper.assertTrue(!Scent.marked(user) && flock.stream().allMatch(bird -> bird.scent() == null),
                "The fixture swans must be launched before the guard has any scent");
        helper.assertTrue(Scent.tag(user, enemy) && Scent.target(user, user.position(), 36) == enemy
                        && MobStandAI.mayStandStrike(user, enemy) && MobStandAI.mayStandStrike(user, other)
                        && Scent.isHostile(user, other) && !power.isAbilityOnCooldown(REVERT.getPath())
                        && flock.stream().allMatch(bird -> bird.form() == BalloonForm.SWAN
                                && MetalReversion.inShardReach(bird, enemy)
                                // Without a mark the lookup falls back on the nearest hostile, which is the enemy.
                                && Scent.target(user, bird.getBoundingBox().getCenter(), 36, bird.scent()) == enemy)
                        && MetalReversion.inShardReach(flock.getFirst(), other),
                "Every recall condition but the launch mark must hold, or the snap is refused for another reason");
        helper.assertTrue(!snapsTheFlock(user, power, flock) && BellState.active(user).size() == 2,
                "The guard snapped swans that were launched with no scent to follow");

        clear(flock);
        List<BalloonEntity> marked = List.of(launch(helper, user, BalloonForm.SWAN, FLOCK_AT[0]),
                launch(helper, user, BalloonForm.SWAN, FLOCK_AT[1]));
        helper.assertTrue(marked.stream().allMatch(bird -> Scent.marked(user, bird.scent())),
                "The control swans must carry the guard's mark");
        helper.assertTrue(snapsTheFlock(user, power, marked),
                "The same flock launched on the mark must burst, or the fixture proves nothing");
        helper.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void aFlockWithAnotherFormIsNeverSnapped(GameTestHelper helper) {
        Family family = family(helper);
        Mob user = family.guard();
        user.setPos(helper.absoluteVec(new Vec3(1.5, 2, 8.5)));
        Mob enemy = spawn(helper, EntityType.PILLAGER, 10, 8);
        Mob other = spawn(helper, EntityType.HUSK, 9, 7);
        other.setTarget(family.owner());
        StandPower power = grant(helper, user);
        user.setTarget(enemy);
        helper.assertTrue(Scent.tag(user, enemy), "The guard must sniff the enemy first");
        BalloonEntity swan = launch(helper, user, BalloonForm.SWAN, FLOCK_AT[0]);
        BalloonEntity dog = launch(helper, user, BalloonForm.DOG, FLOCK_AT[1]);
        List<BalloonEntity> mixed = List.of(swan, dog);
        helper.assertTrue(Scent.target(user, user.position(), 36) == enemy
                        && MobStandAI.mayStandStrike(user, enemy) && MobStandAI.mayStandStrike(user, other)
                        && Scent.isHostile(user, other) && !power.isAbilityOnCooldown(REVERT.getPath())
                        && BellState.active(user).size() == 2
                        && mixed.stream().allMatch(bird -> MetalReversion.inShardReach(bird, enemy)
                                && Scent.marked(user, bird.scent())
                                && Scent.target(user, bird.getBoundingBox().getCenter(), 36, bird.scent()) == enemy)
                        && MetalReversion.inShardReach(swan, other),
                "Every recall condition but the swan form must hold, or the snap is refused for another reason");
        helper.assertTrue(!snapsTheFlock(user, power, mixed) && BellState.active(user).size() == 2,
                "The guard snapped a flock that holds a dog beside the swan");

        clear(List.of(dog));
        helper.assertTrue(snapsTheFlock(user, power, List.of(swan)),
                "The swan alone must burst, or the fixture proves nothing");
        helper.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void combatDoesNotEraseAnItemDecoy(GameTestHelper helper) {
        Mob user = spawn(helper, EntityType.HUSK, 4, 8);
        Mob enemy = spawn(helper, EntityType.PILLAGER, 9, 8);
        user.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_NUGGET));
        user.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.IRON_BARS));
        grant(helper, user);
        user.setTarget(enemy);
        ItemEntity decoy = drop(helper, new ItemStack(Items.BREAD));
        helper.assertTrue(Scent.tag(user, decoy), "Cannot seed a decoy");
        think(user);
        helper.assertTrue(BellActions.inflating(user) && Scent.itemMarked(user)
                        && Scent.target(user, user.position(), 20) == decoy,
                "The combat goal replaced a transferred scent with its visible enemy");
        helper.runAfterDelay(13, () -> {
            List<BalloonEntity> active = BellState.active(user);
            helper.assertTrue(active.size() == 1 && active.getFirst().form() == BalloonForm.DOG,
                    "The first breath must release a dog on the decoy");
            think(user);
        });
        helper.runAfterDelay(30, () -> {
            List<BalloonEntity> active = BellState.active(user);
            helper.assertTrue(active.size() == 1 && active.getFirst().form() == BalloonForm.SPIKE,
                    "The second breath must send the remaining bars toward the same decoy");
        });
        helper.runAfterDelay(42, () -> {
            helper.assertTrue(BellState.active(user).isEmpty() && decoy.isAlive() && decoy.getItem().is(Items.BREAD)
                            && enemy.getHealth() == enemy.getMaxHealth(),
                    "The trap must descend on the decoy instead of hanging over the visible opponent");
            helper.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = MOD_ID)
    public static void aFullDogQuotaLeavesRoomForSwans(GameTestHelper helper) {
        Mob user = spawn(helper, EntityType.HUSK, 4, 8);
        Mob enemy = spawn(helper, EntityType.PILLAGER, 9, 8);
        user.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_INGOT));
        grant(helper, user);
        user.setTarget(enemy);
        for (int i = 0; i < 4; i++) launch(helper, user, BalloonForm.DOG, new Vec3(2.5, 3, i + 2.5));
        think(user);
        helper.assertTrue(BellActions.inflating(user) && BellState.remainingBreath(user) == 8
                        && user.getMainHandItem().getCount() == 1 && BellState.active(user).size() == 4,
                "The mob chose a fifth dog instead of the affordable pair of swans");
        helper.succeed();
    }

    private static ItemEntity drop(GameTestHelper helper, ItemStack stack) {
        Vec3 point = helper.absoluteVec(new Vec3(6.5, 2.25, 5.5));
        var decoy = new ItemEntity(helper.getLevel(), point.x, point.y, point.z, stack);
        decoy.setDeltaMovement(Vec3.ZERO);
        decoy.setNoGravity(true);
        decoy.setNeverPickUp();
        helper.assertTrue(helper.getLevel().addFreshEntity(decoy), "Cannot drop a scent decoy");
        return decoy;
    }

    private static StandPower grant(GameTestHelper helper, Mob mob) {
        helper.assertTrue(MobStandTactics.forStand(STAND_ID) instanceof MobBellTactic
                        && MobPowerUtil.grantStand(mob, STAND.get(), true),
                "Missing Tubular Bells tactic or Stand grant");
        StandPower power = StandPower.get(mob);
        power.setStamina(power.getMaxStamina());
        return power;
    }

    private static <T extends Mob> T spawn(GameTestHelper helper, EntityType<T> type, int x, int z) {
        T mob = type.create(helper.getLevel());
        helper.assertTrue(mob != null, "Cannot create mob fixture");
        mob.getPersistentData().putBoolean(MobPowerUtil.PROCESSED_TAG, true);
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.setPersistenceRequired();
        mob.moveTo(helper.absoluteVec(new Vec3(x + 0.5, 2, z + 0.5)), -90, 0);
        helper.assertTrue(helper.getLevel().addFreshEntity(mob), "Cannot add mob fixture");
        return mob;
    }

    private static Family family(GameTestHelper helper) {
        Mob owner = spawn(helper, EntityType.COW, 8, 7);
        Wolf guard = spawn(helper, EntityType.WOLF, 4, 8);
        Wolf ally = spawn(helper, EntityType.WOLF, 8, 9);
        for (Wolf wolf : List.of(guard, ally)) {
            wolf.setOwnerUUID(owner.getUUID());
            wolf.setTame(true, false);
            wolf.setHealth(wolf.getMaxHealth());
            CreatureBonds.invalidate(wolf);
        }
        helper.assertTrue(CreatureBonds.relation(guard, owner) == Relation.OWNER
                        && CreatureBonds.relation(guard, ally) == Relation.FRIEND,
                "Fixture requires the owner's two bonded wolves");
        return new Family(owner, guard, ally);
    }

    private record Family(Mob owner, Wolf guard, Wolf ally) {
        void assertUnhurt(GameTestHelper helper) {
            helper.assertTrue(owner.getHealth() == owner.getMaxHealth() && ally.getHealth() == ally.getMaxHealth(),
                    "The Stand hit its owner or the owner's other wolf");
        }
    }

    // Tick the installed goal by hand to isolate the 20-tick decision from random vanilla movement.
    private static void think(Mob mob) {
        StandPowerMobGoal goal = mob.goalSelector.getAvailableGoals().stream().map(wrapped -> wrapped.getGoal())
                .filter(StandPowerMobGoal.class::isInstance).map(StandPowerMobGoal.class::cast)
                .findFirst().orElseThrow(() -> new IllegalStateException("No Stand goal on fixture"));
        for (int tick = 0; tick < 20; tick++) {
            goal.tick();
        }
    }
}
