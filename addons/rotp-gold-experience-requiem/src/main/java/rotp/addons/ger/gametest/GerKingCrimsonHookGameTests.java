package rotp.addons.ger.gametest;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.ability.GerReturnToZeroAbility;
import rotp.addons.ger.damage.GerDamageTypes;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.state.GerInvasion;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.epitaph.EpitaphEnd;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.EpitaphSessions;
import rotp.addons.kingcrimson.epitaph.api.EpitaphPredictions;
import rotp.addons.kingcrimson.state.KingCrimsonCreatureErase;
import rotp.addons.kingcrimson.state.KingCrimsonReflexErase;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * King Crimson's hook as Requiem fills it, with King Crimson loaded in the test server: the Epitaph exemption and its
 * break by the press of Return to Zero (EPITAPH-ARCH 3.7, ruling 36); a creature's erase against a holder, which Requiem
 * does not return to zero (the owner, 2026-12-06: it takes Requiem to him within four chunks, as a player's does); and
 * what King Crimson's passive and Epitaph make of the death loop, which is nothing (the owner, 2026-12-06). Each test
 * has its own batch: a mark and an erase reach other scenes.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerKingCrimsonHookGameTests {
    private static final int MARK_CHUNK_RADIUS = GerMeleeGameTestScene.MARK_CHUNK_RADIUS;
    private static final int SETTLE_TICKS = 5;
    private static final int HOLD_TICKS = 8;
    private static final int PATIENCE_TICKS = 12;
    private static final int WITHIN_CHUNKS = 3;
    private static final int BEYOND_CHUNKS = 6;
    private static final double ESCAPED_BLOCKS = 0.5D;

    private GerKingCrimsonHookGameTests() {}

    private static void kingCrimsonLoaded(GerMeleeGameTestScene scene) {
        scene.premise(ModList.get().isLoaded("rotp_kingcrimson"), "King Crimson is loaded in the test server");
    }

    /** A creature that carries King Crimson, as the creature add-on gives it: every skill, summoned, a full bar. */
    private static Husk bearer(GerMeleeGameTestScene scene, Vec3 position, LivingEntity target) {
        Husk husk = EntityType.HUSK.create(scene.level);
        husk.setNoAi(true);
        husk.setPersistenceRequired();
        scene.add(husk, position);
        StandPower power = PowerClass.STAND.attachGet(husk);
        power.setStand(KingCrimsonAddon.KING_CRIMSON.get());
        power.skipProgression();
        power.setResolveLevel(4);
        scene.premise(KingCrimsonAddon.KING_CRIMSON.get().summon(husk, power), "the husk's King Crimson came out");
        StandEntity stand = power.getSummonedStandEntity();
        stand.summonLockTicks = 0;
        scene.owned.add(stand);
        power.setStamina(power.getMaxStamina());
        husk.setTarget(target);
        scene.onClose(() -> KingCrimsonCreatureErase.end(husk));
        return husk;
    }

    private static final short RTZ_KEY = 409;
    private static final int STOP_ID = 77_301;

    /** Epitaph runs no simulation budget here and King Crimson's reflex stays out; every prediction ends with the scene. */
    private static void quietEpitaph(GerMeleeGameTestScene scene) {
        kingCrimsonLoaded(scene);
        int budget = KingCrimsonConfig.EPITAPH_SIM_BUDGET_MILLIS.get();
        boolean reflex = KingCrimsonConfig.REFLEX_ERASE.get();
        KingCrimsonConfig.EPITAPH_SIM_BUDGET_MILLIS.set(0);
        KingCrimsonConfig.REFLEX_ERASE.set(false);
        scene.onClose(() -> {
            for (EpitaphSession session : EpitaphSessions.all()) {
                session.end(EpitaphEnd.CANCELLED);
            }
            KingCrimsonConfig.EPITAPH_SIM_BUDGET_MILLIS.set(budget);
            KingCrimsonConfig.REFLEX_ERASE.set(reflex);
        });
        // Only full prediction tells an exempt player about a prediction aimed at him.
        scene.onClose(KingCrimsonConfig.TestOverrides.form(KingCrimsonConfig.EpitaphForm.FULL_PREDICTION));
    }

    // King Crimson's types stay out of the test class's own method signatures: the game test registry reads them
    // all, and without King Crimson each test then fails on its premise instead of the server failing to start.
    private static final class Predictions {
        private Predictions() {}

        /** The mark, then a prediction of the other aimed at the holder, which tells him and does not walk him. */
        static EpitaphSession markAndPredict(GerMeleeGameTestScene scene, Actor holder, Actor foreseer) {
            ServerPlayer user = holder.user();
            scene.premise(GerRtzRewindService.setMark(scene.level, user, MARK_CHUNK_RADIUS)
                            == GerRtzRewindService.Result.SUCCESS,
                    "the mark is set");
            return predict(scene, holder, foreseer);
        }

        static EpitaphSession predict(GerMeleeGameTestScene scene, Actor holder, Actor foreseer) {
            ServerPlayer user = holder.user();
            EpitaphSession session = EpitaphSessions.predict(foreseer.user(), List.of(user), user);
            scene.helper.assertTrue(session != null && session.exempts(user)
                            && EpitaphPredictions.isPredictedPlayer(user)
                            && !EpitaphPredictions.isForcedWalking(user),
                    scene.id + ": a prediction aimed at the holder " + (session == null ? "did not begin"
                            : "exempts him " + session.exempts(user) + ", tells him "
                                    + EpitaphPredictions.isPredictedPlayer(user) + ", walks him "
                                    + EpitaphPredictions.isForcedWalking(user)));
            return session;
        }
    }

    /** King Crimson's passive as a hit meets it: whose it is, whether it answered, and what its answer cost. */
    private static final class Passive {
        private Passive() {}

        /** A King Crimson user as one who has every skill has it, his Stand out and his bar full. */
        static Actor user(GerMeleeGameTestScene scene, Vec3 position) {
            Actor actor = scene.standUser(position, 0, KingCrimsonAddon.KING_CRIMSON.get(), true);
            actor.power().setResolveLevel(4);
            scene.onClose(() -> KingCrimsonTemporalStateService.terminate(actor.user()));
            return actor;
        }

        /** The conditions of the passive that do not depend on the hit. */
        static boolean armed(Actor actor) {
            ServerPlayer player = actor.user();
            Ability reflex = actor.power().getAbility(KingCrimsonReflexErase.REFLEX);
            return KingCrimsonConfig.reflexErase()
                    && KingCrimsonAddon.isKingCrimsonUser(player)
                    && KingCrimsonTemporalStateService.canStartPassiveErase(player)
                    && reflex != null && reflex.isAbilityUnlocked(actor.power())
                    && actor.power().canUsePower();
        }

        static boolean erasing(Actor actor) {
            return KingCrimsonTemporalStateService.isErasing(actor.user());
        }

        /** The longest wait that either of the two skills of the passive has now. */
        static int wait(Actor actor) {
            return Math.max(actor.power().getAbilityCooldown(KingCrimsonReflexErase.REFLEX),
                    actor.power().getAbilityCooldown(KingCrimsonReflexErase.LAST_CHANCE));
        }

        static boolean foretold(Actor actor) {
            return EpitaphSessions.of(actor.user()) != null;
        }
    }

    // as the server takes a press: the slot's check, then the press
    private static void pressReturnToZero(GerMeleeGameTestScene scene, Actor actor) {
        Ability base = actor.power().getAbility(GoldExperienceRequiemAddon.GER_RETURN_TO_ZERO_NAME);
        AvailableAbilities moves = actor.power().updateAvailableMoves();
        moves.update(actor.power(), actor.power().getMoveset());
        AbilityConditionCheck key = moves.getContextVariationContainer(base);
        scene.premise(key != null && key.ability == base
                        && AbilityInput.withConditionCheck(key, actor.user(), InputMethod.CLICK),
                "the holder's key of Return to Zero takes the press");
        AbilityInput.keyPress(RTZ_KEY, key.ability, actor.user(), null, InputMethod.CLICK, 0,
                BufferingState.clickCanBuffer(), key.ability.getAbilityId());
    }

    private static boolean pressOver(Actor actor) {
        return LivingComponentAction.getCurEntityAction(actor.stand()) == null
                && LivingComponentAction.getCurEntityAction(actor.user()) == null;
    }

    /**
     * Ruling 36: a holder under a prediction aimed at him is told of it and not walked; his key press of Return to Zero
     * breaks it and does nothing else (no rewind, no stamina, no cooldown, the mark kept); the prediction of the other
     * goes on, and his next press rewinds as always.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 300, batch = "ger_kc_epitaph_break")
    public static void aHolderToldOfAPredictionBreaksItWithHisPressAndNothingElse(GameTestHelper helper) {
        new Sequence(helper, "kc/epitaph-break", 200) {
            private Actor holder;
            private Actor foreseer;
            private EpitaphSession session;
            private float stamina;
            private int pressedAt;
            private int stage;

            @Override
            boolean step() {
                ServerPlayer user = holder != null ? holder.user() : null;
                switch (stage) {
                    case 0 -> {
                        quietEpitaph(scene);
                        holder = scene.actor();
                        foreseer = scene.standUser(scene.origin.add(0, 0, -3), 0,
                                KingCrimsonAddon.KING_CRIMSON.get(), true);
                        scene.onClose(() -> AbilityInput.keyRelease(RTZ_KEY, holder.user()));
                        stage = 1;
                    }
                    case 1 -> {
                        session = Predictions.markAndPredict(scene, holder, foreseer);
                        stamina = holder.power().getStamina();
                        pressReturnToZero(scene, holder);
                        pressedAt = tick;
                        stage = 2;
                    }
                    case 2 -> {
                        if (tick - pressedAt >= 3 && pressOver(holder) || tick - pressedAt > 40) {
                            String rtz = GoldExperienceRequiemAddon.GER_RETURN_TO_ZERO_NAME;
                            helper.assertTrue(GerRtzRewindService.hasMark(user)
                                            && !GerRtzRewindService.hasActivePresentation(user)
                                            && holder.power().getStamina() >= stamina
                                            && holder.power().getAbilityCooldown(rtz) == 0,
                                    scene.id + ": the press that broke the prediction kept the mark "
                                            + GerRtzRewindService.hasMark(user) + ", rewound "
                                            + GerRtzRewindService.hasActivePresentation(user) + ", took "
                                            + (stamina - holder.power().getStamina())
                                            + " stamina and set a cooldown of " + holder.power().getAbilityCooldown(rtz));
                            helper.assertTrue(!EpitaphPredictions.isPredictedPlayer(user) && !session.ended()
                                            && EpitaphSessions.of(foreseer.user()) == session,
                                    scene.id + ": after the press the holder is told "
                                            + EpitaphPredictions.isPredictedPlayer(user)
                                            + "; the prediction of the other ended " + session.ended());
                            AbilityInput.keyRelease(RTZ_KEY, user);
                            stage = 3;
                        }
                    }
                    case 3 -> {
                        pressReturnToZero(scene, holder);
                        pressedAt = tick;
                        stage = 4;
                    }
                    case 4 -> {
                        if (!GerRtzRewindService.hasMark(user)) {
                            helper.assertTrue(GerRtzRewindService.hasActivePresentation(user),
                                    scene.id + ": the next press spent the mark without a rewind");
                            return true;
                        }
                        helper.assertTrue(tick - pressedAt < 40, scene.id + ": the next press did not rewind");
                    }
                    default -> throw new IllegalStateException();
                }
                return false;
            }
        }.start();
    }

    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100, batch = "ger_kc_epitaph_break_without_rewind")
    public static void aHolderCanBreakEpitaphWithoutAMarkOrStaminaOnCooldown(GameTestHelper helper) {
        new Sequence(helper, "kc/epitaph-break-without-rewind", 50) {
            private Actor holder;
            private Actor foreseer;

            @Override
            boolean step() {
                if (holder == null) {
                    quietEpitaph(scene);
                    holder = scene.actor();
                    foreseer = scene.standUser(scene.origin.add(0, 0, -3), 0,
                            KingCrimsonAddon.KING_CRIMSON.get(), true);
                    scene.onClose(() -> AbilityInput.keyRelease(RTZ_KEY, holder.user()));
                    return false;
                }
                EpitaphSession session = Predictions.predict(scene, holder, foreseer);
                String name = GoldExperienceRequiemAddon.GER_RETURN_TO_ZERO_NAME;
                holder.power().setStamina(0);
                holder.power().setAbilityCooldown(name, GerReturnToZeroAbility.COOLDOWN_TICKS);
                int cooldown = holder.power().getAbilityCooldown(name);
                scene.premise(cooldown > 0 && !GerRtzRewindService.hasMark(holder.user()),
                        "the holder is on cooldown and has no rewind mark");

                pressReturnToZero(scene, holder);

                helper.assertTrue(!EpitaphPredictions.isPredictedPlayer(holder.user())
                                && !session.ended() && EpitaphSessions.of(foreseer.user()) == session,
                        "Return to Zero should free the unmarked holder without ending the foreseer's prediction");
                helper.assertTrue(holder.power().getStamina() == 0 && holder.power().getAbilityCooldown(name) == cooldown
                                && !GerRtzRewindService.hasActivePresentation(holder.user()) && pressOver(holder),
                        "Breaking Epitaph should leave stamina and the existing cooldown as they were");
                return true;
            }
        }.start();
    }

    /**
     * The coordinator, R772.1: only a key press breaks a prediction. The owner, R773: a stop of time that holds a holder
     * under a prediction is not answered by Return to Zero any more, by itself, so his mark stays and the stop runs, and
     * the prediction aimed at him is not broken. The holder is in the server's player list, as the answer would have
     * found him there.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_kc_epitaph_stop")
    public static void aStopOfTimeDuringAPredictionIsNotAnsweredByReturnToZeroAndThePredictionIsNotBroken(
            GameTestHelper helper) {
        new Sequence(helper, "kc/epitaph-stop", 150) {
            private static final int WATCHED_TICKS = 8;
            private Actor holder;
            private Actor foreseer;
            private Actor stopper;
            private EpitaphSession session;
            private int stoppedAt;
            private int stage;

            private TimeStopState stops() {
                return scene.level.getData(ModDataAttachmentTypes.TIME_STOP.get());
            }

            @Override
            boolean step() {
                switch (stage) {
                    case 0 -> {
                        quietEpitaph(scene);
                        holder = scene.actor();
                        Map<UUID, ServerPlayer> players = GerEvolutionSequenceGameTests.indexedPlayers(holder.user());
                        players.put(holder.user().getUUID(), holder.user());
                        scene.onClose(() -> players.remove(holder.user().getUUID(), holder.user()));
                        foreseer = scene.standUser(scene.origin.add(0, 0, -3), 0,
                                KingCrimsonAddon.KING_CRIMSON.get(), true);
                        // a stop ends once no user with a time stop holds it
                        stopper = scene.standUser(scene.origin.add(-2, 0, 0), 0, ModStands.THE_WORLD.get(), false);
                        scene.onClose(() -> stops().removeInstance(STOP_ID));
                        stage = 1;
                    }
                    case 1 -> {
                        session = Predictions.markAndPredict(scene, holder, foreseer);
                        stage = 2;
                    }
                    case 2 -> {
                        scene.premise(stops().tryPutInstance(new TimeStopState.Instance(STOP_ID, 300, 300,
                                        new ChunkPos(holder.user().blockPosition()), 8, stopper.user().getId(),
                                        "ger_kc_epitaph_stop")) && stops().shouldFreeze(holder.user()),
                                "a stop after the mark holds the holder");
                        stoppedAt = tick;
                        stage = 3;
                    }
                    case 3 -> {
                        ServerPlayer user = holder.user();
                        helper.assertTrue(GerRtzRewindService.hasMark(user)
                                        && !GerRtzRewindService.hasActivePresentation(user)
                                        && stops().getInstance(STOP_ID).isPresent()
                                        && stops().shouldFreeze(user),
                                scene.id + ": the stop was answered; the mark kept " + GerRtzRewindService.hasMark(user)
                                        + ", a rewind began " + GerRtzRewindService.hasActivePresentation(user)
                                        + ", the stop runs " + stops().getInstance(STOP_ID).isPresent()
                                        + ", the holder held " + stops().shouldFreeze(user));
                        helper.assertTrue(EpitaphPredictions.isPredictedPlayer(user) && !session.ended(),
                                scene.id + ": with the stop on him the holder is told "
                                        + EpitaphPredictions.isPredictedPlayer(user)
                                        + "; the prediction ended " + session.ended());
                        return tick - stoppedAt >= WATCHED_TICKS;
                    }
                    default -> throw new IllegalStateException();
                }
                return false;
            }
        }.start();
    }

    /**
     * The owner, 2026-12-06: Requiem answers no time erase by itself, and a creature's is no different from a player's. A
     * creature that carries King Crimson and fights a holder erases as it would anywhere, it begins and goes on. One six
     * chunks from him does nothing to him; one three chunks from him takes his Requiem to him and gives it his control, once,
     * and he sees it, keeps his place and acts freely in its erase, with the cosmos for him alone (a creature has no screen).
     * When that erase ends the control goes back to his body and Requiem stays out.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 400, batch = "ger_kc_creature_erase")
    public static void aCreaturesEraseWithinFourChunksOfARequiemHolderIsNotZeroedAndTakesRequiemToHim(
            GameTestHelper helper) {
        new Sequence(helper, "kc/creature-erase", 300) {
            private final Vec3 middle = GerInvasionGameTests.chunkMiddle(scene);
            private Actor holder;
            private Husk beyond;
            private Husk within;
            private int stage;
            private int settled;
            private int waited;
            private int lasted;

            {
                scene.force(GerKcEraseGameTests.eastOf(middle, WITHIN_CHUNKS));
                scene.force(GerKcEraseGameTests.eastOf(middle, BEYOND_CHUNKS));
            }

            @Override
            boolean step() {
                MinecraftServer server = scene.level.getServer();
                switch (stage) {
                    case 0 -> {
                        if (holder == null) {
                            kingCrimsonLoaded(scene);
                            holder = scene.actor(middle, 0, null);
                            GerInvasionGameTests.away(scene, holder);
                            beyond = bearer(scene, GerKcEraseGameTests.eastOf(middle, BEYOND_CHUNKS), holder.user());
                            within = bearer(scene, GerKcEraseGameTests.eastOf(middle, WITHIN_CHUNKS), holder.user());
                        }
                        if (++settled < SETTLE_TICKS) {
                            break;
                        }
                        boolean began = KingCrimsonCreatureErase.begin(beyond);
                        helper.assertTrue(began && KingCrimsonCreatureErase.isErasing(beyond),
                                scene.id + ": the erase of a creature six chunks from the holder it fights began " + began
                                        + ", runs " + KingCrimsonCreatureErase.isErasing(beyond));
                        stage = 1;
                    }
                    case 1 -> {
                        ServerPlayer user = holder.user();
                        helper.assertTrue(KingCrimsonCreatureErase.isErasing(beyond)
                                        && GoldExperienceRequiemAddon.activeStand(user) == null
                                        && GerInvasionGameTests.controlled(user) == null
                                        && !GerInvasion.holdsGivenControl(server, user.getUUID())
                                        && !GerKcEraseGameTests.witnessesAnything(user, beyond)
                                        && GerInvasion.overlayRecipients(server, user.getUUID()).isEmpty(),
                                scene.id + ": an erase of a creature six chunks off took the holder into his Requiem or "
                                        + "let him witness it, after " + (lasted + 1) + " ticks: "
                                        + GerInvasionGameTests.where(user) + ", erasing "
                                        + KingCrimsonCreatureErase.isErasing(beyond));
                        if (++lasted >= HOLD_TICKS) {
                            boolean began = KingCrimsonCreatureErase.begin(within);
                            helper.assertTrue(began && KingCrimsonCreatureErase.isErasing(within),
                                    scene.id + ": the erase of a creature three chunks from the holder it fights began "
                                            + began + ", runs " + KingCrimsonCreatureErase.isErasing(within));
                            waited = 0;
                            stage = 2;
                        }
                    }
                    case 2 -> {
                        ServerPlayer user = holder.user();
                        if (!GerKcEraseGameTests.taken(server, user)) {
                            helper.assertTrue(++waited < PATIENCE_TICKS && KingCrimsonCreatureErase.isErasing(within),
                                    scene.id + ": the erase of a creature three chunks off did not take Requiem to the "
                                            + "holder: " + GerInvasionGameTests.where(user) + ", erasing "
                                            + KingCrimsonCreatureErase.isErasing(within));
                            break;
                        }
                        helper.assertTrue(GerKcEraseGameTests.witnesses(user, within)
                                        && !GerKcEraseGameTests.witnessesAnything(user, beyond)
                                        && GerInvasion.overlayRecipients(server, user.getUUID())
                                                .equals(Set.of(user.getUUID()))
                                        && GerInvasionGameTests.overlay(holder.received()) == Boolean.TRUE,
                                scene.id + ": the holder in his Requiem does not witness the erase near him alone, or the "
                                        + "cosmos is not for him alone: recipients "
                                        + GerInvasion.overlayRecipients(server, user.getUUID()));
                        lasted = 0;
                        stage = 3;
                    }
                    case 3 -> {
                        ServerPlayer user = holder.user();
                        helper.assertTrue(GerKcEraseGameTests.taken(server, user)
                                        && KingCrimsonCreatureErase.isErasing(within)
                                        && GerKcEraseGameTests.witnesses(user, within),
                                scene.id + ": the holder's control did not last " + (lasted + 1) + " ticks of the erase: "
                                        + GerInvasionGameTests.where(user) + ", erasing "
                                        + KingCrimsonCreatureErase.isErasing(within));
                        if (++lasted >= HOLD_TICKS) {
                            KingCrimsonCreatureErase.end(within);
                            waited = 0;
                            stage = 4;
                        }
                    }
                    case 4 -> {
                        ServerPlayer user = holder.user();
                        if (GerInvasionGameTests.controlled(user) != null) {
                            helper.assertTrue(++waited < PATIENCE_TICKS,
                                    scene.id + ": the control was not handed back after the erase ended: "
                                            + GerInvasionGameTests.where(user));
                            break;
                        }
                        helper.assertTrue(GoldExperienceRequiemAddon.activeStand(user) != null
                                        && !GerInvasion.holdsGivenControl(server, user.getUUID())
                                        && !GerKcEraseGameTests.witnessesAnything(user, within)
                                        && !GerKcEraseGameTests.witnessesAnything(user, beyond)
                                        && GerInvasion.overlayRecipients(server, user.getUUID()).isEmpty()
                                        && GerInvasionGameTests.overlay(holder.received()) == Boolean.FALSE,
                                scene.id + ": at the end of the erase Requiem did not stay out with the cosmos taken off: "
                                        + GerInvasionGameTests.where(user));
                        return true;
                    }
                    default -> throw new IllegalStateException();
                }
                return false;
            }
        }.start();
    }

    /**
     * The owner, 2026-12-06: Requiem answers no escape of an erase either. A creature in its erase that the killing hit of a
     * holder would kill is saved by its passive erase as it is from any other hit: it is alive where the passive put it,
     * and its erase is over.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_kc_creature_escape")
    public static void aCreaturesPassiveEraseEscapesTheKillingHitOfARequiemHolder(GameTestHelper helper) {
        new Sequence(helper, "kc/creature-escape", 150) {
            private Actor holder;
            private Husk creature;
            private int stage;

            @Override
            boolean step() {
                switch (stage) {
                    case 0 -> {
                        kingCrimsonLoaded(scene);
                        boolean reflex = KingCrimsonConfig.REFLEX_ERASE.get();
                        KingCrimsonConfig.REFLEX_ERASE.set(true);
                        scene.onClose(() -> KingCrimsonConfig.REFLEX_ERASE.set(reflex));
                        holder = scene.standUser(scene.origin, 0, GoldExperienceRequiemAddon.GER_STAND.get(), false);
                        creature = bearer(scene, scene.origin.add(3, 0, 0), holder.user());
                        stage = 1;
                    }
                    case 1 -> {
                        scene.premise(GoldExperienceRequiemAddon.isGerUser(holder.user())
                                        && GoldExperienceRequiemAddon.activeStand(holder.user()) == null,
                                "the holder holds Requiem with his Stand away");
                        boolean began = KingCrimsonCreatureErase.begin(creature);
                        helper.assertTrue(began && KingCrimsonCreatureErase.isErasing(creature),
                                scene.id + ": the erase of a creature that fights the holder began " + began + ", runs "
                                        + KingCrimsonCreatureErase.isErasing(creature));
                        stage = 2;
                    }
                    case 2 -> {
                        Vec3 at = creature.position();
                        creature.hurt(creature.damageSources().playerAttack(holder.user()), 1000.0F);
                        helper.assertTrue(!creature.isDeadOrDying() && !KingCrimsonCreatureErase.isErasing(creature)
                                        && creature.position().distanceTo(at) > ESCAPED_BLOCKS,
                                scene.id + ": the holder's killing hit on a creature in its erase left it "
                                        + (creature.isDeadOrDying() ? "dead" : "alive") + ", " + creature.position().distanceTo(at)
                                        + " blocks from its place, its erase runs "
                                        + KingCrimsonCreatureErase.isErasing(creature));
                        return true;
                    }
                    default -> throw new IllegalStateException();
                }
                return false;
            }
        }.start();
    }

    /**
     * The owner, 2026-12-06 (King Crimson's lane keeps his words in its DECISIONS.md): Requiem's death loop is no fate that
     * King Crimson's Epitaph foretells and no hit that his passive erase avoids, "黃鎮優先級更高" (and the owner, 2026-11-08:
     * nothing saves a loop victim). A King Crimson user whose passive is ready takes a hit of the loop's own type whole,
     * small or killing, as the loop's rekill deals it, with Requiem out: no erase, no wait, no stamina spent, no
     * prediction. A plain hit of the same size is answered by the reflex, which shows the passive armed, with Requiem out as
     * well: Requiem returns no erase to zero.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_kc_loop_passive")
    public static void aDeathLoopHitIsNeitherAnsweredByKingCrimsonsPassiveNorForetold(GameTestHelper helper) {
        new Sequence(helper, "kc/loop-passive", 150) {
            private static final float HIT = 6.0F;
            private Actor holder;
            private Actor small;
            private Actor killed;
            private Actor control;
            private float smallBar;
            private int settledAt;
            private int stage;

            @Override
            boolean step() {
                switch (stage) {
                    case 0 -> {
                        kingCrimsonLoaded(scene);
                        boolean reflex = KingCrimsonConfig.REFLEX_ERASE.get();
                        KingCrimsonConfig.REFLEX_ERASE.set(true);
                        scene.onClose(() -> KingCrimsonConfig.REFLEX_ERASE.set(reflex));
                        boolean pvp = scene.level.getServer().isPvpAllowed();
                        scene.level.getServer().setPvpAllowed(true);
                        scene.onClose(() -> scene.level.getServer().setPvpAllowed(pvp));
                        holder = scene.actor();
                        small = Passive.user(scene, scene.origin.add(3, 0, 0));
                        killed = Passive.user(scene, scene.origin.add(-3, 0, 0));
                        control = Passive.user(scene, scene.origin.add(0, 0, 3));
                        stage = 1;
                    }
                    case 1 -> {
                        if (!GerMeleeGameTestScene.pastSpawnGrace(small.user())
                                || !GerMeleeGameTestScene.pastSpawnGrace(killed.user())
                                || !GerMeleeGameTestScene.pastSpawnGrace(control.user())) {
                            return false;
                        }
                        scene.premise(Passive.armed(small) && Passive.armed(killed) && Passive.armed(control),
                                "the three players are King Crimson users whose passive could answer a hit");
                        DamageSource loop = GerDamageTypes.source(
                                scene.level, GerDamageTypes.DEATH_LOOP, holder.stand(), holder.user());
                        float smallHealth = small.user().getHealth();
                        smallBar = small.power().getStamina();
                        small.user().invulnerableTime = 0;
                        boolean smallHurt = small.user().hurt(loop, HIT);
                        float smallTook = smallHealth - small.user().getHealth();
                        helper.assertTrue(smallHurt && smallTook > 0 && !Passive.erasing(small) && Passive.wait(small) == 0
                                        && small.power().getStamina() >= smallBar && !Passive.foretold(small),
                                scene.id + ": a hit of the death loop of " + HIT + " on a King Crimson user whose passive"
                                        + " is ready landed " + smallHurt + " and took " + smallTook + ", he erases "
                                        + Passive.erasing(small) + ", his skills wait " + Passive.wait(small)
                                        + " ticks, his bar went from " + smallBar + " to " + small.power().getStamina()
                                        + ", his Epitaph came " + Passive.foretold(small));
                        float lethal = Math.max(killed.user().getHealth() + killed.user().getAbsorptionAmount(), 1.0F);
                        killed.user().invulnerableTime = 0;
                        killed.user().hurt(loop, lethal);
                        helper.assertTrue(killed.user().isDeadOrDying() && !Passive.erasing(killed)
                                        && Passive.wait(killed) == 0 && !Passive.foretold(killed),
                                scene.id + ": the loop's killing hit of " + lethal + " on a King Crimson user whose passive"
                                        + " is ready left him " + (killed.user().isDeadOrDying() ? "dead" : "alive")
                                        + ", he erases " + Passive.erasing(killed) + ", his skills wait "
                                        + Passive.wait(killed) + " ticks, his Epitaph came " + Passive.foretold(killed));
                        float controlHealth = control.user().getHealth();
                        float controlBar = control.power().getStamina();
                        boolean controlHurt = control.user().hurt(scene.level.damageSources().generic(), HIT);
                        helper.assertTrue(!controlHurt && control.user().getHealth() == controlHealth
                                        && Passive.erasing(control) && Passive.wait(control) > 0
                                        && control.power().getStamina() < controlBar,
                                scene.id + ": a plain hit of " + HIT + " on the control, which shows the passive armed, landed "
                                        + controlHurt + ", he erases " + Passive.erasing(control) + ", his reflex waits "
                                        + Passive.wait(control) + " ticks, his bar went from " + controlBar + " to "
                                        + control.power().getStamina());
                        settledAt = tick + 10;
                        stage = 2;
                    }
                    case 2 -> {
                        if (tick < settledAt) {
                            return false;
                        }
                        helper.assertTrue(!Passive.erasing(small) && !Passive.erasing(killed) && Passive.wait(small) == 0
                                        && Passive.wait(killed) == 0 && !Passive.foretold(small)
                                        && !Passive.foretold(killed) && !Passive.foretold(control),
                                scene.id + ": ten ticks after the loop's hits an erase, a wait or a prediction came to a"
                                        + " player it hit");
                        return true;
                    }
                    default -> throw new IllegalStateException();
                }
                return false;
            }
        }.start();
    }

    /**
     * A fated death that comes while a King Crimson user erases time is avoided by his erase (the coordinator, 2026-12-07),
     * but Requiem's death loop is no fate: the owner's rule for it is "應該能破除包括不死圖騰，紅王時刪在內的所有規避手段". In his erase a
     * hit of the loop's own type lands on him, small or killing, as the loop's rekill deals it, and spends nothing of his
     * passive; a plain hit of the same size, the control, does not reach him in it.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_kc_loop_erase")
    public static void aDeathLoopHitStillLandsOnAKingCrimsonUserInHisErase(GameTestHelper helper) {
        new Sequence(helper, "kc/loop-erase", 150) {
            private static final float HIT = 6.0F;
            private Actor holder;
            private Actor small;
            private Actor killed;
            private Actor control;
            private int settledAt;
            private int stage;

            @Override
            boolean step() {
                switch (stage) {
                    case 0 -> {
                        kingCrimsonLoaded(scene);
                        boolean reflex = KingCrimsonConfig.REFLEX_ERASE.get();
                        KingCrimsonConfig.REFLEX_ERASE.set(true);
                        scene.onClose(() -> KingCrimsonConfig.REFLEX_ERASE.set(reflex));
                        boolean pvp = scene.level.getServer().isPvpAllowed();
                        scene.level.getServer().setPvpAllowed(true);
                        scene.onClose(() -> scene.level.getServer().setPvpAllowed(pvp));
                        holder = scene.actor();
                        small = Passive.user(scene, scene.origin.add(3, 0, 0));
                        killed = Passive.user(scene, scene.origin.add(-3, 0, 0));
                        control = Passive.user(scene, scene.origin.add(0, 0, 3));
                        stage = 1;
                    }
                    case 1 -> {
                        if (!GerMeleeGameTestScene.pastSpawnGrace(small.user())
                                || !GerMeleeGameTestScene.pastSpawnGrace(killed.user())
                                || !GerMeleeGameTestScene.pastSpawnGrace(control.user())) {
                            return false;
                        }
                        scene.premise(Passive.armed(small) && Passive.armed(killed) && Passive.armed(control),
                                "the three players are King Crimson users whose passive could answer a hit");
                        for (Actor each : List.of(small, killed, control)) {
                            boolean began = KingCrimsonTemporalStateService.beginChargedTimeErase(each.user(), 100, false);
                            helper.assertTrue(began && Passive.erasing(each),
                                    scene.id + ": the erase of a King Crimson user did not begin: " + began + ", runs "
                                            + Passive.erasing(each));
                        }
                        DamageSource loop = GerDamageTypes.source(
                                scene.level, GerDamageTypes.DEATH_LOOP, holder.stand(), holder.user());
                        float controlHealth = control.user().getHealth();
                        control.user().invulnerableTime = 0;
                        boolean controlHurt = control.user().hurt(scene.level.damageSources().generic(), HIT);
                        helper.assertTrue(!controlHurt && control.user().getHealth() == controlHealth && Passive.erasing(control),
                                scene.id + ": a plain hit of " + HIT + " on a user in his erase, the control, landed "
                                        + controlHurt + ", his health went from " + controlHealth + " to "
                                        + control.user().getHealth() + ", he erases " + Passive.erasing(control));
                        float smallHealth = small.user().getHealth();
                        small.user().invulnerableTime = 0;
                        boolean smallHurt = small.user().hurt(loop, HIT);
                        float smallTook = smallHealth - small.user().getHealth();
                        helper.assertTrue(smallHurt && smallTook > 0 && Passive.erasing(small) && Passive.wait(small) == 0,
                                scene.id + ": a hit of the death loop of " + HIT + " on a King Crimson user in his erase landed "
                                        + smallHurt + " and took " + smallTook + ", he erases " + Passive.erasing(small)
                                        + ", his skills wait " + Passive.wait(small) + " ticks");
                        float lethal = Math.max(killed.user().getHealth() + killed.user().getAbsorptionAmount(), 1.0F);
                        killed.user().invulnerableTime = 0;
                        killed.user().hurt(loop, lethal);
                        helper.assertTrue(killed.user().isDeadOrDying() && Passive.wait(killed) == 0,
                                scene.id + ": the loop's killing hit of " + lethal + " on a King Crimson user in his erase left him "
                                        + (killed.user().isDeadOrDying() ? "dead" : "alive") + ", his skills wait "
                                        + Passive.wait(killed) + " ticks");
                        settledAt = tick + 10;
                        stage = 2;
                    }
                    case 2 -> {
                        if (tick < settledAt) {
                            return false;
                        }
                        helper.assertTrue(Passive.wait(small) == 0 && Passive.wait(killed) == 0 && Passive.wait(control) == 0
                                        && !Passive.foretold(small) && !Passive.foretold(control),
                                scene.id + ": ten ticks after the loop's hits a wait or a prediction came to a player it hit");
                        return true;
                    }
                    default -> throw new IllegalStateException();
                }
                return false;
            }
        }.start();
    }
}
