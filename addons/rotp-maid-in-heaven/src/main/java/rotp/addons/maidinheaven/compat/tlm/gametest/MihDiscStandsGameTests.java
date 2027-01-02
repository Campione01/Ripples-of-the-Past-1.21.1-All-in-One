package rotp.addons.maidinheaven.compat.tlm.gametest;

import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.AFTER_SHOW;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.MAGICIANS_RED;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.MAID_AT;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.OWNER_AT;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.STAR_PLATINUM;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.WHITESNAKE;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.checkFrom;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.clearStand;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.disconnect;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.give;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.maid;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.maidType;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.recorder;
import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.stand;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.compat.tlm.MihBackpackMenu;
import rotp.addons.maidinheaven.compat.tlm.MihPanelMenu;
import rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.Recorder;
import rotp.addons.maidinheaven.config.MihConfig;
import rotp.addons.maidinheaven.ops.MihDiscStands;
import rotp.addons.maidinheaven.ops.MihMaids;
import rotp.addons.maidinheaven.ops.MihOperations;
import rotp.addons.whitesnake.WhitesnakeAddon;
import rotp.addons.whitesnake.api.WhitesnakeDiscShows;
import rotp.addons.whitesnake.disc.StandDiscAuthorityData;
import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.api.stand.StandProgression;
import rotp.core.api.stand.StandSlots;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Phase 2: her disc Stands. She uses copies of the first usable discs of her backpack, up to the cap less her own
 * Stand, in extra Stand slots; her Whitesnake takes them up with its show when her owner closes the disc page or her
 * panel, and when she joins the level; opening the disc page ends her use at once. Her growth with each is hers, seeded
 * and raised from her online owner's, never lowered. Tests that change a setting run in their own batch: the settings
 * are the server's, read by every test running beside them.
 */
@GameTestHolder(MaidInHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MihDiscStandsGameTests {
    private static final String TEMPLATES = MaidInHeavenAddon.MOD_ID;
    private static final ResourceLocation SILVER_CHARIOT =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "silver_chariot");
    private static final ResourceLocation HIEROPHANT_GREEN =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "hierophant_green");
    private static final ResourceLocation CRAZY_DIAMOND =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "crazy_diamond");
    private static final ResourceLocation CHEAP_TRICK =
            ResourceLocation.fromNamespaceAndPath("cheaptrickaddon", "cheap_trick");
    private static final ResourceLocation SURVIVOR = ResourceLocation.fromNamespaceAndPath("survivor", "survivor");
    private static final ResourceLocation SUGAR_MOUNTAIN =
            ResourceLocation.fromNamespaceAndPath("rotp_sugarmountain", "sugar_mountain");
    private static final TransitionContext SETUP = new TransitionContext(MaidInHeavenAddon.id("test_setup"), null);
    private static final float GAP = 1.5F;
    private static final double EPSILON = 1.0E-3D;

    private MihDiscStandsGameTests() {}

    // ---- taking them up ----

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 200)
    public static void herFrontDiscsBecomeHerStandsWhenTheDiscPageCloses(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-front-owner", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        discs(maid, STAR_PLATINUM, MAGICIANS_RED, SILVER_CHARIOT);
        cyclePage(owner, maid, 21);
        String[] duringShow = {"not looked at"};
        helper.startSequence().thenIdle(15).thenExecute(() -> {
            StandEntity stand = StandPower.get(maid).getSummonedStandEntity();
            duringShow[0] = "show " + (stand != null && WhitesnakeDiscShows.isPlaying(stand)) + ", " + describe(maid);
        });
        checkFrom(helper, AFTER_SHOW, () -> {
            helper.assertTrue(duringShow[0].equals("show true, slots=0 held=[]"),
                    "Her Whitesnake did not take them up with its show, or they came before its perform: "
                            + duringShow[0]);
            helper.assertTrue(describe(maid).equals(held(2, STAR_PLATINUM, MAGICIANS_RED)),
                    "Under the cap of 3 she holds " + describe(maid));
            helper.assertTrue(DiscBackpack.size(maid) == 3, "Her discs left the backpack: " + DiscBackpack.size(maid));
            helper.assertTrue(!StandPower.get(maid).isSummoned() && !anySlotSummoned(maid),
                    "A Stand stayed out after the take-up");
        }, () -> disconnect(owner));
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 100)
    public static void prioritizingAFilteredDiscChangesItsPreviewAndTakeUp(GameTestHelper helper)
            throws ReflectiveOperationException {
        Recorder owner = recorder(helper, "mih-priority", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        discs(maid, STAR_PLATINUM, STAR_PLATINUM, MAGICIANS_RED, SILVER_CHARIOT);
        DiscBackpack.Entry selected = DiscBackpack.get(maid, 3).orElseThrow();
        MihBackpackMenu page = new MihBackpackMenu(21, owner.getInventory(), maid.getId());
        page.setFilter(Set.of(SILVER_CHARIOT));
        var canPrioritize = MihBackpackMenu.class.getMethod("rowCanPrioritize", int.class);
        helper.assertTrue((boolean) canPrioritize.invoke(page, 0) && !(boolean) canPrioritize.invoke(page, 1),
                "Priority availability did not follow the filtered row");
        // The button id for moving the first visible row to the front.
        page.clickMenuButton(owner, 300);
        DiscBackpack.Entry front = DiscBackpack.get(maid, 0).orElseThrow();
        helper.assertTrue(front.id().equals(selected.id()) && front.time() == selected.time()
                        && ItemStack.matches(front.disc(), selected.disc()),
                "Prioritizing a filtered row did not move its original disc to the front");
        var preview = MihBackpackMenu.class.getMethod("rowWillEquip", int.class);
        helper.assertTrue((boolean) preview.invoke(page, 0) && !(boolean) canPrioritize.invoke(page, 0),
                "The prioritized row did not preview its take-up or still offered Move to front");
        page.setFilter(null);
        helper.assertTrue((boolean) preview.invoke(page, 1) && !(boolean) preview.invoke(page, 2)
                        && !(boolean) preview.invoke(page, 3),
                "The preview included a duplicate or exceeded the available Stand slots");
        page.removed(owner);
        checkFrom(helper, AFTER_SHOW, () -> helper.assertTrue(
                describe(maid).equals(held(2, SILVER_CHARIOT, STAR_PLATINUM)) && DiscBackpack.size(maid) == 4,
                "The take-up did not follow the priority: " + describe(maid)), () -> disconnect(owner));
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 200)
    public static void openingTheDiscPageEndsHerDiscUseAtOnce(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-pageopen-owner", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        discs(maid, STAR_PLATINUM);
        holdInSlots(helper, maid, STAR_PLATINUM);
        helper.assertTrue(StandSlots.summon(maid, 1), "Fixture: her Star Platinum did not come out");
        StandEntity out = StandSlots.power(maid, 1).getSummonedStandEntity();
        // from her panel's button, as TlmCompat.openBackpack does it: the panel closes, the page opens in the same tick
        new MihPanelMenu(36, owner.getInventory(), maid.getId()).removed(owner);
        MihBackpackMenu page = new MihBackpackMenu(22, owner.getInventory(), maid.getId());
        helper.assertTrue(!StandSlots.holdsExtraStand(maid) && (out == null || !out.isAlive()),
                "Opening the disc page did not end her disc use at once: " + describe(maid));
        helper.assertTrue(DiscBackpack.size(maid) == 1, "The disc left her backpack");
        String[] whileOpen = {"not looked at"};
        helper.startSequence().thenIdle(AFTER_SHOW).thenExecute(() -> {
            whileOpen[0] = describe(maid);
            page.removed(owner);
        });
        checkFrom(helper, AFTER_SHOW * 2 + 5, () -> {
            helper.assertTrue(!whileOpen[0].contains(STAR_PLATINUM.toString()),
                    "She took a disc up while the page was open: " + whileOpen[0]);
            helper.assertTrue(describe(maid).equals(held(2, STAR_PLATINUM)),
                    "Closing the page did not give her the disc Stand back: " + describe(maid));
        }, () -> disconnect(owner));
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 200)
    public static void goingFromHerPanelToTheDiscPageStartsNoShow(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-panelpage-owner", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        discs(maid, STAR_PLATINUM);
        // TlmCompat.openBackpack from her panel's button: the panel closes, the page opens in the same tick
        new MihPanelMenu(37, owner.getInventory(), maid.getId()).removed(owner);
        MihBackpackMenu page = new MihBackpackMenu(38, owner.getInventory(), maid.getId());
        String[] seen = {"not looked at", "not looked at"};
        helper.startSequence()
                .thenIdle(5).thenExecute(() -> seen[0] = "out " + StandPower.get(maid).isSummoned() + ", " + describe(maid))
                .thenIdle(AFTER_SHOW).thenExecute(() -> {
                    seen[1] = "out " + StandPower.get(maid).isSummoned() + ", " + describe(maid);
                    page.removed(owner);
                });
        checkFrom(helper, 2 * AFTER_SHOW + 10, () -> {
            helper.assertTrue(seen[0].equals("out false, slots=0 held=[]") && seen[1].equals(seen[0]),
                    "Her Whitesnake came out while the page was open: " + seen[0] + " / " + seen[1]);
            helper.assertTrue(describe(maid).equals(held(2, STAR_PLATINUM)),
                    "Closing the page did not take her front disc up: " + describe(maid));
        }, () -> disconnect(owner));
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 240)
    public static void hisExtractedStandBecomesHerDiscStandInOneAppearance(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-extract-takeup-owner", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        give(owner, STAR_PLATINUM);
        helper.assertTrue(MihOperations.extract(owner, maid), "The extraction did not start: " + owner.actionBar);
        String[] between = {"not looked at"};
        // after the extraction's perform and the moment its put-away would have come
        helper.startSequence().thenIdle(AFTER_SHOW - 5).thenExecute(() -> {
            StandEntity stand = StandPower.get(maid).getSummonedStandEntity();
            between[0] = "out " + (stand != null) + ", show " + (stand != null && WhitesnakeDiscShows.isPlaying(stand));
        });
        checkFrom(helper, AFTER_SHOW * 2, () -> {
            helper.assertTrue(between[0].equals("out true, show true"),
                    "Her Whitesnake did not stay out to take his Stand up into her: " + between[0]);
            helper.assertTrue(!MihMaids.hasStand(owner) && DiscBackpack.size(maid) == 1,
                    "The extraction did not put his disc in her backpack");
            helper.assertTrue(describe(maid).equals(held(2, STAR_PLATINUM)),
                    "His extracted Stand did not become her disc Stand: " + describe(maid));
            helper.assertTrue(!StandPower.get(maid).isSummoned(), "Her Whitesnake stayed out after both shows");
        }, () -> disconnect(owner));
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 200)
    public static void closingHerPanelAlsoTakesUpHerFrontDiscs(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-panelclose-owner", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        discs(maid, MAGICIANS_RED);
        new MihPanelMenu(23, owner.getInventory(), maid.getId()).removed(owner);
        checkFrom(helper, AFTER_SHOW, () -> helper.assertTrue(describe(maid).equals(held(2, MAGICIANS_RED)),
                "Closing her panel did not take up her front disc: " + describe(maid)), () -> disconnect(owner));
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "mih_disc_skip", timeoutTicks = 200)
    public static void herDiscStandsSkipHerOwnDuplicateAndBannedDiscs(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-skip-owner", OWNER_AT);
        ModConfigSpec.ConfigValue<List<? extends String>> banned = bannedStands();
        List<? extends String> bannedBefore = banned.get();
        banned.set(List.of(SILVER_CHARIOT.toString()));
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        discs(maid, WHITESNAKE, STAR_PLATINUM, STAR_PLATINUM, SILVER_CHARIOT);
        // one an older version bound to somebody is a disc like the others
        ItemStack taken = StandDiscItem.withStand(new StandInstance(stand(MAGICIANS_RED)));
        taken.set(WhitesnakeAddon.STAND_DISC_AUTHORITY.get(),
                new StandDiscAuthorityData(UUID.randomUUID(), UUID.randomUUID(), MAGICIANS_RED, "someone"));
        DiscBackpack.add(maid, taken, null);
        discs(maid, HIEROPHANT_GREEN, CRAZY_DIAMOND);
        cyclePage(owner, maid, 24);
        helper.startSequence().thenIdle(AFTER_SHOW).thenExecute(() -> banned.set(bannedBefore));
        checkFrom(helper, AFTER_SHOW + 1, () -> helper.assertTrue(
                describe(maid).equals(held(2, STAR_PLATINUM, MAGICIANS_RED)),
                "Skipping her own Stand, a second Star Platinum and a banned disc, she holds "
                        + describe(maid)), () -> disconnect(owner));
    }

    /** The owner, #871: she keeps the disc of a Stand that is a burden to whoever has it and never takes it up by herself. */
    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 200)
    public static void sheNeverTakesUpAStandThatIsABurden(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-burden-owner", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        discs(maid, CHEAP_TRICK, SURVIVOR, SUGAR_MOUNTAIN, STAR_PLATINUM, SURVIVOR, MAGICIANS_RED);
        // as an earlier version left her
        holdInSlots(helper, maid, SURVIVOR);
        MihBackpackMenu page = new MihBackpackMenu(43, owner.getInventory(), maid.getId());
        List<Integer> marked = java.util.stream.IntStream.range(0, 6).filter(page::rowWillEquip).boxed().toList();
        helper.assertTrue(marked.equals(List.of(3, 5)), "Her page says she will take up the rows " + marked);
        page.removed(owner);
        checkFrom(helper, AFTER_SHOW, () -> helper.assertTrue(
                describe(maid).equals(held(2, STAR_PLATINUM, MAGICIANS_RED)) && DiscBackpack.size(maid) == 6,
                "She holds " + describe(maid) + " and keeps " + DiscBackpack.size(maid) + " discs"),
                () -> disconnect(owner));
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "mih_disc_cap", timeoutTicks = 260)
    public static void theCapTheSettingAndHerOwnStandShapeHerDiscStands(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-cap-owner", OWNER_AT);
        int capBefore = MihConfig.MAX_STANDS_AT_ONCE.get();
        boolean allowBefore = MihConfig.ALLOW_DISC_STANDS_FOR_MAID.get();
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        discs(maid, STAR_PLATINUM, MAGICIANS_RED);
        String[] seen = new String[5];
        MihConfig.MAX_STANDS_AT_ONCE.set(2);
        cyclePage(owner, maid, 25);
        helper.startSequence()
                .thenIdle(AFTER_SHOW + 5).thenExecute(() -> {
                    seen[0] = describe(maid);
                    MihConfig.MAX_STANDS_AT_ONCE.set(1);
                    new MihPanelMenu(26, owner.getInventory(), maid.getId()).removed(owner);
                })
                .thenIdle(5).thenExecute(() -> {
                    seen[1] = describe(maid);
                    MihConfig.MAX_STANDS_AT_ONCE.set(3);
                    MihConfig.ALLOW_DISC_STANDS_FOR_MAID.set(false);
                    cyclePage(owner, maid, 27);
                })
                .thenIdle(AFTER_SHOW).thenExecute(() -> {
                    seen[2] = describe(maid);
                    MihConfig.ALLOW_DISC_STANDS_FOR_MAID.set(true);
                    cyclePage(owner, maid, 28);
                })
                .thenIdle(AFTER_SHOW + 5).thenExecute(() -> {
                    seen[3] = describe(maid);
                    clearStand(maid);
                    new MihPanelMenu(29, owner.getInventory(), maid.getId()).removed(owner);
                })
                .thenIdle(5).thenExecute(() -> {
                    seen[4] = describe(maid);
                    MihConfig.MAX_STANDS_AT_ONCE.set(capBefore);
                    MihConfig.ALLOW_DISC_STANDS_FOR_MAID.set(allowBefore);
                });
        checkFrom(helper, 3 * AFTER_SHOW + 25, () -> {
            helper.assertTrue(held(1, STAR_PLATINUM).equals(seen[0]), "Cap 2: " + seen[0]);
            helper.assertTrue(held(0).equals(seen[1]), "Cap 1 (her own Stand only): " + seen[1]);
            helper.assertTrue(held(0).equals(seen[2]), "allowDiscStandsForMaid off: " + seen[2]);
            helper.assertTrue(held(2, STAR_PLATINUM, MAGICIANS_RED).equals(seen[3]), "Allowed again, cap 3: " + seen[3]);
            helper.assertTrue(held(0).equals(seen[4]), "Without Whitesnake: " + seen[4]);
        }, () -> {
            MihConfig.MAX_STANDS_AT_ONCE.set(capBefore);
            MihConfig.ALLOW_DISC_STANDS_FOR_MAID.set(allowBefore);
            disconnect(owner);
        });
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "mih_disc_fallback", timeoutTicks = 60)
    public static void aJobStandWithoutWhitesnakesDiscActionTakesThemUpAtOnce(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-noshow-owner", OWNER_AT);
        List<? extends String> jobBefore = MihConfig.JOB_STANDS.get();
        MihConfig.JOB_STANDS.set(List.of(WHITESNAKE.toString(), STAR_PLATINUM.toString()));
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, STAR_PLATINUM);
        discs(maid, MAGICIANS_RED);
        cyclePage(owner, maid, 30);
        String[] seen = {"not looked at"};
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            seen[0] = describe(maid) + ", out " + StandPower.get(maid).isSummoned();
            MihConfig.JOB_STANDS.set(jobBefore);
        });
        checkFrom(helper, 6, () -> helper.assertTrue(seen[0].equals(held(2, MAGICIANS_RED) + ", out false"),
                "A job Stand with no disc action did not take them up at once: " + seen[0]), () -> {
                    MihConfig.JOB_STANDS.set(jobBefore);
                    disconnect(owner);
                });
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 200)
    public static void aTakeUpCutShortByAHitIsTriedAgain(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-retry-owner", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        Zombie attacker = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(2.5D, 2.0D, 0.5D));
        give(maid, WHITESNAKE);
        discs(maid, STAR_PLATINUM);
        cyclePage(owner, maid, 31);
        String[] afterHit = {"not looked at"};
        helper.startSequence().thenIdle(12).thenExecute(() -> {
            maid.invulnerableTime = 0;
            boolean hit = maid.hurt(helper.getLevel().damageSources().mobAttack(attacker), 1.0F);
            StandEntity stand = StandPower.get(maid).getSummonedStandEntity();
            afterHit[0] = "hit " + hit + ", show " + (stand != null && WhitesnakeDiscShows.isPlaying(stand)) + ", "
                    + describe(maid);
        });
        checkFrom(helper, 12 + MihDiscStands.RETRY_TICKS + AFTER_SHOW, () -> {
            helper.assertTrue(afterHit[0].equals("hit true, show false, slots=0 held=[]"),
                    "The hit did not cut the take-up short: " + afterHit[0]);
            helper.assertTrue(describe(maid).equals(held(2, STAR_PLATINUM)),
                    "The take-up was not tried again: " + describe(maid));
        }, () -> {
            attacker.discard();
            disconnect(owner);
        });
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "mih_disc_join",
            timeoutTicks = MihDiscStands.JOIN_DELAY_TICKS + 60)
    public static void sheReshapesHerDiscStandsWhenSheJoins(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-join-owner", OWNER_AT);
        int capBefore = MihConfig.MAX_STANDS_AT_ONCE.get();
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        discs(maid, STAR_PLATINUM, MAGICIANS_RED);
        holdInSlots(helper, maid, STAR_PLATINUM, MAGICIANS_RED);
        CompoundTag saved = maid.saveWithoutId(new CompoundTag());
        maid.discard();
        MihConfig.MAX_STANDS_AT_ONCE.set(2);
        EntityMaid back = maidType().create(helper.getLevel());
        back.load(saved);
        back.setUUID(UUID.randomUUID());
        back.setPos(helper.absoluteVec(new Vec3(2.5D, 2.0D, 0.5D)));
        helper.assertTrue(describe(back).equals(held(2, STAR_PLATINUM, MAGICIANS_RED)),
                "Fixture: her save did not keep her disc Stands: " + describe(back));
        helper.getLevel().addFreshEntity(back);
        String[] seen = {"not looked at"};
        helper.startSequence().thenIdle(MihDiscStands.JOIN_DELAY_TICKS + 10).thenExecute(() -> {
            seen[0] = describe(back);
            MihConfig.MAX_STANDS_AT_ONCE.set(capBefore);
        });
        checkFrom(helper, MihDiscStands.JOIN_DELAY_TICKS + 11, () -> helper.assertTrue(
                seen[0].equals(held(1, STAR_PLATINUM)),
                "Joining under cap 2 she holds " + seen[0]), () -> {
                    MihConfig.MAX_STANDS_AT_ONCE.set(capBefore);
                    back.discard();
                    disconnect(owner);
                });
    }

    // ---- growth ----

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 260)
    public static void herGrowthStartsFromHerOwnersAndIsRaisedNeverLowered(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-growth-owner", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        StandPower his = give(owner, STAR_PLATINUM);
        his.getCurTypeData().setExp(37.0F, his);
        // as after his extraction: the disc in her backpack, his growth with it kept on him
        helper.assertTrue(StandPowerTransitions.extract(his, STAR_PLATINUM, SETUP).applied(),
                "Fixture: his Star Platinum did not come out");
        discs(maid, STAR_PLATINUM);
        cyclePage(owner, maid, 32);
        int[] seen = new int[5];
        helper.startSequence()
                .thenIdle(AFTER_SHOW + 5).thenExecute(() -> {
                    seen[0] = herExp(maid);
                    StandPower slot = StandSlots.power(maid, 1);
                    if (slot != null && slot.getCurTypeData() != null) {
                        slot.getCurTypeData().setExp(50.0F, slot);
                    }
                    seen[1] = hisExp(his);
                    data(his).setExp(60.0F, his);
                    cyclePage(owner, maid, 33);
                })
                .thenIdle(AFTER_SHOW + 5).thenExecute(() -> {
                    seen[2] = herExp(maid);
                    data(his).setExp(10.0F, his);
                    cyclePage(owner, maid, 34);
                })
                .thenIdle(AFTER_SHOW + 5).thenExecute(() -> {
                    seen[3] = herExp(maid);
                    seen[4] = hisExp(his);
                });
        checkFrom(helper, 3 * (AFTER_SHOW + 5) + 1, () -> {
            helper.assertTrue(seen[0] == 37, "Her first Star Platinum did not start from his 37 exp: " + seen[0]);
            helper.assertTrue(seen[1] == 37, "Her own gain changed his growth: " + seen[1]);
            helper.assertTrue(seen[2] == 60, "Taken up again, she was not raised to his 60 exp: " + seen[2]);
            helper.assertTrue(seen[3] == 60, "His lower 10 exp lowered hers: " + seen[3]);
            helper.assertTrue(seen[4] == 10, "Her take-ups changed his growth: " + seen[4]);
        }, () -> disconnect(owner));
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, timeoutTicks = 200)
    public static void onlyHerOnlineOwnersGrowthIsCopied(GameTestHelper helper) {
        Recorder stranger = recorder(helper, "mih-growth-stranger", OWNER_AT);
        EntityMaid maid = maid(helper, stranger, MAID_AT, true);
        // her owner is offline; another player online has grown the Stand, and its disc came from him
        maid.setOwnerUUID(UUID.randomUUID());
        give(maid, WHITESNAKE);
        StandPower theirs = give(stranger, STAR_PLATINUM);
        theirs.getCurTypeData().setExp(37.0F, theirs);
        DiscBackpack.add(maid, StandDiscItem.withStand(new StandInstance(stand(STAR_PLATINUM))), stranger.getUUID());
        MihDiscStands.reconcile(maid);
        checkFrom(helper, AFTER_SHOW, () -> {
            helper.assertTrue(describe(maid).equals(held(2, STAR_PLATINUM)),
                    "She did not take up her front disc: " + describe(maid));
            helper.assertTrue(herExp(maid) == 0, "She got growth from someone who is not her online owner: "
                    + herExp(maid));
        }, () -> disconnect(stranger));
    }

    // ---- formation ----

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "mih_disc_spacing", timeoutTicks = 200)
    public static void herFormationGapFollowsTheConfig(GameTestHelper helper) {
        Recorder owner = recorder(helper, "mih-gap-owner", OWNER_AT);
        double gapBefore = MihConfig.STAND_SPACING.get();
        MihConfig.STAND_SPACING.set((double) GAP);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        give(maid, WHITESNAKE);
        discs(maid, STAR_PLATINUM);
        cyclePage(owner, maid, 35);
        String[] seen = {"not looked at"};
        helper.startSequence()
                .thenIdle(AFTER_SHOW + 5).thenExecute(() -> {
                    MihConfig.STAND_SPACING.set(gapBefore);
                    StandSlots.summon(maid, 1);
                })
                .thenIdle(5).thenExecute(() -> {
                    StandPower slot = StandSlots.power(maid, 1);
                    StandEntity stand = slot != null ? slot.getSummonedStandEntity() : null;
                    if (stand == null) {
                        seen[0] = "slot 1 not out: " + describe(maid);
                        return;
                    }
                    double widest = 0.0D;
                    for (StandPower power : StandSlots.powers(maid)) {
                        StandEntity out = power.getSummonedStandEntity();
                        widest = out != null ? Math.max(widest, out.getBbWidth()) : widest;
                    }
                    double gap = stand.getFormationShift().x - widest;
                    seen[0] = Math.abs(gap - GAP) < EPSILON ? "gap ok" : "gap " + gap;
                    StandSlots.unsummonAll(maid);
                });
        checkFrom(helper, AFTER_SHOW + 11, () -> helper.assertTrue(seen[0].equals("gap ok"),
                "Her formation's gap is not standSpacing " + GAP + ": " + seen[0]), () -> {
                    MihConfig.STAND_SPACING.set(gapBefore);
                    disconnect(owner);
                });
    }

    // ---- fixtures ----

    private static void discs(EntityMaid maid, ResourceLocation... ids) {
        for (ResourceLocation id : ids) {
            DiscBackpack.add(maid, StandDiscItem.withStand(new StandInstance(stand(id))), null);
        }
    }

    /** Her disc Stands as MiH leaves them, set up without a show. */
    private static void holdInSlots(GameTestHelper helper, EntityMaid maid, ResourceLocation... ids) {
        helper.assertTrue(StandSlots.enable(maid, MihDiscStands.SLOTS_OWNER, 2), "Fixture: no slots for her");
        for (int k = 1; k <= ids.length; k++) {
            helper.assertTrue(StandPowerTransitions.insert(StandSlots.power(maid, k), new StandInstance(stand(ids[k - 1])),
                    SETUP).applied(), "Fixture: slot " + k + " did not take " + ids[k - 1]);
        }
    }

    private static void cyclePage(Recorder owner, EntityMaid maid, int menuId) {
        new MihBackpackMenu(menuId, owner.getInventory(), maid.getId()).removed(owner);
    }

    /** "slots=N held=[ids of slots 1..N, '-' for an empty one]". */
    private static String describe(LivingEntity maid) {
        List<String> held = new ArrayList<>();
        int slots = StandSlots.extraSlots(maid);
        for (int k = 1; k <= slots; k++) {
            StandPower power = StandSlots.power(maid, k);
            held.add(power != null ? power.getStandInstance().map(stand -> stand.getStandId().toString()).orElse("-")
                    : "?");
        }
        return "slots=" + slots + " held=" + held;
    }

    private static String held(int slots, ResourceLocation... ids) {
        List<String> held = new ArrayList<>();
        for (int k = 0; k < slots; k++) {
            held.add(k < ids.length ? ids[k].toString() : "-");
        }
        return "slots=" + slots + " held=" + held;
    }

    private static boolean anySlotSummoned(LivingEntity maid) {
        for (int k = 1; k <= StandSlots.extraSlots(maid); k++) {
            StandPower power = StandSlots.power(maid, k);
            if (power != null && power.isSummoned()) {
                return true;
            }
        }
        return false;
    }

    /** Her own growth with Star Platinum, as all her slots keep it; -1 when she keeps none. */
    private static int herExp(EntityMaid maid) {
        return StandProgression.peek(StandPower.get(maid), STAR_PLATINUM).map(tag -> (int) tag.getFloat("exp"))
                .orElse(-1);
    }

    private static int hisExp(StandPower his) {
        return StandProgression.peek(his, STAR_PLATINUM).map(tag -> (int) tag.getFloat("exp")).orElse(-1);
    }

    private static StandTypePersistentData data(StandPower power) {
        return (StandTypePersistentData) power.getPowerTypeData(stand(STAR_PLATINUM));
    }

    private static ModConfigSpec.ConfigValue<List<? extends String>> bannedStands() {
        // memory only, restored by the test; never saved to the server's file
        return JojoModConfig.COMMON_SPEC.getValues().get(List.of("Stand settings", "bannedStands"));
    }
}
