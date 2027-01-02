package rotp.addons.ger.gametest;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.ability.GerReturnToZeroAbility;
import rotp.addons.ger.client.GerDisablerClientState;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.ScenePlayer;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.network.GerDisablerPayloads;
import rotp.addons.ger.state.GerLivingState;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.api.time.TimeImmunities;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * Owner Q9: the holder of Gold Experience Requiem may press the manual Return to Zero in someone else's time stop, in
 * another Requiem's lockdown and in an acceleration, and it really runs. Its stamina, cooldown and the Disabler's refusal
 * stay; what the press ends stays under rules G1, G2 and G3.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzTimeStatesGameTests {
    private static final short RTZ_KEY = 408;
    private static final int STOP_CHUNK_RANGE = 8;
    /** One chunk round it is stopped, and that is not the holder's. */
    private static final int EXEMPT_STOP_CHUNKS_AWAY = 2;
    private static final int OLDER_STOP = 77_101;
    private static final int LATER_STOP = 77_102;
    private static final int FAR_STOP = 77_103;
    private static final int EXEMPT_STOP = 77_104;
    private static final String ON_DISABLE = "jojo.message.action_condition.on_disable";
    private static final String USABLE = "usable";
    private static final String RTZ = GoldExperienceRequiemAddon.GER_RETURN_TO_ZERO_NAME;
    private static final String MARK = GoldExperienceRequiemAddon.GER_RETURN_TO_ZERO_MARK_NAME;
    private static final String NO_MARK = "jojo.message.action_condition.ger_rtz_no_mark";
    /** Stands for every other skill. */
    private static final String PUNCH = "ger_stand_heavy_punch";
    private static final double SAME_PLACE = 1.0E-3D;

    private static final ResourceLocation RATES = GoldExperienceRequiemAddon.id("gametest_time_states");
    private static final Set<UUID> HELD_BACK = ConcurrentHashMap.newKeySet();
    private static final float ACCELERATION = 4.0F;
    private static volatile boolean accelerating;
    private static boolean ratesRegistered;
    /** Exempt from the Return to Zero of the user with this id, and from no other rewind. */
    private static LivingEntity exemptStopper;
    private static UUID exemptFrom;

    static {
        TimeImmunities.register(GoldExperienceRequiemAddon.id("gametest_exempt_stopper"),
                (entity, question, point, rewinder) -> entity == exemptStopper
                        && question == TimeImmunities.Question.EXEMPT_FROM_REWIND
                        && rewinder.equals(new TimeImmunities.Rewinder(
                                GerRtzRewindService.RETURN_TO_ZERO_SOURCE, exemptFrom)));
    }

    private GerRtzTimeStatesGameTests() {}

    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_rtz_frozen_stand_out")
    public static void aFrozenHolderPressesReturnToZeroWithHisStandOut(GameTestHelper helper) {
        new FrozenPressSequence(helper, "rtz-states/frozen-stand-out", true).start();
    }

    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_rtz_frozen_stand_away")
    public static void aFrozenHolderPressesReturnToZeroWithHisStandAway(GameTestHelper helper) {
        new FrozenPressSequence(helper, "rtz-states/frozen-stand-away", false).start();
    }

    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 300, batch = "ger_rtz_in_lockdown")
    public static void anotherRequiemsLockdownLetsReturnToZeroThroughAndNothingElse(GameTestHelper helper) {
        new LockdownPressSequence(helper).start();
    }

    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100, batch = "ger_rtz_under_disabler")
    public static void theDisablerStillRefusesReturnToZero(GameTestHelper helper) {
        new DisablerSequence(helper).start();
    }

    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_rtz_in_acceleration")
    public static void aHeldBackHolderPressesReturnToZeroInAnAcceleration(GameTestHelper helper) {
        new AccelerationSequence(helper).start();
    }

    private static String answer(ConditionCheck check) {
        if (check.isPositive()) {
            return USABLE;
        }
        Component warning = check.getWarning();
        if (warning == null) {
            return "refused without a message";
        }
        return warning.getContents() instanceof TranslatableContents text ? text.getKey() : warning.getString();
    }

    private static AbilityConditionCheck freshKey(GerMeleeGameTestScene scene, Power<?> power, String name) {
        Ability base = power.getAbility(name);
        scene.premise(base != null, "the moveset has " + name);
        AvailableAbilities moves = power.updateAvailableMoves();
        moves.update(power, power.getMoveset());
        AbilityConditionCheck key = moves.getContextVariationContainer(base);
        scene.premise(key != null && key.ability == base, name + " resolves to itself");
        return key;
    }

    static String keyAnswer(GerMeleeGameTestScene scene, Actor actor, String name) {
        return answer(freshKey(scene, actor.power(), name).conditionCheck);
    }

    /**
     * As the server takes a press: the slot's check, then the press with what its client sends along.
     *
     * @return whether the slot let it through
     */
    static boolean pressReturnToZero(GerMeleeGameTestScene scene, Actor actor) {
        return press(actor.user(), freshKey(scene, actor.power(), RTZ), false);
    }

    /** The variation of the same slot: sets the mark, or is held while one stands. */
    static boolean pressMark(GerMeleeGameTestScene scene, Actor actor) {
        return press(actor.user(), freshKey(scene, actor.power(), MARK), true);
    }

    /**
     * The same input for GameTests in modules where this Stand is optional.
     *
     * @param second false sets the mark, true zeroes
     */
    public static void pressReturnToZero(GameTestHelper helper, ServerPlayer user, boolean second) {
        StandPower power = StandPower.get(user);
        AbilityInput.keyRelease(RTZ_KEY, user);
        AvailableAbilities moves = power.updateAvailableMoves();
        moves.update(power, power.getMoveset());
        String move = second ? RTZ : MARK;
        AbilityConditionCheck key = moves.getContextVariationContainer(power.getAbility(move));
        helper.assertTrue(key != null && move.equals(key.ability.name()) && GerRtzRewindService.isRunning(user) == second,
                "Return to Zero is not ready for " + (second ? "the zero" : "the mark"));
        helper.assertTrue(press(user, key, !second), "Return to Zero was refused: " + answer(key.conditionCheck));
    }

    private static boolean press(ServerPlayer user, AbilityConditionCheck key, boolean variationKey) {
        boolean taken = AbilityInput.withConditionCheck(key, user, InputMethod.CLICK);
        if (taken) {
            FriendlyByteBuf sent = new FriendlyByteBuf(Unpooled.buffer());
            try {
                sent.writeBoolean(variationKey);
                AbilityInput.keyPress(RTZ_KEY, key.ability, user, sent, InputMethod.CLICK, 0,
                        BufferingState.clickCanBuffer(), key.ability.getAbilityId());
            }
            finally {
                sent.release();
            }
        }
        return taken;
    }

    static void releaseReturnToZero(Actor actor) {
        AbilityInput.keyRelease(RTZ_KEY, actor.user());
    }

    private static void asOwnClient(Actor actor, boolean ownClient) {
        ((ScenePlayer) actor.user()).ownClient = ownClient;
    }

    private static GerDisablerPayloads.StatePayload lastTold(Actor actor) {
        GerDisablerPayloads.StatePayload last = null;
        List<Object> received = actor.received();
        for (Object packet : received) {
            if (packet instanceof GerDisablerPayloads.StatePayload state && state.entityId() == actor.user().getId()) {
                last = state;
            }
        }
        return last;
    }

    private static boolean locked(LivingEntity entity) {
        return GoldExperienceRequiemAddon.livingState(entity).returnToZeroDisabled();
    }

    private static Mob asItIsNow(GerMeleeGameTestScene scene, Mob before) {
        Entity now = scene.bodyOf(before);
        scene.helper.assertTrue(now instanceof Mob, scene.id + ": the mob is gone after the zero: " + now);
        return (Mob) now;
    }

    private static boolean samePlace(Vec3 a, Vec3 b) {
        return a.distanceTo(b) < SAME_PLACE;
    }

    /**
     * Someone else's stop holds the holder and gives him a mark (the owner, 2026-12-29); he can set none in it. A later one
     * comes, and he zeroes. Both end, because they hold him (owner Q9) and their stopper is within his four chunks, and he
     * stands where he stood (a zero leaves its owner's place alone); a stop elsewhere, older than the mark, runs on (G1), and so does a
     * later one elsewhere whose stopper stands beside him and is exempt from his rewind; the mob stays where the zero put
     * it; the press took its stamina and its cooldown; nobody stays locked. With his Stand away the stop has brought it out
     * (GerInvasion); he calls it back, and his press summons it again, as out of stopped time.
     */
    private static final class FrozenPressSequence extends Sequence {
        private final boolean standOut;
        private GerRtzUses uses;
        private Actor actor;
        private Mob mob;
        private Actor stopper;
        private Vec3 markedMob;
        private Vec3 standsAt;
        private boolean frozen;
        private int pressedAt;
        private float staminaAtThePress;
        /** As the zero left them, before the next tick of the Stand's stamina. */
        private float staminaAfter = -1.0F;
        private int cooldownAfter;
        private Vec3 mobAtTheZero = Vec3.ZERO;

        FrozenPressSequence(GameTestHelper helper, String id, boolean standOut) {
            super(helper, id, 160);
            this.standOut = standOut;
        }

        private TimeStopState stops() {
            return scene.level.getData(ModDataAttachmentTypes.TIME_STOP.get());
        }

        private void stop(int id) {
            stop(id, new ChunkPos(actor.user().blockPosition()));
        }

        private void stop(int id, ChunkPos center) {
            stop(id, center, STOP_CHUNK_RANGE, stopper.user());
        }

        private void stop(int id, ChunkPos center, int range, LivingEntity by) {
            scene.premise(stops().tryPutInstance(new TimeStopState.Instance(id, 300, 300,
                            center, range, by.getId(),
                            "ger_rtz_time_states")),
                    "the stop " + id + " starts");
        }

        @Override
        boolean step() {
            if (actor == null) {
                // a stop ends once no user with a time stop holds it
                stopper = scene.standUser(scene.origin.add(-2.0D, 0.0D, 0.0D), 0, ModStands.THE_WORLD.get(), false);
                scene.premise(stopper.power().getAbility("time_stop").isAbilityUnlocked(stopper.power()),
                        "The World's user has its time stop");
                // before the holder is there, so that it gives no mark and is older than the one the next stop gives
                ChunkPos chunk = new ChunkPos(BlockPos.containing(scene.origin));
                stop(FAR_STOP, new ChunkPos(chunk.x + 3 * STOP_CHUNK_RANGE, chunk.z));
                actor = scene.actor();
                uses = new GerRtzUses(scene, actor);
                scene.listen(ZeroingEvent.class, event -> {
                    if (event.getUser() == actor.user()) {
                        staminaAfter = actor.power().getStamina();
                        cooldownAfter = actor.power().getAbilityCooldown(RTZ);
                        mobAtTheZero = asItIsNow(scene, mob).position();
                    }
                });
                mob = scene.cow(scene.origin.add(2.0D, 0.0D, 0.0D));
                exemptStopper = scene.standUser(scene.origin.add(-2.0D, 0.0D, 2.0D), 0, ModStands.THE_WORLD.get(),
                        false).user();
                exemptFrom = actor.user().getUUID();
                markedMob = mob.position();
                standsAt = actor.user().position();
                scene.onClose(() -> {
                    stops().removeInstance(OLDER_STOP);
                    stops().removeInstance(LATER_STOP);
                    stops().removeInstance(FAR_STOP);
                    stops().removeInstance(EXEMPT_STOP);
                    exemptStopper = null;
                    stops().endAbsoluteStopForDepartingOwner(stopper.user());
                    TimeStopState.removeClientInstance(stopper.user().getId());
                });
                if (!standOut) {
                    actor.type().forceUnsummon(actor.user(), actor.power());
                }
                return false;
            }
            if (!frozen) {
                frozen = true;
                stop(OLDER_STOP);
                scene.premise(stops().shouldFreeze(actor.user()) && GerRtzRewindService.isRunning(actor.user()),
                        "the stop freezes the holder and gives him a mark");
                return false;
            }
            if (pressedAt == 0) {
                if (!uses.begun() || !uses.mayZero()) {
                    return false;
                }
                pressedAt = tick;
                long setAt = GoldExperienceRequiemAddon.playerState(actor.user()).returnToZeroSetAt();
                helper.assertTrue(!pressMark(scene, actor)
                                && GoldExperienceRequiemAddon.playerState(actor.user()).returnToZeroSetAt() == setAt,
                        scene.id + ": frozen in the stop, he can set another mark or hold the key that wipes his");
                scene.premise(GoldExperienceRequiemAddon.activeStand(actor.user()) != null,
                        "the stop that holds the holder has his Requiem out" + (standOut ? "" : " (brought out by it)"));
                if (!standOut) {
                    // he calls it back: his press, not the stop, puts it out again
                    actor.type().forceUnsummon(actor.user(), actor.power());
                    scene.premise(GoldExperienceRequiemAddon.activeStand(actor.user()) == null,
                            "his Requiem is away again when he presses");
                }
                press();
                return false;
            }
            if (tick == pressedAt + 1) {
                verifyPress();
            }
            helper.assertTrue(stops().getInstance(FAR_STOP).isPresent() && !stops().shouldFreeze(actor.user()),
                    scene.id + ": rule G1 leaves a stop elsewhere, older than the first use, running; running "
                            + stops().getInstance(FAR_STOP).isPresent() + ", the holder frozen "
                            + stops().shouldFreeze(actor.user()));
            helper.assertTrue(samePlace(actor.user().position(), standsAt),
                    scene.id + ": the holder is at " + actor.user().position() + ", he stood at " + standsAt);
            if (GerRtzRewindService.hasActivePresentation(actor.user())) {
                return false;
            }
            helper.assertTrue(!locked(mob) && !locked(actor.power().getSummonedStandEntity())
                            && samePlace(mob.position(), markedMob),
                    scene.id + ": the presentation is over, " + (tick - pressedAt) + " ticks after the press, and"
                            + " left the mob locked " + locked(mob) + " at " + mob.position() + ", marked at " + markedMob
                            + ", the Stand locked " + locked(actor.power().getSummonedStandEntity()));
            if (standOut) {
                verifyAbsoluteMovement();
            }
            return true;
        }

        private TimeStopState.Instance putAbsolute(ChunkPos center, int range) {
            int ownerId = stopper.user().getId();
            var instance = new TimeStopState.Instance(ownerId, 100, 100, center, range, ownerId,
                    "ger_rtz_time_states").withAbsolute(true);
            scene.premise(stops().tryPutInstance(instance), "the absolute stop starts");
            return stops().getInstance(ownerId).orElseThrow();
        }

        // The owner, R773: Over Heaven's stop holds the holder like any user, and leaves only his Stand moving.
        private void verifyAbsoluteMovement() {
            // The holder, summoned Stand and control mob can straddle a chunk boundary.
            TimeStopState.Instance absolute = putAbsolute(actor.user().chunkPosition(), 2);
            StandEntity body = actor.power().getSummonedStandEntity();
            scene.premise(body != null && absolute.covers(body.chunkPosition()) && stops().shouldFreeze(mob),
                    "the absolute stop covers the summoned Requiem and freezes a nearby control mob");
            TimeStopState.putClientInstance(scene.level, absolute);
            helper.assertTrue(stops().shouldFreeze(actor.user()) && !stops().shouldFreeze(body)
                            && TimeStopState.shouldFreezeClientEntity(actor.user())
                            && !TimeStopState.shouldFreezeClientEntity(body)
                            && TimeStopState.shouldFreezeClientEntity(mob),
                    "C4 GerWorldState: the absolute stop must hold the Requiem holder and leave only his body moving, on both sides");
        }

        private void press() {
            mob.moveTo(markedMob.x + 1.0D, markedMob.y, markedMob.z);
            TimeStopState.repinOrReleaseOnServer(mob);
            // one that is after him is his enemy at the press, and goes back; his own side keeps its place
            mob.setTarget(actor.user());
            stop(LATER_STOP);
            ChunkPos rim = new ChunkPos(actor.user().blockPosition());
            stop(EXEMPT_STOP, new ChunkPos(rim.x, rim.z + EXEMPT_STOP_CHUNKS_AWAY), 1, exemptStopper);
            // With the Stand away only the registered Return to Zero can admit this press.
            if (!standOut) {
                putAbsolute(actor.user().chunkPosition(), 2);
            }
            releaseReturnToZero(actor);
            String key = keyAnswer(scene, actor, RTZ);
            staminaAtThePress = actor.power().getStamina();
            boolean taken = pressReturnToZero(scene, actor);
            helper.assertTrue(taken && USABLE.equals(key),
                    scene.id + ": owner Q9: a frozen holder may press Return to Zero; its slot answers " + key);
        }

        private void verifyPress() {
            mob = asItIsNow(scene, mob);
            StandEntity stand = actor.power().getSummonedStandEntity();
            helper.assertTrue(!GerRtzRewindService.isRunning(actor.user())
                            && GerRtzRewindService.hasActivePresentation(actor.user()),
                    scene.id + ": the press of a frozen holder zeroes at the end of its tick; lit still "
                            + GerRtzRewindService.isRunning(actor.user()) + ", presentation "
                            + GerRtzRewindService.hasActivePresentation(actor.user()) + ": "
                            + GerRtzRewindService.lastRefusalForTests());
            if (!standOut) {
                helper.assertTrue(stops().getInstance(stopper.user().getId()).filter(TimeStopState.Instance::absolute).isPresent()
                                && stops().shouldFreeze(actor.user()) && stand != null && !stops().shouldFreeze(stand),
                        "Return to Zero must leave the absolute stop active and only the Stand mobile");
                stops().endAbsoluteStopForDepartingOwner(stopper.user());
            }
            helper.assertTrue(stops().getInstance(LATER_STOP).isEmpty() && stops().getInstance(OLDER_STOP).isEmpty()
                            && stops().getInstance(FAR_STOP).isPresent() && !stops().shouldFreeze(actor.user()),
                    scene.id + ": owner Q9: the press ends the stops that hold him and no other; later running "
                            + stops().getInstance(LATER_STOP).isPresent() + ", older running "
                            + stops().getInstance(OLDER_STOP).isPresent() + ", far running "
                            + stops().getInstance(FAR_STOP).isPresent());
            helper.assertTrue(stops().getInstance(EXEMPT_STOP).isPresent(),
                    scene.id + ": the press ended the later stop of somebody who is exempt from it");
            helper.assertTrue(samePlace(mobAtTheZero, markedMob),
                    scene.id + ": the rewind puts the frozen mob back, at " + mobAtTheZero);
            helper.assertTrue(staminaAfter == staminaAtThePress - GerReturnToZeroAbility.STAMINA_COST
                            && cooldownAfter == GerReturnToZeroAbility.COOLDOWN_TICKS,
                    scene.id + ": Q4 keeps its price; stamina " + staminaAtThePress + " became " + staminaAfter
                            + ", cooldown " + cooldownAfter);
            helper.assertTrue(stand != null && stand.isAddedToLevel()
                            && LivingComponentAction.getCurEntityAction(stand) == null,
                    scene.id + ": the press leaves the Stand out and idle: " + stand);
        }
    }

    /**
     * Holder A's Return to Zero locks holder B and his Stand down. B's slot and press pass while every other action stays
     * refused, on the server and on B's own client as told. B's press acts by B's own first use while A's presentation
     * runs: it frees B and his Stand and locks A in turn. Both presentations end and leave nobody locked, and B's
     * client is told.
     */
    private static final class LockdownPressSequence extends Sequence {
        private Actor holderA;
        private Actor holderB;
        private GerRtzUses usesOfA;
        private GerRtzUses usesOfB;
        private Mob mob;
        private Vec3 markedMob;
        private int litAt;
        private boolean rewound;
        private int pressedAt;
        private int clearAt = -1;

        LockdownPressSequence(GameTestHelper helper) {
            super(helper, "rtz-states/lockdown", 260);
        }

        @Override
        boolean step() {
            if (holderA == null) {
                setUp();
                return false;
            }
            if (litAt == 0) {
                if (usesOfA.begun() & usesOfB.begun()) {
                    litAt = tick;
                }
                return false;
            }
            if (!rewound) {
                if (tick - litAt < GerRtzUses.TICKS_TO_A_LASTING_LOCKDOWN) {
                    return false;
                }
                if (tick - litAt == GerRtzUses.TICKS_TO_A_LASTING_LOCKDOWN) {
                    mob.moveTo(markedMob.x + 1.0D, markedMob.y, markedMob.z);
                    // A's enemy at the press: it goes back to where it was at A's first use
                    mob.setTarget(holderA.user());
                }
                if (!usesOfA.zeroed()) {
                    return false;
                }
                rewound = true;
                mob = asItIsNow(scene, mob);
                scene.premise(locked(holderB.user()) && locked(holderB.stand()) && locked(mob) && !locked(holderA.user()),
                        "A's lockdown holds B, his Stand and the mob, not A");
                return false;
            }
            if (pressedAt == 0) {
                pressedAt = tick;
                requireOnlyReturnToZeroPasses();
                requireOwnClientFollows();
                releaseReturnToZero(holderB);
                helper.assertTrue(pressReturnToZero(scene, holderB),
                        scene.id + ": the lockdown refused B's Return to Zero press");
                return false;
            }
            if (tick == pressedAt + 1) {
                requirePressRan();
            }
            return requireEveryoneFree();
        }

        private void setUp() {
            holderA = scene.actor();
            holderB = scene.actor(scene.origin.add(3.0D, 0.0D, 0.0D), 0, null);
            usesOfA = new GerRtzUses(scene, holderA);
            usesOfB = new GerRtzUses(scene, holderB);
            mob = scene.cow(scene.origin.add(0.0D, 0.0D, 3.0D));
            markedMob = mob.position();
            scene.onClose(() -> {
                asOwnClient(holderB, false);
                GerDisablerClientState.setDisabled(holderB.user().getId(), false, false);
            });
            requireANewerLockdownMovesTheOlderOnesPin();
        }

        // A lockdown that outlasts a later rewind would pull the entity back to where it first held it.
        private void requireANewerLockdownMovesTheOlderOnesPin() {
            GerLivingState state = GoldExperienceRequiemAddon.livingState(mob);
            UUID older = UUID.randomUUID();
            UUID newer = UUID.randomUUID();
            Vec3 movedTo = markedMob.add(1.0D, 0.0D, 0.0D);
            state.startReturnToZeroDisable(older, mob, 100);
            mob.moveTo(movedTo.x, movedTo.y, movedTo.z);
            state.startReturnToZeroDisable(newer, mob, 5);
            state.clearReturnToZeroDisable(newer, mob);
            state.enforceReturnToZeroDisable(mob);
            Vec3 heldAt = mob.position();
            state.clearReturnToZeroDisable(older, mob);
            mob.moveTo(markedMob.x, markedMob.y, markedMob.z);
            helper.assertTrue(samePlace(heldAt, movedTo),
                    scene.id + ": the older lockdown pulled the entity back to " + heldAt + " from " + movedTo);
        }

        private void requireOnlyReturnToZeroPasses() {
            scene.premise(locked(holderB.user()), "A's lockdown still holds B a tick later");
            String rtz = keyAnswer(scene, holderB, RTZ);
            String punch = keyAnswer(scene, holderB, PUNCH);
            helper.assertTrue(USABLE.equals(rtz) && ON_DISABLE.equals(punch),
                    scene.id + ": owner Q9 lets only Return to Zero through another's lockdown; it answers " + rtz
                            + ", a punch " + punch);
        }

        private void requireOwnClientFollows() {
            GerDisablerPayloads.StatePayload told = lastTold(holderB);
            helper.assertTrue(told != null && told.disabled() && !told.byDisabler(),
                    scene.id + ": B's client is told of a lockdown that is not the Disabler: " + told);
            GerDisablerClientState.setDisabled(told.entityId(), told.disabled(), told.byDisabler());
            asOwnClient(holderB, true);
            try {
                String rtz = keyAnswer(scene, holderB, RTZ);
                String punch = keyAnswer(scene, holderB, PUNCH);
                helper.assertTrue(USABLE.equals(rtz) && ON_DISABLE.equals(punch),
                        scene.id + ": B's own client lets only Return to Zero through; it answers " + rtz
                                + ", a punch " + punch);
            }
            finally {
                asOwnClient(holderB, false);
            }
        }

        private void requirePressRan() {
            helper.assertTrue(!GerRtzRewindService.isRunning(holderB.user())
                            && GerRtzRewindService.hasActivePresentation(holderB.user())
                            && GerRtzRewindService.hasActivePresentation(holderA.user()),
                    scene.id + ": B's press zeroes at the end of its tick, beside A's presentation; B's lit still "
                            + GerRtzRewindService.isRunning(holderB.user()) + ", B's presentation "
                            + GerRtzRewindService.hasActivePresentation(holderB.user()) + ", A's "
                            + GerRtzRewindService.hasActivePresentation(holderA.user()) + ": "
                            + GerRtzRewindService.lastRefusalForTests());
            // it is no enemy of B's: his zero takes A's harm from it, and it is where A's zero put it
            helper.assertTrue(locked(holderA.user()) && !locked(mob) && samePlace(mob.position(), markedMob),
                    scene.id + ": B's zero locks A in turn and frees the mob where A's put it; A locked "
                            + locked(holderA.user()) + ", the mob locked " + locked(mob) + " at " + mob.position());
            String punch = keyAnswer(scene, holderB, PUNCH);
            helper.assertTrue(!locked(holderB.user()) && !locked(holderB.stand()) && USABLE.equals(punch),
                    scene.id + ": B's zero must free B and his Stand from A's lockdown; a punch answers " + punch);
        }

        private boolean requireEveryoneFree() {
            boolean running = GerRtzRewindService.hasActivePresentation(holderA.user())
                    || GerRtzRewindService.hasActivePresentation(holderB.user());
            if (running) {
                return false;
            }
            helper.assertTrue(!locked(holderA.user()) && !locked(holderB.user()) && !locked(holderA.stand())
                            && !locked(holderB.stand()) && !locked(mob),
                    scene.id + ": both presentations are over and someone stays locked: A " + locked(holderA.user())
                            + ", B " + locked(holderB.user()) + ", A's Stand " + locked(holderA.stand())
                            + ", B's Stand " + locked(holderB.stand()) + ", the mob " + locked(mob));
            if (clearAt < 0) {
                clearAt = tick;
                return false;
            }
            if (tick - clearAt < 2) {
                return false;
            }
            GerDisablerPayloads.StatePayload told = lastTold(holderB);
            helper.assertTrue(told != null && !told.disabled() && !told.byDisabler(),
                    scene.id + ": B's client is told the lockdown is over: " + told);
            return true;
        }
    }

    /**
     * The Disabler is no time state (Q4): alone or on top of a lockdown it refuses Return to Zero with its message, and a
     * client told it refuses too, while a client told of a lockdown alone does not.
     */
    private static final class DisablerSequence extends Sequence {
        private Actor actor;
        private boolean told;

        DisablerSequence(GameTestHelper helper) {
            super(helper, "rtz-states/disabler", 60);
        }

        @Override
        boolean step() {
            if (actor == null) {
                actor = scene.actor();
                scene.onClose(() -> {
                    asOwnClient(actor, false);
                    GerDisablerClientState.setDisabled(actor.user().getId(), false, false);
                });
                GoldExperienceRequiemAddon.livingState(actor.user()).applyDisabler(UUID.randomUUID(), 40);
                return false;
            }
            if (!told) {
                told = true;
                requireRefused("the Disabler");
                GerDisablerPayloads.StatePayload last = lastTold(actor);
                helper.assertTrue(last != null && last.disabled() && last.byDisabler(),
                        scene.id + ": the client is told the Disabler holds it: " + last);
                requireOwnClient(last.disabled(), last.byDisabler(), ON_DISABLE);
                // past the lockdown, on to the next question: there is no mark to go back to
                requireOwnClient(true, false, NO_MARK);
                GoldExperienceRequiemAddon.livingState(actor.user())
                        .startReturnToZeroDisable(UUID.randomUUID(), actor.user(), 2);
                requireRefused("the Disabler on top of a lockdown");
                return false;
            }
            return true;
        }

        private void requireRefused(String by) {
            String rtz = keyAnswer(scene, actor, RTZ);
            boolean taken = pressReturnToZero(scene, actor);
            helper.assertTrue(ON_DISABLE.equals(rtz) && !taken && !GerRtzRewindService.isRunning(actor.user()),
                    scene.id + ": " + by + " refuses Return to Zero; it answers " + rtz + ", the press taken " + taken
                            + ", lit " + GerRtzRewindService.isRunning(actor.user()));
        }

        private void requireOwnClient(boolean disabled, boolean byDisabler, String expected) {
            GerDisablerClientState.setDisabled(actor.user().getId(), disabled, byDisabler);
            asOwnClient(actor, true);
            try {
                String rtz = keyAnswer(scene, actor, RTZ);
                helper.assertTrue(expected.equals(rtz),
                        scene.id + ": a client told disabled " + disabled + ", by the Disabler " + byDisabler
                                + " answers " + rtz + " for Return to Zero, expected " + expected);
            }
            finally {
                asOwnClient(actor, false);
            }
        }
    }

    /**
     * Made in Heaven's mode A in the core's terms: the level's time runs faster, a being held back has its Stand actions
     * slowed. Nothing refuses the press and the slowed action still reaches its perform within a few ticks. The day time
     * stays the acceleration's (G3).
     */
    private static final class AccelerationSequence extends Sequence {
        private static final long DAY_AT_MARK = 1_000L;
        private static final long DAY_AT_PRESS = 13_000L;
        // One action step takes 1 / rate ticks, and the float carry may need one more.
        private static final int MOST_TICKS_TO_PERFORM = (int) ACCELERATION + 2;
        private Actor actor;
        private GerRtzUses uses;
        private int pressedAt;

        AccelerationSequence(GameTestHelper helper) {
            super(helper, "rtz-states/acceleration", 80);
        }

        private static synchronized void registerRates() {
            if (ratesRegistered) {
                return;
            }
            ratesRegistered = true;
            EntityTimeRates.register(RATES, (entity, channel) ->
                    channel == EntityTimeRates.Channel.STAND_ACTIONS && HELD_BACK.contains(entity.getUUID())
                            ? 1.0F / ACCELERATION
                            : EntityTimeRates.NO_RATE);
            LevelTimeRates.register(RATES, (level, channel) ->
                    channel == LevelTimeRates.Channel.TIME && accelerating
                            ? ACCELERATION
                            : LevelTimeRates.NO_RATE);
        }

        @Override
        boolean step() {
            if (actor == null) {
                registerRates();
                actor = scene.actor();
                uses = new GerRtzUses(scene, actor);
                long dayBefore = scene.level.getDayTime();
                scene.level.setDayTime(DAY_AT_MARK);
                scene.onClose(() -> {
                    accelerating = false;
                    HELD_BACK.remove(actor.user().getUUID());
                    scene.level.setDayTime(dayBefore);
                });
                return false;
            }
            if (!accelerating) {
                if (uses.begun()) {
                    HELD_BACK.add(actor.user().getUUID());
                    accelerating = true;
                }
                return false;
            }
            if (pressedAt == 0) {
                if (!uses.mayZero()) {
                    return false;
                }
                pressedAt = tick;
                scene.level.setDayTime(DAY_AT_PRESS);
                releaseReturnToZero(actor);
                String key = keyAnswer(scene, actor, RTZ);
                helper.assertTrue(USABLE.equals(key) && pressReturnToZero(scene, actor),
                        scene.id + ": an acceleration does not refuse Return to Zero; it answers " + key);
                return false;
            }
            if (GerRtzRewindService.isRunning(actor.user())) {
                helper.assertTrue(tick - pressedAt <= MOST_TICKS_TO_PERFORM,
                        scene.id + ": Return to Zero has not run " + (tick - pressedAt)
                                + " ticks after its press at a Stand action rate of 1/" + ACCELERATION);
                return false;
            }
            helper.assertTrue(GerRtzRewindService.hasActivePresentation(actor.user()),
                    scene.id + ": Return to Zero is out and did not run: " + GerRtzRewindService.lastRefusalForTests());
            helper.assertTrue(scene.level.getDayTime() >= DAY_AT_PRESS,
                    scene.id + ": rule G3 leaves the day time to the acceleration, and it went back to "
                            + scene.level.getDayTime());
            return true;
        }
    }
}
