package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import io.netty.buffer.Unpooled;

import rotp.addons.d4c.ability.D4CPhase2BAbility.Mode;
import rotp.addons.d4c.api.D4CLoveTrainVessel;
import rotp.addons.d4c.api.D4CLoveTrainVessel.Reason;
import rotp.core.api.stand.SaintCorpseHolders;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.Status;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.api.stand.StandPowerTransitions.Operation;
import rotp.core.api.stand.StandPowerTransitions.TransitionQuery;
import rotp.core.core.JojoMod;
import rotp.core.init.ModItems;
import rotp.core.init.ModSpecialActions;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.KeybindContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * D4C's Love Train in manga mode (R773, owner 2026-11-25; SBR 74-90), in D4C's own run: Ticket to Ride is not loaded
 * here, so each batch turns manga mode on as if it were and lets Crazy Diamond stand in for Ticket to Ride (the real one
 * is tested where both add-ons load: Ticket to Ride's compat suite). Mob vessels are husks, which the sun leaves alone.
 * Every batch holds one test, so no vessel search reaches another test's entities, and its after-batch hook turns the
 * stand-ins off however the test ended.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CLoveTrainMangaGameTests {
    private static final ResourceLocation STAND_IN = ResourceLocation.fromNamespaceAndPath("jojo_ripples",
            "crazy_diamond");
    private static final String TEST_MAID = "rotp_d4c_test_maid";
    private static final String STAND_SLOTS = "rotp.core.api.stand.StandSlots";
    private static final boolean HAS_STAND_SLOTS = hasStandSlots();
    private static final int REACH = 24;
    private static final int TIMEOUT = 200 + GameTestChunkTickets.WAIT_TICKS;
    private static final int STILL_TICKS = 120;
    private static final int LONG_STUN = 200;
    private static final int LONG_WATCH = 100;
    private static final short LOVE_TRAIN_KEY = 77;
    private static final int REFUSED_TICKS = 40;
    private static final int PRESS_EVERY = 5;
    private static final int HELD_TICKS = 20;
    private static final int CARRIED_TICKS = 40;

    private D4CLoveTrainMangaGameTests() {}

    private static void mangaOn() {
        D4CLoveTrainManga.testTicketToRideLoaded = true;
        D4CLoveTrainManga.testVesselStand = STAND_IN;
        D4CLoveTrainManga.testRequiresAllow = entity -> entity.getTags().contains(TEST_MAID);
    }

    private static void mangaOff() {
        D4CLoveTrainManga.testTicketToRideLoaded = false;
        D4CLoveTrainManga.testVesselStand = null;
        D4CLoveTrainManga.testRequiresAllow = null;
        D4CCorpseTestPlayers.discardCreated();
    }

    // ------------------------------------------------------------------ fixtures

    private static void run(GameTestHelper helper, Runnable body) {
        GameTestChunkTickets.forTest(helper).coverAround(helper.absolutePos(BlockPos.ZERO), REACH)
                .whenTicking(() -> {}, body);
    }

    // as run, but the body gets the helper to use: after a wait for the chunks, its per-tick tasks start next tick
    private static void runWithHelper(GameTestHelper helper, Consumer<GameTestHelper> body) {
        GameTestChunkTickets.forTest(helper).coverAround(helper.absolutePos(BlockPos.ZERO), REACH)
                .whenTicking(() -> {}, body);
    }

    private static Vec3 spot(GameTestHelper helper) {
        return new Vec3(1.5D, 2.0D, 1.5D);
    }

    private static ServerPlayer d4cUser(GameTestHelper helper, String name) {
        ServerPlayer user = D4CCorpseTestPlayers.silent(helper, name, spot(helper));
        give(user, D4CAddon.D4C.getId());
        return user;
    }

    private static ServerPlayer playerVessel(GameTestHelper helper, String name, ServerPlayer user, double distance) {
        ServerPlayer vessel = D4CCorpseTestPlayers.silent(helper, name, spot(helper));
        vessel.teleportTo(user.getX() + distance, user.getY(), user.getZ());
        give(vessel, STAND_IN);
        return vessel;
    }

    private static void give(ServerPlayer player, ResourceLocation stand) {
        PowerClass.STAND.attachPower(player);
        StandPowerTransitions.insert(PowerClass.STAND.get(player), StandInstance.fromExistingStandId(stand));
    }

    private static Husk husk(GameTestHelper helper, ServerPlayer near, double distance, boolean ai,
            ResourceLocation stand) {
        Husk husk = EntityType.HUSK.create(helper.getLevel());
        helper.assertTrue(husk != null, "Setup: no husk");
        husk.moveTo(near.getX() + distance, near.getY(), near.getZ(), 0.0F, 0.0F);
        husk.setNoAi(!ai);
        husk.setPersistenceRequired();
        helper.getLevel().addFreshEntity(husk);
        if (stand != null) {
            PowerClass.STAND.attachPower(husk);
            helper.assertTrue(StandDiscItem.giveStandFromDisc(husk,
                            StandDiscItem.withStand(StandInstance.fromExistingStandId(stand))),
                    "Setup: the husk got no Stand");
        }
        return husk;
    }

    /** Every part or none lies in this bag; some of them is a loss. */
    private static boolean carries(ServerPlayer player) {
        int parts = D4CCorpseTestPlayers.carriedParts(player);
        if (parts != 0 && parts != D4CSaintCorpse.parts().size()) {
            throw new AssertionError(player.getName().getString() + " has " + parts + " parts in the bag");
        }
        return parts != 0;
    }

    private static boolean start(GameTestHelper helper, ServerPlayer user) {
        return D4CPhase2BService.execute(Mode.LOVE_TRAIN, helper.getLevel(), user);
    }

    private static boolean stop(GameTestHelper helper, ServerPlayer user) {
        return D4CPhase2BService.execute(Mode.LOVE_TRAIN_DEACTIVATE, helper.getLevel(), user);
    }

    private static void absorbAll(ServerPlayer player) {
        java.util.Set<ResourceLocation> parts = new java.util.LinkedHashSet<>();
        D4CSaintCorpse.parts().forEach(part -> parts.add(D4CSaintCorpse.id(part)));
        D4CSaintCorpse.setAbsorbed(player, parts);
    }

    // a tamed mob with the stand-in Ticket to Ride: an owned vessel, as a maid is
    private static Wolf tamedStandIn(GameTestHelper helper, ServerPlayer owner, ServerPlayer near, double distance) {
        Wolf wolf = EntityType.WOLF.create(helper.getLevel());
        helper.assertTrue(wolf != null, "Setup: no wolf");
        wolf.moveTo(near.getX() + distance, near.getY(), near.getZ(), 0.0F, 0.0F);
        wolf.setNoAi(true);
        helper.getLevel().addFreshEntity(wolf);
        PowerClass.STAND.attachPower(wolf);
        helper.assertTrue(StandDiscItem.giveStandFromDisc(wolf,
                StandDiscItem.withStand(StandInstance.fromExistingStandId(STAND_IN))), "Setup: the wolf got no Stand");
        wolf.tame(owner);
        return wolf;
    }

    /**
     * What a press of the ability shows on its user's action bar: the warning of the condition check that the server's
     * press handler reads (AbilityInput.withConditionCheck), or null when the press goes ahead.
     */
    @Nullable
    private static String pressRefusal(StandPower power, Ability ability) {
        var container = power.recomputeAvailableMoves().getContextVariationContainer(ability);
        if (container == null) {
            return "no such ability in the moveset";
        }
        if (container.conditionCheck.isPositive()) {
            return null;
        }
        Component warning = container.conditionCheck.getWarning();
        if (warning == null) {
            return "a refusal without a message";
        }
        return warning.getContents() instanceof TranslatableContents translated ? translated.getKey()
                : warning.getString();
    }

    private static void assertRefusal(GameTestHelper helper, ServerPlayer user, String expected, String where) {
        helper.assertTrue(!D4CPhase2BService.canExecute(Mode.LOVE_TRAIN, user), "Love Train may start " + where);
        String said = D4CPhase2BService.refusalKey(Mode.LOVE_TRAIN, user);
        helper.assertTrue(expected.equals(said), "the refusal " + where + " says " + said + ", not " + expected);
    }

    // ------------------------------------------------------------------ the vessel rule

    @BeforeBatch(batch = "d4c_lt_manga_range")
    public static void rangeOn(ServerLevel level) {
        mangaOn();
    }

    @AfterBatch(batch = "d4c_lt_manga_range")
    public static void rangeOff(ServerLevel level) {
        mangaOff();
    }

    // Love Train starts only with a Ticket to Ride user within the vessel radius (8); outside manga mode it needs only
    // the user's own corpse, as before
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_manga_range")
    public static void loveTrainNeedsATicketToRideVesselWithinTheRadius(GameTestHelper helper) {
        run(helper, () -> {
            ServerPlayer user = d4cUser(helper, "lt-range-user");
            D4CCorpseTestPlayers.giveWhole(user, 0);
            helper.assertTrue(D4CLoveTrainManga.active() && D4CLoveTrainVessel.mangaMode(), "Setup: manga mode is off");
            helper.assertTrue(!D4CPhase2BService.canExecute(Mode.LOVE_TRAIN, user),
                    "Love Train may start with no vessel at all");
            helper.assertTrue(D4CLoveTrainManga.MSG_NEEDS_VESSEL.equals(
                            D4CPhase2BService.refusalKey(Mode.LOVE_TRAIN, user)),
                    "the refusal does not ask for a vessel: " + D4CPhase2BService.refusalKey(Mode.LOVE_TRAIN, user));
            Husk plain = husk(helper, user, 3.0D, false, null);
            helper.assertTrue(!D4CPhase2BService.canExecute(Mode.LOVE_TRAIN, user),
                    "a mob with no Ticket to Ride is a vessel");
            plain.discard();
            Husk far = husk(helper, user, D4CConfig.loveTrainVesselRadius() + 1.0D, false, STAND_IN);
            helper.assertTrue(!D4CPhase2BService.canExecute(Mode.LOVE_TRAIN, user),
                    "a Ticket to Ride user beyond the vessel radius is a vessel");
            helper.assertTrue(D4CLoveTrainVessel.canServe(far, user).reason() == Reason.OUT_OF_RANGE,
                    "the far one is refused for " + D4CLoveTrainVessel.canServe(far, user).reason());
            far.teleportTo(user.getX() + D4CConfig.loveTrainVesselRadius() - 1.0D, user.getY(), user.getZ());
            helper.assertTrue(D4CPhase2BService.canExecute(Mode.LOVE_TRAIN, user),
                    "a Ticket to Ride user within the radius is no vessel: "
                            + D4CLoveTrainVessel.canServe(far, user).reason());
            user.getInventory().clearContent();
            helper.assertTrue(D4CLoveTrainVessel.canServe(far, user).reason() == Reason.NO_COMPLETE_CORPSE
                            && !D4CPhase2BService.canExecute(Mode.LOVE_TRAIN, user),
                    "Love Train may start with the corpse held by neither");
            far.discard();
            D4CCorpseTestPlayers.giveWhole(user, 0);
            D4CLoveTrainManga.testTicketToRideLoaded = false;
            helper.assertTrue(!D4CLoveTrainManga.active() && D4CPhase2BService.canExecute(Mode.LOVE_TRAIN, user),
                    "without Ticket to Ride Love Train does not start with the user's own corpse alone");
            helper.succeed();
        });
    }

    @BeforeBatch(batch = "d4c_lt_manga_reasons")
    public static void reasonsOn(ServerLevel level) {
        mangaOn();
    }

    @AfterBatch(batch = "d4c_lt_manga_reasons")
    public static void reasonsOff(ServerLevel level) {
        mangaOff();
    }

    // the API's reasons: a maid-like type serves only once allowed, a tamed mob only its owner, one vessel one user
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_manga_reasons")
    public static void theVesselApiGivesItsReasons(GameTestHelper helper) {
        run(helper, () -> {
            ServerPlayer user = d4cUser(helper, "lt-reason-user");
            D4CCorpseTestPlayers.giveWhole(user, 0);
            helper.assertTrue(D4CLoveTrainVessel.canServe(user, user).reason() == Reason.SELF, "the user serves himself");
            Husk maid = husk(helper, user, 3.0D, false, STAND_IN);
            maid.addTag(TEST_MAID);
            helper.assertTrue(D4CLoveTrainVessel.requiresAllow(maid)
                            && D4CLoveTrainVessel.canServe(maid, user).reason() == Reason.NOT_ALLOWED,
                    "a type that needs the allow toggle serves without it: "
                            + D4CLoveTrainVessel.canServe(maid, user).reason());
            D4CLoveTrainVessel.setAllowed(maid, true);
            helper.assertTrue(D4CLoveTrainVessel.isAllowed(maid) && D4CLoveTrainVessel.canServe(maid, user).ok(),
                    "an allowed one does not serve: " + D4CLoveTrainVessel.canServe(maid, user).reason());
            D4CLoveTrainVessel.setAllowed(maid, false);
            helper.assertTrue(D4CLoveTrainVessel.canServe(maid, user).reason() == Reason.NOT_ALLOWED,
                    "the allow toggle cannot be turned off");
            maid.discard();
            ServerPlayer other = d4cUser(helper, "lt-reason-other");
            Wolf wolf = EntityType.WOLF.create(helper.getLevel());
            helper.assertTrue(wolf != null, "Setup: no wolf");
            wolf.moveTo(user.getX() + 3.0D, user.getY(), user.getZ(), 0.0F, 0.0F);
            wolf.setNoAi(true);
            helper.getLevel().addFreshEntity(wolf);
            PowerClass.STAND.attachPower(wolf);
            helper.assertTrue(StandDiscItem.giveStandFromDisc(wolf,
                    StandDiscItem.withStand(StandInstance.fromExistingStandId(STAND_IN))), "Setup: the wolf got no Stand");
            wolf.tame(other);
            helper.assertTrue(D4CLoveTrainVessel.canServe(wolf, user).reason() == Reason.OWNED_BY_ANOTHER,
                    "a tamed mob serves another than its owner: " + D4CLoveTrainVessel.canServe(wolf, user).reason());
            wolf.tame(user);
            helper.assertTrue(D4CLoveTrainVessel.canServe(wolf, user).ok(),
                    "a tamed mob does not serve its owner: " + D4CLoveTrainVessel.canServe(wolf, user).reason());
            helper.assertTrue(start(helper, user) && D4CLoveTrainVessel.isCarrying(wolf),
                    "Setup: Love Train did not start on the wolf");
            D4CCorpseTestPlayers.giveWhole(other, 0);
            wolf.tame(other);
            helper.assertTrue(D4CLoveTrainVessel.canServe(wolf, other).reason() == Reason.ALREADY_SERVING,
                    "a vessel serves two Love Trains: " + D4CLoveTrainVessel.canServe(wolf, other).reason());
            helper.assertTrue(D4CLoveTrainVessel.canServe(wolf, null).reason() == Reason.ALREADY_SERVING
                            && D4CLoveTrainVessel.servingUser(wolf).filter(user.getUUID()::equals).isPresent(),
                    "the vessel side does not see its running Love Train");
            stop(helper, user);
            ServerPlayer plain = D4CCorpseTestPlayers.silent(helper, "lt-reason-plain", spot(helper));
            Husk vessel = husk(helper, user, 3.0D, false, STAND_IN);
            helper.assertTrue(D4CLoveTrainVessel.canServe(vessel, plain).reason() == Reason.NOT_A_D4C_USER,
                    "a user without D4C gets a vessel: " + D4CLoveTrainVessel.canServe(vessel, plain).reason());
            vessel.kill();
            helper.assertTrue(D4CLoveTrainVessel.canServe(vessel, user).reason() == Reason.DEAD, "the dead serve");
            D4CLoveTrainManga.testTicketToRideLoaded = false;
            helper.assertTrue(D4CLoveTrainVessel.canServe(wolf, user).reason() == Reason.MANGA_MODE_OFF,
                    "a vessel serves outside manga mode");
            wolf.discard();
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ the refusal's reason (FB-13)

    @BeforeBatch(batch = "d4c_lt_manga_refusal")
    public static void refusalOn(ServerLevel level) {
        mangaOn();
    }

    @AfterBatch(batch = "d4c_lt_manga_refusal")
    public static void refusalOff(ServerLevel level) {
        mangaOff();
    }

    // FB-13: Love Train pressed beside a maid with Ticket to Ride whose owner never allowed vessel duty is refused for
    // that reason, not as if no Ticket to Ride user stood there; pressed again and again it starts nothing while the
    // server ticks on; once she is allowed the press charges, and Love Train runs on her until its user ends it
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_manga_refusal")
    public static void loveTrainBesideAMaidNeverAllowedSaysWhyAndRunsOnceAllowed(GameTestHelper helper) {
        runWithHelper(helper, test -> {
            BesideTheMaid scene = new BesideTheMaid(test);
            String said = scene.press();
            if (!D4CLoveTrainManga.MSG_VESSEL_NOT_ALLOWED.equals(said)) {
                Reason reason = scene.maidsReason();
                scene.finish();
                test.fail("the press beside a maid never allowed says " + said + " (she is refused for " + reason
                        + ")");
            }
            if (!scene.namesThePanelKey()) {
                scene.finish();
                test.fail("the refusal beside a maid never allowed does not name the key of the panel that allows her");
            }
            test.onEachTick(scene::tick);
            test.startSequence()
                    .thenWaitUntil(() -> test.assertTrue(scene.done, "Love Train beside the maid is still at step "
                            + scene.elapsed))
                    .thenExecute(() -> test.assertTrue(scene.wrong.isEmpty(), "Love Train beside the maid: "
                            + scene.wrong))
                    .thenSucceed();
        });
    }

    @BeforeBatch(batch = "d4c_lt_manga_refusal_reasons")
    public static void refusalReasonsOn(ServerLevel level) {
        mangaOn();
    }

    @AfterBatch(batch = "d4c_lt_manga_refusal_reasons")
    public static void refusalReasonsOff(ServerLevel level) {
        mangaOff();
    }

    // the refusal names why the nearest Ticket to Ride user cannot serve, never a mob without it; with no Ticket to
    // Ride user in the search it still asks for a vessel
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_manga_refusal_reasons")
    public static void theRefusalNamesWhyTheNearestTicketToRideUserCannotServe(GameTestHelper helper) {
        run(helper, () -> {
            ServerPlayer user = d4cUser(helper, "lt-why-user");
            D4CCorpseTestPlayers.giveWhole(user, 0);
            assertRefusal(helper, user, D4CLoveTrainManga.MSG_NEEDS_VESSEL, "with no one near");
            Husk plain = husk(helper, user, 2.0D, false, null);
            assertRefusal(helper, user, D4CLoveTrainManga.MSG_NEEDS_VESSEL, "beside a mob without Ticket to Ride");
            ServerPlayer other = D4CCorpseTestPlayers.silent(helper, "lt-why-other", spot(helper));
            Wolf owned = tamedStandIn(helper, other, user, 3.0D);
            assertRefusal(helper, user, D4CLoveTrainManga.MSG_VESSEL_OWNED_BY_ANOTHER, "beside another's tamed one");
            owned.addTag(TEST_MAID);
            assertRefusal(helper, user, D4CLoveTrainManga.MSG_VESSEL_OWNED_BY_ANOTHER, "beside another's maid never allowed");
            Husk maid = husk(helper, user, 5.0D, false, STAND_IN);
            maid.addTag(TEST_MAID);
            assertRefusal(helper, user, D4CLoveTrainManga.MSG_VESSEL_OWNED_BY_ANOTHER,
                    "with another's tamed one nearer than a maid never allowed");
            owned.discard();
            assertRefusal(helper, user, D4CLoveTrainManga.MSG_VESSEL_NOT_ALLOWED, "beside a maid never allowed");
            maid.discard();
            ServerPlayer rival = d4cUser(helper, "lt-why-rival");
            D4CCorpseTestPlayers.giveWhole(rival, 0);
            Husk serving = husk(helper, user, 3.0D, false, STAND_IN);
            helper.assertTrue(start(helper, rival) && D4CLoveTrainVessel.isCarrying(serving),
                    "Setup: the other D4C user's Love Train did not start");
            assertRefusal(helper, user, D4CLoveTrainManga.MSG_VESSEL_ALREADY_SERVING, "beside another's vessel");
            stop(helper, rival);
            serving.discard();
            // in the search box's corner, so beyond the radius
            double corner = D4CConfig.loveTrainVesselRadius() * 0.85D;
            Husk far = husk(helper, user, corner, false, STAND_IN);
            far.teleportTo(user.getX() + corner, user.getY(), user.getZ() + corner);
            assertRefusal(helper, user, D4CLoveTrainManga.MSG_VESSEL_TOO_FAR, "with the only one beyond the radius");
            far.discard();
            user.getInventory().clearContent();
            Husk bare = husk(helper, user, 3.0D, false, STAND_IN);
            assertRefusal(helper, user, D4CLoveTrainManga.MSG_VESSEL_NO_CORPSE, "with the corpse held by neither");
            bare.discard();
            plain.discard();
            helper.succeed();
        });
    }

    /** FB-13's scene: Love Train pressed beside a maid never allowed; then allowed, it charges, runs and ends. */
    private static final class BesideTheMaid {
        private final GameTestHelper helper;
        private final ServerPlayer user;
        private final Husk plain;
        private final Wolf maid;
        private final StandPower power;
        private final StandEntity stand;
        private final Ability loveTrain;
        private final List<String> wrong = new ArrayList<>();
        private int elapsed;
        private boolean done;
        @Nullable
        private EntityActionInstance charge;

        private BesideTheMaid(GameTestHelper helper) {
            this.helper = helper;
            user = d4cUser(helper, "lt-refusal-user");
            D4CCorpseTestPlayers.giveWhole(user, 0);
            power = PowerClass.STAND.get(user);
            power.skipProgression();
            helper.assertTrue(D4CAddon.D4C.get().summon(user, power), "Setup: D4C could not be summoned");
            stand = power.getSummonedStandEntity();
            helper.assertTrue(stand != null, "Setup: no summoned D4C");
            stand.summonLockTicks = 0;
            power.tick();
            loveTrain = power.getAbility("love_train");
            helper.assertTrue(loveTrain != null, "Setup: D4C has no Love Train");
            // nearer than the maid: a mob without Ticket to Ride must not hide her reason
            plain = husk(helper, user, 2.0D, false, null);
            maid = tamedStandIn(helper, user, user, 3.0D);
            maid.addTag(TEST_MAID);
        }

        @Nullable
        private String press() {
            return pressRefusal(power, loveTrain);
        }

        private boolean namesThePanelKey() {
            Component warning = power.recomputeAvailableMoves().getContextVariationContainer(loveTrain)
                    .conditionCheck.getWarning();
            return warning.getContents() instanceof TranslatableContents line && line.getArgs().length == 1
                    && line.getArgs()[0] instanceof Component key && key.getContents() instanceof KeybindContents bind
                    && bind.getName().equals("rotp_d4c.key.corpse_panel");
        }

        private Reason maidsReason() {
            return D4CLoveTrainVessel.canServe(maid, user).reason();
        }

        // a scheduled task: it must never throw (MiH's checkFrom: a throw there crashed the test server)
        private void tick() {
            if (done) {
                return;
            }
            elapsed++;
            String problem;
            try {
                user.doTick();
                problem = step();
            }
            catch (RuntimeException failure) {
                problem = String.valueOf(failure);
            }
            if (problem != null) {
                wrong.add("step " + elapsed + ": " + problem);
                try {
                    finish();
                }
                catch (RuntimeException failure) {
                    wrong.add("cleanup: " + failure);
                }
            }
        }

        @Nullable
        private String step() {
            if (elapsed <= REFUSED_TICKS) {
                if (elapsed % PRESS_EVERY == 0) {
                    String said = press();
                    if (!D4CLoveTrainManga.MSG_VESSEL_NOT_ALLOWED.equals(said)
                            || AbilityInput.withConditionCheck(loveTrain, user)) {
                        return "a press beside the maid never allowed says " + said;
                    }
                }
                if (user.hasEffect(D4CAddon.LOVE_TRAIN) || !carries(user) || D4CLoveTrainVessel.isCarrying(maid)) {
                    return "Love Train ran beside the maid never allowed";
                }
                return elapsed == REFUSED_TICKS ? allowAndPress() : null;
            }
            if (elapsed <= REFUSED_TICKS + HELD_TICKS) {
                if (charge.isOver() || LivingComponentAction.getCurEntityAction(stand) != charge) {
                    return "the charge beside the allowed maid dropped";
                }
                if (elapsed == REFUSED_TICKS + HELD_TICKS) {
                    AbilityInput.keyRelease(LOVE_TRAIN_KEY, user);
                }
                return null;
            }
            if (elapsed == REFUSED_TICKS + HELD_TICKS + 1) {
                boolean charging = !charge.isOver() && LivingComponentAction.getCurEntityAction(stand) == charge;
                if (charging || user.hasEffect(D4CAddon.LOVE_TRAIN) || !carries(user)) {
                    return "the released charge did not end without Love Train";
                }
                Reason reason = maidsReason();
                return start(helper, user) && D4CLoveTrainVessel.isCarrying(maid) && !carries(user) ? null
                        : "Love Train did not start on the allowed maid: " + reason;
            }
            if (elapsed <= REFUSED_TICKS + HELD_TICKS + 1 + CARRIED_TICKS) {
                return user.hasEffect(D4CAddon.LOVE_TRAIN) && D4CLoveTrainVessel.isCarrying(maid) ? null
                        : "Love Train on the allowed maid ended by itself";
            }
            boolean ended = stop(helper, user) && !D4CLoveTrainVessel.isCarrying(maid) && carries(user);
            finish();
            return ended ? null : "Love Train on the maid did not end and give the corpse back";
        }

        @Nullable
        private String allowAndPress() {
            D4CLoveTrainVessel.setAllowed(maid, true);
            String said = press();
            if (said != null || !AbilityInput.withConditionCheck(loveTrain, user)) {
                return "the press beside the allowed maid says " + said;
            }
            AbilityInput.keyPress(LOVE_TRAIN_KEY, loveTrain, user, new FriendlyByteBuf(Unpooled.buffer()),
                    InputMethod.HOLD, 0.0F, BufferingState.clickCanBuffer(), loveTrain.abilityId);
            charge = LivingComponentAction.getCurEntityAction(stand);
            return charge != null && charge.ability == loveTrain && charge.getPhase() == ActionPhase.BUTTON_CHARGE
                    ? null : "the press beside the allowed maid did not start the charge";
        }

        private void finish() {
            if (done) {
                return;
            }
            done = true;
            try {
                AbilityInput.keyRelease(LOVE_TRAIN_KEY, user);
                if (user.hasEffect(D4CAddon.LOVE_TRAIN)) {
                    stop(helper, user);
                }
                if (power.isSummoned()) {
                    power.getPowerType().forceUnsummon(user, power);
                }
            }
            finally {
                maid.discard();
                plain.discard();
            }
        }
    }

    // ------------------------------------------------------------------ the corpse

    @BeforeBatch(batch = "d4c_lt_manga_user_corpse")
    public static void userCorpseOn(ServerLevel level) {
        mangaOn();
    }

    @AfterBatch(batch = "d4c_lt_manga_user_corpse")
    public static void userCorpseOff(ServerLevel level) {
        mangaOff();
    }

    // the user's corpse goes into the vessel, which is forced into the role, and back to the user at the end
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_manga_user_corpse")
    public static void theUsersCorpseGoesIntoTheVesselAndBackToHim(GameTestHelper helper) {
        run(helper, () -> {
            ServerPlayer user = d4cUser(helper, "lt-ucorpse-user");
            D4CCorpseTestPlayers.giveWhole(user, 0);
            ServerPlayer vessel = playerVessel(helper, "lt-ucorpse-vessel", user, 3.0D);
            helper.assertTrue(start(helper, user), "Love Train did not start with a vessel beside the user");
            helper.assertTrue(!carries(user) && !carries(vessel) && D4CPhase2BService.ownsLoveTrainCorpse(user),
                    "the corpse did not leave the user for Love Train");
            helper.assertTrue(D4CLoveTrainVessel.isCarrying(vessel)
                            && D4CLoveTrainVessel.servingUser(vessel).filter(user.getUUID()::equals).isPresent()
                            && vessel.getUUID().equals(D4CLoveTrainManga.vesselOf(user)),
                    "the player beside the user was not made the vessel");
            assertCorpseIsOnlyThatOf(helper, user, vessel);
            helper.assertTrue(D4CLoveTrainManga.tracked(vessel), "the vessel is not tracked for mummification");
            helper.assertTrue(stop(helper, user), "Love Train did not stop");
            helper.assertTrue(carries(user) && !carries(vessel) && !D4CPhase2BService.ownsLoveTrainCorpse(user),
                    "the corpse did not go back to the user");
            helper.assertTrue(!D4CLoveTrainVessel.isCarrying(vessel) && D4CLoveTrainManga.vesselOf(user) == null
                            && !vessel.getPersistentData().hasUUID(D4CLoveTrainManga.SERVING),
                    "the vessel was not set free");

            helper.assertTrue(start(helper, user), "Love Train did not start again");
            // Love Train leads a blow away, so the death comes without one
            user.setHealth(0.0F);
            user.die(user.damageSources().generic());
            assertDeathCostOnePart(helper, user, user);
            helper.succeed();
        });
    }

    @BeforeBatch(batch = "d4c_lt_manga_vessel_corpse")
    public static void vesselCorpseOn(ServerLevel level) {
        mangaOn();
    }

    @AfterBatch(batch = "d4c_lt_manga_vessel_corpse")
    public static void vesselCorpseOff(ServerLevel level) {
        mangaOff();
    }

    // a corpse in the vessel (absorbed by a player, in a mob's hand) stays the vessel's: it goes back there at the end
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_manga_vessel_corpse")
    public static void theVesselsCorpseGoesBackToTheVessel(GameTestHelper helper) {
        run(helper, () -> {
            ServerPlayer user = d4cUser(helper, "lt-vcorpse-user");
            ServerPlayer vessel = playerVessel(helper, "lt-vcorpse-vessel", user, 3.0D);
            absorbAll(vessel);
            helper.assertTrue(start(helper, user), "Love Train did not start with the corpse in the vessel's body");
            helper.assertTrue(D4CSaintCorpse.absorbed(vessel).isEmpty() && !carries(user),
                    "Love Train did not take the absorbed corpse from the vessel");
            assertCorpseIsOnlyThatOf(helper, vessel, user);
            helper.assertTrue(stop(helper, user), "Love Train did not stop");
            helper.assertTrue(D4CSaintCorpse.absorbedAll(vessel) && !carries(user)
                            && D4CSaintCorpse.absorbed(user).isEmpty(),
                    "the absorbed corpse did not go back into the vessel: vessel " + D4CSaintCorpse.absorbed(vessel)
                            + ", user carries " + carries(user));
            vessel.discard();
            Husk husk = husk(helper, user, 3.0D, false, STAND_IN);
            var heart = D4CAddon.SAINT_CORPSE_HEART.get();
            D4CCorpseTestPlayers.giveWhole(helper, husk, heart);
            var body = D4CSaintCorpse.absorbed(husk);
            helper.assertTrue(start(helper, user), "Love Train did not start with the last part in a mob's hand");
            helper.assertTrue(husk.getMainHandItem().isEmpty() && D4CLoveTrainVessel.isCarrying(husk)
                            && D4CSaintCorpse.absorbed(husk).equals(body),
                    "Love Train did not take the heart from the mob's hand, or took something out of its body");
            helper.assertTrue(stop(helper, user), "Love Train did not stop");
            helper.assertTrue(husk.getMainHandItem().is(heart) && !carries(user) && D4CSaintCorpse.absorbed(husk).equals(body),
                    "the heart did not go back into the mob's hand: " + husk.getMainHandItem());

            helper.assertTrue(start(helper, user), "Love Train did not start again with the heart in the mob's hand");
            assertCorpseIsOnlyThatOf(helper, husk, user);
            husk.hurt(husk.damageSources().generic(), 1000.0F);
            assertDeathCostOnePart(helper, husk, user);
            husk.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_manga_occupied")
    public static void aVesselWithItsOldHandFullKeepsTheOthers(GameTestHelper helper) {
        run(helper, () -> {
            mangaOn();
            try {
                D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
                    ServerPlayer user = d4cUser(helper, "lt-full-hand");
                    Husk husk = husk(helper, user, 3.0D, false, STAND_IN);
                    try {
                        D4CCorpseTestPlayers.giveWhole(helper, husk, D4CAddon.SAINT_CORPSE_HEART.get());
                        helper.assertTrue(start(helper, user) && husk.getMainHandItem().isEmpty(),
                                "setup: the hand did not lend the heart");
                        husk.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STICK));
                        husk.hurt(husk.damageSources().generic(), 1000.0F);
                        helper.assertTrue(husk.getMainHandItem().is(Items.STICK)
                                        && D4CNpcCustody.countParts(husk) == D4CSaintCorpse.parts().size() - 1,
                                "the loan displaced the stick or lost more than one part");
                        assertDeathCostOnePart(helper, husk, user);
                    } finally {
                        husk.discard();
                        helper.getLevel().getEntitiesOfClass(ItemEntity.class, husk.getBoundingBox().inflate(4),
                                drop -> D4CSaintCorpse.isCorpse(drop.getItem())).forEach(Entity::discard);
                    }
                });
            } finally {
                mangaOff();
            }
            helper.succeed();
        });
    }

    // Love Train is over, and whoever its corpse was from lives with one part less.
    private static void assertDeathCostOnePart(GameTestHelper helper, LivingEntity holder, ServerPlayer user) {
        List<ItemEntity> fallen = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                holder.getBoundingBox().inflate(4.0D), drop -> D4CSaintCorpse.isCorpse(drop.getItem()));
        List<ItemStack> carried = new ArrayList<>();
        if (holder instanceof ServerPlayer player) {
            carried.addAll(player.getInventory().items);
        }
        else {
            holder.getHandSlots().forEach(carried::add);
        }
        long kept = D4CSaintCorpse.absorbed(holder).size()
                + carried.stream().filter(stack -> D4CSaintCorpse.isPart(stack.getItem())).count();
        helper.assertTrue(holder.isAlive() && !user.hasEffect(D4CAddon.LOVE_TRAIN) && (holder == user || !carries(user))
                        && fallen.size() == 1 && kept == D4CSaintCorpse.parts().size() - 1,
                "the death did not cost " + holder.getName().getString() + " one part of the corpse: alive "
                        + holder.isAlive() + ", kept " + kept + ", fallen " + fallen + ", Love Train "
                        + user.hasEffect(D4CAddon.LOVE_TRAIN));
        fallen.forEach(ItemEntity::discard);
    }

    // One corpse, one holder (R775): whoever Love Train took it from.
    private static void assertCorpseIsOnlyThatOf(GameTestHelper helper, LivingEntity holder, LivingEntity other) {
        helper.assertTrue(SaintCorpseHolders.isStandUserWithAll(holder) && !SaintCorpseHolders.isStandUserWithAll(other),
                "the corpse of the running Love Train counts for " + holder.getName().getString() + ": "
                        + SaintCorpseHolders.isStandUserWithAll(holder) + ", for " + other.getName().getString() + ": "
                        + SaintCorpseHolders.isStandUserWithAll(other));
    }

    // ------------------------------------------------------------------ the tether (SBR 81)

    @BeforeBatch(batch = "d4c_lt_manga_tether")
    public static void tetherOn(ServerLevel level) {
        mangaOn();
    }

    @AfterBatch(batch = "d4c_lt_manga_tether")
    public static void tetherOff(ServerLevel level) {
        mangaOff();
    }

    // beyond the vessel radius the vessel pulls its user toward it; Love Train ends after the grace (100 ticks)
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_manga_tether")
    public static void theVesselDragsItsUserAndEndsLoveTrainAfterTheGrace(GameTestHelper helper) {
        run(helper, () -> {
            ServerPlayer user = d4cUser(helper, "lt-tether-user");
            D4CCorpseTestPlayers.giveWhole(user, 0);
            Husk vessel = husk(helper, user, 3.0D, false, STAND_IN);
            helper.assertTrue(start(helper, user), "Setup: Love Train did not start");
            double radius = D4CConfig.loveTrainVesselRadius();
            double away = (radius + D4CConfig.loveTrainTetherBreakRadius()) / 2.0D;
            vessel.teleportTo(user.getX() + away, user.getY(), user.getZ());
            int[] tick = {0};
            int[] endedAt = {-1};
            boolean[] pulled = {false};
            helper.onEachTick(() -> {
                if (endedAt[0] >= 0) {
                    return;
                }
                tick[0]++;
                user.setDeltaMovement(Vec3.ZERO);
                user.doTick();
                // the user stays where he is (a server player does not move himself); the pull is his motion
                if (user.getDeltaMovement().x > 0.1D) {
                    pulled[0] = true;
                }
                if (!user.hasEffect(D4CAddon.LOVE_TRAIN)) {
                    endedAt[0] = tick[0];
                }
            });
            helper.succeedWhen(() -> {
                helper.assertTrue(endedAt[0] >= 0, "Love Train still runs at tick " + tick[0]);
                int grace = D4CConfig.loveTrainTetherGraceTicks();
                // checks fall every 10 ticks of the user's own count, so the first may come on any of the first 10
                helper.assertTrue(endedAt[0] > grace - D4CLoveTrainManga.USER_CHECK_TICKS
                                && endedAt[0] <= grace + D4CLoveTrainManga.USER_CHECK_TICKS,
                        "Love Train ended at tick " + endedAt[0] + " beyond the radius, not after the grace " + grace);
                helper.assertTrue(pulled[0], "the vessel never pulled its user toward it");
                helper.assertTrue(carries(user) && !D4CLoveTrainVessel.isCarrying(vessel),
                        "the corpse did not go back to the user when the tether broke");
                vessel.discard();
            });
        });
    }

    @BeforeBatch(batch = "d4c_lt_manga_break")
    public static void breakOn(ServerLevel level) {
        mangaOn();
    }

    @AfterBatch(batch = "d4c_lt_manga_break")
    public static void breakOff(ServerLevel level) {
        mangaOff();
    }

    // beyond the break radius (16) Love Train ends at the next check, without a grace
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_manga_break")
    public static void loveTrainEndsAtOnceBeyondTheBreakRadius(GameTestHelper helper) {
        run(helper, () -> {
            ServerPlayer user = d4cUser(helper, "lt-break-user");
            D4CCorpseTestPlayers.giveWhole(user, 0);
            Husk vessel = husk(helper, user, 3.0D, false, STAND_IN);
            helper.assertTrue(start(helper, user), "Setup: Love Train did not start");
            vessel.teleportTo(user.getX() + D4CConfig.loveTrainTetherBreakRadius() + 2.0D, user.getY(), user.getZ());
            int[] tick = {0};
            int[] endedAt = {-1};
            helper.onEachTick(() -> {
                if (endedAt[0] >= 0) {
                    return;
                }
                tick[0]++;
                user.doTick();
                if (!user.hasEffect(D4CAddon.LOVE_TRAIN)) {
                    endedAt[0] = tick[0];
                }
            });
            helper.succeedWhen(() -> {
                helper.assertTrue(endedAt[0] >= 0, "Love Train still runs at tick " + tick[0]);
                helper.assertTrue(endedAt[0] <= D4CLoveTrainManga.USER_CHECK_TICKS,
                        "Love Train beyond the break radius ended only at tick " + endedAt[0]);
                helper.assertTrue(carries(user), "the corpse did not go back to the user");
                vessel.discard();
            });
        });
    }

    @BeforeBatch(batch = "d4c_lt_manga_vessel_lost")
    public static void lostOn(ServerLevel level) {
        mangaOn();
    }

    @AfterBatch(batch = "d4c_lt_manga_vessel_lost")
    public static void lostOff(ServerLevel level) {
        mangaOff();
    }

    // the vessel's death ends Love Train at once; losing Ticket to Ride ends it at the next check
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_manga_vessel_lost")
    public static void theVesselsDeathOrLossOfTicketToRideEndsLoveTrain(GameTestHelper helper) {
        run(helper, () -> {
            ServerPlayer user = d4cUser(helper, "lt-lost-user");
            D4CCorpseTestPlayers.giveWhole(user, 0);
            Husk dying = husk(helper, user, 3.0D, false, STAND_IN);
            helper.assertTrue(start(helper, user), "Setup: Love Train did not start");
            dying.kill();
            helper.assertTrue(!user.hasEffect(D4CAddon.LOVE_TRAIN) && carries(user),
                    "the vessel's death did not end Love Train at once");
            Husk vessel = husk(helper, user, 3.0D, false, STAND_IN);
            helper.assertTrue(start(helper, user), "Setup: Love Train did not start again");
            PowerClass.STAND.get(vessel).setStand(D4CAddon.D4C.get());
            int[] tick = {0};
            helper.onEachTick(() -> {
                tick[0]++;
                user.doTick();
            });
            helper.succeedWhen(() -> {
                helper.assertTrue(!user.hasEffect(D4CAddon.LOVE_TRAIN),
                        "Love Train still runs on a vessel without Ticket to Ride at tick " + tick[0]);
                helper.assertTrue(tick[0] <= D4CLoveTrainManga.USER_CHECK_TICKS + 1 && carries(user),
                        "the loss of Ticket to Ride ended Love Train late (tick " + tick[0] + ") or kept the corpse");
                vessel.discard();
            });
        });
    }

    // ------------------------------------------------------------------ ends from the user's side

    @BeforeBatch(batch = "d4c_lt_manga_leave")
    public static void leaveOn(ServerLevel level) {
        mangaOn();
    }

    @AfterBatch(batch = "d4c_lt_manga_leave")
    public static void leaveOff(ServerLevel level) {
        mangaOff();
    }

    // the user logging out ends Love Train and gives the vessel's corpse back to it before he is saved; the user's
    // death gives it back the same way, and a vessel logging out ends Love Train too
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_manga_leave")
    public static void theUsersLogoutOrDeathAndTheVesselsLogoutEndLoveTrain(GameTestHelper helper) {
        run(helper, () -> {
            ServerPlayer user = d4cUser(helper, "lt-leave-user");
            ServerPlayer vessel = playerVessel(helper, "lt-leave-vessel", user, 3.0D);
            D4CCorpseTestPlayers.giveWhole(vessel, 0);
            helper.assertTrue(start(helper, user) && !carries(vessel), "Setup: Love Train did not start");
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(user));
            helper.assertTrue(!user.hasEffect(D4CAddon.LOVE_TRAIN) && carries(vessel) && !carries(user),
                    "the user's logout did not end Love Train and give the vessel its corpse back");
            helper.assertTrue(start(helper, user) && !carries(vessel), "Setup: Love Train did not start again");
            NeoForge.EVENT_BUS.post(new LivingDeathEvent(user, user.damageSources().generic()));
            helper.assertTrue(carries(vessel) && !carries(user) && !D4CLoveTrainVessel.isCarrying(vessel),
                    "the user's death did not give the vessel its corpse back");
            user.removeEffect(D4CAddon.LOVE_TRAIN);
            helper.assertTrue(start(helper, user) && !carries(vessel), "Setup: Love Train did not start a third time");
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(vessel));
            helper.assertTrue(!user.hasEffect(D4CAddon.LOVE_TRAIN) && carries(vessel),
                    "the vessel's logout did not end Love Train and give it its corpse back");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_veto_eject")
    public static void vesselCannotEjectItsOwnDisc(GameTestHelper helper) {
        withLinkedPlayerVessel(helper, (user, vessel) ->
                assertItemRefused(helper, user, vessel, new ItemStack(ModItems.STAND_EJECT_ONE_TIME.get())));
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_veto_swap")
    public static void vesselCannotSwapItsOwnStandDisc(GameTestHelper helper) {
        withLinkedPlayerVessel(helper, (user, vessel) -> assertItemRefused(helper, user, vessel,
                StandDiscItem.withStand(new StandInstance(D4CAddon.D4C.get()))));
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_veto_reroll")
    public static void vesselCannotRerollItsOwnStandThroughContextualReplace(GameTestHelper helper) {
        withLinkedPlayerVessel(helper, (user, vessel) -> {
            Status status = StandPowerTransitions.replace(PowerClass.STAND.get(vessel), STAND_IN,
                    new StandInstance(D4CAddon.D4C.get()),
                    new TransitionContext(D4CAddon.id("test_self_reroll"), vessel)).status();
            helper.assertTrue(status == Status.VETOED, "The vessel's contextual reroll returned " + status);
            assertStillCarrying(helper, user, vessel);
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_veto_remove")
    public static void vesselCannotUseItsOwnStandRemover(GameTestHelper helper) {
        withLinkedPlayerVessel(helper, (user, vessel) ->
                assertItemRefused(helper, user, vessel, new ItemStack(ModItems.STAND_REMOVER_ONE_TIME.get())));
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_veto_full_reset")
    public static void vesselCannotUseItsOwnStandFullClear(GameTestHelper helper) {
        withLinkedPlayerVessel(helper, (user, vessel) ->
                assertItemRefused(helper, user, vessel, new ItemStack(ModItems.STAND_FULL_CLEAR_ONE_TIME.get())));
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_veto_maid_owner")
    public static void maidOwnerCannotChangeHerTicketToRideDiscSlot(GameTestHelper helper) {
        withLinkedMaidDisc(helper, (owner, maid) -> {
            StandPower discSlot = maidDiscPower(maid);
            Status removal = StandPowerTransitions.clear(discSlot, maidDiscContext("put_down", owner)).status();
            helper.assertTrue(removal == Status.VETOED, "The MiH owner's disc clear returned " + removal);
            Status swap = StandPowerTransitions.replace(discSlot, STAND_IN,
                    StandInstance.fromExistingStandId(ResourceLocation.fromNamespaceAndPath("jojo_ripples", "the_world")),
                    maidDiscContext("swap", owner)).status();
            helper.assertTrue(swap == Status.VETOED, "The MiH owner's disc swap returned " + swap);
            assertStillCarrying(helper, owner, maid);
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_veto_forced_actor")
    public static void anotherActorCanExtractTicketToRideAndEndLoveTrain(GameTestHelper helper) {
        withLinkedMaidDisc(helper, (owner, maid) -> {
            StandPower discSlot = maidDiscPower(maid);
            assertMaidOwnerClearVeto(helper, owner, discSlot);
            Status unrelatedActor = StandPowerTransitions.extract(discSlot, STAND_IN,
                    new TransitionContext(ResourceLocation.fromNamespaceAndPath("rotp_whitesnake", "remove_stand_disc"),
                            owner)).status();
            helper.assertTrue(unrelatedActor == Status.APPLIED,
                    "A forced extraction by another entity returned " + unrelatedActor);
            assertEndsAfterStandLoss(helper, owner, maid);
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_veto_actorless_whitesnake")
    public static void whitesnakesLegacyExtractionCanEndLoveTrain(GameTestHelper helper) {
        withLinkedPlayerVessel(helper, (user, vessel) -> {
            assertSelfClearVeto(helper, vessel);
            Status status = StandPowerTransitions.extract(PowerClass.STAND.get(vessel), STAND_IN).status();
            helper.assertTrue(status == Status.APPLIED, "The actorless Whitesnake extraction returned " + status);
            assertEndsAfterStandLoss(helper, user, vessel);
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_veto_forced_replace")
    public static void whitesnakesLegacyReplacementCanEndLoveTrain(GameTestHelper helper) {
        withLinkedPlayerVessel(helper, (user, vessel) -> {
            assertSelfClearVeto(helper, vessel);
            Status status = StandPowerTransitions.replace(PowerClass.STAND.get(vessel), STAND_IN,
                    new StandInstance(D4CAddon.D4C.get())).status();
            helper.assertTrue(status == Status.APPLIED, "Whitesnake's actorless Stand replacement returned " + status);
            assertEndsAfterStandLoss(helper, user, vessel);
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_veto_admin")
    public static void adminStandRemovalStillEndsLoveTrain(GameTestHelper helper) {
        withLinkedHuskVessel(helper, (user, vessel) -> {
            assertSelfClearVeto(helper, vessel);
            var server = helper.getLevel().getServer();
            var source = server.createCommandSourceStack().withLevel(helper.getLevel()).withSuppressedOutput();
            server.getCommands().performPrefixedCommand(source, JojoMod.MOD_ID + " stand remove " + vessel.getUUID());
            helper.assertTrue(!PowerClass.STAND.get(vessel).hasPower(), "The operator's Stand removal did not apply");
            assertEndsAfterStandLoss(helper, user, vessel);
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_veto_death")
    public static void vesselDeathStillEndsLoveTrainImmediately(GameTestHelper helper) {
        withLinkedHuskVessel(helper, (user, vessel) -> {
            assertSelfClearVeto(helper, vessel);
            vessel.kill();
            assertReleased(helper, user, vessel);
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_veto_same_and_exit")
    public static void vesselCanKeepTheSameStandAndEjectAfterLoveTrainEnds(GameTestHelper helper) {
        withLinkedPlayerVessel(helper, (user, vessel) -> {
            assertSelfClearVeto(helper, vessel);
            StandPower power = PowerClass.STAND.get(vessel);
            var sameStand = power.getStandInstance().orElseThrow();
            var context = new TransitionContext(D4CAddon.id("test_same_stand"), vessel);
            Status same = StandPowerTransitions.replace(power, STAND_IN, sameStand, context).status();
            helper.assertTrue(same == Status.APPLIED, "A replacement keeping Ticket to Ride returned " + same);
            assertStillCarrying(helper, user, vessel);
            helper.assertTrue(stop(helper, user), "The user could not end Love Train");
            Status ejected = StandPowerTransitions.extract(power, STAND_IN, context).status();
            helper.assertTrue(ejected == Status.APPLIED, "Self-extraction after Love Train returned " + ejected);
            assertReleased(helper, user, vessel);
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_veto_other_slot")
    public static void maidCanChangeAStandSlotThatDoesNotHoldTicketToRide(GameTestHelper helper) {
        withLinkedMaidDisc(helper, (owner, maid) -> {
            assertMaidOwnerClearVeto(helper, owner, maidDiscPower(maid));
            var self = new TransitionContext(D4CAddon.id("test_self_clear"), maid);
            if (HAS_STAND_SLOTS) {
                Status status = StandPowerTransitions.clear(PowerClass.STAND.get(maid), self).status();
                helper.assertTrue(status == Status.APPLIED, "Clearing the unrelated Stand slot returned " + status);
            }
            else {
                var query = new TransitionQuery(Operation.CLEAR, self, maid, new StandInstance(D4CAddon.D4C.get()));
                helper.assertTrue(!D4CStandTransitionVetoes.vetoes(query), "The unrelated Stand's preflight was refused");
            }
            assertStillCarrying(helper, owner, maid);
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_veto_maid_unattributed")
    public static void miHPutDownWithOnlyTheMaidAsActorCanEndLoveTrain(GameTestHelper helper) {
        withLinkedMaidDisc(helper, (owner, maid) -> {
            StandPower discSlot = maidDiscPower(maid);
            assertMaidOwnerClearVeto(helper, owner, discSlot);
            Status status = StandPowerTransitions.clear(discSlot, maidDiscContext("put_down", maid)).status();
            helper.assertTrue(status == Status.APPLIED, "MiH's put-down without the initiating owner returned " + status);
            assertEndsAfterStandLoss(helper, owner, maid);
        });
    }

    static void withLinkedPlayerVessel(GameTestHelper helper, BiConsumer<ServerPlayer, ServerPlayer> test) {
        runTransition(helper, () -> {
            ServerPlayer user = userWithCorpse(helper);
            ServerPlayer vessel = playerVessel(helper, "lt-transition-vessel", user, 3.0D);
            testLinked(helper, user, vessel, test);
        });
    }

    static void withLinkedHuskVessel(GameTestHelper helper, BiConsumer<ServerPlayer, Husk> test) {
        runTransition(helper, () -> {
            ServerPlayer user = userWithCorpse(helper);
            Husk vessel = husk(helper, user, 3.0D, false, STAND_IN);
            try {
                testLinked(helper, user, vessel, test);
            }
            finally {
                vessel.discard();
            }
        });
    }

    private static void withLinkedMaidDisc(GameTestHelper helper, BiConsumer<ServerPlayer, Wolf> test) {
        runTransition(helper, () -> {
            ServerPlayer user = userWithCorpse(helper);
            Wolf maid = EntityType.WOLF.create(helper.getLevel());
            helper.assertTrue(maid != null, "Setup: no mock maid");
            maid.moveTo(user.getX() + 3.0D, user.getY(), user.getZ(), 0.0F, 0.0F);
            maid.setNoAi(true);
            maid.tame(user);
            maid.addTag(TEST_MAID);
            helper.getLevel().addFreshEntity(maid);
            try {
                PowerClass.STAND.attachPower(maid);
                if (HAS_STAND_SLOTS) {
                    helper.assertTrue(StandPowerTransitions.insert(PowerClass.STAND.get(maid),
                                    new StandInstance(D4CAddon.D4C.get())).applied(),
                            "Setup: the mock maid has no primary Stand");
                    helper.assertTrue((boolean) standSlotsCall("enable",
                                    new Class<?>[] {LivingEntity.class, ResourceLocation.class, int.class},
                                    maid, D4CAddon.id("test_maid_slots"), 1),
                            "Setup: the mock maid has no disc slot");
                    helper.assertTrue(maidDiscPower(maid).getStandInstance().isEmpty(),
                            "Setup: the mock maid's disc slot is not empty");
                }
                helper.assertTrue(StandPowerTransitions.insert(maidDiscPower(maid),
                                StandInstance.fromExistingStandId(STAND_IN)).applied(),
                        "Setup: could not put Ticket to Ride in the mock maid's disc slot");
                D4CLoveTrainVessel.setAllowed(maid, true);
                var canServe = D4CLoveTrainVessel.canServe(maid, user);
                helper.assertTrue(canServe.ok(), "Ticket to Ride in an allowed maid's disc slot was refused: "
                        + canServe.reason());
                testLinked(helper, user, maid, test);
            }
            finally {
                maid.discard();
            }
        });
    }

    private static boolean hasStandSlots() {
        try {
            Class.forName(STAND_SLOTS);
            return true;
        }
        catch (ClassNotFoundException absentOnOldCore) {
            return false;
        }
    }

    private static StandPower maidDiscPower(Wolf maid) {
        if (!HAS_STAND_SLOTS) {
            return PowerClass.STAND.get(maid);
        }
        return (StandPower) standSlotsCall("power", new Class<?>[] {LivingEntity.class, int.class}, maid, 1);
    }

    private static Object standSlotsCall(String name, Class<?>[] types, Object... arguments) {
        try {
            return Class.forName(STAND_SLOTS).getMethod(name, types).invoke(null, arguments);
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException("The core's StandSlots fixture failed", e);
        }
    }

    private static void runTransition(GameTestHelper helper, Runnable test) {
        run(helper, () -> {
            mangaOn();
            try {
                test.run();
                helper.succeed();
            }
            finally {
                mangaOff();
            }
        });
    }

    private static ServerPlayer userWithCorpse(GameTestHelper helper) {
        ServerPlayer user = d4cUser(helper, "lt-transition-user");
        D4CCorpseTestPlayers.giveWhole(user, 0);
        return user;
    }

    private static <T extends LivingEntity> void testLinked(GameTestHelper helper, ServerPlayer user, T vessel,
            BiConsumer<ServerPlayer, T> test) {
        helper.assertTrue(start(helper, user), "Setup: Love Train did not start");
        try {
            assertStillCarrying(helper, user, vessel);
            test.accept(user, vessel);
        }
        finally {
            if (user.hasEffect(D4CAddon.LOVE_TRAIN)) {
                stop(helper, user);
            }
        }
    }

    private static TransitionContext maidDiscContext(String action, LivingEntity actor) {
        return new TransitionContext(ResourceLocation.fromNamespaceAndPath("rotp_maid_in_heaven", action), actor);
    }

    private static void assertItemRefused(GameTestHelper helper, ServerPlayer user, ServerPlayer vessel, ItemStack stack) {
        vessel.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var item = stack.getItem();
        var result = item.use(helper.getLevel(), vessel, InteractionHand.MAIN_HAND);
        helper.assertTrue(result.getResult() == InteractionResult.FAIL, "The vessel used " + item);
        helper.assertTrue(stack.getCount() == 1, "A refused transition consumed the item");
        assertStillCarrying(helper, user, vessel);
    }

    private static void assertMaidOwnerClearVeto(GameTestHelper helper, ServerPlayer owner, StandPower discSlot) {
        Status status = StandPowerTransitions.clear(discSlot, maidDiscContext("put_down", owner)).status();
        helper.assertTrue(status == Status.VETOED, "The MiH owner control returned " + status);
    }

    private static void assertSelfClearVeto(GameTestHelper helper, LivingEntity vessel) {
        Status status = StandPowerTransitions.clear(PowerClass.STAND.get(vessel),
                new TransitionContext(D4CAddon.id("test_self_clear"), vessel)).status();
        helper.assertTrue(status == Status.VETOED, "The self-clear control returned " + status);
    }

    private static void assertStillCarrying(GameTestHelper helper, ServerPlayer user, LivingEntity vessel) {
        checkVesselStandOnUserTick(user);
        helper.assertTrue(user.hasEffect(D4CAddon.LOVE_TRAIN) && D4CLoveTrainVessel.isCarrying(vessel)
                        && D4CLoveTrainManga.hasTicketToRide(vessel) && !carries(user),
                "The vessel lost Ticket to Ride or Love Train stopped carrying the corpse");
    }

    private static void assertEndsAfterStandLoss(GameTestHelper helper, ServerPlayer user, LivingEntity vessel) {
        helper.assertTrue(!D4CLoveTrainManga.hasTicketToRide(vessel), "The forced transition kept Ticket to Ride");
        checkVesselStandOnUserTick(user);
        assertReleased(helper, user, vessel);
    }

    private static void checkVesselStandOnUserTick(ServerPlayer user) {
        int interval = D4CLoveTrainManga.USER_CHECK_TICKS;
        user.tickCount += interval - user.tickCount % interval;
        D4CLoveTrainManga.tickUser(user);
    }

    private static void assertReleased(GameTestHelper helper, ServerPlayer user, LivingEntity vessel) {
        helper.assertTrue(!user.hasEffect(D4CAddon.LOVE_TRAIN) && !D4CLoveTrainVessel.isCarrying(vessel) && carries(user),
                "Love Train did not end and return the corpse");
    }

    // ------------------------------------------------------------------ mummification

    @BeforeBatch(batch = "d4c_lt_manga_mummy")
    public static void mummyOn(ServerLevel level) {
        mangaOn();
    }

    @AfterBatch(batch = "d4c_lt_manga_mummy")
    public static void mummyOff(ServerLevel level) {
        mangaOff();
    }

    // stages at 1, 3, 6 and 10 minutes of carrying; a player also gets Slowness, Mining Fatigue and, from stage 2,
    // Darkness; the shell gives armor; stage 4 stuns without damage and drops to stage 3 at half the buildup rate
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_manga_mummy")
    public static void mummificationStagesNeverKillAndRecedeAtHalfSpeed(GameTestHelper helper) {
        run(helper, () -> {
            ServerPlayer user = d4cUser(helper, "lt-mummy-user");
            D4CCorpseTestPlayers.giveWhole(user, 0);
            ServerPlayer vessel = playerVessel(helper, "lt-mummy-vessel", user, 3.0D);
            helper.assertTrue(start(helper, user), "Setup: Love Train did not start");
            int[] stages = D4CConfig.mummificationStageTicks();
            helper.assertTrue(stages[0] == 1200 && stages[1] == 3600 && stages[2] == 7200 && stages[3] == 12000,
                    "the stages are not at 1, 3, 6 and 10 minutes: " + java.util.Arrays.toString(stages));
            double armor = vessel.getAttributeValue(Attributes.ARMOR);
            List<int[]> steps = List.of(new int[] {stages[0] - 40, 0}, new int[] {stages[0] - 20, 1},
                    new int[] {stages[1] - 20, 2}, new int[] {stages[2] - 20, 3}, new int[] {stages[3] - 20, 4});
            for (int[] step : steps) {
                vessel.getPersistentData().putInt(D4CLoveTrainManga.EXPOSURE, step[0]);
                float before = vessel.getHealth();
                D4CLoveTrainManga.update(vessel);
                int stage = step[1];
                helper.assertTrue(stage != 4 || vessel.getHealth() == before,
                        "Entering stage 4 harmed the vessel: health " + before + " -> " + vessel.getHealth());
                helper.assertTrue(D4CLoveTrainManga.exposure(vessel) == step[0] + 20,
                        "carrying did not add 20 ticks: " + D4CLoveTrainManga.exposure(vessel));
                helper.assertTrue(D4CLoveTrainVessel.mummificationStage(vessel) == stage,
                        "exposure " + (step[0] + 20) + " is stage " + D4CLoveTrainVessel.mummificationStage(vessel)
                                + ", not " + stage);
                var effect = vessel.getEffect(D4CAddon.MUMMIFICATION);
                helper.assertTrue(stage == 0 ? effect == null : effect != null && effect.getAmplifier() == stage - 1,
                        "stage " + stage + " has the effect " + effect);
                helper.assertTrue(stage == 0 || amplifier(vessel, MobEffects.MOVEMENT_SLOWDOWN) == stage - 1
                                && amplifier(vessel, MobEffects.DIG_SLOWDOWN) == stage - 1,
                        "stage " + stage + " has no player Slowness / Mining Fatigue of its level");
                helper.assertTrue(vessel.hasEffect(MobEffects.DARKNESS) == stage >= 2,
                        "stage " + stage + " Darkness " + vessel.hasEffect(MobEffects.DARKNESS));
                helper.assertTrue(vessel.hasEffect(ModStatusEffects.STUN) == stage >= 4,
                        "stage " + stage + " stun " + vessel.hasEffect(ModStatusEffects.STUN));
                helper.assertTrue(stage < 3 || vessel.getAttributeValue(Attributes.ARMOR) >= armor + 4.0D,
                        "the shell gives no armor at stage " + stage);
            }
            vessel.setHealth(1.0F);
            for (int update = 0; update < 3; update++) {
                vessel.invulnerableTime = 0;
                D4CLoveTrainManga.update(vessel);
            }
            helper.assertTrue(vessel.isAlive() && vessel.getHealth() == 1.0F
                            && D4CLoveTrainManga.exposure(vessel) == stages[3],
                    "the last stage harmed the vessel or passed its cap: health " + vessel.getHealth() + ", exposure "
                            + D4CLoveTrainManga.exposure(vessel));
            helper.assertTrue(stop(helper, user), "Love Train did not stop");
            D4CLoveTrainManga.update(vessel);
            helper.assertTrue(D4CLoveTrainManga.exposure(vessel) == stages[3] - 10,
                    "after the end it did not recede by 10 per update: " + D4CLoveTrainManga.exposure(vessel));
            vessel.getPersistentData().putInt(D4CLoveTrainManga.EXPOSURE, 10);
            D4CLoveTrainManga.update(vessel);
            helper.assertTrue(D4CLoveTrainManga.exposure(vessel) == 0 && !vessel.hasEffect(D4CAddon.MUMMIFICATION)
                            && !D4CLoveTrainManga.tracked(vessel),
                    "a recovered vessel keeps its mummification");
            vessel.teleportTo(user.getX() + D4CConfig.loveTrainVesselRadius() + 1.0D, user.getY(), user.getZ());
            Husk mob = husk(helper, user, 4.0D, true, STAND_IN);
            try {
                helper.assertTrue(start(helper, user) && D4CLoveTrainVessel.isCarrying(mob),
                        "Setup: the mob did not become the vessel");
                mob.getPersistentData().putInt(D4CLoveTrainManga.EXPOSURE, stages[3] - 20);
                D4CLoveTrainManga.update(mob);
                helper.assertTrue(mob.hasEffect(ModStatusEffects.STUN) && mob.isNoAi()
                                && !mob.hasEffect(MobEffects.DARKNESS) && mob.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                        "A stage IV mob should be stunned without AI, slowed and without Darkness");
            }
            finally {
                stop(helper, user);
                mob.discard();
            }
            helper.succeed();
        });
    }

    @BeforeBatch(batch = "d4c_wave_blackout")
    public static void blackoutOn(ServerLevel level) {
        mangaOn();
    }

    @AfterBatch(batch = "d4c_wave_blackout")
    public static void blackoutOff(ServerLevel level) {
        mangaOff();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT + 240, batch = "d4c_wave_blackout")
    public static void releasedVesselRecoversFromDarknessBeforeMummification(GameTestHelper helper) {
        run(helper, () -> {
            ServerPlayer user = d4cUser(helper, "lt-blackout-user");
            D4CCorpseTestPlayers.giveWhole(user, 0);
            ServerPlayer vessel = playerVessel(helper, "lt-blackout-vessel", user, 3.0D);
            vessel.setNoGravity(true);
            helper.assertTrue(start(helper, user), "Setup: Love Train did not start");
            vessel.getPersistentData().putInt(D4CLoveTrainManga.EXPOSURE, D4CConfig.mummificationStageTicks()[3] - 20);
            D4CLoveTrainManga.update(vessel);
            helper.assertTrue(D4CLoveTrainVessel.isCarrying(vessel)
                            && D4CLoveTrainVessel.mummificationStage(vessel) == 4
                            && vessel.hasEffect(MobEffects.DARKNESS),
                    "Setup: the active stage 4 vessel has no Darkness");
            helper.assertTrue(stop(helper, user) && !D4CLoveTrainVessel.isCarrying(vessel),
                    "Setup: Love Train did not release the vessel");

            helper.onEachTick(() -> D4CCorpseTestPlayers.ticks(vessel, 1));
            helper.runAfterDelay(20 * 10, () -> helper.assertTrue(vessel.hasEffect(MobEffects.DARKNESS),
                    "Vessel Darkness wore off in less than 10 seconds"));
            helper.runAfterDelay(20 * 20, () -> {
                helper.assertTrue(!vessel.hasEffect(MobEffects.DARKNESS),
                        "Vessel Darkness still lingers 20 seconds after Love Train released the vessel");
                helper.assertTrue(D4CLoveTrainVessel.mummificationStage(vessel) == 3
                                && amplifier(vessel, D4CAddon.MUMMIFICATION) == 2
                                && amplifier(vessel, MobEffects.MOVEMENT_SLOWDOWN) == 2
                                && amplifier(vessel, MobEffects.DIG_SLOWDOWN) == 2,
                        "The other stage 3 effects did not survive the blackout recovery");
                vessel.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 35, 1));
                helper.runAfterDelay(20, () -> {
                    helper.assertTrue(amplifier(vessel, MobEffects.DARKNESS) == 1,
                            "Mummification recovery removed Darkness from another source");
                    helper.succeed();
                });
            });
        });
    }

    // stage 4 is unconsciousness: the vessel's Stand key neither calls its Stand nor puts it away; stage 3 still does
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_manga_mummy")
    public static void anUnconsciousVesselCannotCallItsStand(GameTestHelper helper) {
        run(helper, () -> {
            ServerPlayer user = d4cUser(helper, "lt-stun-user");
            D4CCorpseTestPlayers.giveWhole(user, 0);
            ServerPlayer vessel = playerVessel(helper, "lt-stun-vessel", user, 3.0D);
            StandPower power = PowerClass.STAND.get(vessel);
            int[] stages = D4CConfig.mummificationStageTicks();
            try {
                helper.assertTrue(start(helper, user), "Setup: Love Train did not start");
                vessel.getPersistentData().putInt(D4CLoveTrainManga.EXPOSURE, stages[3] - 20);
                D4CLoveTrainManga.update(vessel);
                helper.assertTrue(D4CLoveTrainManga.mummificationStage(vessel) == 4
                                && vessel.hasEffect(ModStatusEffects.STUN) && !power.isSummoned(),
                        "Setup: the vessel is not an unconscious stage 4 vessel with its Stand away");
                power.getPowerType().onUserSummonCommand(vessel, power);
                helper.assertTrue(!power.isSummoned(), "An unconscious stage 4 vessel called its Stand");
                vessel.getPersistentData().putInt(D4CLoveTrainManga.EXPOSURE, stages[2] - 20);
                D4CLoveTrainManga.update(vessel);
                power.getPowerType().onUserSummonCommand(vessel, power);
                var summoned = power.getSummonedStandEntity();
                helper.assertTrue(D4CLoveTrainManga.mummificationStage(vessel) == 3 && summoned != null,
                        "A stage 3 vessel could not call its Stand");
                // Reproduce pairing before the stand key is pressed, independently of chunk send timing.
                if (!summoned.isBeingRetracted()) {
                    summoned.startSeenByPlayer(vessel);
                }
                helper.assertTrue(summoned.isBeingRetracted(), "Setup: pairing did not start the Stand's return");
                vessel.getPersistentData().putInt(D4CLoveTrainManga.EXPOSURE, stages[3] - 20);
                D4CLoveTrainManga.update(vessel);
                helper.assertTrue(D4CLoveTrainManga.mummificationStage(vessel) == 4
                                && vessel.hasEffect(ModStatusEffects.STUN),
                        "Setup: the vessel did not return to unconscious stage 4");

                power.getPowerType().onUserSummonCommand(vessel, power);
                var stand = power.getSummonedStandEntity();
                var action = stand != null ? stand.getCurStandAction() : null;
                helper.assertTrue(stand == summoned && stand.isBeingRetracted()
                                && (action == null || action.ability != ModSpecialActions.STAND_UNSUMMON.get()),
                        "An unconscious stage 4 vessel put its Stand away");
            }
            finally {
                if (power.isSummoned()) {
                    power.getPowerType().forceUnsummon(vessel, power);
                }
                stop(helper, user);
            }
            helper.succeed();
        });
    }

    @BeforeBatch(batch = "d4c_lt_manga_still")
    public static void stillOn(ServerLevel level) {
        mangaOn();
    }

    @AfterBatch(batch = "d4c_lt_manga_still")
    public static void stillOff(ServerLevel level) {
        mangaOff();
    }

    // UC-D18: the core gives a mob without AI no stun, its own stun's renewal neither (1.16); the server's updates
    // must keep an unconscious mob vessel stunned on every tick, or it comes to each time the stage's stun runs out
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_manga_still")
    public static void anUnconsciousMobVesselNeverComesTo(GameTestHelper helper) {
        run(helper, () -> {
            ServerPlayer user = d4cUser(helper, "lt-still-user");
            D4CCorpseTestPlayers.giveWhole(user, 0);
            Husk mob = husk(helper, user, 4.0D, true, STAND_IN);
            helper.assertTrue(start(helper, user) && D4CLoveTrainVessel.isCarrying(mob),
                    "Setup: the mob did not become the vessel");
            mob.setTarget(user);
            mob.getPersistentData().putInt(D4CLoveTrainManga.EXPOSURE, D4CConfig.mummificationStageTicks()[3] - 20);
            long[] last = {Long.MIN_VALUE};
            int[] waited = {0};
            int[] seen = {0};
            Vec3[] at = {null};
            float[] facing = new float[3];
            double[] moved = {0.0D};
            float[] turned = {0.0F};
            List<Integer> awake = new ArrayList<>();
            helper.onEachTick(() -> {
                long tick = helper.getTick();
                if (tick == last[0] || seen[0] >= STILL_TICKS) {
                    return;
                }
                last[0] = tick;
                if (at[0] == null) {
                    // the server's own update stuns it, at the time it keeps
                    if (!mob.hasEffect(ModStatusEffects.STUN)) {
                        if (++waited[0] > 2 * D4CLoveTrainManga.UPDATE_TICKS) {
                            stop(helper, user);
                            mob.discard();
                            helper.fail("Setup: no server update stunned the stage 4 mob");
                        }
                        return;
                    }
                    at[0] = mob.position();
                    facing[0] = mob.getYRot();
                    facing[1] = mob.getYHeadRot();
                    facing[2] = mob.getXRot();
                }
                seen[0]++;
                if (!mob.isNoAi() || !mob.hasEffect(ModStatusEffects.STUN)) {
                    awake.add(seen[0]);
                }
                moved[0] = Math.max(moved[0], mob.position().distanceTo(at[0]));
                turned[0] = Math.max(turned[0], Math.max(Math.abs(Mth.wrapDegrees(mob.getYRot() - facing[0])),
                        Math.max(Math.abs(Mth.wrapDegrees(mob.getYHeadRot() - facing[1])),
                                Math.abs(mob.getXRot() - facing[2]))));
                if (seen[0] < STILL_TICKS) {
                    return;
                }
                // cleared before the verdict, so that a failure leaves no stunned vessel to the tests after it
                stop(helper, user);
                mob.discard();
                helper.assertTrue(awake.isEmpty() && moved[0] < 1.0E-6D && turned[0] < 1.0E-3F,
                        "An unconscious stage 4 mob vessel came to for " + awake.size() + " of " + STILL_TICKS
                                + " ticks (at " + awake + "), moved " + moved[0] + " blocks and turned its head "
                                + turned[0] + " degrees");
                helper.succeed();
            });
        });
    }

    @BeforeBatch(batch = "d4c_lt_manga_long_stun")
    public static void longStunOn(ServerLevel level) {
        mangaOn();
    }

    @AfterBatch(batch = "d4c_lt_manga_long_stun")
    public static void longStunOff(ServerLevel level) {
        mangaOff();
    }

    // a longer stun from elsewhere, an endless one too, stays as it is: the stage's own (ambient) never takes its place
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_manga_long_stun")
    public static void anUnconsciousMobVesselKeepsALongerStunFromElsewhere(GameTestHelper helper) {
        run(helper, () -> {
            ServerPlayer user = d4cUser(helper, "lt-long-user");
            D4CCorpseTestPlayers.giveWhole(user, 0);
            Husk mob = husk(helper, user, 4.0D, true, STAND_IN);
            helper.assertTrue(start(helper, user) && D4CLoveTrainVessel.isCarrying(mob),
                    "Setup: the mob did not become the vessel");
            helper.assertTrue(mob.addEffect(new MobEffectInstance(ModStatusEffects.STUN, LONG_STUN)) && mob.isNoAi(),
                    "Setup: the mob took no stun of " + LONG_STUN + " ticks");
            mob.getPersistentData().putInt(D4CLoveTrainManga.EXPOSURE, D4CConfig.mummificationStageTicks()[3] - 20);
            D4CLoveTrainManga.update(mob);
            helper.assertTrue(D4CLoveTrainManga.mummificationStage(mob) == 4, "Setup: the mob is not at stage 4");
            long from = helper.getTick();
            long[] last = {Long.MIN_VALUE};
            List<String> cut = new ArrayList<>();
            helper.onEachTick(() -> {
                long tick = helper.getTick();
                if (tick == last[0] || tick - from > LONG_WATCH) {
                    return;
                }
                last[0] = tick;
                long elapsed = tick - from;
                MobEffectInstance stun = mob.getEffect(ModStatusEffects.STUN);
                if (stun == null || stun.isAmbient() || stun.getDuration() < LONG_STUN - elapsed) {
                    cut.add("t" + elapsed + " " + (stun == null ? "none"
                            : stun.getDuration() + (stun.isAmbient() ? " (the stage's own)" : "")));
                }
                if (elapsed < LONG_WATCH) {
                    return;
                }
                mob.removeEffect(ModStatusEffects.STUN);
                boolean endlessTaken = mob.addEffect(new MobEffectInstance(ModStatusEffects.STUN,
                        MobEffectInstance.INFINITE_DURATION)) && mob.isNoAi();
                D4CLoveTrainManga.update(mob);
                MobEffectInstance endless = mob.getEffect(ModStatusEffects.STUN);
                boolean endlessKept = endless != null && endless.isInfiniteDuration() && !endless.isAmbient();
                String endlessSeen = String.valueOf(endless);
                // cleared before the verdict, so that a failure leaves no stunned vessel to the tests after it
                mob.removeEffect(ModStatusEffects.STUN);
                stop(helper, user);
                mob.discard();
                helper.assertTrue(cut.isEmpty(), "A stage 4 mob vessel's stun of " + LONG_STUN
                        + " ticks from elsewhere was cut short or replaced: " + cut);
                helper.assertTrue(endlessTaken, "Setup: the mob took no endless stun");
                helper.assertTrue(endlessKept,
                        "A stage 4 mob vessel's endless stun from elsewhere was replaced: " + endlessSeen);
                helper.succeed();
            });
        });
    }

    @BeforeBatch(batch = "d4c_lt_manga_wake")
    public static void wakeOn(ServerLevel level) {
        mangaOn();
    }

    @AfterBatch(batch = "d4c_lt_manga_wake")
    public static void wakeOff(ServerLevel level) {
        mangaOff();
    }

    // the stage's stun, given again on every update, ends with stage 4: once the mob's exposure falls below the
    // threshold its last stun runs out and the mob has its AI back
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_manga_wake")
    public static void anUnconsciousMobVesselWakesWhenItsStageFalls(GameTestHelper helper) {
        run(helper, () -> {
            ServerPlayer user = d4cUser(helper, "lt-wake-user");
            D4CCorpseTestPlayers.giveWhole(user, 0);
            Husk mob = husk(helper, user, 4.0D, true, STAND_IN);
            helper.assertTrue(start(helper, user) && D4CLoveTrainVessel.isCarrying(mob),
                    "Setup: the mob did not become the vessel");
            int[] stages = D4CConfig.mummificationStageTicks();
            mob.getPersistentData().putInt(D4CLoveTrainManga.EXPOSURE, stages[3] - 20);
            long[] last = {Long.MIN_VALUE};
            int[] waited = {0};
            long[] fell = {Long.MIN_VALUE};
            helper.onEachTick(() -> {
                long tick = helper.getTick();
                if (tick == last[0] || fell[0] == Long.MAX_VALUE) {
                    return;
                }
                last[0] = tick;
                if (fell[0] == Long.MIN_VALUE) {
                    // the server's own update stuns it; then Love Train ends and its exposure falls below stage 4
                    if (!mob.hasEffect(ModStatusEffects.STUN)) {
                        if (++waited[0] > 2 * D4CLoveTrainManga.UPDATE_TICKS) {
                            stop(helper, user);
                            mob.discard();
                            helper.fail("Setup: no server update stunned the stage 4 mob");
                        }
                        return;
                    }
                    stop(helper, user);
                    mob.getPersistentData().putInt(D4CLoveTrainManga.EXPOSURE, stages[3] - 20);
                    fell[0] = tick;
                    return;
                }
                long since = tick - fell[0];
                boolean awake = !mob.isNoAi() && !mob.hasEffect(ModStatusEffects.STUN);
                if (!awake && since < D4CLoveTrainManga.EFFECT_TICKS) {
                    return;
                }
                fell[0] = Long.MAX_VALUE;
                String seen = "stage " + D4CLoveTrainManga.mummificationStage(mob) + ", NoAI " + mob.isNoAi()
                        + ", stun " + mob.getEffect(ModStatusEffects.STUN);
                // cleared before the verdict, so that a failure leaves no stunned vessel to the tests after it
                mob.removeEffect(ModStatusEffects.STUN);
                mob.discard();
                helper.assertTrue(awake, "A mob vessel whose stage fell below 4 was still unconscious "
                        + D4CLoveTrainManga.EFFECT_TICKS + " ticks later: " + seen);
                helper.succeed();
            });
        });
    }

    private static int amplifier(LivingEntity entity, net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect>
            effect) {
        var instance = entity.getEffect(effect);
        return instance == null ? -1 : instance.getAmplifier();
    }

    @BeforeBatch(batch = "d4c_lt_manga_server")
    public static void serverOn(ServerLevel level) {
        mangaOn();
    }

    @AfterBatch(batch = "d4c_lt_manga_server")
    public static void serverOff(ServerLevel level) {
        mangaOff();
    }

    // the server's own updates every 20 ticks build mummification on a vessel left to the running game
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_manga_server")
    public static void theServerTickBuildsMummificationOnAVessel(GameTestHelper helper) {
        run(helper, () -> {
            ServerPlayer user = d4cUser(helper, "lt-server-user");
            D4CCorpseTestPlayers.giveWhole(user, 0);
            Husk vessel = husk(helper, user, 3.0D, false, STAND_IN);
            helper.assertTrue(start(helper, user), "Setup: Love Train did not start");
            vessel.getPersistentData().putInt(D4CLoveTrainManga.EXPOSURE, D4CConfig.mummificationStageTicks()[0] - 1);
            long from = helper.getTick();
            helper.succeedWhen(() -> {
                helper.assertTrue(D4CLoveTrainVessel.mummificationStage(vessel) >= 1
                                && vessel.hasEffect(D4CAddon.MUMMIFICATION),
                        "no server update reached stage 1 after " + (helper.getTick() - from) + " ticks");
                stop(helper, user);
                vessel.discard();
            });
        });
    }

    // ------------------------------------------------------------------ the charge

    @BeforeBatch(batch = "d4c_lt_manga_charge")
    public static void chargeOn(ServerLevel level) {
        mangaOn();
    }

    @AfterBatch(batch = "d4c_lt_manga_charge")
    public static void chargeOff(ServerLevel level) {
        mangaOff();
    }

    // the vessel must stay within the radius through the charge: held rechecks drop it when the vessel moves away
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_manga_charge")
    public static void theChargeDropsWhenTheVesselLeavesTheRadius(GameTestHelper helper) {
        run(helper, () -> {
            ServerPlayer user = d4cUser(helper, "lt-charge-user");
            D4CCorpseTestPlayers.giveWhole(user, 0);
            Husk vessel = husk(helper, user, 3.0D, false, STAND_IN);
            var power = PowerClass.STAND.get(user);
            power.skipProgression();
            helper.assertTrue(D4CAddon.D4C.get().summon(user, power), "Setup: D4C could not be summoned");
            var stand = power.getSummonedStandEntity();
            helper.assertTrue(stand != null, "Setup: no summoned D4C");
            stand.summonLockTicks = 0;
            power.tick();
            var ability = power.getAbility("love_train");
            helper.assertTrue(rotp.core.powersystem.ability.input.AbilityInput.withConditionCheck(ability, user),
                    "the press was refused with the vessel beside the user");
            rotp.core.powersystem.ability.input.AbilityInput.keyPress((short) 77, ability, user,
                    new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer()),
                    rotp.core.powersystem.ability.controls.InputMethod.HOLD, 0.0F,
                    rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState.clickCanBuffer(),
                    ability.abilityId);
            var action = rotp.core.powersystem.entityaction.LivingComponentAction.getCurEntityAction(stand);
            helper.assertTrue(action != null && action.ability == ability
                            && action.getPhase() == rotp.core.powersystem.entityaction.ActionPhase.BUTTON_CHARGE,
                    "the press did not start the charge");
            int[] tick = {0};
            int[] droppedAt = {-1};
            helper.onEachTick(() -> {
                tick[0]++;
                user.doTick();
                if (tick[0] == 20) {
                    vessel.teleportTo(user.getX() + D4CConfig.loveTrainVesselRadius() + 3.0D, user.getY(),
                            user.getZ());
                }
                if (droppedAt[0] < 0 && (action.isOver()
                        || rotp.core.powersystem.entityaction.LivingComponentAction.getCurEntityAction(stand)
                                != action)) {
                    droppedAt[0] = tick[0];
                }
            });
            helper.succeedWhen(() -> {
                helper.assertTrue(droppedAt[0] >= 0, "the charge still runs at tick " + tick[0]);
                helper.assertTrue(droppedAt[0] > 20 && droppedAt[0] <= 25,
                        "the charge dropped at tick " + droppedAt[0] + ", not right after the vessel left at 20");
                helper.assertTrue(!user.hasEffect(D4CAddon.LOVE_TRAIN) && carries(user),
                        "the dropped charge fired Love Train or took the corpse");
                vessel.discard();
            });
        });
    }
}
