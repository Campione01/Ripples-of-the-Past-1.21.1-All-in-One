package rotp.addons.stand_bearing_creatures.entity.tactic;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.entity.goal.MobCreatureAIGameTests;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.addons.stand_bearing_creatures.gametest.TemplateChunkLayout;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.stand.StandSlots;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FriendlySupportCombatGameTests {
    private static final String BATCH = "mwp_friendly_support_combat";
    private static final FriendlyStandSupport.Kind CREAM = FriendlyStandSupport.Kind.CREAM_STARTER;
    private static final ResourceLocation THREAT_TARGET =
            ResourceLocation.fromNamespaceAndPath(MobsWithPowersAddon.MOD_ID, "gametest_held_support_threat");

    private FriendlySupportCombatGameTests() {}

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 350)
    public static void heldGoalKeepsTheHitBasedSettlingAndFollowUp(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 center = TemplateChunkLayout.absolute(helper, new Vec3(2.5, 4, 2.5), 0.5, 8, 0.5, 5);
        Cow owner = hurtCow(helper, center.add(2, 0, 0));
        Wolf healer = new SupportWolf(level);
        healer.setOwnerUUID(owner.getUUID());
        healer.setTame(true, false);
        healer.setHealth(healer.getMaxHealth());
        healer.setNoGravity(true);
        healer.setPos(center);
        healer.getPersistentData().putBoolean(MobPowerUtil.PROCESSED_TAG, true);
        helper.assertTrue(level.addFreshEntity(healer), "Fixture could not add its support wolf");
        helper.assertTrue(CreatureBonds.isBondedTo(healer, owner.getUUID())
                        && healer.goalSelector.getAvailableGoals().stream().anyMatch(goal -> goal.getGoal() instanceof StandPowerMobGoal),
                "Fixture needs a bonded wolf with its installed Stand goal");
        helper.assertTrue(MobPowerUtil.grantStand(healer, JojoRegistries.DEFAULT_STANDS_REG.get(CREAM.id), true),
                "Fixture could not give the wolf Cream Starter");
        StandPower power = StandPower.get(healer);
        power.setStamina(power.getMaxStamina());

        MobCreatureAIGameTests.refuseSummons(healer, true, false);
        boolean held = MobStandAI.think(healer) == MobStandAI.Think.HELD;
        if (!held) {
            MobCreatureAIGameTests.refuseSummons(healer, false, false);
        }
        helper.assertTrue(held, "Fixture failed to hold the Stand goal");

        // The normal 20-tick cadence puts the first support think after combat ends at hit + 240.
        helper.runAfterDelay(225, () -> MobCreatureAIGameTests.refuseSummons(healer, false, false));
        helper.runAfterDelay(250, () -> helper.assertTrue(owner.getHealth() == 6,
                "A held goal skipped the settling interval anchored to the actual hit"));
        helper.runAfterDelay(270, () -> owner.setHealth(8.5F));
        helper.runAfterDelay(300, () -> {
            helper.assertTrue(owner.getHealth() == owner.getMaxHealth() && !owner.hasEffect(MobEffects.ABSORPTION),
                    "The scheduled goal missed the ordinary follow-up from the actual hit");
            owner.setHealth(8.5F);
            // Open both cooldowns to observe the independent one-follow-up gate at the next think.
            TacticCooldowns.start(healer, CREAM.casterKey, 0);
            TacticCooldowns.start(owner, CREAM.recipientKey, 0);
        });
        helper.runAfterDelay(330, () -> {
            try {
                helper.assertTrue(owner.getHealth() == 8.5F, "The goal repeated its follow-up for one hit");
            }
            finally {
                StandSlots.unsummonAll(healer);
                healer.discard();
                owner.discard();
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 335)
    public static void damageClockBoundsAndConsumesTheFollowUp(GameTestHelper helper) {
        Vec3 pos = TemplateChunkLayout.absolute(helper, new Vec3(2.5, 4, 2.5), 0.5, 5, 0.5, 5);
        Cow patient = hurtCow(helper, pos);
        long hit = helper.getLevel().getGameTime();
        FriendlySupportCombat sampled = new FriendlySupportCombat();
        FriendlySupportCombat unspent = new FriendlySupportCombat();
        helper.onEachTick(() -> {
            long now = helper.getLevel().getGameTime();
            switch ((int) (now - hit)) {
                case 159, 160, 239 -> helper.assertTrue(sampled.update(patient, null, false, now) && !sampled.settling(now),
                        "Combat did not cover eight seconds of damage memory and four seconds of grace");
                case 240, 279 -> helper.assertTrue(!sampled.update(patient, null, false, now)
                                && sampled.settling(now) && !sampled.followsUp(now),
                        "The first two seconds after combat did not stay in the settling interval");
                case 280 -> {
                    helper.assertTrue(!sampled.update(patient, null, false, now) && sampled.followsUp(now) && !sampled.settling(now),
                            "Follow-up did not open exactly two seconds after combat");
                    sampled.markFollowedUp();
                }
                case 300 -> {
                    sampled.update(patient, null, false, now);
                    helper.assertTrue(!sampled.followsUp(now), "An unchanged hit reopened the consumed follow-up");
                }
                case 320 -> helper.assertTrue(!unspent.update(patient, null, false, now) && unspent.followsUp(now),
                        "A late first sample missed the inclusive end of the follow-up window");
                case 321 -> {
                    try {
                        helper.assertTrue(!unspent.update(patient, null, false, now) && !unspent.followsUp(now)
                                        && !unspent.settling(now),
                                "An unspent follow-up outlived the window anchored to the hit");
                    }
                    finally {
                        patient.discard();
                    }
                    helper.succeed();
                }
                default -> {}
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 215)
    public static void heldGoalKeepsTheLastThreatSamplesFollowUp(GameTestHelper helper) {
        // The last threat sample is around tick 40. Its follow-up is available around ticks 160 to 200.
        assertCalmTreatmentAfterHeldThreat(helper, 154, 198, 8.5F,
                "The resumed goal missed the follow-up anchored to the last observed threat");
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 290)
    public static void heldGoalDoesNotRenewCombatForAnExpiredThreat(GameTestHelper helper) {
        assertCalmTreatmentAfterHeldThreat(helper, 240, 270, 6,
                "The resumed goal treated an expired threat as combat");
    }

    private static void assertCalmTreatmentAfterHeldThreat(GameTestHelper helper, int resumeAt, int checkAt,
            float woundedHealth, String failure) {
        ServerLevel level = helper.getLevel();
        Vec3 center = TemplateChunkLayout.absolute(helper, new Vec3(2.5, 4, 2.5), 0.5, 10, 0.5, 5);
        Cow owner = EntityType.COW.create(level);
        Wolf healer = EntityType.WOLF.create(level);
        Mob threat = EntityType.HUSK.create(level);
        helper.assertTrue(owner != null && healer != null && threat != null, "Fixture could not create its mobs");
        owner.setPos(center.add(2, 0, 0));
        healer.setPos(center);
        threat.setPos(center.add(6, 0, 0));
        healer.setOwnerUUID(owner.getUUID());
        healer.setTame(true, false);
        healer.setHealth(healer.getMaxHealth());
        threat.setPersistenceRequired();
        for (Mob member : List.of(owner, healer, threat)) {
            member.setNoGravity(true);
            member.getPersistentData().putBoolean(MobPowerUtil.PROCESSED_TAG, true);
            helper.assertTrue(level.addFreshEntity(member), "Fixture could not add its mobs");
        }
        helper.assertTrue(CreatureBonds.isBondedTo(healer, owner.getUUID())
                        && healer.goalSelector.getAvailableGoals().stream().anyMatch(goal -> goal.getGoal() instanceof StandPowerMobGoal),
                "Fixture needs a bonded wolf with its installed Stand goal");
        helper.assertTrue(MobPowerUtil.grantStand(healer, JojoRegistries.DEFAULT_STANDS_REG.get(CREAM.id), true),
                "Fixture could not give the wolf Cream Starter");
        StandPower power = StandPower.get(healer);
        power.setStamina(power.getMaxStamina());
        threat.setTarget(owner);
        int[] targetReads = {0};
        MobStandAI.setTargetSupplier(healer, THREAT_TARGET, mob -> {
            targetReads[0]++;
            return threat;
        });

        helper.runAfterDelay(45, () -> {
            int beforeHeld = targetReads[0];
            helper.assertTrue(beforeHeld >= 40 && threat.getTarget() == owner && healer.distanceToSqr(threat) <= 100,
                    "The installed goal did not run while a nearby threat targeted the owner");
            MobCreatureAIGameTests.refuseSummons(healer, true, false);
            helper.runAfterDelay(10, threat::discard);
            helper.runAfterDelay(resumeAt - 45, () -> {
                MobCreatureAIGameTests.refuseSummons(healer, false, false);
                helper.assertTrue(targetReads[0] == beforeHeld && threat.isRemoved() && !power.isSummoned()
                                && owner.getHealth() == owner.getMaxHealth() && healer.getHealth() == healer.getMaxHealth(),
                        "The goal failed to pause across the threat's disappearance without a hit");
                owner.setHealth(woundedHealth);
            });
            helper.runAfterDelay(checkAt - 45, () -> {
                try {
                    helper.assertTrue(targetReads[0] > beforeHeld, "The installed goal did not resume after the pause");
                    helper.assertTrue(owner.getHealth() == owner.getMaxHealth() && !owner.hasEffect(MobEffects.ABSORPTION), failure);
                }
                finally {
                    MobStandAI.clear(healer, THREAT_TARGET);
                    StandSlots.unsummonAll(healer);
                    healer.discard();
                    owner.discard();
                }
                helper.succeed();
            });
        });
    }

    private static Cow hurtCow(GameTestHelper helper, Vec3 pos) {
        Cow cow = EntityType.COW.create(helper.getLevel());
        helper.assertTrue(cow != null, "Fixture could not create its damage recipient");
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.setPos(pos);
        cow.setHealth(7);
        cow.getPersistentData().putBoolean(MobPowerUtil.PROCESSED_TAG, true);
        helper.assertTrue(helper.getLevel().addFreshEntity(cow) && cow.hurt(cow.damageSources().generic(), 1) && cow.getHealth() == 6,
                "Fixture did not land its one point of damage");
        return cow;
    }

    private static final class SupportWolf extends Wolf {
        SupportWolf(ServerLevel level) {
            super(EntityType.WOLF, level);
        }

        @Override
        protected void registerGoals() {
            // Keep the normal mob and goal selector ticks, without wandering out of the fixture.
        }
    }
}
