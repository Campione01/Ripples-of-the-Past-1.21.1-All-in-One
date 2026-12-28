package rotp.addons.sugarmountain;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.Relation;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(SugarMountainAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SugarMobGameTests {
    private SugarMobGameTests() {}

    @GameTest(template = "empty", batch = "sugar_mobs", timeoutTicks = 40)
    public static void hostileMobUsesCursedTributeWithoutPunching(GameTestHelper helper) {
        Mob user = spawn(helper, EntityType.HUSK, 1.5);
        Mob enemy = spawn(helper, EntityType.SKELETON, 3.5);
        try {
            StandPower power = giveStand(helper, user);
            user.setTarget(enemy);
            enemy.setTarget(user);
            float health = enemy.getHealth();
            MobStandAI.setUse(user, SugarStand.ID, MobStandAI.Use.DENY);
            think(user);
            helper.assertTrue(!power.isSummoned() && SugarStand.remaining(enemy) == 0,
                    "The Stand acted while its use was denied");
            MobStandAI.clear(user, SugarStand.ID);
            think(user);
            helper.assertTrue(power.isSummoned() && SugarStand.remaining(enemy) > 0 && enemy.getHealth() == health,
                    "The hostile user must place Cursed Tribute without an immediate hit");
            helper.assertTrue(MobStandTactics.think(user, enemy, power, true) && enemy.getHealth() == health,
                    "An active tribute allowed a generic follow-up attack");
        }
        finally {
            user.discard();
            enemy.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "sugar_mobs", timeoutTicks = 40)
    public static void bondedMobProtectsOwnerAndSparesAllies(GameTestHelper helper) {
        ServerPlayer owner = SpringPlayers.create(helper, "SugarOwner", new Vec3(1.5, 2, 1.5));
        Wolf user = spawn(helper, EntityType.WOLF, 1.5);
        Wolf friend = spawn(helper, EntityType.WOLF, 2.5);
        Mob attacker = spawn(helper, EntityType.HUSK, 3.5);
        try {
            tame(user, owner);
            tame(friend, owner);
            StandPower power = giveStand(helper, user);
            helper.assertTrue(CreatureBonds.relation(user, owner) == Relation.OWNER
                            && CreatureBonds.relation(user, friend) == Relation.FRIEND, "Missing owner or ally bond");
            for (LivingEntity ally : List.of(owner, friend)) {
                MobStandAI.setTargetOverride(user, SugarStand.ID, mob -> ally);
                float health = ally.getHealth();
                think(user);
                helper.assertTrue(MobStandTactics.think(user, ally, power, true)
                                && SugarStand.remaining(ally) == 0 && ally.getHealth() == health,
                        "A supplied friendly target received a curse, damage or a generic attack pick");
            }
            attacker.setTarget(owner);
            MobStandAI.setTargetOverride(user, SugarStand.ID, mob -> attacker);
            think(user);
            helper.assertTrue(SugarStand.remaining(attacker) > 0, "The wolf did not defend its owner");
        }
        finally {
            MobStandAI.clear(user, SugarStand.ID);
            user.discard();
            friend.discard();
            attacker.discard();
            owner.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "sugar_mobs", timeoutTicks = 40)
    public static void mobOffersFairTradeOnlyToConsentingAlly(GameTestHelper helper) {
        ServerPlayer owner = SpringPlayers.create(helper, "TradeOwner", new Vec3(1.5, 2, 1.5));
        ServerPlayer ally = SpringPlayers.create(helper, "TradeFriend", new Vec3(3.5, 2, 2.5));
        Wolf user = spawn(helper, EntityType.WOLF, 1.5);
        var scoreboard = helper.getLevel().getScoreboard();
        var team = scoreboard.addPlayerTeam("sm-" + user.getStringUUID().substring(0, 8));
        try {
            team.setAllowFriendlyFire(false);
            scoreboard.addPlayerToTeam(owner.getScoreboardName(), team);
            scoreboard.addPlayerToTeam(ally.getScoreboardName(), team);
            giveStand(helper, user);
            SunsetLedger.grant(ally, GlobalPos.of(ally.level().dimension(), ally.blockPosition()), new ItemStack(Items.DIAMOND));
            helper.assertTrue(FairTrade.needsTrade(ally), "Setup did not give the player a stamped reward");
            think(user);
            helper.assertFalse(FairTrade.pending(ally), "The unbonded wolf offered a stranger a trade");
            tame(user, owner);
            helper.assertTrue(CreatureBonds.relation(user, ally) == Relation.FRIEND, "Missing team alliance");
            think(user);
            helper.assertTrue(FairTrade.pending(ally) && !FairTrade.pending(owner) && ally.getMainHandItem().is(Items.DIAMOND),
                    "The offer missed the indebted ally or took the reward without consent");
            helper.assertTrue(FairTrade.accept(ally, SpringTrialGameTests.pact(ally))
                            && ally.getMainHandItem().is(Items.HONEY_BOTTLE)
                            && SunsetLedger.owned(ally, ally.getMainHandItem()) && SunsetLedger.outstanding(ally) == 1,
                    "Accepting the wolf's offer did not exchange the reward for a consumable");
            SunsetLedger.purchase(ally, ally.getMainHandItem(), 1, ItemStack.EMPTY);
        }
        finally {
            scoreboard.removePlayerTeam(team);
            user.discard();
            owner.discard();
            ally.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "sugar_mobs", timeoutTicks = 40)
    public static void anOfferThatCanNoLongerGoThroughHoldsBackNoOther(GameTestHelper helper) {
        ServerPlayer owner = SpringPlayers.create(helper, "StaleOwner", new Vec3(1.5, 2, 1.5));
        ServerPlayer ally = SpringPlayers.create(helper, "StaleFriend", new Vec3(3.5, 2, 2.5));
        Wolf user = spawn(helper, EntityType.WOLF, 1.5);
        var scoreboard = helper.getLevel().getScoreboard();
        var team = scoreboard.addPlayerTeam("sm-" + user.getStringUUID().substring(0, 8));
        try {
            team.setAllowFriendlyFire(false);
            scoreboard.addPlayerToTeam(owner.getScoreboardName(), team);
            scoreboard.addPlayerToTeam(ally.getScoreboardName(), team);
            StandPower power = giveStand(helper, user);
            tame(user, owner);
            GlobalPos spring = GlobalPos.of(ally.level().dimension(), ally.blockPosition());
            SunsetLedger.grant(ally, spring, new ItemStack(Items.DIAMOND));
            think(user);
            UUID first = SpringTrialGameTests.pact(ally);
            helper.assertTrue(FairTrade.pending(ally), "Fixture: the wolf made no first offer");
            // The prompt is set aside and the diamond put away. The next reward comes to hand.
            ally.getInventory().setItem(8, ally.getMainHandItem());
            ally.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            SunsetLedger.grant(ally, spring, new ItemStack(Items.EMERALD));
            helper.assertTrue(ally.getMainHandItem().is(Items.EMERALD) && FairTrade.needsTrade(ally),
                    "Fixture: the second reward is not in hand");
            // The trade's two second cooldown would hold the wolf back within this one tick.
            power.resetAbilityCooldowns();
            think(user);
            UUID second = SpringTrialGameTests.pact(ally);
            helper.assertTrue(FairTrade.pending(ally) && !second.equals(first),
                    "An offer for a price no longer in hand held back the wolf's next one");
            helper.assertTrue(FairTrade.accept(ally, second) && ally.getMainHandItem().is(Items.HONEY_BOTTLE),
                    "The new offer did not go through");
        }
        finally {
            scoreboard.removePlayerTeam(team);
            user.discard();
            owner.discard();
            ally.discard();
        }
        helper.succeed();
    }

    private static <T extends Mob> T spawn(GameTestHelper helper, EntityType<T> type, double x) {
        T mob = type.create(helper.getLevel());
        helper.assertTrue(mob != null, "Could not create a mob fixture");
        mob.getPersistentData().putBoolean(MobPowerUtil.PROCESSED_TAG, true);
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.setPos(helper.absoluteVec(new Vec3(x, 2, 2.5)));
        helper.assertTrue(helper.getLevel().addFreshEntity(mob), "Mob fixture could not join the level");
        return mob;
    }

    private static void tame(Wolf wolf, ServerPlayer player) {
        wolf.tame(player);
        wolf.setHealth(wolf.getMaxHealth());
        CreatureBonds.invalidate(wolf);
    }

    private static StandPower giveStand(GameTestHelper helper, Mob mob) {
        helper.assertTrue(MobPowerUtil.grantStand(mob, SugarStand.TYPE.get(), true), "Missing Sugar Mountain power");
        StandPower power = StandPower.get(mob);
        power.setStamina(power.getMaxStamina());
        helper.assertTrue(MobStandTactics.has(power), "Sugar Mountain's tactic was not registered");
        return power;
    }

    // Drive one full MWP decision period without running random vanilla goals or advancing the sunset clock.
    private static void think(Mob mob) {
        StandPowerMobGoal goal = new StandPowerMobGoal(mob);
        for (int tick = 0; tick < 20; tick++) {
            goal.tick();
        }
    }
}
