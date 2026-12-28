package rotp.addons.twoh;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.overwrite.IndividualTimeOverwrite;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.individualtime.IndividualTimePolicy;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.powersystem.PowerClass;

/**
 * UF4-DS-D02 (R773f4, the real client: the individual time speed could not be written in any of five cases): the page
 * quotes it through the runtime's living path, and what that path accepts is written. The quote went through the
 * living handlers' gate, which let only the first wave's operations by, so every rate of every living target, himself
 * included, ended as "no permission"; and a user who carried a protected stack, the Saint's Corpse's parts that give him
 * the wide rates, was refused himself as "special". Where D4C enforces the Saint's Corpse the author holds the spine
 * and two more parts, the tier whose x1/4 to x4 the rates here lie in.
 * On another player the write is hostile when it takes his clock below the rate he has now, and then it needs players
 * that can be harmed; raising it, or asking for the rate he has, is not (a friend slowed to x1/4 can be given x1 back).
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohIndividualTimeWritableGameTests {
    private TwohIndividualTimeWritableGameTests() {}

    @GameTest(template = "empty", batch = "twohIndividualTimeWritable")
    public static void oneselfIsQuotedAndWrittenAtEveryRateTheTierAllows(GameTestHelper helper) {
        if (!usesCoreClock(helper)) return;
        var author = author(helper);
        var definition = definition(helper);
        for (double rate : new double[] {0.625, 1.875}) {
            var quote = quoteSelf(author, rate);
            helper.assertTrue(quote.code() == Code.OK && quote.cost() > 0,
                    "D02 oneself at x" + rate + " was not offered: " + quote);
            helper.assertTrue(LivingOverwriteHandlers.valid(author, author, definition, "", rate, null),
                    "D02 the living gate refused oneself at x" + rate + ", which the individual time's policy accepts");
            helper.assertTrue(LivingOverwriteHandlers.apply(author, author, definition, "", rate, null, quote.cost()),
                    "D02 oneself was not written at x" + rate);
            var record = IndividualTimeOverwrite.state(author);
            helper.assertTrue(record != null && record.magnitude() == rate && record.author().equals(author.getUUID()),
                    "D02 the written rate is not on oneself's ledger: " + record);
            helper.assertTrue(OverwriteStates.restore(author, record.id()), "D02 oneself could not be restored");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohIndividualTimeWritable")
    public static void aMonsterAndAnotherPlayerAreQuotedAndWritten(GameTestHelper helper) {
        if (!usesCoreClock(helper)) return;
        var author = author(helper);
        var definition = definition(helper);
        var golem = helper.spawnWithNoFreeWill(EntityType.IRON_GOLEM, new BlockPos(2, 1, 2));
        TwohTestIsolation.of(helper).guard(golem);
        for (double rate : new double[] {0.25, 2.5}) {
            var quote = quoteTarget(author, golem, rate);
            helper.assertTrue(quote.code() == Code.OK && quote.cost() > 0,
                    "D02 a monster at x" + rate + " was not offered: " + quote);
            helper.assertTrue(LivingOverwriteHandlers.apply(author, golem, definition, "", rate, null, quote.cost()),
                    "D02 a monster was not written at x" + rate);
            var record = IndividualTimeOverwrite.state(golem);
            helper.assertTrue(record != null && record.magnitude() == rate && record.author().equals(author.getUUID()),
                    "D02 the written rate is not on the monster's ledger: " + record);
            helper.assertTrue(OverwriteStates.restore(golem, record.id()), "D02 the monster could not be restored");
        }
        var other = new TwohMockPlayer(helper);
        NetworkRegistry.configureMockConnection(other.connection.getConnection());
        for (double rate : new double[] {1.5, 2.5}) {
            helper.assertTrue(LivingOverwriteHandlers.valid(author, other, definition, "", rate, null),
                    "D02 the living gate refused another player at x" + rate + ", which the policy accepts");
            helper.assertTrue(LivingOverwriteHandlers.apply(author, other, definition, "", rate, null, 140),
                    "D02 another player was not written at x" + rate);
            var record = IndividualTimeOverwrite.state(other);
            helper.assertTrue(record != null && record.magnitude() == rate,
                    "D02 the written rate is not on the other player's ledger: " + record);
            helper.assertTrue(OverwriteStates.restore(other, record.id()), "D02 the other player could not be restored");
        }
        golem.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohIndividualTimeWritable")
    public static void aBodyThatCarriesAProtectedStackIsStillATarget(GameTestHelper helper) {
        if (!usesCoreClock(helper)) return;
        StandProofGameTests.withProtectedItem(item -> {
            var author = author(helper);
            var definition = definition(helper);
            author.getInventory().setItem(9, new ItemStack(item));
            var self = quoteSelf(author, 1.875);
            helper.assertTrue(self.code() == Code.OK && self.cost() > 0,
                    "D02 a user who carries a protected stack was refused himself: " + self);
            var zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
            zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(item));
            var mob = quoteTarget(author, zombie, 2.5);
            helper.assertTrue(mob.code() == Code.OK && mob.cost() > 0,
                    "D02 a mob that holds a protected stack was refused: " + mob);
            var other = new TwohMockPlayer(helper);
            other.getInventory().setItem(9, new ItemStack(item));
            helper.assertTrue(LivingOverwriteHandlers.valid(author, other, definition, "", 2.5, null),
                    "D02 another player who carries a protected stack was refused");
            zombie.discard();
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohIndividualTimeWritable")
    public static void anObjectOrAStandThatCarriesAProtectedStackIsStillRefused(GameTestHelper helper) {
        if (!usesCoreClock(helper)) return;
        StandProofGameTests.withProtectedItem(item -> {
            var author = author(helper);
            var level = helper.getLevel();
            Vec3 at = helper.absoluteVec(new Vec3(1.5, 4.5, 1.5));
            var dropped = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(item));
            dropped.setNoGravity(true);
            level.addFreshEntity(dropped);
            helper.assertValueEqual(IndividualTimeOverwrite.check(author, dropped, 2), Code.SPECIAL,
                    "D02 a dropped protected stack was offered a faster clock");
            var arrow = new Arrow(level, author, new ItemStack(item), null);
            helper.assertValueEqual(IndividualTimeOverwrite.check(author, arrow, 2), Code.SPECIAL,
                    "D02 a projectile that carries a protected stack was offered a faster clock");
            var armorStand = new ArmorStand(level, at.x + 1, at.y, at.z);
            armorStand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(item));
            helper.assertValueEqual(IndividualTimeOverwrite.check(author, armorStand, 2), Code.SPECIAL,
                    "D02 an armor stand that holds a protected stack was offered a faster clock");
            var plain = new ItemEntity(level, at.x, at.y, at.z + 1, new ItemStack(Items.STICK));
            plain.setNoGravity(true);
            level.addFreshEntity(plain);
            helper.assertValueEqual(IndividualTimeOverwrite.check(author, plain, 2), Code.OK,
                    "D02 an ordinary dropped stack was refused a faster clock");
            var stand = PowerClass.STAND.attachGet(author).getSummonedStandEntity();
            helper.assertTrue(stand != null, "D02 the fixture's Stand is not out");
            helper.assertValueEqual(IndividualTimeOverwrite.check(author, stand, 2), Code.SPECIAL,
                    "D02 a Stand was offered a faster clock");
            dropped.discard();
            plain.discard();
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohIndividualTimeWritable")
    public static void theSameRateIsRefusedAndTheWayBackToNormalIsAWrite(GameTestHelper helper) {
        if (!usesCoreClock(helper)) return;
        var author = author(helper);
        var definition = definition(helper);
        helper.assertValueEqual(quoteSelf(author, 1).code(), Code.ALREADY_EXISTS,
                "D02 x1 on oneself, whose clock nobody wrote, was not the same rate");
        helper.assertTrue(LivingOverwriteHandlers.apply(author, author, definition, "", 1.875, null, 140),
                "D02 oneself was not written at x1.875");
        helper.assertValueEqual(quoteSelf(author, 1.875).code(), Code.ALREADY_EXISTS,
                "D02 asking again for the rate oneself has was not the same rate");
        var back = quoteSelf(author, 1);
        helper.assertTrue(back.code() == Code.OK && back.cost() == 0,
                "D02 the way back to x1 was not offered for nothing: " + back);
        helper.assertTrue(LivingOverwriteHandlers.apply(author, author, definition, "", 1, null, 0),
                "D02 the way back to x1 was not written");
        var record = IndividualTimeOverwrite.state(author);
        helper.assertTrue(record != null && record.magnitude() == 1D && OverwriteStates.restore(author, record.id()),
                "D02 x1 did not replace x1.875 on oneself's ledger: " + record);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohIndividualTimeWritable")
    public static void theWayUpOnAPlayerIsNotHostileWherePlayersCannotBeHarmed(GameTestHelper helper) {
        if (!usesCoreClock(helper)) return;
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        boolean hostile = TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.get();
        try {
            TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(true);
            server.setPvpAllowed(true);
            var author = author(helper);
            var definition = definition(helper);
            var friend = friend(helper);
            helper.assertTrue(LivingOverwriteHandlers.apply(author, friend, definition, "", 0.25, null, 140),
                    "D02_PREMISE: a player was not slowed to x1/4 where players can be harmed");
            server.setPvpAllowed(false);
            for (double rate : new double[] {0.5, 1, 2}) {
                helper.assertValueEqual(IndividualTimeOverwrite.check(author, friend, rate), Code.OK,
                        "D02 a player held at x1/4 was refused x" + rate + " where players cannot be harmed");
                helper.assertTrue(LivingOverwriteHandlers.beneficial(author, friend, definition, "", rate),
                        "D02 x" + rate + " on a player held at x1/4 was told as a harm");
                helper.assertTrue(LivingOverwriteHandlers.valid(author, friend, definition, "", rate, null),
                        "D02 the living gate refused x" + rate + " on a player held at x1/4 where players cannot be harmed");
                helper.assertValueEqual(factsCheck(author, friend, definition, rate), Code.OK,
                        "D02 the facts of the page refused x" + rate + " on a player held at x1/4 where players cannot be harmed");
            }
            var record = IndividualTimeOverwrite.state(friend);
            helper.assertTrue(record != null && OverwriteStates.restore(friend, record.id()), "D02 the player could not be restored");
        } finally {
            TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(hostile);
            server.setPvpAllowed(pvp);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohIndividualTimeWritable")
    public static void theWayDownOnAPlayerIsHostileAndNeedsPlayersThatCanBeHarmed(GameTestHelper helper) {
        if (!usesCoreClock(helper)) return;
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        boolean hostile = TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.get();
        try {
            TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(true);
            server.setPvpAllowed(true);
            var author = author(helper);
            var definition = definition(helper);
            var friend = friend(helper);
            server.setPvpAllowed(false);
            helper.assertValueEqual(IndividualTimeOverwrite.check(author, friend, 0.5), Code.PVP_OFF,
                    "D02 a player whose clock nobody wrote was offered x1/2 where players cannot be harmed");
            helper.assertTrue(!LivingOverwriteHandlers.beneficial(author, friend, definition, "", 0.5),
                    "D02 x1/2 on a player whose clock nobody wrote was not told as a harm");
            server.setPvpAllowed(true);
            helper.assertValueEqual(IndividualTimeOverwrite.check(author, friend, 0.5), Code.OK,
                    "D02 a player whose clock nobody wrote was refused x1/2 where players can be harmed");
            helper.assertTrue(LivingOverwriteHandlers.apply(author, friend, definition, "", 2, null, 140),
                    "D02_PREMISE: a player was not sped up to x2");
            for (double rate : new double[] {1, 0.5}) {
                server.setPvpAllowed(true);
                helper.assertValueEqual(IndividualTimeOverwrite.check(author, friend, rate), Code.OK,
                        "D02 a player held at x2 was refused x" + rate + " where players can be harmed");
                helper.assertTrue(!LivingOverwriteHandlers.beneficial(author, friend, definition, "", rate),
                        "D02 x" + rate + " on a player held at x2 was not told as a harm");
                helper.assertTrue(LivingOverwriteHandlers.valid(author, friend, definition, "", rate, null),
                        "D02 the living gate refused x" + rate + " on a player held at x2 where players can be harmed");
                helper.assertValueEqual(factsCheck(author, friend, definition, rate), Code.OK,
                        "D02 the facts of the page refused x" + rate + " on a player held at x2 where players can be harmed");
                server.setPvpAllowed(false);
                helper.assertValueEqual(IndividualTimeOverwrite.check(author, friend, rate), Code.PVP_OFF,
                        "D02 a player held at x2 was offered x" + rate + " where players cannot be harmed");
                helper.assertTrue(!LivingOverwriteHandlers.valid(author, friend, definition, "", rate, null),
                        "D02 the living gate let x" + rate + " on a player held at x2 by where players cannot be harmed");
                helper.assertValueEqual(factsCheck(author, friend, definition, rate), Code.PVP_OFF,
                        "D02 the facts of the page offered x" + rate + " on a player held at x2 where players cannot be harmed");
            }
            var record = IndividualTimeOverwrite.state(friend);
            helper.assertTrue(record != null && OverwriteStates.restore(friend, record.id()), "D02 the player could not be restored");
        } finally {
            TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(hostile);
            server.setPvpAllowed(pvp);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohIndividualTimeWritable")
    public static void theRateAPlayerHasIsTheSameRateWherePlayersCannotBeHarmed(GameTestHelper helper) {
        if (!usesCoreClock(helper)) return;
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        boolean hostile = TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.get();
        try {
            TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(true);
            server.setPvpAllowed(true);
            var author = author(helper);
            var definition = definition(helper);
            var friend = friend(helper);
            server.setPvpAllowed(false);
            helper.assertValueEqual(IndividualTimeOverwrite.check(author, friend, 1), Code.ALREADY_EXISTS,
                    "D02 x1 on a player whose clock nobody wrote was not the same rate where players cannot be harmed");
            server.setPvpAllowed(true);
            helper.assertTrue(LivingOverwriteHandlers.apply(author, friend, definition, "", 2, null, 140),
                    "D02_PREMISE: a player was not sped up to x2");
            server.setPvpAllowed(false);
            helper.assertValueEqual(IndividualTimeOverwrite.check(author, friend, 2), Code.ALREADY_EXISTS,
                    "D02 x2 on a player held at x2 was not the same rate where players cannot be harmed");
            server.setPvpAllowed(true);
            helper.assertValueEqual(IndividualTimeOverwrite.check(author, friend, 2), Code.ALREADY_EXISTS,
                    "D02 x2 on a player held at x2 was not the same rate where players can be harmed");
            var record = IndividualTimeOverwrite.state(friend);
            helper.assertTrue(record != null && OverwriteStates.restore(friend, record.id()), "D02 the player could not be restored");
        } finally {
            TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(hostile);
            server.setPvpAllowed(pvp);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohIndividualTimeWritable")
    public static void thePageIsQuotedTheSameWayWherePlayersCannotBeHarmed(GameTestHelper helper) {
        if (!usesCoreClock(helper)) return;
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        boolean hostile = TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.get();
        try {
            TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(true);
            server.setPvpAllowed(true);
            var author = author(helper);
            var definition = definition(helper);
            var friend = friend(helper);
            helper.getLevel().addNewPlayer(friend);
            helper.assertTrue(LivingOverwriteHandlers.apply(author, friend, definition, "", 0.25, null, 140),
                    "D02_PREMISE: a player was not slowed to x1/4 where players can be harmed");
            server.setPvpAllowed(false);
            for (double rate : new double[] {0.5, 1}) {
                var quote = quotePlayer(author, friend, rate);
                helper.assertTrue(quote.code() == Code.OK,
                        "D02 the page was refused x" + rate + " on a player held at x1/4 where players cannot be harmed: " + quote);
            }
            helper.assertValueEqual(quotePlayer(author, friend, 0.25).code(), Code.ALREADY_EXISTS,
                    "D02 the rate a player has was not the same rate on the page where players cannot be harmed");
            var slowed = IndividualTimeOverwrite.state(friend);
            helper.assertTrue(slowed != null && OverwriteStates.restore(friend, slowed.id()), "D02 the player could not be restored");
            server.setPvpAllowed(true);
            helper.assertTrue(LivingOverwriteHandlers.apply(author, friend, definition, "", 2, null, 140),
                    "D02_PREMISE: a player was not sped up to x2");
            server.setPvpAllowed(false);
            for (double rate : new double[] {1, 0.5}) {
                helper.assertValueEqual(quotePlayer(author, friend, rate).code(), Code.PVP_OFF,
                        "D02 the page was offered x" + rate + " on a player held at x2 where players cannot be harmed");
            }
            var quote = quotePlayer(author, friend, 2.5);
            helper.assertTrue(quote.code() == Code.OK && quote.cost() > 0,
                    "D02 the page was refused x2.5 on a player held at x2 where players cannot be harmed: " + quote);
            var sped = IndividualTimeOverwrite.state(friend);
            helper.assertTrue(sped != null && OverwriteStates.restore(friend, sped.id()), "D02 the player could not be restored");
        } finally {
            TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(hostile);
            server.setPvpAllowed(pvp);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohIndividualTimeWritable")
    public static void aPriceOnAnotherPlayerIsOfTheClassTheGateReadsForTheWayUpAndTheWayDown(GameTestHelper helper) {
        if (!usesCoreClock(helper)) return;
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        boolean hostile = TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.get();
        try {
            TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(true);
            server.setPvpAllowed(true);
            var author = author(helper);
            var definition = definition(helper);
            var friend = friend(helper);
            helper.getLevel().addNewPlayer(friend);
            helper.assertTrue(LivingOverwriteHandlers.apply(author, friend, definition, "", 0.25, null, 140),
                    "D02_PREMISE: a player was not slowed to x1/4");
            pricedAs(helper, author, friend, definition, 0.5, true, "x1/2 on a player held at x1/4, a way up that stays below x1");
            pricedAs(helper, author, friend, definition, 1.5, true, "x1.5 on a player held at x1/4");
            restore(helper, friend);
            helper.assertTrue(LivingOverwriteHandlers.apply(author, friend, definition, "", 2.5, null, 140),
                    "D02_PREMISE: a player was not sped up to x2.5");
            pricedAs(helper, author, friend, definition, 2, false, "x2 on a player held at x2.5, a way down that stays above x1");
            pricedAs(helper, author, friend, definition, 1.5, false, "x1.5 on a player held at x2.5");
            pricedAs(helper, author, friend, definition, 0.5, false, "x1/2 on a player held at x2.5");
            restore(helper, friend);
            helper.assertTrue(LivingOverwriteHandlers.apply(author, friend, definition, "", 1.5, null, 140),
                    "D02_PREMISE: a player was not sped up to x1.5");
            pricedAs(helper, author, friend, definition, 2, true, "x2 on a player held at x1.5");
            pricedAs(helper, author, friend, definition, 2.5, true, "x2.5 on a player held at x1.5");
            pricedAs(helper, author, friend, definition, 0.5, false, "x1/2 on a player held at x1.5");
            restore(helper, friend);
            pricedAs(helper, author, friend, definition, 0.5, false, "x1/2 on a player whose clock nobody wrote");
            pricedAs(helper, author, friend, definition, 2, true, "x2 on a player whose clock nobody wrote");
        } finally {
            TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(hostile);
            server.setPvpAllowed(pvp);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohIndividualTimeWritable")
    public static void oneselfAndAMonsterAreOfTheSameClassByTheSameRule(GameTestHelper helper) {
        if (!usesCoreClock(helper)) return;
        var author = author(helper);
        var definition = definition(helper);
        helper.assertTrue(LivingOverwriteHandlers.apply(author, author, definition, "", 1.875, null, 140),
                "D02_PREMISE: oneself was not sped up to x1.875");
        pricedAs(helper, author, author, definition, 1.25, false, "x1.25 on oneself held at x1.875", quoteSelf(author, 1.25));
        pricedAs(helper, author, author, definition, 0.625, false, "x5/8 on oneself held at x1.875", quoteSelf(author, 0.625));
        restore(helper, author);
        helper.assertTrue(LivingOverwriteHandlers.apply(author, author, definition, "", 1.25, null, 140),
                "D02_PREMISE: oneself was not sped up to x1.25");
        pricedAs(helper, author, author, definition, 1.875, true, "x1.875 on oneself held at x1.25", quoteSelf(author, 1.875));
        restore(helper, author);
        pricedAs(helper, author, author, definition, 0.625, false, "x5/8 on oneself, whose clock nobody wrote", quoteSelf(author, 0.625));
        var zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        helper.assertTrue(LivingOverwriteHandlers.apply(author, zombie, definition, "", 2.5, null, 140),
                "D02_PREMISE: a monster was not sped up to x2.5");
        pricedAs(helper, author, zombie, definition, 2, false, "x2 on a monster held at x2.5");
        restore(helper, zombie);
        helper.assertTrue(LivingOverwriteHandlers.apply(author, zombie, definition, "", 0.25, null, 140),
                "D02_PREMISE: a monster was not slowed to x1/4");
        pricedAs(helper, author, zombie, definition, 0.5, true, "x1/2 on a monster held at x1/4");
        restore(helper, zombie);
        zombie.discard();
        helper.succeed();
    }

    private static boolean usesCoreClock(GameTestHelper helper) {
        if (IndividualTimeOverwrite.available()) return true;
        helper.assertTrue(!Boolean.getBoolean("rotp.twoh.gametest.requirePersonalClock"),
                "The core personal clock is required for this test");
        helper.succeed();
        return false;
    }

    private static OverwriteOperationDefinition definition(GameTestHelper helper) {
        var definition = OverwriteDefinitions.current().operation(IndividualTimePolicy.ID);
        helper.assertTrue(definition != null, "D02 the catalogue holds no individual time");
        return definition;
    }

    private static TwohMockPlayer author(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        power.setStand(type);
        helper.assertTrue(type.summon(player, power), "Could not summon TWOH");
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        if (TwohCorpseLimits.restrictionsEnabled()) {
            TwohMaterialAreaRuntimeGameTests.giveSpineAndThree(player);
        }
        return player;
    }

    private static TwohMockPlayer friend(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        return player;
    }

    /** What the page's facts of the target say of the order, with the runtime's own reading of whether it is a harm. */
    private static Code factsCheck(ServerPlayer author, LivingEntity target, OverwriteOperationDefinition definition, double rate) {
        return OverwriteAvailability.check(definition, TwohOverwriteView.facts(author, TargetKind.CROSSHAIR, target).availability(),
                TwohOverwriteView.rules(), rate, "", "", LivingOverwriteHandlers.beneficial(author, target, definition, "", rate));
    }

    private static void restore(GameTestHelper helper, LivingEntity target) {
        var record = IndividualTimeOverwrite.state(target);
        helper.assertTrue(record != null && OverwriteStates.restore(target, record.id()), "D02 the target could not be restored");
    }

    private static void pricedAs(GameTestHelper helper, ServerPlayer author, LivingEntity target,
            OverwriteOperationDefinition definition, double rate, boolean beneficial, String what) {
        pricedAs(helper, author, target, definition, rate, beneficial, what, quoteTarget(author, target, rate));
    }

    /** The quote's price is the price of the class the gate reads the order in (what the same order costs in each is told apart first). */
    private static void pricedAs(GameTestHelper helper, ServerPlayer author, LivingEntity target,
            OverwriteOperationDefinition definition, double rate, boolean beneficial, String what, TwohOverwriteRuntime.Check quote) {
        var formula = TwohOverwriteView.cost();
        var kind = TwohOverwriteView.livingKind(author, target);
        double base = definition.optionBaseCost("")
                * OverwriteCost.timeFactor(IndividualTimeOverwrite.durationTicks(author, target, rate), target != author);
        long asBenefit = IndividualTimePolicy.price(formula, base, rate, formula.livingFactor(kind, target.getMaxHealth(), true), 1.0,
                TwohOverwriteView.multiplier());
        long asHarm = IndividualTimePolicy.price(formula, base, rate, formula.livingFactor(kind, target.getMaxHealth(), false), 1.0,
                TwohOverwriteView.multiplier());
        helper.assertTrue(target == author ? asBenefit == asHarm : asBenefit != asHarm,
                "D02_PREMISE: " + what + " costs " + asBenefit + " as a benefit and " + asHarm + " as a harm");
        helper.assertTrue(quote.code() == Code.OK, "D02 " + what + " was refused: " + quote);
        helper.assertTrue(LivingOverwriteHandlers.beneficial(author, target, definition, "", rate) == beneficial,
                "D02 the gate did not read " + what + " as " + (beneficial ? "a benefit" : "a harm"));
        helper.assertTrue(quote.cost() == (beneficial ? asBenefit : asHarm),
                "D02 " + what + " was priced " + quote.cost() + ", not as the " + (beneficial ? "benefit " + asBenefit : "harm " + asHarm)
                        + " the gate reads it as");
    }

    private static TwohOverwriteRuntime.Check quotePlayer(ServerPlayer author, LivingEntity target, double rate) {
        return quoteTarget(author, target, rate);
    }

    private static TwohOverwriteRuntime.Check quoteSelf(ServerPlayer author, double rate) {
        return TwohOverwriteChecks.check(author, new TwohOverwriteRuntime.Bound(TargetKind.SELF, null, false),
                new TwohOverwriteOrder(IndividualTimePolicy.ID, TargetMode.SELF, rate, "", "", false, null));
    }

    private static TwohOverwriteRuntime.Check quoteTarget(ServerPlayer author, LivingEntity target, double rate) {
        return TwohOverwriteChecks.check(author, new TwohOverwriteRuntime.Bound(TargetKind.CROSSHAIR, target.getUUID(), false),
                new TwohOverwriteOrder(IndividualTimePolicy.ID, TargetMode.CROSSHAIR, rate, "", "", false, null));
    }
}
