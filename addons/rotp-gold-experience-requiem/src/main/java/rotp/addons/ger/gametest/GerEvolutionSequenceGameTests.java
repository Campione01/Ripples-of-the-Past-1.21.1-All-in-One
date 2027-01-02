package rotp.addons.ger.gametest;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.evolution.GerEvolutionTimeline;
import rotp.addons.ger.evolution.GerEvolutionTimeline.Outcome;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.state.GerLivingState;
import rotp.addons.ger.state.GerPlayerState;
import rotp.core.JojoModConfig;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.api.stand.ManualControlBlockers;
import rotp.core.api.stand.StandHeldItemLocks;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.stand.StandUniquenessApi.Identity;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.gametest.GameTestStandUsers;
import rotp.core.gametest.GameTestTimeStops;
import rotp.core.init.ModItems;
import rotp.core.init.ModSpecialActions;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser.Rotations;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.entity_externalcontainer.PlayerExternalContainers;
import rotp.core.subsystems.entity_externalcontainer._stand.StandHandsContainerMenu;
import rotp.core.subsystems.entity_externalcontainer._stand.input.StandItemInput;
import rotp.core.subsystems.entity_externalcontainer._stand.input.StandItemInput.Action;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.uniqueness.StandUniqueness;

@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerEvolutionSequenceGameTests {
    private static final int TIMEOUT = GerMeleeGameTestScene.WAIT_TEST_TICKS + GerEvolutionTimeline.TOTAL + 100;
    private static final int BEFORE_IMPACT = 10;
    private static final int AFTER_IMPACT = 30;
    private static final ResourceLocation LOCK = GoldExperienceRequiemAddon.id("evolution");
    private static final ResourceLocation TEST_SOURCE = GoldExperienceRequiemAddon.id("test");

    private GerEvolutionSequenceGameTests() {}

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_right_hand")
    public static void theArrowGoesIntoGoldExperiencesRightHand(GameTestHelper helper) {
        new Evolution(helper, "evolution/right-hand") {
            @Override
            void beforeStart() {
                user.setMainArm(HumanoidArm.LEFT);
            }

            @Override
            boolean check() {
                require(user.getMainHandItem().isEmpty(), "the user's main hand still holds the arrow");
                require(goldExperience.getMainArm() == HumanoidArm.LEFT && hand == InteractionHand.OFF_HAND,
                        "a left-handed user's Gold Experience must hold the Arrow in its physical right hand");
                require(ItemStack.matches(goldExperience.getItemInHand(hand), arrow),
                        "Gold Experience's right hand must hold one Beetle Arrow with damage 7");
                require(StandHeldItemLocks.isLocked(goldExperience, hand)
                                && LOCK.equals(StandHeldItemLocks.owner(goldExperience, hand)),
                        "evolution must own the right-hand lock");
                require(ItemStack.matches(state.peekEvolutionArrow(), arrow), "escrow lost the Arrow or its components");
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_front")
    public static void theStandStepsInFrontOfItsUser(GameTestHelper helper) {
        new Evolution(helper, "evolution/front", 90.0F, false) {
            @Override
            boolean check() {
                if (!reach(8)) {
                    return false;
                }
                Vec3 relative = new Vec3(0, goldExperience.Y_OFFSET, 3.2D);
                require(goldExperience.offsetFromUser.getRelativeOffset().equals(relative)
                                && goldExperience.offsetFromUser.getRotations() == Rotations.HEAD,
                        "Gold Experience must use the 3.2-block head-relative offset");
                Vec3 expected = user.position().add(Vec3.directionFromRotation(0, user.getYHeadRot()).scale(3.2D))
                        .add(0, goldExperience.Y_OFFSET, 0);
                require(goldExperience.position().distanceTo(expected) <= 0.6D,
                        "Gold Experience must stand in front of its user, expected " + expected
                                + ", got " + goldExperience.position());
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_timeline")
    public static void theStagesFollowTheTimeline(GameTestHelper helper) {
        new Evolution(helper, "evolution/timeline") {
            @Override
            void beforeStart() {
                Map<UUID, ServerPlayer> players = indexedPlayers(user);
                players.put(user.getUUID(), user);
                scene.onClose(() -> {
                    if (actor.power().hasPower()) {
                        actor.power().setStand(null);
                    }
                    StandHolders.get(user.getServer()).setHeld(user.getUUID(), null);
                    players.remove(user.getUUID(), user);
                });
            }

            @Override
            boolean check() {
                advance();
                switch (elapsed) {
                    case GerEvolutionTimeline.IMPACT - 1 -> require(
                            ItemStack.matches(goldExperience.getItemInHand(hand), arrow),
                            "the Arrow must still be held before impact");
                    case GerEvolutionTimeline.ABSORB -> require(
                            goldExperience.getItemInHand(hand).isEmpty() && StandHeldItemLocks.isLocked(goldExperience, hand),
                            "absorption must empty the right hand and retain its lock");
                    case GerEvolutionTimeline.SHATTER - 1 -> require(
                            actor.power().getSummonedStandEntity() == goldExperience,
                            "Gold Experience must still be out just before shatter");
                    case GerEvolutionTimeline.SHATTER + 1 -> {
                        require(!actor.power().isSummoned(), "Gold Experience must be gone after shatter");
                        unlockedAndEmpty(goldExperience, hand);
                    }
                    case GerEvolutionTimeline.TOTAL -> {
                        completed(true);
                        return true;
                    }
                    default -> {}
                }
                require(state.evolutionElapsed() == elapsed, "the timeline must advance by one per tick");
                return false;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_early_stand_change")
    public static void theArrowIsReturnedWhenTheStandChangesBeforeTheImpact(GameTestHelper helper) {
        standChange(helper, BEFORE_IMPACT);
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_late_stand_change")
    public static void theArrowIsReturnedWhenTheStandChangesAfterTheImpact(GameTestHelper helper) {
        standChange(helper, 40);
    }

    private static void standChange(GameTestHelper helper, int atTick) {
        new Evolution(helper, "evolution/stand-change-" + atTick) {
            @Override
            boolean check() {
                if (!reach(atTick)) {
                    return false;
                }
                StandType theWorld = ModStands.THE_WORLD.get();
                scene.premise(StandPowerTransitions.replace(actor.power(), actor.type().getId(),
                        new StandInstance(theWorld)).applied(), "The World replaces Gold Experience");
                scene.premise(theWorld.summon(user, actor.power()), "The World is summoned");
                advance();
                ended(Outcome.RETURNED);
                returnedToInventory();
                return true;
            }
        }.start();
    }

    /** The owner, 2026-12-29: broken off before or after the stab, the arrow comes back. To the hand, the pack or the feet. */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_arrow_hand")
    public static void theArrowComesBackToItsHandElseToTheFeet(GameTestHelper helper) {
        new Evolution(helper, "evolution/arrow-hand") {
            private boolean full;

            @Override
            void takeArrow() {
                user.setItemInHand(InteractionHand.OFF_HAND, arrow.copy());
                if (!full) {
                    user.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                }
                NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(user, InteractionHand.OFF_HAND));
                goldExperience = actor.power().getSummonedStandEntity();
                require(goldExperience != null && state.isEvolving() && user.getOffhandItem().isEmpty(),
                        "the arrow in the off hand was not taken");
                hand = rightHand(goldExperience);
                elapsed = 0;
            }

            @Override
            boolean check() {
                if (!reach(AFTER_IMPACT)) {
                    return false;
                }
                scene.premise(user.gameMode.changeGameModeForPlayer(GameType.SPECTATOR), "the user becomes a spectator");
                advance();
                endedKeepingGoldExperience(Outcome.RETURNED);
                if (!full) {
                    returnedToInventory();
                    require(ItemStack.matches(user.getOffhandItem(), arrow) && user.getMainHandItem().isEmpty(),
                            "the arrow of the off hand came back to another place");
                    user.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
                    user.getInventory().items.replaceAll(slot -> new ItemStack(Items.DIRT, 64));
                    full = true;
                    takeArrow();
                    user.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIRT, 64));
                    return false;
                }
                List<ItemEntity> drops = arrowDrops();
                scene.owned.addAll(drops);
                require(inventoryArrows() == 0 && drops.size() == 1 && ItemStack.matches(drops.getFirst().getItem(), arrow),
                        "with no room the arrow must lie at the feet once: " + inventoryArrows() + " carried, "
                                + drops.size() + " on the ground");
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_early_death")
    public static void aDeathBeforeTheImpactGivesTheArrowBack(GameTestHelper helper) {
        death(helper, BEFORE_IMPACT);
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_late_death")
    public static void aDeathAfterTheImpactGivesTheArrowBack(GameTestHelper helper) {
        death(helper, AFTER_IMPACT);
    }

    private static void death(GameTestHelper helper, int atTick) {
        new Evolution(helper, "evolution/death-" + atTick, 0, true) {
            @Override
            boolean check() {
                if (!reach(atTick)) {
                    return false;
                }
                scene.premise(user.hurt(scene.level.damageSources().generic(), 1000) && !user.isAlive(),
                        "the mock player dies from generic damage");
                List<ItemEntity> drops = arrowDrops();
                scene.owned.addAll(drops);
                ended(Outcome.RETURNED);
                require(goldExperience.getItemInHand(hand).isEmpty(), "the dead player's Stand retained the Arrow");
                if (actor.power().getSummonedStandEntity() == goldExperience) {
                    unlockedAndEmpty(goldExperience, hand);
                }
                int dropped = drops.stream().map(ItemEntity::getItem).mapToInt(ItemStack::getCount).sum();
                require(inventoryArrows() + dropped == 1, "death must leave exactly one refunded Arrow");
                require(user.getInventory().contains(arrow)
                                || drops.stream().anyMatch(item -> ItemStack.matches(item.getItem(), arrow)),
                        "the Arrow refunded at death must keep its original components");
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_early_logout")
    public static void aLogoutBeforeTheImpactPutsTheArrowBackBeforeSaving(GameTestHelper helper) {
        new Evolution(helper, "evolution/early-logout") {
            @Override
            boolean check() {
                if (!reach(BEFORE_IMPACT)) {
                    return false;
                }
                NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(user));
                endedKeepingGoldExperience(Outcome.RETURNED);
                returnedToInventory();
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_late_logout")
    public static void aLogoutAfterTheImpactCompletesTheEvolution(GameTestHelper helper) {
        new Evolution(helper, "evolution/late-logout") {
            @Override
            boolean check() {
                if (!reach(60)) {
                    return false;
                }
                NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(user));
                completed(false);
                noArrow();
                require(user.hasEffect(ModStatusEffects.RESOLVE), "logout after impact must grant Resolve");
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_early_login")
    public static void aLoginWithAStateSavedBeforeTheImpactReturnsTheArrow(GameTestHelper helper) {
        login(helper, BEFORE_IMPACT, Outcome.RETURNED);
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_late_login")
    public static void aLoginWithAStateSavedAfterTheImpactCompletes(GameTestHelper helper) {
        login(helper, 60, Outcome.COMPLETED);
    }

    private static void login(GameTestHelper helper, int atTick, Outcome outcome) {
        new Sequence(helper, "evolution/login-" + outcome.name(), 40) {
            @Override
            boolean step() {
                Actor actor = GerFlightGameTests.evolver(scene);
                ServerPlayer user = actor.user();
                ItemStack arrow = user.getMainHandItem().copy();
                arrow.set(DataComponents.DAMAGE, 7);
                user.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                GerPlayerState state = GoldExperienceRequiemAddon.playerState(user);
                long start = scene.level.getGameTime() - atTick;
                state.keepEvolutionArrow(arrow, InteractionHand.OFF_HAND);
                state.beginEvolution(GerEvolutionTimeline.TOTAL, start);
                state.skipEvolutionTo(atTick);
                int sequence = state.evolutionSequence();
                CompoundTag saved = state.serializeNBT(scene.level.registryAccess());
                state.clearEvolution();
                state.deserializeNBT(scene.level.registryAccess(), saved);
                scene.premise(state.isEvolving() && state.evolutionElapsed() == atTick
                                && state.evolutionSequence() == sequence && state.evolutionStartGameTime() == start
                                && ItemStack.matches(state.peekEvolutionArrow(), arrow),
                        "saved evolution and its Arrow were restored");
                NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(user));
                helper.assertTrue(!state.isEvolving() && state.evolutionOutcome() == outcome
                                && state.peekEvolutionArrow().isEmpty(),
                        scene.id + ": login must settle the saved evolution and clear the escrow");
                if (outcome == Outcome.RETURNED) {
                    helper.assertTrue(user.getInventory().countItem(arrow.getItem()) == 1
                                    && ItemStack.matches(user.getOffhandItem(), arrow)
                                    && actor.power().getPowerType() == ModStands.GOLD_EXPERIENCE.get()
                                    && !actor.power().isSummoned(),
                            scene.id + ": an early login must return the original Arrow to the Gold Experience user");
                }
                else {
                    helper.assertTrue(user.getInventory().countItem(arrow.getItem()) == 0
                                    && actor.power().getPowerType() == GoldExperienceRequiemAddon.GER_STAND.get()
                                    && !actor.power().isSummoned(),
                            scene.id + ": a late login must complete with Requiem unsummoned and the Arrow spent");
                }
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_early_rewind")
    public static void aRewindToBeforeTheStartEndsTheEvolutionWithoutRefund(GameTestHelper helper) {
        new Evolution(helper, "evolution/early-rewind") {
            @Override
            boolean check() {
                if (!reach(40)) {
                    return false;
                }
                NeoForge.EVENT_BUS.post(new RewindAppliedEvent(null, scene.level,
                        state.evolutionStartGameTime() - 5, user.getBoundingBox().inflate(4), TEST_SOURCE,
                        Set.of(user.getUUID())));
                require(state.isEvolving() && state.evolutionElapsed() == 40
                                && StandHeldItemLocks.isLocked(goldExperience, hand),
                        "C5 GerEvolutionEvent: a rewind that excludes the user must leave their evolution active");
                rewindBy(-5);
                endedKeepingGoldExperience(Outcome.REWOUND);
                noArrow();
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_late_rewind")
    public static void aRewindToAfterTheStartLetsItGoOn(GameTestHelper helper) {
        new Evolution(helper, "evolution/late-rewind") {
            @Override
            boolean check() {
                if (!reach(40)) {
                    return false;
                }
                rewindBy(5);
                require(state.isEvolving() && state.evolutionElapsed() == 40
                                && StandHeldItemLocks.isLocked(goldExperience, hand),
                        "rewinding to after the start must keep the current evolution and lock");
                advance();
                require(state.evolutionElapsed() == 41, "the evolution must continue on the next tick");
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_summon_commands")
    public static void theRecallAndSummonCommandsAreRefusedWhileEvolving(GameTestHelper helper) {
        new Evolution(helper, "evolution/summon-commands") {
            @Override
            boolean check() {
                if (elapsed < 15) {
                    if (!reach(15)) {
                        return false;
                    }
                    actor.type().onUserSummonCommand(user, actor.power());
                    requireStillOut("the summon button's recall");
                    actor.type().onUserCancelCommand(user, actor.power());
                    requireStillOut("the cancel button's recall");
                    advance();
                    requireStillOut("the tick after recall");
                    return false;
                }
                if (!reach(125)) {
                    return false;
                }
                require(!actor.power().isSummoned(), "Gold Experience must already have shattered");
                actor.type().onUserSummonCommand(user, actor.power());
                require(!actor.power().isSummoned(), "the summon button brought Gold Experience back immediately");
                advance();
                require(!actor.power().isSummoned(), "the summon button brought Gold Experience back on the next tick");
                return true;
            }

            private void requireStillOut(String command) {
                EntityActionInstance action = goldExperience.getCurStandAction();
                require(actor.power().getSummonedStandEntity() == goldExperience && !goldExperience.isBeingRetracted()
                                && (action == null || action.ability != ModSpecialActions.STAND_UNSUMMON.get()),
                        command + " must leave Gold Experience out without retracting");
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_ability_refusals")
    public static void abilitiesAndManualControlAreRefusedWhileEvolving(GameTestHelper helper) {
        new Evolution(helper, "evolution/ability-refusals") {
            @Override
            boolean check() {
                if (!reach(15)) {
                    return false;
                }
                Ability punch = actor.power().getAbility("punch");
                scene.premise(punch != null, "Gold Experience has the punch ability");
                ConditionCheck refusal = AbilityRefusals.refusal(punch, actor.power());
                require(refusal != null && !refusal.isPositive()
                                && ConditionCheck.message("ger_evolving").equals(refusal.getWarning()),
                        "the punch must be refused with ger_evolving");
                require(ManualControlBlockers.isBlocked(user, goldExperience),
                        "manual control must be refused during evolution");
                NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(user));
                endedKeepingGoldExperience(Outcome.RETURNED);
                require(AbilityRefusals.refusal(punch, actor.power()) == null
                                && !ManualControlBlockers.isBlocked(user, goldExperience),
                        "punch and manual control must be available after evolution ends");
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_locked_arrow")
    public static void theLockedArrowCannotBeTakenFromGoldExperiencesHands(GameTestHelper helper) {
        new Evolution(helper, "evolution/locked-arrow") {
            @Override
            boolean check() {
                if (!reach(5)) {
                    return false;
                }
                PlayerExternalContainers containers = PlayerExternalContainers.get(user);
                int menuId = containers.openMenu(StandHandsContainerMenu.createServerSide(goldExperience), null)
                        .orElseThrow();
                try {
                    StandHandsContainerMenu menu = (StandHandsContainerMenu) containers.getContainer(menuId);
                    int slot = hand == InteractionHand.MAIN_HAND ? 0 : 1;
                    for (ClickType click : List.of(ClickType.PICKUP, ClickType.QUICK_MOVE, ClickType.THROW)) {
                        menu.clicked(slot, 0, click, user);
                        require(menu.getCarried().isEmpty() && user.inventoryMenu.getCarried().isEmpty(),
                                click + " must leave the carried stacks empty");
                        stillLocked(click.name());
                    }
                    for (Action action : List.of(Action.DROP, Action.SWAP_USER_AND_STAND)) {
                        StandItemInput.handlePacket(action, goldExperience, user);
                        stillLocked(action.name());
                    }
                }
                finally {
                    containers.closeMenu(menuId);
                }
                return true;
            }

            private void stillLocked(String input) {
                require(ItemStack.matches(goldExperience.getItemInHand(hand), arrow)
                                && inventoryArrows() == 0 && arrowDrops().isEmpty(),
                        input + " moved the locked Arrow out of Gold Experience's hand");
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_uniqueness")
    public static void theUniquenessVetoAtTheEndGivesTheArrowBack(GameTestHelper helper) {
        new Evolution(helper, "evolution/uniqueness") {
            @Override
            boolean check() {
                if (!reach(GerEvolutionTimeline.TOTAL - 1)) {
                    return false;
                }
                ServerPlayer holder = scene.client(scene.origin.add(-2, 0, 0)).player();
                StandPower holderPower = PowerClass.STAND.attachGet(holder);
                StandType ger = GoldExperienceRequiemAddon.GER_STAND.get();
                ModConfigSpec.ConfigValue<Boolean> unique = uniquenessSetting("uniquePlayerStands");
                ModConfigSpec.ConfigValue<Boolean> offline = uniquenessSetting("offlinePlayersHold");
                ModConfigSpec.ConfigValue<Identity> identity = uniquenessSetting("standIdentity");
                boolean uniqueBefore = unique.get();
                boolean offlineBefore = offline.get();
                Identity identityBefore = identity.get();
                Map<UUID, ServerPlayer> players = indexedPlayers(user);
                players.put(user.getUUID(), user);
                players.put(holder.getUUID(), holder);
                try (var counted = GameTestStandUsers.playersCounted()) {
                    unique.set(true);
                    offline.set(false);
                    identity.set(Identity.STAND_ID);
                    scene.premise(!StandUniquenessApi.isSameStand(actor.type().getId(), ger.getId()),
                            "core uniqueness treats GE and GER as distinct Stands");
                    scene.premise(StandUniquenessApi.isCountedPlayer(user) && StandUniquenessApi.isCountedPlayer(holder),
                            "both mock players count for core uniqueness");
                    StandUniqueness.Events.onLoggedIn(new PlayerEvent.PlayerLoggedInEvent(holder));
                    StandPowerTransitions.Result grant = StandPowerTransitions.insert(holderPower, new StandInstance(ger));
                    scene.premise(grant.applied() && holderPower.getPowerType() == ger,
                            "the other mock player gains GER, grant " + grant.status());
                    scene.premise(holder.getUUID().equals(StandUniqueness.blockingHolder(user, ger.getId())),
                            "the newly granted mock holder blocks this player's GER transition");
                    advance();
                    ended(Outcome.RETURNED);
                    returnedToInventory();
                    StandEntity current = actor.power().getSummonedStandEntity();
                    require(actor.power().getPowerType() == ModStands.GOLD_EXPERIENCE.get() && current != null,
                            "the uniqueness veto must leave Gold Experience summoned");
                    unlockedAndEmpty(goldExperience, hand);
                    unlockedAndEmpty(current, rightHand(current));
                    return true;
                }
                finally {
                    try {
                        holderPower.setStand(null);
                        StandUniqueness.Events.onLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(holder));
                        StandHolders.get(user.getServer()).setHeld(holder.getUUID(), null);
                    }
                    finally {
                        players.remove(holder.getUUID(), holder);
                        players.remove(user.getUUID(), user);
                        unique.set(uniqueBefore);
                        offline.set(offlineBefore);
                        identity.set(identityBefore);
                    }
                }
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_time_stop")
    public static void timeStopPausesTheClock(GameTestHelper helper) {
        new Evolution(helper, "evolution/time-stop") {
            private int frozen;
            private GameTestTimeStops.Held stop;

            @Override
            boolean check() {
                if (!reach(BEFORE_IMPACT)) {
                    return false;
                }
                if (frozen == 0) {
                    stop = GameTestTimeStops.hold(helper, new ChunkPos(user.blockPosition()), 1, 60);
                    scene.onClose(stop::release);
                }
                scene.premise(TimeStopState.shouldFreezeOnServer(user), "the user is frozen");
                user.doTick();
                // The core cancels doTick for frozen players, so also exercise the add-on's listener directly.
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(user));
                require(state.evolutionElapsed() == BEFORE_IMPACT, "the clock advanced during frozen tick " + (frozen + 1));
                if (++frozen < 10) {
                    return false;
                }
                stop.release();
                advance();
                require(state.evolutionElapsed() == BEFORE_IMPACT + 1, "the clock must resume when time starts again");
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_dimension")
    public static void changingDimensionsSettlesTheEvolutionAccordingToTheImpact(GameTestHelper helper) {
        new Evolution(helper, "evolution/dimension") {
            private boolean returned;

            @Override
            boolean check() {
                if (!reach(returned ? 60 : BEFORE_IMPACT)) {
                    return false;
                }
                NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerChangedDimensionEvent(user, Level.OVERWORLD, Level.NETHER));
                if (returned) {
                    completed(false);
                    noArrow();
                    return true;
                }
                endedKeepingGoldExperience(Outcome.RETURNED);
                returnedToInventory();
                scene.premise(ItemStack.matches(user.getMainHandItem(), arrow), "the empty hotbar's first slot got the refund");
                takeArrow();
                returned = true;
                return false;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_spectator")
    public static void becomingSpectatorBeforeImpactReturnsTheArrowAndUnlocksGoldExperience(GameTestHelper helper) {
        new Evolution(helper, "evolution/spectator") {
            @Override
            boolean check() {
                if (!reach(BEFORE_IMPACT)) {
                    return false;
                }
                scene.premise(user.gameMode.changeGameModeForPlayer(GameType.SPECTATOR), "the user becomes a spectator");
                advance();
                endedKeepingGoldExperience(Outcome.RETURNED);
                returnedToInventory();
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_nullification")
    public static void nullificationAfterImpactReturnsTheArrowAndUnlocksGoldExperience(GameTestHelper helper) {
        new Evolution(helper, "evolution/nullification") {
            @Override
            boolean check() {
                if (!reach(AFTER_IMPACT)) {
                    return false;
                }
                GoldExperienceRequiemAddon.livingState(user).applyDisabler(UUID.randomUUID(), 20);
                advance();
                endedKeepingGoldExperience(Outcome.RETURNED);
                returnedToInventory();
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_death_loop")
    public static void anActiveDeathLoopReturnsTheArrowAndUnlocksGoldExperience(GameTestHelper helper) {
        new Evolution(helper, "evolution/death-loop") {
            @Override
            boolean check() {
                if (!reach(AFTER_IMPACT)) {
                    return false;
                }
                GerLivingState living = GoldExperienceRequiemAddon.livingState(user);
                living.armUndie(UUID.randomUUID());
                try {
                    scene.premise(user.isAlive() && living.undieActive(), "the still-living user is marked by the loop");
                    advance();
                    endedKeepingGoldExperience(Outcome.RETURNED);
                    returnedToInventory();
                }
                finally {
                    living.clearUndie();
                }
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_death_loop_start")
    public static void aUserInADeathLoopKeepsHisArrow(GameTestHelper helper) {
        new Evolution(helper, "evolution/death-loop-start") {
            @Override
            void takeArrow() {
                GerLivingState living = GoldExperienceRequiemAddon.livingState(user);
                living.armUndie(UUID.randomUUID());
                try {
                    PlayerInteractEvent.RightClickItem use =
                            new PlayerInteractEvent.RightClickItem(user, InteractionHand.MAIN_HAND);
                    NeoForge.EVENT_BUS.post(use);
                    require(use.getCancellationResult() == InteractionResult.FAIL && !state.isEvolving()
                                    && !actor.power().isSummoned() && ItemStack.matches(user.getMainHandItem(), arrow),
                            "a user in a death loop must keep his Arrow in hand and his Stand away");
                }
                finally {
                    living.clearUndie();
                }
            }

            @Override
            boolean check() {
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_shulker")
    public static void aLevitationFromElsewhereOutlastsTheEvolution(GameTestHelper helper) {
        new Evolution(helper, "evolution/shulker") {
            private boolean shot;

            @Override
            boolean check() {
                if (!shot) {
                    // a Shulker's bullet
                    user.addEffect(new MobEffectInstance(MobEffects.LEVITATION, GerEvolutionTimeline.TOTAL + 200));
                    shot = true;
                }
                if (state.isEvolving()) {
                    advance();
                    return false;
                }
                require(state.evolutionOutcome() == Outcome.COMPLETED && user.hasEffect(MobEffects.LEVITATION),
                        "the evolution took away a levitation it did not give: " + state.evolutionOutcome());
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_evolution_shulker_interrupted")
    public static void aLevitationFromElsewhereOutlastsAnInterruptedEvolution(GameTestHelper helper) {
        new Evolution(helper, "evolution/shulker-interrupted") {
            @Override
            boolean check() {
                if (!reach(BEFORE_IMPACT)) {
                    return false;
                }
                user.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 60));
                scene.premise(user.gameMode.changeGameModeForPlayer(GameType.SPECTATOR), "the user becomes a spectator");
                advance();
                require(!state.isEvolving() && user.hasEffect(MobEffects.LEVITATION),
                        "the ended evolution took away a levitation it did not give");
                return true;
            }
        }.start();
    }

    private static InteractionHand rightHand(StandEntity stand) {
        return stand.getMainArm() == HumanoidArm.RIGHT ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
    }

    @SuppressWarnings("unchecked")
    private static <T> ModConfigSpec.ConfigValue<T> uniquenessSetting(String key) {
        return JojoModConfig.COMMON_SPEC.getValues().get(List.of("Stand settings", "Stand uniqueness", key));
    }

    static Map<UUID, ServerPlayer> indexedPlayers(ServerPlayer user) {
        return ofPlayerList(user, "playersByUUID");
    }

    /** The list behind PlayerList.getPlayers(), which a scene's players are not on. */
    static List<ServerPlayer> listedPlayers(ServerPlayer user) {
        return ofPlayerList(user, "players");
    }

    @SuppressWarnings("unchecked")
    private static <T> T ofPlayerList(ServerPlayer user, String name) {
        try {
            Field field = PlayerList.class.getDeclaredField(name);
            field.setAccessible(true);
            return (T) field.get(user.getServer().getPlayerList());
        }
        catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Could not reach the mock server's player index", error);
        }
    }

    abstract static class Evolution extends Sequence {
        final float yaw;
        final boolean waitForSpawnGrace;
        Actor actor;
        ServerPlayer user;
        GerPlayerState state;
        ItemStack arrow;
        StandEntity goldExperience;
        InteractionHand hand;
        int elapsed;

        Evolution(GameTestHelper helper, String id) {
            this(helper, id, 0, false);
        }

        Evolution(GameTestHelper helper, String id, float yaw, boolean waitForSpawnGrace) {
            super(helper, id, GerEvolutionTimeline.TOTAL + 90);
            this.yaw = yaw;
            this.waitForSpawnGrace = waitForSpawnGrace;
        }

        @Override
        final boolean step() {
            if (actor == null) {
                actor = GerFlightGameTests.evolver(scene, yaw);
                user = actor.user();
                state = GoldExperienceRequiemAddon.playerState(user);
                user.getMainHandItem().set(DataComponents.DAMAGE, 7);
                arrow = user.getMainHandItem().copy();
                beforeStart();
            }
            if (goldExperience == null) {
                if (waitForSpawnGrace && !GerMeleeGameTestScene.pastSpawnGrace(user)) {
                    user.doTick();
                    return false;
                }
                takeArrow();
            }
            return check();
        }

        void beforeStart() {}

        abstract boolean check();

        void takeArrow() {
            GerFlightGameTests.useArrow(helper, scene, actor);
            goldExperience = actor.power().getSummonedStandEntity();
            scene.premise(goldExperience != null && state.isEvolving(), "Gold Experience is out and evolving");
            hand = rightHand(goldExperience);
            elapsed = 0;
        }

        void advance() {
            user.doTick();
            elapsed++;
        }

        boolean reach(int atTick) {
            if (elapsed < atTick) {
                advance();
            }
            return elapsed == atTick;
        }

        void require(boolean condition, String message) {
            helper.assertTrue(condition, scene.id + ": " + message);
        }

        void ended(Outcome outcome) {
            require(!state.isEvolving() && state.evolutionOutcome() == outcome
                            && state.peekEvolutionArrow().isEmpty() && state.evolutionHand() == null,
                    "expected " + outcome + " with empty escrow and no remembered hand, got " + state.evolutionOutcome());
        }

        void endedKeepingGoldExperience(Outcome outcome) {
            ended(outcome);
            require(actor.power().getSummonedStandEntity() == goldExperience,
                    "Gold Experience must still be out after " + outcome);
            unlockedAndEmpty(goldExperience, hand);
        }

        void unlockedAndEmpty(StandEntity stand, InteractionHand checkedHand) {
            require(stand.getItemInHand(checkedHand).isEmpty() && !StandHeldItemLocks.isLocked(stand, checkedHand)
                            && StandHeldItemLocks.owner(stand, checkedHand) == null,
                    "Gold Experience's former Arrow slot must be empty and unlocked");
        }

        void completed(boolean summoned) {
            ended(Outcome.COMPLETED);
            require(actor.power().getPowerType() == GoldExperienceRequiemAddon.GER_STAND.get()
                            && actor.power().isSummoned() == summoned,
                    "expected Requiem " + (summoned ? "summoned" : "unsummoned"));
        }

        int inventoryArrows() {
            return user.getInventory().countItem(ModItems.STAND_ARROW_BEETLE.get());
        }

        List<ItemEntity> arrowDrops() {
            return scene.level.getEntitiesOfClass(ItemEntity.class, user.getBoundingBox().inflate(8),
                    item -> item.getItem().is(ModItems.STAND_ARROW_BEETLE.get()));
        }

        void returnedToInventory() {
            require(inventoryArrows() == 1 && user.getInventory().contains(arrow) && arrowDrops().isEmpty(),
                    "exactly one Arrow with its original components must be returned to the inventory");
        }

        void noArrow() {
            require(inventoryArrows() == 0 && arrowDrops().isEmpty(),
                    "the inventory and nearby ground must have no Beetle Arrow");
            StandEntity stand = actor.power().getSummonedStandEntity();
            if (stand != null) {
                for (InteractionHand checkedHand : InteractionHand.values()) {
                    require(!stand.getItemInHand(checkedHand).is(arrow.getItem()),
                            "the summoned Stand has a Beetle Arrow in " + checkedHand);
                }
            }
        }

        void rewindBy(int offset) {
            NeoForge.EVENT_BUS.post(new RewindAppliedEvent(null, scene.level, state.evolutionStartGameTime() + offset,
                    user.getBoundingBox().inflate(4), TEST_SOURCE));
        }
    }
}
