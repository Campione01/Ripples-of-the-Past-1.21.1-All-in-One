package rotp.addons.ger.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.GoldExperienceRequiemGameEvents;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.state.GerPlayerState;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModItems;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The flight of a Requiem user, which is kept as it is: Resolve gives a GER user mayfly (the state remembers it was given)
 * and its end takes it back, except from a creative or spectator player. The evolution that earns the Resolve holds the
 * user up with levitation and leaves him on slow falling, whether it completes or is cancelled. The players are ticked
 * with doTick, the call of their connection's tick, which is where the player tick event comes from.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerFlightGameTests {
    private static final int SHORT_RESOLVE_TICKS = 6;
    private static final int LONG_RESOLVE_TICKS = 400;
    private static final int SETTLE_TICKS = 3;
    private static final int SLOW_FALLING_TICKS = 100;
    private static final int EVOLUTION_RESOLVE_AMPLIFIER = 5;
    private static final int TICKS_AFTER_EVOLUTION_START = 3;
    // a few ticks after a duration is set, which the tick it is set in has already counted down
    private static final int DURATION_MARGIN = 10;

    private GerFlightGameTests() {}

    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100, batch = "ger_flight_grant")
    public static void aSurvivalRequiemUserWithResolveGetsMayfly(GameTestHelper helper) {
        new Sequence(helper, "flight/grant", 40) {
            private Actor actor;
            private int settled;

            @Override
            boolean step() {
                if (actor == null) {
                    actor = scene.actor();
                    ServerPlayer user = actor.user();
                    scene.premise(GoldExperienceRequiemAddon.isGerUser(user)
                                    && user.gameMode.getGameModeForPlayer() == GameType.SURVIVAL,
                            "a survival Requiem user");
                    user.doTick();
                    scene.premise(!user.getAbilities().mayfly && !state(user).flightGranted(),
                            "no Resolve, no flight");
                    resolve(user, LONG_RESOLVE_TICKS);
                    return false;
                }
                ServerPlayer user = actor.user();
                user.doTick();
                helper.assertTrue(user.hasEffect(ModStatusEffects.RESOLVE)
                                && user.getAbilities().mayfly && state(user).flightGranted(),
                        scene.id + ": a Requiem user with Resolve must be able to fly and the state must say it was"
                                + " granted; mayfly " + user.getAbilities().mayfly + ", flightGranted "
                                + state(user).flightGranted());
                return ++settled >= SETTLE_TICKS;
            }
        }.start();
    }

    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100, batch = "ger_flight_ends")
    public static void flyingAndMayflyEndWithResolve(GameTestHelper helper) {
        new ResolveEndsSequence(helper, "flight/ends", null).start();
    }

    /**
     * The same end, seen at the add-on's own tick event: the player tick's tail clears flying of a player who may not fly
     * (ServerPlayer.doTick) whatever the add-on does, so the event is posted by itself here.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100, batch = "ger_flight_ends_at_event")
    public static void theEndOfResolveClearsFlyingAndMayflyAtTheAddonsTickEvent(GameTestHelper helper) {
        new Sequence(helper, "flight/ends-at-event", 40) {
            private Actor actor;

            @Override
            boolean step() {
                if (actor == null) {
                    actor = scene.actor();
                    resolve(actor.user(), LONG_RESOLVE_TICKS);
                    return false;
                }
                ServerPlayer user = actor.user();
                user.doTick();
                scene.premise(user.getAbilities().mayfly && state(user).flightGranted(), "Resolve granted flight");
                user.getAbilities().flying = true;
                user.removeEffect(ModStatusEffects.RESOLVE);
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(user));
                helper.assertTrue(!user.getAbilities().mayfly && !user.getAbilities().flying
                                && !state(user).flightGranted(),
                        scene.id + ": without Resolve the add-on's tick must take flying and mayfly back and forget the"
                                + " grant; mayfly " + user.getAbilities().mayfly + ", flying "
                                + user.getAbilities().flying + ", flightGranted " + state(user).flightGranted());
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100, batch = "ger_flight_creative")
    public static void aCreativeRequiemUserKeepsMayflyWhenResolveEnds(GameTestHelper helper) {
        new ResolveEndsSequence(helper, "flight/creative", GameType.CREATIVE).start();
    }

    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100, batch = "ger_flight_spectator")
    public static void aSpectatorRequiemUserKeepsMayflyWhenResolveEnds(GameTestHelper helper) {
        new ResolveEndsSequence(helper, "flight/spectator", GameType.SPECTATOR).start();
    }

    /**
     * Mandom turns back to before the Resolve: the state has forgotten the grant, and the player's abilities are not turned
     * back. A second Requiem user could fly before, by somebody else's doing, and goes on flying.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 400, batch = "ger_flight_rewound")
    public static void aRewindToBeforeResolveTakesBackTheFlightItGaveAndNoOther(GameTestHelper helper) {
        new Sequence(helper, "flight/rewound", GerRtzOthersRewindGameTests.NOTED_TICKS + 60) {
            private Actor mandom;
            private ServerPlayer byResolve;
            private ServerPlayer bySomebodyElse;
            private int resolvedAt;
            private int pressedAt;
            private int rewoundAt;

            @Override
            boolean step() {
                if (mandom == null) {
                    mandom = scene.listedStandUser(scene.origin.add(3.0D, 0.0D, 0.0D),
                            JojoRegistries.DEFAULT_STANDS_REG.get(GerRtzOthersRewindGameTests.MANDOM));
                    byResolve = scene.listedActor().user();
                    bySomebodyElse = scene.listedActor(scene.origin.add(-3.0D, 0.0D, 0.0D)).user();
                    bySomebodyElse.getAbilities().mayfly = true;
                    bySomebodyElse.onUpdateAbilities();
                    scene.listen(RewindAppliedEvent.class, event -> {
                        if (event.getRewinder() == mandom.user()) {
                            rewoundAt = tick;
                        }
                    });
                    return false;
                }
                byResolve.doTick();
                bySomebodyElse.doTick();
                if (tick <= GerRtzOthersRewindGameTests.NOTED_TICKS) {
                    return false;
                }
                if (resolvedAt == 0) {
                    resolvedAt = tick;
                    resolve(byResolve, LONG_RESOLVE_TICKS);
                    resolve(bySomebodyElse, LONG_RESOLVE_TICKS);
                    return false;
                }
                if (pressedAt == 0) {
                    if (tick - resolvedAt < SETTLE_TICKS) {
                        return false;
                    }
                    scene.premise(byResolve.getAbilities().mayfly && state(byResolve).flightGranted()
                                    && bySomebodyElse.getAbilities().mayfly && !state(bySomebodyElse).flightGranted(),
                            "Resolve gave the one flight, and the other had it");
                    for (ServerPlayer player : new ServerPlayer[] {byResolve, bySomebodyElse}) {
                        player.getAbilities().flying = true;
                        player.onUpdateAbilities();
                    }
                    scene.press(mandom, null, GerRtzOthersRewindGameTests.TIME_REWIND,
                            GerRtzOthersRewindGameTests.TIME_REWIND, InputMethod.CLICK, GerMeleeGameTestScene.SPECIAL);
                    pressedAt = tick;
                    return false;
                }
                if (rewoundAt == 0) {
                    helper.assertTrue(tick - pressedAt < GerRtzOthersRewindGameTests.PATIENCE_TICKS,
                            scene.id + ": Mandom's rewind does not come");
                    return false;
                }
                if (tick - rewoundAt < SETTLE_TICKS) {
                    return false;
                }
                scene.premise(!byResolve.hasEffect(ModStatusEffects.RESOLVE)
                                && !bySomebodyElse.hasEffect(ModStatusEffects.RESOLVE)
                                && byResolve.gameMode.getGameModeForPlayer() == GameType.SURVIVAL,
                        "the rewind has taken Resolve back");
                helper.assertTrue(!byResolve.getAbilities().mayfly && !byResolve.getAbilities().flying
                                && !state(byResolve).flightGranted(),
                        scene.id + ": turned back to before Resolve a survival user must not fly; mayfly "
                                + byResolve.getAbilities().mayfly + ", flying " + byResolve.getAbilities().flying
                                + ", flightGranted " + state(byResolve).flightGranted());
                helper.assertTrue(bySomebodyElse.getAbilities().mayfly && bySomebodyElse.getAbilities().flying,
                        scene.id + ": a flight that somebody else gave must stay; mayfly "
                                + bySomebodyElse.getAbilities().mayfly + ", flying "
                                + bySomebodyElse.getAbilities().flying);
                return true;
            }
        }.start();
    }

    /** A control Requiem user in the same scene shows that the ticks do grant flight, so no flight elsewhere is no accident. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100, batch = "ger_flight_other_stand")
    public static void resolveWithoutTheRequiemStandGivesNoFlight(GameTestHelper helper) {
        new Sequence(helper, "flight/other-stand", 40) {
            private Actor control;
            private Actor otherStand;
            private ServerPlayer noStand;
            private int settled;

            @Override
            boolean step() {
                if (control == null) {
                    control = scene.actor();
                    otherStand = scene.standUser(scene.origin.add(2.0D, 0.0D, 0.0D), 0, ModStands.THE_WORLD.get(), false);
                    noStand = scene.client(scene.origin.add(-2.0D, 0.0D, 0.0D)).player();
                    StandPower bare = StandPower.get(noStand);
                    scene.premise(!GoldExperienceRequiemAddon.isGerUser(otherStand.user())
                                    && otherStand.power().hasPower()
                                    && (bare == null || !bare.hasPower()),
                            "one user of another Stand and one player with no Stand");
                    for (ServerPlayer player : new ServerPlayer[] {control.user(), otherStand.user(), noStand}) {
                        resolve(player, LONG_RESOLVE_TICKS);
                    }
                    return false;
                }
                control.user().doTick();
                otherStand.user().doTick();
                for (ServerPlayer player : new ServerPlayer[] {otherStand.user(), noStand}) {
                    helper.assertTrue(player.hasEffect(ModStatusEffects.RESOLVE)
                                    && !player.getAbilities().mayfly && !state(player).flightGranted(),
                            scene.id + ": Resolve alone gives no flight to a player whose Stand is not Requiem; "
                                    + player.getGameProfile().getName() + " has mayfly " + player.getAbilities().mayfly
                                    + ", flightGranted " + state(player).flightGranted());
                }
                helper.assertTrue(control.user().getAbilities().mayfly && state(control.user()).flightGranted(),
                        scene.id + ": the control Requiem user with Resolve does not fly, so the ticks prove nothing");
                return ++settled >= SETTLE_TICKS;
            }
        }.start();
    }

    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100, batch = "ger_flight_evolution_start")
    public static void theBeetleArrowStartsTheEvolutionWithoutLiftingTheUser(GameTestHelper helper) {
        new Sequence(helper, "flight/evolution-start", 40) {
            private Actor actor;
            private int ticks;

            @Override
            boolean step() {
                if (actor == null) {
                    actor = evolver(scene);
                    useArrow(helper, scene, actor);
                    ServerPlayer user = actor.user();
                    helper.assertTrue(state(user).isEvolving()
                                    && state(user).evolutionRemaining() == GoldExperienceRequiemGameEvents.EVOLUTION_TICKS
                                    && user.getMainHandItem().isEmpty(),
                            scene.id + ": the arrow must start the evolution for "
                                    + GoldExperienceRequiemGameEvents.EVOLUTION_TICKS + " ticks; evolving "
                                    + state(user).isEvolving() + ", arrow left " + user.getMainHandItem());
                    StandEntity stand = actor.power().getSummonedStandEntity();
                    scene.premise(stand != null, "Gold Experience summoned");
                    InteractionHand rightHand = stand.getMainArm() == HumanoidArm.RIGHT
                            ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
                    ItemStack held = stand.getItemInHand(rightHand);
                    helper.assertTrue(held.is(ModItems.STAND_ARROW_BEETLE.get()) && held.getCount() == 1,
                            scene.id + ": Gold Experience's right hand must hold one Beetle Arrow");
                    return false;
                }
                ServerPlayer user = actor.user();
                user.doTick();
                helper.assertTrue(state(user).isEvolving() && !user.hasEffect(MobEffects.LEVITATION),
                        scene.id + ": the user must still be evolving, on the ground; evolving " + state(user).isEvolving()
                                + ", levitation " + user.hasEffect(MobEffects.LEVITATION));
                return ++ticks >= TICKS_AFTER_EVOLUTION_START;
            }
        }.start();
    }

    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100, batch = "ger_flight_evolution_complete")
    public static void completingTheEvolutionGivesSlowFalling(GameTestHelper helper) {
        new Sequence(helper, "flight/evolution-complete", 40) {
            private Actor actor;
            private int ticks;

            @Override
            boolean step() {
                if (actor == null) {
                    actor = evolver(scene);
                    useArrow(helper, scene, actor);
                    ServerPlayer user = actor.user();
                    scene.premise(state(user).isEvolving(), "evolving");
                    state(user).skipEvolutionTo(GoldExperienceRequiemGameEvents.EVOLUTION_TICKS - 2);
                    return false;
                }
                ServerPlayer user = actor.user();
                user.doTick();
                if (++ticks < 2) {
                    helper.assertTrue(state(user).isEvolving(), scene.id + ": the evolution ended a tick early");
                    return false;
                }
                requireCompleted(helper, scene, actor);
                helper.assertTrue(user.getInventory().countItem(ModItems.STAND_ARROW_BEETLE.get()) == 0,
                        scene.id + ": completing GER must leave no Beetle Arrow in the inventory");
                helper.assertTrue(scene.level.getEntitiesOfClass(ItemEntity.class,
                                user.getBoundingBox().inflate(8.0D),
                                item -> item.getItem().is(ModItems.STAND_ARROW_BEETLE.get())).isEmpty(),
                        scene.id + ": completing GER must leave no dropped Beetle Arrow");
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100, batch = "ger_flight_evolution_cancel")
    public static void cancellingTheEvolutionOnTheGroundLeavesNoEffect(GameTestHelper helper) {
        new Sequence(helper, "flight/evolution-cancel", 40) {
            private Actor actor;

            @Override
            boolean step() {
                ServerPlayer user = actor != null ? actor.user() : null;
                if (actor == null) {
                    actor = evolver(scene);
                    useArrow(helper, scene, actor);
                    user = actor.user();
                    scene.premise(state(user).isEvolving(), "evolving");
                    // a user whose Stand is no longer Gold Experience has no evolution to finish
                    StandPower power = actor.power();
                    scene.premise(StandPowerTransitions.replace(power,
                                            power.getStandInstance().orElseThrow().getStandId(),
                                            new StandInstance(ModStands.THE_WORLD.get())).applied(),
                            "the Stand is replaced");
                    return false;
                }
                user.doTick();
                helper.assertTrue(!state(user).isEvolving() && !user.hasEffect(MobEffects.LEVITATION)
                                && !user.hasEffect(MobEffects.SLOW_FALLING) && !user.hasEffect(ModStatusEffects.RESOLVE),
                        scene.id + ": an evolution cancelled on the ground must leave no effect; evolving "
                                + state(user).isEvolving() + ", effects " + user.getActiveEffects());
                helper.assertTrue(user.getInventory().countItem(ModItems.STAND_ARROW_BEETLE.get()) == 1,
                        scene.id + ": cancelling before impact must refund exactly one Beetle Arrow");
                return true;
            }
        }.start();
    }

    /** The whole of it: the Resolve it ends with gives its user flight. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 500, batch = "ger_flight_evolution_full")
    public static void aFullEvolutionEndsInResolveThatLetsTheUserFly(GameTestHelper helper) {
        new Sequence(helper, "flight/evolution-full", GoldExperienceRequiemGameEvents.EVOLUTION_TICKS + 60) {
            private Actor actor;
            private int ticks;
            private boolean completed;

            @Override
            boolean step() {
                if (actor == null) {
                    actor = evolver(scene);
                    useArrow(helper, scene, actor);
                    return false;
                }
                ServerPlayer user = actor.user();
                user.doTick();
                if (completed) {
                    helper.assertTrue(user.getAbilities().mayfly && state(user).flightGranted(),
                            scene.id + ": the Requiem user the evolution made, with its Resolve, must be able to fly;"
                                    + " mayfly " + user.getAbilities().mayfly + ", flightGranted "
                                    + state(user).flightGranted());
                    return true;
                }
                ticks++;
                if (state(user).isEvolving()) {
                    helper.assertTrue(ticks < GoldExperienceRequiemGameEvents.EVOLUTION_TICKS,
                            scene.id + ": the evolution must end with its last tick; tick " + ticks);
                    return false;
                }
                helper.assertTrue(ticks == GoldExperienceRequiemGameEvents.EVOLUTION_TICKS,
                        scene.id + ": the evolution ended after " + ticks + " ticks");
                requireCompleted(helper, scene, actor);
                completed = true;
                return false;
            }
        }.start();
    }

    private static GerPlayerState state(ServerPlayer player) {
        return GoldExperienceRequiemAddon.playerState(player);
    }

    private static void resolve(ServerPlayer player, int ticks) {
        player.addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE, ticks, 0, false, false, true));
    }

    /** A Gold Experience user at max Resolve level with the beetle arrow in hand. */
    static Actor evolver(GerMeleeGameTestScene scene) {
        return evolver(scene, 0);
    }

    static Actor evolver(GerMeleeGameTestScene scene, float yaw) {
        Actor actor = scene.standUser(scene.origin, yaw, ModStands.GOLD_EXPERIENCE.get(), false);
        StandPower power = actor.power();
        scene.premise(power.getPowerType() == ModStands.GOLD_EXPERIENCE.get()
                        && power.getResolveLevel() >= power.getMaxResolveLevel(),
                "a Gold Experience user at max Resolve level");
        // the evolution leaves the Requiem Stand out, which the scene does not know to put away
        scene.onClose(() -> {
            if (power.isSummoned()) {
                power.getPowerType().forceUnsummon(actor.user(), power);
            }
        });
        actor.user().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.STAND_ARROW_BEETLE.get()));
        return actor;
    }

    static void useArrow(GameTestHelper helper, GerMeleeGameTestScene scene, Actor actor) {
        PlayerInteractEvent.RightClickItem use =
                new PlayerInteractEvent.RightClickItem(actor.user(), InteractionHand.MAIN_HAND);
        NeoForge.EVENT_BUS.post(use);
        helper.assertTrue(use.isCanceled() && use.getCancellationResult() == InteractionResult.SUCCESS,
                scene.id + ": the beetle arrow of a ready Gold Experience user must be taken: canceled "
                        + use.isCanceled() + ", result " + use.getCancellationResult());
    }

    /** Right after the tick the evolution completed in. */
    private static void requireCompleted(GameTestHelper helper, GerMeleeGameTestScene scene, Actor actor) {
        ServerPlayer user = actor.user();
        MobEffectInstance slowFalling = user.getEffect(MobEffects.SLOW_FALLING);
        MobEffectInstance resolve = user.getEffect(ModStatusEffects.RESOLVE);
        helper.assertTrue(!state(user).isEvolving()
                        && actor.power().getPowerType() == GoldExperienceRequiemAddon.GER_STAND.get()
                        && actor.power().getSummonedStandEntity() != null,
                scene.id + ": the evolution must be over and Requiem summoned; evolving " + state(user).isEvolving()
                        + ", Stand " + actor.power().getPowerType());
        helper.assertTrue(!user.hasEffect(MobEffects.LEVITATION)
                        && slowFalling != null && slowFalling.getDuration() > SLOW_FALLING_TICKS - DURATION_MARGIN
                        && slowFalling.getDuration() <= SLOW_FALLING_TICKS,
                scene.id + ": the completed evolution must take levitation away and give slow falling for "
                        + SLOW_FALLING_TICKS + " ticks; levitation " + user.hasEffect(MobEffects.LEVITATION)
                        + ", slow falling " + slowFalling);
        helper.assertTrue(resolve != null && resolve.getAmplifier() == EVOLUTION_RESOLVE_AMPLIFIER
                        && resolve.getDuration() > GoldExperienceRequiemGameEvents.EVOLUTION_RESOLVE_TICKS - DURATION_MARGIN
                        && resolve.getDuration() <= GoldExperienceRequiemGameEvents.EVOLUTION_RESOLVE_TICKS,
                scene.id + ": the completed evolution must give Resolve level " + EVOLUTION_RESOLVE_AMPLIFIER + " for "
                        + GoldExperienceRequiemGameEvents.EVOLUTION_RESOLVE_TICKS + " ticks; Resolve " + resolve);
    }

    /**
     * A survival Requiem user is given flight by a short Resolve, which then runs out. A survival user loses mayfly and
     * flying with it; one who has turned creative or spectator since keeps both, and the state forgets the grant in
     * every case.
     */
    private static final class ResolveEndsSequence extends Sequence {
        private final GameType later;
        private Actor actor;
        private boolean granted;

        ResolveEndsSequence(GameTestHelper helper, String id, GameType later) {
            super(helper, id, 40);
            this.later = later;
        }

        @Override
        boolean step() {
            if (actor == null) {
                actor = scene.actor();
                scene.premise(actor.user().gameMode.getGameModeForPlayer() == GameType.SURVIVAL,
                        "a survival Requiem user");
                resolve(actor.user(), SHORT_RESOLVE_TICKS);
                return false;
            }
            ServerPlayer user = actor.user();
            user.doTick();
            if (!granted) {
                granted = true;
                scene.premise(user.getAbilities().mayfly && state(user).flightGranted(), "Resolve granted flight");
                if (later != null) {
                    scene.premise(user.gameMode.changeGameModeForPlayer(later)
                                    && user.getAbilities().mayfly,
                            "the user is now " + later);
                }
                user.getAbilities().flying = true;
                user.onUpdateAbilities();
                scene.premise(state(user).flightGranted(), "the state still holds the grant");
                return false;
            }
            if (user.hasEffect(ModStatusEffects.RESOLVE)) {
                helper.assertTrue(user.getAbilities().mayfly && user.getAbilities().flying,
                        scene.id + ": flight must last as long as Resolve does");
                return false;
            }
            boolean keeps = later != null;
            helper.assertTrue(!state(user).flightGranted()
                            && user.getAbilities().mayfly == keeps && user.getAbilities().flying == keeps,
                    scene.id + ": Resolve has ended; the user (" + (keeps ? later : GameType.SURVIVAL) + ") must "
                            + (keeps ? "keep" : "lose") + " mayfly and flying and the grant must be forgotten; mayfly "
                            + user.getAbilities().mayfly + ", flying " + user.getAbilities().flying
                            + ", flightGranted " + state(user).flightGranted());
            return true;
        }
    }
}
