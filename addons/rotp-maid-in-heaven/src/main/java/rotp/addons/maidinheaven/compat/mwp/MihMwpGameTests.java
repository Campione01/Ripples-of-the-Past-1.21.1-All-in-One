package rotp.addons.maidinheaven.compat.mwp;

import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.MAID_AT;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.OWNER_AT;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.STAR_PLATINUM;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.THE_WORLD;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.WHITESNAKE;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.clearStand;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.disconnect;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.give;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.maid;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.maidType;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.recorder;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.stand;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.compat.tlm.MihTask;
import rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.Recorder;
import rotp.addons.maidinheaven.config.MihConfig;
import rotp.addons.maidinheaven.ops.MihMaids;
import rotp.addons.stand_bearing_creatures.api.MobStandRollAdjusters;
import rotp.addons.stand_bearing_creatures.api.MobStandRollQuery;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;
import rotp.addons.stand_bearing_creatures.mechanics.virus.GenericMobStandGiver;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.api.stand.StandVirusMobGiverContext;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Revision 3 through Stand-bearing Creatures' mob Stand roll: a maid whose online owner holds The World (the core's or
 * Diego's) at the roll awakens as Whitesnake by every route, with MiH's own chance; nothing else changes. One batch:
 * the chance and the adjusters are the server's, read by every roll beside them. The test server holds Stand-bearing
 * Creatures and Diego's The World.
 */
@GameTestHolder(MaidInHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MihMwpGameTests {
    private static final String TEMPLATES = MaidInHeavenAddon.MOD_ID;
    private static final String BATCH = "mih_mwp_roll";
    private static final ResourceLocation DIEGOS_THE_WORLD =
            ResourceLocation.fromNamespaceAndPath("rotp_theworld", "the_world");
    // after MiH's adjuster in mwp's owner order (ResourceLocation compares paths first)
    private static final ResourceLocation AFTER_MIH = MaidInHeavenAddon.id("zz_test_after_mih");
    private static final TransitionContext SETUP = new TransitionContext(MaidInHeavenAddon.id("test_setup"), null);
    private static final Vec3 NEAR_HER = new Vec3(0.5D, 2.0D, 1.5D);
    // a Stand no test player ever holds: an offline holder keeps a Stand from every mob (uniqueness rule 1)
    private static final ResourceLocation CRAZY_DIAMOND =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "crazy_diamond");

    private MihMwpGameTests() {}

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = BATCH, timeoutTicks = 40)
    public static void aTheWorldOwnersMaidAwakensAsWhitesnakeByEveryRouteForBothTheWorlds(GameTestHelper helper) {
        helper.assertTrue(ModList.get().isLoaded("rotp_mwp") && ModList.get().isLoaded("rotp_theworld"),
                "Fixture: the test server needs Stand-bearing Creatures and Diego's The World");
        helper.assertTrue(MihConfig.THE_WORLD_STANDS.getDefault().containsAll(
                        List.of(THE_WORLD.toString(), DIEGOS_THE_WORLD.toString())),
                "theWorldStands does not name both The Worlds by default: " + MihConfig.THE_WORLD_STANDS.getDefault());
        Recorder owner = recorder(helper, "mih-mwp-routes-owner", OWNER_AT);
        double chanceBefore = MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.get();
        List<? extends String> standsBefore = MihConfig.THE_WORLD_STANDS.get();
        List<Entity> spawned = new ArrayList<>();
        try {
            MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.set(1.0D);
            MihConfig.THE_WORLD_STANDS.set(MihConfig.THE_WORLD_STANDS.getDefault());
            for (ResourceLocation theWorld : List.of(THE_WORLD, DIEGOS_THE_WORLD)) {
                clearStand(owner);
                give(owner, theWorld);
                for (MobStandSource source : MobStandSource.values()) {
                    EntityMaid maid = maid(helper, owner, MAID_AT, true);
                    spawned.add(maid);
                    StandType rolled = MobPowerUtil.randomStand(maid, source);
                    helper.assertTrue(rolled != null && WHITESNAKE.equals(rolled.getId()),
                            theWorld + " owner, " + source + ": she rolled " + idOf(rolled));
                }
                // the Arrow's route in Stand-bearing Creatures, without its survival roll
                EntityMaid shot = maid(helper, owner, MAID_AT, true);
                spawned.add(shot);
                boolean given = new GenericMobStandGiver().giveStand(new StandVirusMobGiverContext(
                        MaidInHeavenAddon.id("test_arrow"), shot, ItemStack.EMPTY, owner, 0, 0.0F));
                helper.assertTrue(given && WHITESNAKE.equals(MihMaids.standIdOf(shot)),
                        theWorld + " owner: the Arrow gave her " + MihMaids.standIdOf(shot));
            }
            helper.succeed();
        }
        finally {
            MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.set(chanceBefore);
            MihConfig.THE_WORLD_STANDS.set(standsBefore);
            spawned.forEach(Entity::discard);
            disconnect(owner);
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = BATCH, timeoutTicks = 40)
    public static void anOwnerlessMaidAwakensEvenWithEveryMobStandUnticked(GameTestHelper helper) {
        List<? extends String> allowedBefore = MobPowerConfig.ALLOWED_STANDS_FOR_MOBS.get();
        EntityMaid maid = helper.spawn(maidType(), MAID_AT);
        Wolf wolf = helper.spawn(EntityType.WOLF, new Vec3(2.5D, 2.0D, 0.5D));
        try {
            clearStand(maid);
            helper.assertTrue(maid.getOwnerUUID() == null && !MihTask.isMihJob(maid),
                    "Fixture: the maid must have neither an owner nor the Maid in Heaven job");
            MobPowerConfig.ALLOWED_STANDS_FOR_MOBS.set(List.of());
            helper.assertTrue(MobPowerUtil.randomStandPool(wolf, MobStandSource.ARROW).isEmpty(),
                    "A wolf could still roll a Stand with every mob Stand unticked");
            List<StandType> pool = MobPowerUtil.randomStandPool(maid, MobStandSource.ARROW);
            helper.assertTrue(!pool.isEmpty(), "Unticking every mob Stand emptied the maid's Arrow pool");
            maid.getRandom().setSeed(12L);
            boolean given = new GenericMobStandGiver().giveStand(new StandVirusMobGiverContext(
                    MaidInHeavenAddon.id("test_arrow"), maid, ItemStack.EMPTY, null, 0, 0.0F));
            ResourceLocation actual = MihMaids.standIdOf(maid);
            helper.assertTrue(given && pool.stream().anyMatch(stand -> stand.getId().equals(actual)),
                    "With every mob Stand unticked the Arrow gave the ownerless maid " + actual);
            helper.succeed();
        }
        finally {
            MobPowerConfig.ALLOWED_STANDS_FOR_MOBS.set(allowedBefore);
            wolf.discard();
            maid.discard();
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = BATCH, timeoutTicks = 40)
    public static void herChanceIsMihsOwnSettingFromNeverToAlways(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-mwp-chance-owner", OWNER_AT);
        double chanceBefore = MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.get();
        try {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            give(owner, THE_WORLD);
            // The mob pool discards Star Platinum before asking any adjuster.
            StandType rolled = stand(CRAZY_DIAMOND);
            MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.set(0.0D);
            for (int i = 0; i < 16; i++) {
                for (MobStandSource source : MobStandSource.values()) {
                    StandType got = MobStandRollAdjusters.adjust(maid, rolled, source);
                    helper.assertTrue(got == rolled, "At 0 her " + source + " roll became " + idOf(got));
                }
            }
            MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.set(1.0D);
            for (int i = 0; i < 16; i++) {
                for (MobStandSource source : MobStandSource.values()) {
                    StandType got = MobStandRollAdjusters.adjust(maid, rolled, source);
                    helper.assertTrue(got != null && WHITESNAKE.equals(got.getId()),
                            "At 1 her " + source + " roll stayed " + idOf(got));
                }
            }
            // in between, her roll's own random decides: under the chance Whitesnake, over it the roll
            long seed = 1L;
            while (draw(seed) < 0.05D || draw(seed) > 0.95D) {
                seed++;
            }
            MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.set(draw(seed) + 0.01D);
            StandType under = MihMwpCompat.adjust(
                    new MobStandRollQuery(maid, rolled, MobStandSource.ARROW, RandomSource.create(seed)));
            MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.set(draw(seed) - 0.01D);
            StandType over = MihMwpCompat.adjust(
                    new MobStandRollQuery(maid, rolled, MobStandSource.ARROW, RandomSource.create(seed)));
            helper.assertTrue(under != null && WHITESNAKE.equals(under.getId()) && over == null,
                    "A draw of " + draw(seed) + " gave " + idOf(under) + " under the chance and " + idOf(over)
                            + " over it");
            helper.succeed();
        }
        finally {
            MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.set(chanceBefore);
            disconnect(owner);
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = BATCH, timeoutTicks = 40)
    public static void onlyHerOnlineOwnersCurrentStandAtTheRollCounts(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-mwp-current-owner", OWNER_AT);
        // nearer to her than her owner
        Recorder stranger = recorder(helper, "mih-mwp-current-stranger", NEAR_HER);
        double chanceBefore = MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.get();
        try {
            MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.set(1.0D);
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            String[] seen = new String[5];
            StandPower his = give(owner, THE_WORLD);
            seen[0] = roll(maid);
            // as after an extraction: his The World on a disc, no Stand on him
            helper.assertTrue(StandPowerTransitions.extract(his, THE_WORLD, SETUP).applied(),
                    "Fixture: his The World did not come out");
            seen[1] = roll(maid);
            give(owner, STAR_PLATINUM);
            seen[2] = roll(maid);
            clearStand(owner);
            give(stranger, THE_WORLD);
            helper.assertTrue(THE_WORLD.equals(MihMaids.standIdOf(stranger)), "Fixture: the stranger has no The World");
            maid.setOwnerUUID(UUID.randomUUID());
            seen[3] = roll(maid);
            clearStand(stranger);
            maid.setOwnerUUID(owner.getUUID());
            give(owner, THE_WORLD);
            seen[4] = roll(maid);
            String whitesnake = WHITESNAKE.toString();
            String original = CRAZY_DIAMOND.toString();
            helper.assertTrue(seen[0].equals(whitesnake), "With his The World she rolled " + seen[0]);
            helper.assertTrue(seen[1].equals(original), "With his The World on a disc she rolled " + seen[1]);
            helper.assertTrue(seen[2].equals(original), "With his Star Platinum she rolled " + seen[2]);
            helper.assertTrue(seen[3].equals(original),
                    "Her owner offline, a stranger's The World gave her " + seen[3]);
            helper.assertTrue(seen[4].equals(whitesnake), "With The World again she rolled " + seen[4]);
            helper.succeed();
        }
        finally {
            MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.set(chanceBefore);
            disconnect(stranger);
            disconnect(owner);
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = BATCH, timeoutTicks = 40)
    public static void otherMobsAMaidWithAStandAndLaterAdjustersAreLeftAlone(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-mwp-others-owner", OWNER_AT);
        Recorder other = recorder(helper, "mih-mwp-others-other", new Vec3(1.5D, 2.0D, 2.5D));
        double chanceBefore = MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.get();
        StandType crazyDiamond = stand(CRAZY_DIAMOND);
        StandType starPlatinum = stand(STAR_PLATINUM);
        List<Entity> spawned = new ArrayList<>();
        MobStandRollAdjusters.register(AFTER_MIH, query -> crazyDiamond);
        try {
            MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.set(1.0D);
            give(owner, THE_WORLD);
            give(other, STAR_PLATINUM);
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            Wolf wolf = helper.spawn(EntityType.WOLF, new Vec3(2.5D, 2.0D, 0.5D));
            wolf.setNoAi(true);
            wolf.setTame(true, false);
            wolf.setOwnerUUID(owner.getUUID());
            EntityMaid othersMaid = maid(helper, other, new Vec3(1.5D, 2.0D, 0.5D), true);
            EntityMaid holding = maid(helper, owner, new Vec3(3.5D, 2.0D, 0.5D), true);
            spawned.addAll(List.of(maid, wolf, othersMaid, holding));
            helper.assertTrue(idOf(MobStandRollAdjusters.adjust(maid, starPlatinum, MobStandSource.ARROW))
                    .equals(WHITESNAKE.toString()), "MiH's answer did not come first for her");
            helper.assertTrue(MobStandRollAdjusters.adjust(wolf, starPlatinum, MobStandSource.ARROW) == crazyDiamond,
                    "A wolf of a The World owner was not left to the adjuster after MiH's");
            helper.assertTrue(MobStandRollAdjusters.adjust(othersMaid, starPlatinum, MobStandSource.ARROW)
                    == crazyDiamond, "A maid of a Star Platinum owner was not left to the adjuster after MiH's");
            give(holding, STAR_PLATINUM);
            boolean given = new GenericMobStandGiver().giveStand(new StandVirusMobGiverContext(
                    MaidInHeavenAddon.id("test_arrow"), holding, ItemStack.EMPTY, owner, 0, 0.0F));
            helper.assertTrue(!given && STAR_PLATINUM.equals(MihMaids.standIdOf(holding)),
                    "An Arrow changed the Stand of a maid who had one: " + MihMaids.standIdOf(holding));
            helper.succeed();
        }
        finally {
            MobStandRollAdjusters.unregister(AFTER_MIH);
            MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.set(chanceBefore);
            spawned.forEach(Entity::discard);
            disconnect(other);
            disconnect(owner);
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = BATCH, timeoutTicks = 40)
    public static void withoutMihsAdjusterTheRollIsLeftAlone(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-mwp-absent-owner", OWNER_AT);
        double chanceBefore = MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.get();
        StandType rolled = stand(CRAZY_DIAMOND);
        boolean removed = MobStandRollAdjusters.unregister(MihMwpCompat.ADJUSTER);
        try {
            MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.set(1.0D);
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            give(owner, THE_WORLD);
            helper.assertTrue(removed, "MiH's adjuster was not registered with rotp_mwp loaded");
            for (MobStandSource source : MobStandSource.values()) {
                StandType got = MobStandRollAdjusters.adjust(maid, rolled, source);
                helper.assertTrue(got == rolled, "Without MiH her " + source + " roll became " + idOf(got));
            }
            MihMwpCompat.register();
            helper.assertTrue(idOf(MobStandRollAdjusters.adjust(maid, rolled, MobStandSource.ARROW))
                    .equals(WHITESNAKE.toString()), "Control: with MiH again she did not roll Whitesnake");
            helper.succeed();
        }
        finally {
            MihMwpCompat.register();
            MihConfig.THE_WORLD_AWAKENS_WHITESNAKE.set(chanceBefore);
            disconnect(owner);
        }
    }

    private static String roll(LivingEntity maid) {
        return idOf(MobStandRollAdjusters.adjust(maid, stand(CRAZY_DIAMOND), MobStandSource.ARROW));
    }

    private static double draw(long seed) {
        return RandomSource.create(seed).nextDouble();
    }

    private static String idOf(StandType stand) {
        return stand != null ? stand.getId().toString() : "nothing";
    }
}
