package rotp.addons.maidinheaven.compat.tlm.gametest;

import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CConfig;
import rotp.addons.d4c.D4CLoveTrainManga;
import rotp.addons.d4c.D4CPhase2BService;
import rotp.addons.d4c.D4CSaintCorpse;
import rotp.addons.d4c.ability.D4CPhase2BAbility.Mode;
import rotp.addons.d4c.api.D4CLoveTrainVessel;
import rotp.addons.d4c.api.D4CLoveTrainVessel.Reason;
import rotp.addons.d4c.network.AllowCompanionVesselPayload;
import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.compat.tlm.MihBackpackMenu;
import rotp.addons.maidinheaven.compat.tlm.MihPanelMenu;
import rotp.addons.maidinheaven.compat.tlm.MihTask;
import rotp.addons.maidinheaven.config.MihConfig;
import rotp.addons.maidinheaven.ops.MihDiscStands;
import rotp.addons.maidinheaven.ops.MihOperations;
import rotp.addons.maidinheaven.ops.MihVessel;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandSlots;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

/**
 * Her Love Train vessel duty with D4C and Ticket to Ride installed. Both are optional: without them each vessel test
 * checks instead that the feature stays off and inert, and the put-down attribution test runs on a core Stand. D4C's
 * classes are touched only after that check, so the class still loads without D4C.
 */
@GameTestHolder(MaidInHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MihVesselGameTests {
    private static final String MOD = MaidInHeavenAddon.MOD_ID;
    private static final String BATCH = "mih_vessel";
    private static final ResourceLocation TICKET = ResourceLocation.fromNamespaceAndPath("rotp_ttr", "ticket_to_ride");
    private static final ResourceLocation PUT_DOWN = MaidInHeavenAddon.id("put_down");
    private static final Map<UUID, List<Entity>> ACTORS = new HashMap<>();
    private static final int VESSEL_BUTTON = 4;
    private static final int LOCK_MASK = 3;
    private static final String LOCKED_DISC = MaidInHeavenAddon.MOD_ID + ".refuse.vessel_disc";
    private static final String UNCONSCIOUS_BATCH = "mih_vessel_unconscious";
    // D4C's exposure key: 12000 ticks is stage IV
    private static final String EXPOSURE = "rotp_d4c.mummification";
    // past D4C's next two 20-tick updates, which give stage IV and its stun
    private static final int UNCONSCIOUS_HIT_TICK = 45;
    private static final String REFUSAL_BATCH = "mih_vessel_refusal";
    // FB-13's steps, one a tick: presses while she is not allowed, the allow and the start, Love Train on her, the end
    private static final int REFUSED_STEPS = 40;
    private static final int PRESS_EVERY = 5;
    private static final int CARRIED_STEPS = 40;
    private static final int LAST_STEP = REFUSED_STEPS + 1 + CARRIED_STEPS + 1;

    private MihVesselGameTests() {}

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void theDiscPageKeepsTheVesselSlotAndSyncsOnlyItsBackingRow(GameTestHelper helper) {
        withScene(helper, scene -> {
            scene.link();
            var manifestation = scene.ticket.getSummonedStandEntity();
            StandInstance before = scene.ticket.getStandInstance().orElseThrow();
            scene.add(TICKET);
            MihBackpackMenu page = scene.openPage();
            MenuState state = new MenuState();
            page.addSlotListener(state);
            page.broadcastChanges();
            helper.assertTrue(StandSlots.power(scene.maid, 2) == scene.ticket && scene.ticket.isSummoned()
                    && scene.ticket.getSummonedStandEntity() == manifestation && scene.ticket.getStandInstance().orElse(null) == before
                    && D4CLoveTrainVessel.isCarrying(scene.maid), "Opening the page disturbed the active Ticket to Ride slot");
            helper.assertTrue(!StandSlots.power(scene.maid, 1).hasPower(), "The page kept an unrelated Stand active");
            helper.assertTrue(state.get(LOCK_MASK) == 2 && !page.shown(1).isEmpty(),
                    "The menu did not sync just the backing row as read-only");
            var backing = MihVessel.backingDisc(scene.maid);
            // The move-to-front requests for the backing disc and its unbound duplicate.
            page.clickMenuButton(scene.owner, 301);
            page.clickMenuButton(scene.owner, 302);
            helper.assertTrue(backing != null && backing.equals(MihVessel.backingDisc(scene.maid)) && page.rowLocked(1),
                    "A prioritization request displaced the vessel's protected backing disc");
            scene.end();
            page.broadcastChanges();
            helper.assertTrue(state.get(LOCK_MASK) == 0, "The open page did not unlock after D4C dismissed Love Train");
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void theBackingDiscCannotBeTakenButOtherDiscsCanMove(GameTestHelper helper) {
        withScene(helper, scene -> {
            scene.link();
            scene.add(TICKET);
            var backing = DiscBackpack.get(scene.maid, 1).orElseThrow();
            helper.assertFalse(MihOperations.takeOut(scene.owner, scene.maid, 1),
                    "Taking out the vessel's backing disc was allowed");
            scene.assertLockedDisc();
            MihOperations.clearClickGuard(scene.maid);
            helper.assertTrue(MihOperations.takeOut(scene.owner, scene.maid, 2),
                    "An unrelated duplicate disc was also blocked");
            MihOperations.clearClickGuard(scene.maid);
            helper.assertTrue(MihOperations.takeOut(scene.owner, scene.maid, 0),
                    "An unrelated Stand disc was also blocked");
            helper.assertTrue(DiscBackpack.get(scene.maid, 0).orElseThrow().id().equals(backing.id())
                    && D4CLoveTrainVessel.isCarrying(scene.maid), "Moving other rows displaced the backing disc");
            scene.end();
            MihOperations.clearClickGuard(scene.maid);
            helper.assertTrue(MihOperations.takeOut(scene.owner, scene.maid, 0), "The backing disc stayed locked after dismissal");
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void aSwapOnTheBackingRowReportsTheActiveVessel(GameTestHelper helper) {
        withScene(helper, scene -> {
            scene.link();
            scene.owner.actionBar.clear();
            helper.assertFalse(MihOperations.swapIn(scene.owner, scene.maid, 1), "The protected swap was allowed");
            scene.assertLockedDisc();
            helper.assertTrue(D4CLoveTrainVessel.isCarrying(scene.maid) && DiscBackpack.size(scene.maid) == 2,
                    "The refused swap changed the vessel or backpack");
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void thePageNamesTheOwnerAndAutomaticCleanupIsUnattributed(GameTestHelper helper) {
        withAnyScene(helper, scene -> {
            StandPowerTransitions.registerVeto(MaidInHeavenAddon.id("test_vessel_actor"), MihVesselGameTests::observe);
            EntityMaid automatic = maid(helper, scene.owner, MAID_AT.add(0, 0, 1), true);
            try {
                give(automatic, WHITESNAKE);
                scene.putIn(automatic, 1, STAR_PLATINUM);
                List<Entity> pageActors = new ArrayList<>();
                List<Entity> autoActors = new ArrayList<>();
                ACTORS.put(scene.maid.getUUID(), pageActors);
                ACTORS.put(automatic.getUUID(), autoActors);
                scene.openPage();
                MihDiscStands.reconcile(automatic);
                helper.assertTrue(pageActors.size() == 2 && pageActors.stream().allMatch(actor -> actor == scene.owner),
                        "Page put-down failed to name its initiating owner");
                helper.assertTrue(autoActors.size() == 1 && autoActors.getFirst() == null,
                        "Automatic slot cleanup was attributed to an actor");
            }
            finally {
                ACTORS.remove(scene.maid.getUUID());
                ACTORS.remove(automatic.getUUID());
                automatic.discard();
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void theOwnerMayAllowButOnlyD4cStartsAndEndsLoveTrain(GameTestHelper helper) {
        withScene(helper, scene -> {
            helper.assertFalse(D4CLoveTrainVessel.isAllowed(scene.maid), "A new maid allowed vessel duty by default");
            helper.assertTrue(D4CLoveTrainVessel.canServe(scene.maid, scene.owner).reason() == Reason.NOT_ALLOWED
                    && !scene.execute(Mode.LOVE_TRAIN), "D4C accepted a maid who had not been allowed");
            MihPanelMenu panel = new MihPanelMenu(22, scene.owner.getInventory(), scene.maid.getId());
            helper.assertTrue(panel.clickMenuButton(scene.owner, VESSEL_BUTTON) && D4CLoveTrainVessel.isAllowed(scene.maid),
                    "The owner's panel did not allow vessel duty");
            Reason reason = D4CLoveTrainVessel.canServe(scene.maid, scene.owner).reason();
            helper.assertTrue(reason == Reason.OK, "The allowed maid cannot serve: " + reason);
            helper.assertFalse(D4CLoveTrainVessel.isCarrying(scene.maid), "The allow command started Love Train");
            helper.assertTrue(scene.execute(Mode.LOVE_TRAIN) && D4CLoveTrainVessel.isCarrying(scene.maid),
                    "D4C could not start after the maid was allowed");
            helper.assertTrue(panel.clickMenuButton(scene.owner, VESSEL_BUTTON) && !D4CLoveTrainVessel.isAllowed(scene.maid)
                    && D4CLoveTrainVessel.isCarrying(scene.maid), "Switching allow off dismissed the current vessel");
            scene.end();
            helper.assertFalse(scene.execute(Mode.LOVE_TRAIN), "D4C bound the maid again after she was disallowed");
        });
    }

    // Ticket to Ride is her own Stand, so she has neither the job nor its panel: her corpse figure is where she is allowed
    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void aMaidWithoutTheJobIsAllowedOnHerCorpseFigure(GameTestHelper helper) {
        if (!loveTrainInstalled()) {
            vesselStaysOff(helper);
            return;
        }
        boolean previous = D4CConfig.LOVE_TRAIN_MANGA_MODE.get();
        D4CConfig.LOVE_TRAIN_MANGA_MODE.set(true);
        Recorder owner = recorder(helper, "figure-owner", OWNER_AT);
        Recorder other = recorder(helper, "figure-guest", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        try {
            give(owner, D4CAddon.D4C.getId());
            give(maid, TICKET);
            owner.getInventory().add(new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get()));
            helper.assertTrue(maid.getTask() != MihTask.INSTANCE && D4CLoveTrainVessel.openCorpsePanel(owner, maid),
                    "Her owner cannot open the figure of a maid without the job");
            allow(other, maid, true);
            helper.assertTrue(D4CLoveTrainVessel.canServe(maid, owner).reason() == Reason.NOT_ALLOWED
                    && !loveTrain(helper, owner), "She serves although her owner never allowed it");
            allow(owner, maid, true);
            helper.assertTrue(loveTrain(helper, owner) && D4CLoveTrainVessel.isCarrying(maid),
                    "Love Train did not start on the maid her owner allowed: "
                            + D4CLoveTrainVessel.canServe(maid, owner).reason());
            helper.assertTrue(D4CPhase2BService.execute(Mode.LOVE_TRAIN_DEACTIVATE, helper.getLevel(), owner),
                    "D4C did not release the maid");
            allow(owner, maid, false);
            helper.assertTrue(D4CLoveTrainVessel.canServe(maid, owner).reason() == Reason.NOT_ALLOWED
                    && !loveTrain(helper, owner), "She still serves after her owner withdrew the permission");
        }
        finally {
            if (owner.hasEffect(D4CAddon.LOVE_TRAIN)) {
                D4CPhase2BService.execute(Mode.LOVE_TRAIN_DEACTIVATE, helper.getLevel(), owner);
            }
            maid.discard();
            owner.getInventory().clearContent();
            clearStand(owner);
            disconnect(owner);
            disconnect(other);
            D4CConfig.LOVE_TRAIN_MANGA_MODE.set(previous);
        }
        helper.succeed();
    }

    private static void allow(Recorder from, EntityMaid maid, boolean allowed) {
        NetworkRegistry.handleModdedPayload(from.connection,
                new ServerboundCustomPayloadPacket(new AllowCompanionVesselPayload(maid.getUUID(), allowed)));
    }

    private static boolean loveTrain(GameTestHelper helper, Recorder user) {
        return D4CPhase2BService.execute(Mode.LOVE_TRAIN, helper.getLevel(), user);
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void theVesselCommandRequiresTheDiscStandsSetting(GameTestHelper helper) {
        withScene(helper, scene -> {
            MihPanelMenu panel = new MihPanelMenu(23, scene.owner.getInventory(), scene.maid.getId());
            MenuState state = new MenuState();
            panel.addSlotListener(state);
            panel.broadcastChanges();
            helper.assertTrue(state.get(4) == 1, "The panel did not offer vessel duty with disc Stands enabled");
            MihConfig.ALLOW_DISC_STANDS_FOR_MAID.set(false);
            try {
                panel.broadcastChanges();
                panel.clickMenuButton(scene.owner, VESSEL_BUTTON);
                helper.assertTrue(state.get(4) == 0 && !D4CLoveTrainVessel.isAllowed(scene.maid),
                        "The disabled disc Stands setting still offered or allowed vessel duty");
            }
            finally {
                MihConfig.ALLOW_DISC_STANDS_FOR_MAID.set(true);
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void automaticCapReductionPreservesThePinnedVesselSlot(GameTestHelper helper) {
        withScene(helper, scene -> {
            scene.link();
            int cap = MihConfig.MAX_STANDS_AT_ONCE.get();
            try {
                MihConfig.MAX_STANDS_AT_ONCE.set(2);
                MihDiscStands.reconcile(scene.maid);
                helper.assertTrue(StandSlots.power(scene.maid, 2) == scene.ticket && scene.ticket.hasPower()
                        && scene.ticket.isSummoned() && D4CLoveTrainVessel.isCarrying(scene.maid),
                        "An automatic cap reduction removed or retracted the active vessel slot");
                helper.assertTrue(!StandSlots.power(scene.maid, 1).hasPower(), "The cap reduction kept an unrelated disc Stand");
            }
            finally {
                MihConfig.MAX_STANDS_AT_ONCE.set(cap);
            }
        });
    }

    // UF4-CG-D08 as it was played: the vessel maid at stage IV with fight on and Ticket to Ride put away in her disc
    // slot; a husk hits her, and her own AI runs whenever the stun lets it. No Stand of hers may come out.
    @GameTest(template = "empty", templateNamespace = MOD, batch = UNCONSCIOUS_BATCH, timeoutTicks = 220)
    public static void anUnconsciousVesselMaidCallsNoStandWhenHit(GameTestHelper helper) {
        if (!loveTrainInstalled()) {
            vesselStaysOff(helper);
            return;
        }
        boolean previous = D4CConfig.LOVE_TRAIN_MANGA_MODE.get();
        D4CConfig.LOVE_TRAIN_MANGA_MODE.set(true);
        Scene scene = new Scene(helper, true);
        Mob[] husk = new Mob[1];
        Runnable close = () -> {
            if (husk[0] != null) {
                husk[0].discard();
            }
            scene.close();
            D4CConfig.LOVE_TRAIN_MANGA_MODE.set(previous);
        };
        boolean scheduled = false;
        try {
            scene.link();
            StandSlots.unsummon(scene.maid, 2);
            helper.assertTrue(MihOperations.toggleFight(scene.owner, scene.maid), "The owner could not turn fight on");
            scene.maid.getPersistentData().putDouble(EXPOSURE, 12000.0D);
            scene.maid.setNoAi(false);
            husk[0] = helper.spawn(EntityType.HUSK, MAID_AT.add(-2, 0, 2));
            husk[0].setNoAi(true);
            husk[0].setNoGravity(true);
            List<String> seen = new ArrayList<>();
            int[] stunned = new int[2];
            helper.onEachTick(() -> {
                if (scene.maid.isRemoved() || helper.getTick() < UNCONSCIOUS_HIT_TICK) {
                    return;
                }
                stunned[scene.maid.hasEffect(ModStatusEffects.STUN) ? 0 : 1]++;
                for (StandPower power : StandSlots.powers(scene.maid)) {
                    if (power.isSummoned()) {
                        seen.add("t" + helper.getTick() + " slot " + power.getSlot() + " " + power.getPowerType().getId());
                    }
                }
            });
            helper.runAtTickTime(UNCONSCIOUS_HIT_TICK, () -> {
                if (!scene.maid.isRemoved()) {
                    scene.maid.hurt(helper.getLevel().damageSources().mobAttack(husk[0]), 1.0F);
                }
            });
            checkFrom(helper, UNCONSCIOUS_HIT_TICK + 120, () -> {
                try {
                    helper.assertTrue(D4CLoveTrainVessel.mummificationStage(scene.maid) >= 4 && stunned[0] > 0,
                            "Fixture: the vessel maid never reached the stunned stage IV");
                    helper.assertTrue(seen.isEmpty(), "Her Stand AI called a Stand out at stage IV: "
                            + seen.subList(0, Math.min(6, seen.size())) + " (" + seen.size() + " ticks; stun "
                            + stunned[0] + " ticks, no stun " + stunned[1] + ")");
                }
                finally {
                    close.run();
                }
            }, () -> {});
            scheduled = true;
        }
        finally {
            if (!scheduled) {
                close.run();
            }
        }
    }

    // FB-13 as it was played: her owner, a D4C user, presses Love Train beside her while she holds Ticket to Ride but
    // was never allowed vessel duty. Each press is refused for that reason, not as if no Ticket to Ride user stood
    // there, while the server ticks on; once he allows her on her panel the press goes ahead, and Love Train runs on
    // her until he ends it.
    @GameTest(template = "empty", templateNamespace = MOD, batch = REFUSAL_BATCH, timeoutTicks = 200)
    public static void loveTrainBesideHerBeforeSheIsAllowedSaysWhy(GameTestHelper helper) {
        if (!loveTrainInstalled()) {
            vesselStaysOff(helper);
            return;
        }
        boolean previous = D4CConfig.LOVE_TRAIN_MANGA_MODE.get();
        D4CConfig.LOVE_TRAIN_MANGA_MODE.set(true);
        Scene scene = new Scene(helper, true);
        boolean[] closed = {false};
        Runnable close = () -> {
            if (!closed[0]) {
                closed[0] = true;
                try {
                    scene.close();
                }
                finally {
                    D4CConfig.LOVE_TRAIN_MANGA_MODE.set(previous);
                }
            }
        };
        boolean scheduled = false;
        try {
            Ability loveTrain = StandPower.get(scene.owner).getAbility("love_train");
            helper.assertTrue(loveTrain != null, "Fixture: the owner's D4C has no Love Train");
            helper.assertTrue(!scene.pressLoveTrain(loveTrain) && scene.refusedAsNotAllowed(),
                    "The first press beside her, never allowed, showed " + scene.owner.actionBar
                            + " (she is refused for " + D4CLoveTrainVessel.canServe(scene.maid, scene.owner).reason()
                            + ")");
            List<String> wrong = new ArrayList<>();
            int[] step = {0};
            // a scheduled task never throws (checkFrom)
            helper.onEachTick(() -> {
                if (closed[0]) {
                    return;
                }
                step[0]++;
                String problem;
                try {
                    scene.owner.doTick();
                    problem = refusalStep(scene, loveTrain, step[0]);
                }
                catch (RuntimeException failure) {
                    problem = String.valueOf(failure);
                }
                if (problem != null) {
                    wrong.add("step " + step[0] + ": " + problem);
                }
                if (problem != null || step[0] >= LAST_STEP) {
                    try {
                        close.run();
                    }
                    catch (RuntimeException failure) {
                        wrong.add("close: " + failure);
                    }
                }
            });
            helper.startSequence()
                    .thenWaitUntil(() -> helper.assertTrue(closed[0], "Love Train beside her is still at step "
                            + step[0]))
                    .thenExecute(() -> helper.assertTrue(wrong.isEmpty(), "Love Train beside her: " + wrong))
                    .thenSucceed();
            scheduled = true;
        }
        finally {
            if (!scheduled) {
                close.run();
            }
        }
    }

    @Nullable
    private static String refusalStep(Scene scene, Ability loveTrain, int step) {
        if (step <= REFUSED_STEPS) {
            if (step % PRESS_EVERY == 0 && (scene.pressLoveTrain(loveTrain) || !scene.refusedAsNotAllowed())) {
                return "a press beside her, never allowed, showed " + scene.owner.actionBar;
            }
            return scene.owner.hasEffect(D4CAddon.LOVE_TRAIN) || D4CLoveTrainVessel.isCarrying(scene.maid)
                    || !scene.ownerHoldsCorpse() ? "Love Train ran on her before she was allowed" : null;
        }
        if (step == REFUSED_STEPS + 1) {
            MihPanelMenu panel = new MihPanelMenu(22, scene.owner.getInventory(), scene.maid.getId());
            try {
                if (!panel.clickMenuButton(scene.owner, VESSEL_BUTTON) || !D4CLoveTrainVessel.isAllowed(scene.maid)) {
                    return "her panel did not allow vessel duty";
                }
            }
            finally {
                panel.removed(scene.owner);
            }
            if (!scene.pressLoveTrain(loveTrain)) {
                return "the press beside her, allowed, showed " + scene.owner.actionBar;
            }
            Reason reason = D4CLoveTrainVessel.canServe(scene.maid, scene.owner).reason();
            return scene.execute(Mode.LOVE_TRAIN) && D4CLoveTrainVessel.isCarrying(scene.maid)
                    && !scene.ownerHoldsCorpse() ? null : "Love Train did not start on her once allowed: " + reason;
        }
        if (step < LAST_STEP) {
            return scene.owner.hasEffect(D4CAddon.LOVE_TRAIN) && D4CLoveTrainVessel.isCarrying(scene.maid) ? null
                    : "Love Train on her ended by itself";
        }
        return scene.execute(Mode.LOVE_TRAIN_DEACTIVATE) && !D4CLoveTrainVessel.isCarrying(scene.maid)
                && scene.ownerHoldsCorpse() ? null : "Love Train on her did not end and give the corpse back";
    }

    private static boolean observe(StandPowerTransitions.TransitionQuery query) {
        if (query.target() != null && PUT_DOWN.equals(query.context().source())) {
            List<Entity> actors = ACTORS.get(query.target().getUUID());
            if (actors != null) {
                actors.add(query.context().actor());
            }
        }
        return false;
    }

    private static boolean loveTrainInstalled() {
        ModList mods = ModList.get();
        return mods.isLoaded("rotp_d4c") && mods.isLoaded(TICKET.getNamespace());
    }

    /** A vessel check: the real Love Train scene, or without D4C and Ticket to Ride the feature-off check. */
    private static void withScene(GameTestHelper helper, Consumer<Scene> check) {
        if (!loveTrainInstalled()) {
            vesselStaysOff(helper);
            return;
        }
        boolean previous = D4CConfig.LOVE_TRAIN_MANGA_MODE.get();
        D4CConfig.LOVE_TRAIN_MANGA_MODE.set(true);
        try (Scene scene = new Scene(helper, true)) {
            check.accept(scene);
        }
        finally {
            D4CConfig.LOVE_TRAIN_MANGA_MODE.set(previous);
        }
        helper.succeed();
    }

    /** A check that does not need Love Train: without D4C and Ticket to Ride a core Stand takes the ticket's slot. */
    private static void withAnyScene(GameTestHelper helper, Consumer<Scene> check) {
        if (loveTrainInstalled()) {
            withScene(helper, check);
            return;
        }
        try (Scene scene = new Scene(helper, false)) {
            check.accept(scene);
        }
        helper.succeed();
    }

    /**
     * Without D4C or Ticket to Ride the vessel duty stays off: her panel never offers it and its button does nothing, she
     * is never allowed or carrying, and no row of her disc page is locked.
     */
    private static void vesselStaysOff(GameTestHelper helper) {
        Recorder owner = recorder(helper, "vessel-owner", OWNER_AT);
        EntityMaid maid = maid(helper, owner, MAID_AT, true);
        try {
            give(maid, WHITESNAKE);
            maid.setTask(MihTask.INSTANCE);
            DiscBackpack.add(maid, StandDiscItem.withStand(new StandInstance(stand(STAR_PLATINUM))), null);
            MihPanelMenu panel = new MihPanelMenu(23, owner.getInventory(), maid.getId());
            helper.assertFalse(panel.vesselAvailable(), "Without D4C and Ticket to Ride the panel offered vessel duty");
            helper.assertFalse(panel.clickMenuButton(owner, VESSEL_BUTTON) || panel.vesselAllowed(),
                    "Without D4C and Ticket to Ride the vessel button allowed vessel duty");
            helper.assertTrue(!MihVessel.isAllowed(maid) && !MihVessel.isCarrying(maid) && MihVessel.stage(maid) == 0
                    && MihVessel.backingDisc(maid) == null, "Without D4C and Ticket to Ride she counted as a vessel");
            MihBackpackMenu page = new MihBackpackMenu(21, owner.getInventory(), maid.getId());
            helper.assertTrue(!page.shown(0).isEmpty() && !page.rowLocked(0),
                    "Without D4C and Ticket to Ride the disc page locked her disc");
            page.removed(owner);
            panel.removed(owner);
        }
        finally {
            StandSlots.unsummonAll(maid);
            maid.discard();
            clearStand(owner);
            disconnect(owner);
        }
        helper.succeed();
    }

    private static final class MenuState implements ContainerListener {
        private final Map<Integer, Integer> values = new HashMap<>();

        @Override
        public void slotChanged(AbstractContainerMenu menu, int index, ItemStack item) {}

        @Override
        public void dataChanged(AbstractContainerMenu menu, int id, int value) {
            values.put(id, value);
        }

        int get(int id) {
            return values.getOrDefault(id, -1);
        }
    }

    private static final class Scene implements AutoCloseable {
        final GameTestHelper helper;
        final boolean loveTrain;
        final Recorder owner;
        final EntityMaid maid;
        /** Her slot 2: Ticket to Ride with Love Train, else a core Stand in its place. */
        final StandPower ticket;
        private MihBackpackMenu page;

        Scene(GameTestHelper helper, boolean loveTrain) {
            this.helper = helper;
            this.loveTrain = loveTrain;
            ResourceLocation second = loveTrain ? TICKET : MAGICIANS_RED;
            owner = recorder(helper, "vessel-owner", OWNER_AT);
            if (loveTrain) {
                give(owner, D4CAddon.D4C.getId());
                owner.getInventory().add(new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get()));
            }
            maid = maid(helper, owner, MAID_AT, true);
            give(maid, WHITESNAKE);
            maid.setTask(MihTask.INSTANCE);
            add(STAR_PLATINUM);
            add(second);
            putIn(maid, 1, STAR_PLATINUM);
            ticket = putIn(maid, 2, second);
        }

        StandPower putIn(EntityMaid target, int slot, ResourceLocation standId) {
            helper.assertTrue(StandSlots.enable(target, MihDiscStands.SLOTS_OWNER, slot),
                    "Fixture could not allocate disc slots");
            StandPower power = StandSlots.power(target, slot);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand(standId))).applied(),
                    "Fixture could not insert " + standId);
            return power;
        }

        void add(ResourceLocation id) {
            DiscBackpack.add(maid, StandDiscItem.withStand(new StandInstance(stand(id))), null);
        }

        boolean execute(Mode mode) {
            return D4CPhase2BService.execute(mode, helper.getLevel(), owner);
        }

        void link() {
            D4CLoveTrainVessel.setAllowed(maid, true);
            helper.assertTrue(execute(Mode.LOVE_TRAIN) && D4CLoveTrainVessel.isCarrying(maid),
                    "Fixture did not start Love Train on the real Ticket to Ride maid: "
                            + D4CLoveTrainVessel.canServe(maid, owner).reason());
            helper.assertTrue(StandSlots.summon(maid, 2), "Fixture could not summon Ticket to Ride");
        }

        void end() {
            helper.assertTrue(execute(Mode.LOVE_TRAIN_DEACTIVATE) && !D4CLoveTrainVessel.isCarrying(maid),
                    "D4C did not release the maid");
        }

        void assertLockedDisc() {
            helper.assertTrue(owner.actionBar.contains(LOCKED_DISC),
                    "The owner was not told the disc stays until Love Train ends: " + owner.actionBar);
        }

        /** His press of D4C's Love Train as the server's press handler checks it: whether it goes ahead. */
        boolean pressLoveTrain(Ability loveTrain) {
            owner.actionBar.clear();
            StandPower.get(owner).recomputeAvailableMoves();
            return AbilityInput.withConditionCheck(loveTrain, owner);
        }

        boolean refusedAsNotAllowed() {
            return owner.actionBar.contains(D4CLoveTrainManga.MSG_VESSEL_NOT_ALLOWED)
                    && !owner.actionBar.contains(D4CLoveTrainManga.MSG_NEEDS_VESSEL);
        }

        boolean ownerHoldsCorpse() {
            return owner.getInventory().contains(stack -> stack.is(D4CAddon.COMPLETE_SAINT_CORPSE.get()));
        }

        MihBackpackMenu openPage() {
            page = new MihBackpackMenu(21, owner.getInventory(), maid.getId());
            return page;
        }

        @Override
        public void close() {
            if (page != null) {
                page.removed(owner);
            }
            if (loveTrain && owner.hasEffect(D4CAddon.LOVE_TRAIN)) {
                execute(Mode.LOVE_TRAIN_DEACTIVATE);
            }
            StandSlots.unsummonAll(maid);
            maid.discard();
            takeTheCorpse();
            clearStand(owner);
            disconnect(owner);
        }

        // D4C awakens a random Stand the first time it finds a complete corpse on a Stand-less player, and it looks
        // again as he logs out: an owner who left with it would hold that Stand offline, out of every mob's roll
        private void takeTheCorpse() {
            Inventory inventory = owner.getInventory();
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                if (D4CSaintCorpse.isCorpse(inventory.getItem(slot))) {
                    inventory.setItem(slot, ItemStack.EMPTY);
                }
            }
        }
    }
}
