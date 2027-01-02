package rotp.addons.ger.gametest;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.entity.GerStandEntity;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.state.GerInvasion;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.state.KingCrimsonCreatureErase;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import rotp.addons.kingcrimson.state.KingCrimsonTimeEraseStepService;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.time.TimeEraseWitnesses;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

/**
 * The owner, R773, with King Crimson's own erase in the test server instead of the event posted by hand: its erase posts
 * what Requiem listens to in each tick it runs, and ends by what Requiem's press asks of it. A King Crimson user's erase
 * within four chunks of a holder takes his Requiem to him and gives it his control, once, and when it ends the control goes
 * back; one beyond four chunks does nothing until its eraser comes within them; a press of Return to Zero ends the erases
 * within four chunks of Requiem and leaves the others. Each test has its own batch: an erase and a zero reach other scenes.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerKcEraseGameTests {
    private static final int BLOCKS_PER_CHUNK = 16;
    private static final int SETTLE_TICKS = 5;
    private static final int HOLD_TICKS = 8;
    private static final int PATIENCE_TICKS = 12;
    private static final int RESOLVE_LEVEL = 4;
    private static final int WITHIN_CHUNKS = 4;
    private static final int BEYOND_CHUNKS = 6;

    private GerKcEraseGameTests() {}

    // King Crimson's types stay out of this class's method signatures: the game test registry reads them all, and
    // without King Crimson each test then fails on its premise instead of the server failing to start.
    private static final class Kc {
        private Kc() {}

        static StandType stand() {
            return KingCrimsonAddon.KING_CRIMSON.get();
        }

        static boolean begin(ServerPlayer eraser) {
            return KingCrimsonTemporalStateService.beginTimeErase(eraser);
        }

        static boolean erasing(ServerPlayer eraser) {
            return KingCrimsonTemporalStateService.isErasing(eraser);
        }

        static void end(ServerPlayer eraser) {
            if (KingCrimsonTemporalStateService.isErasing(eraser)) {
                KingCrimsonTemporalStateService.terminate(eraser);
            }
        }

        static boolean step(ServerPlayer eraser) {
            return KingCrimsonTimeEraseStepService.step(eraser);
        }

        static boolean begin(Mob creature) {
            return KingCrimsonCreatureErase.begin(creature);
        }

        static boolean erasing(Mob creature) {
            return KingCrimsonCreatureErase.isErasing(creature);
        }

        static void end(Mob creature) {
            KingCrimsonCreatureErase.end(creature);
        }

        static boolean isPart(Entity entity) {
            return KingCrimsonCreatureErase.isPart(entity);
        }
    }

    /**
     * An erase, a step or a creature's erase beside a holder without a mark, whose zero then goes back to before it. The core
     * takes its sample at the end of that tick, when the erase runs already and the step is over.
     */
    private abstract static class BeforeTheErase extends Sequence {
        private static final int ZERO_AFTER_TICKS = 12;
        Actor holder;
        private int settled;
        private boolean begun;
        private int since;
        private boolean pressed;

        BeforeTheErase(GameTestHelper helper, String id) {
            super(helper, "kc-erase/before-" + id, 200);
        }

        abstract void prepare();

        /** @return whether it went off */
        abstract boolean begin();

        /** Each tick from the one after it on, until the zero. */
        void whileItRuns(int ticks) {}

        /** In the tick after the zero. */
        abstract void verify();

        void tickEraser() {}

        @Override
        final boolean step() {
            if (holder == null) {
                holder = scene.listedActor();
                prepare();
                return false;
            }
            tickEraser();
            if (++settled < SETTLE_TICKS) {
                return false;
            }
            if (!begun) {
                scene.premise(!GerRtzRewindService.isRunning(holder.user()), "no mark stands before it");
                begun = true;
                scene.premise(begin(), "it begins");
                helper.assertTrue(GerRtzRewindService.isRunning(holder.user()),
                        scene.id + ": the holder beside it got no mark");
                return false;
            }
            if (++since < ZERO_AFTER_TICKS) {
                whileItRuns(since);
                return false;
            }
            if (!pressed) {
                pressed = true;
                helper.assertTrue(GerRtzTimeStatesGameTests.pressReturnToZero(scene, holder),
                        scene.id + ": the zero is refused");
                return false;
            }
            if (GerRtzRewindService.isRunning(holder.user())) {
                helper.assertTrue(since < ZERO_AFTER_TICKS + 40, scene.id + ": the zero does not come: "
                        + GerRtzRewindService.lastRefusalForTests());
                return false;
            }
            helper.assertTrue(GerRtzRewindService.hasActivePresentation(holder.user()),
                    scene.id + ": the zero did not happen: " + GerRtzRewindService.lastRefusalForTests());
            verify();
            return true;
        }
    }

    private static final class BeforeAPlayersErase extends BeforeTheErase {
        private final boolean endsBefore;
        private final Vec3 stood = scene.origin.add(3, 0, 0);
        private Actor eraser;

        BeforeAPlayersErase(GameTestHelper helper, boolean endsBefore) {
            super(helper, endsBefore ? "ended" : "running");
            this.endsBefore = endsBefore;
        }

        private ServerPlayer eraserNow() {
            ServerPlayer listed = scene.level.getServer().getPlayerList().getPlayer(eraser.user().getUUID());
            return listed != null ? listed : eraser.user();
        }

        @Override
        void prepare() {
            scene.premise(ModList.get().isLoaded("rotp_kingcrimson"), "King Crimson is loaded in the test server");
            eraser = scene.listedStandUser(stood, Kc.stand());
            eraser.power().setResolveLevel(RESOLVE_LEVEL);
            eraser.user().addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 2000));
            scene.onClose(() -> Kc.end(eraserNow()));
        }

        @Override
        void tickEraser() {
            eraserNow().doTick();
        }

        @Override
        boolean begin() {
            return Kc.begin(eraser.user());
        }

        @Override
        void whileItRuns(int ticks) {
            if (ticks == 1) {
                scene.premise(Kc.erasing(eraser.user()) && eraser.user().hasEffect(MobEffects.INVISIBILITY)
                        && !eraser.user().hasEffect(MobEffects.WEAKNESS), "the erase hides its eraser and holds their harm back");
                eraser.user().teleportTo(stood.x, stood.y, stood.z + 4);
            }
            if (ticks == 5 && endsBefore) {
                Kc.end(eraser.user());
            }
        }

        @Override
        void verify() {
            ServerPlayer now = eraserNow();
            helper.assertTrue(!Kc.erasing(now) && !now.hasEffect(MobEffects.INVISIBILITY)
                            && now.hasEffect(MobEffects.WEAKNESS),
                    scene.id + ": the zero does not bring back the moment before the erase: erasing " + Kc.erasing(now)
                            + ", effects " + now.getActiveEffects());
            GoldExperienceRequiemAddon.livingState(now).clearReturnToZeroDisablesExcept(owner -> false, now);
            helper.assertTrue(now.position().distanceTo(stood) < 0.01D,
                    scene.id + ": the eraser goes back to " + now.position() + ", they stood at " + stood);
        }
    }

    /** The zero in the erase ends it: it counts as begun after the mark, though it began in the same tick. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 250, batch = "ger_kc_erase_before_running")
    public static void aZeroInAnErasePutsItsEraserBackToTheMomentBeforeIt(GameTestHelper helper) {
        new BeforeAPlayersErase(helper, false).start();
    }

    /** The zero after an erase that is over does not bring it back out of the sample. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 250, batch = "ger_kc_erase_before_ended")
    public static void aZeroAfterAnEraseDoesNotBeginItAgain(GameTestHelper helper) {
        new BeforeAPlayersErase(helper, true).start();
    }

    /** A step is over in its tick, and still whoever took it goes back to where they took it from. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 250, batch = "ger_kc_erase_before_step")
    public static void aZeroAfterAStepPutsWhoeverTookItBackToWhereItBegan(GameTestHelper helper) {
        new BeforeTheErase(helper, "step") {
            private final Vec3 stood = scene.origin.add(3, 0, 0);
            private Actor eraser;

            private ServerPlayer eraserNow() {
                return scene.level.getServer().getPlayerList().getPlayer(eraser.user().getUUID());
            }

            @Override
            void prepare() {
                scene.premise(ModList.get().isLoaded("rotp_kingcrimson"), "King Crimson is loaded in the test server");
                scene.wallBefore(stood);
                eraser = scene.listedStandUser(stood, Kc.stand());
                eraser.power().setResolveLevel(RESOLVE_LEVEL);
            }

            @Override
            boolean begin() {
                boolean stepped = Kc.step(eraser.user());
                scene.premise(eraser.user().position().distanceTo(stood) > 2.0D,
                        "the step takes them away: " + eraser.user().position().distanceTo(stood) + " blocks");
                return stepped;
            }

            @Override
            void verify() {
                ServerPlayer now = eraserNow();
                GoldExperienceRequiemAddon.livingState(now).clearReturnToZeroDisablesExcept(owner -> false, now);
                helper.assertTrue(now.position().distanceTo(stood) < 0.01D,
                        scene.id + ": whoever stepped goes back to " + now.position() + ", they stood at " + stood);
            }
        }.start();
    }

    /** A creature's erase sets a mark too, and the plain body it hunts with does not come back as a second creature. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 250, batch = "ger_kc_erase_before_creature")
    public static void aZeroAfterACreaturesEraseLeavesOneCreature(GameTestHelper helper) {
        new BeforeTheErase(helper, "creature") {
            private Husk husk;

            @Override
            void prepare() {
                scene.premise(ModList.get().isLoaded("rotp_kingcrimson"), "King Crimson is loaded in the test server");
                husk = EntityType.HUSK.create(scene.level);
                husk.setNoAi(true);
                husk.setPersistenceRequired();
                scene.add(husk, scene.origin.add(3, 0, 0));
                StandPower power = PowerClass.STAND.attachGet(husk);
                scene.premise(StandPowerTransitions.insert(power, new StandInstance(Kc.stand())).status()
                        == StandPowerTransitions.Status.APPLIED, "the husk carries King Crimson");
                power.skipProgression();
                power.setResolveLevel(RESOLVE_LEVEL);
                power.setStamina(power.getMaxStamina());
            }

            @Override
            boolean begin() {
                return Kc.begin(husk);
            }

            @Override
            void whileItRuns(int ticks) {
                if (ticks == 1) {
                    scene.premise(Kc.erasing(husk) && husks().size() == 2, "it hunts with a second body: " + husks());
                }
                if (ticks == 5) {
                    Kc.end(husk);
                    scene.premise(husks().size() == 1, "that body is gone with the erase: " + husks());
                }
            }

            private List<Husk> husks() {
                return scene.level.getEntitiesOfClass(Husk.class, AABB.ofSize(scene.origin, 32, 32, 32), Entity::isAlive);
            }

            @Override
            void verify() {
                List<Husk> now = husks();
                now.stream().filter(one -> !scene.owned.contains(one)).forEach(scene.owned::add);
                helper.assertTrue(now.size() == 1 && now.getFirst().getUUID().equals(husk.getUUID())
                                && !Kc.erasing(now.getFirst()) && !Kc.isPart(now.getFirst()),
                        scene.id + ": the zero leaves " + now.size() + " creatures of the one: " + now);
            }
        }.start();
    }

    private static Actor eraser(GerMeleeGameTestScene scene, Vec3 position) {
        scene.premise(ModList.get().isLoaded("rotp_kingcrimson"), "King Crimson is loaded in the test server");
        Actor eraser = scene.standUser(position, 0, Kc.stand(), true);
        eraser.power().setResolveLevel(RESOLVE_LEVEL);
        scene.onClose(() -> Kc.end(eraser.user()));
        return eraser;
    }

    static Vec3 eastOf(Vec3 middle, int chunks) {
        return middle.add(chunks * BLOCKS_PER_CHUNK, 0.0D, 0.0D);
    }

    static boolean witnesses(ServerPlayer witness, LivingEntity eraser) {
        return TimeEraseWitnesses.seesEraser(witness, eraser)
                && TimeEraseWitnesses.keepsPlace(witness, eraser)
                && TimeEraseWitnesses.actsFreely(witness, eraser);
    }

    static boolean witnessesAnything(ServerPlayer witness, LivingEntity eraser) {
        return TimeEraseWitnesses.seesEraser(witness, eraser)
                || TimeEraseWitnesses.keepsPlace(witness, eraser)
                || TimeEraseWitnesses.actsFreely(witness, eraser);
    }

    // A scene's player has a connection the server does not tick, and King Crimson's erase runs in the player tick that
    // comes from it.
    private static void tick(Actor eraser) {
        if (eraser != null) {
            eraser.user().doTick();
        }
    }

    static boolean taken(MinecraftServer server, ServerPlayer holder) {
        GerStandEntity stand = GoldExperienceRequiemAddon.activeStand(holder);
        return stand != null && GerInvasionGameTests.controlled(holder) == stand
                && GerInvasion.holdsGivenControl(server, holder.getUUID());
    }

    /**
     * A King Crimson user's erase begins three chunks from a holder whose Requiem is away: it comes out and has his
     * control, he sees the eraser, keeps his place and acts freely in the erase, and the cosmos is for him and the eraser
     * alone, for as long as the erase runs; when it ends the control goes back to his body and Requiem stays out.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 300, batch = "ger_kc_erase_near")
    public static void anEraseOfKingCrimsonThreeChunksFromAHolderTakesRequiemToHimAndGivesControlBackAtItsEnd(
            GameTestHelper helper) {
        new Sequence(helper, "kc-erase/near", 250) {
            private final Vec3 middle = GerInvasionGameTests.chunkMiddle(scene);
            private Actor holder;
            private Actor eraser;
            private int stage;
            private int settled;
            private int waited;
            private int lasted;

            {
                scene.force(eastOf(middle, 3));
            }

            @Override
            boolean step() {
                MinecraftServer server = scene.level.getServer();
                tick(eraser);
                switch (stage) {
                    case 0 -> {
                        if (holder == null) {
                            holder = scene.actor(middle, 0, null);
                            eraser = eraser(scene, eastOf(middle, 3));
                            GerInvasionGameTests.away(scene, holder);
                            scene.premise(eraser.user().chunkPosition().x - holder.user().chunkPosition().x == 3,
                                    "the eraser stands three chunks from the holder");
                        }
                        if (++settled < SETTLE_TICKS) {
                            break;
                        }
                        scene.premise(Kc.begin(eraser.user()), "the erase of King Crimson begins");
                        stage = 1;
                    }
                    case 1 -> {
                        ServerPlayer user = holder.user();
                        if (!taken(server, user)) {
                            helper.assertTrue(++waited < PATIENCE_TICKS && Kc.erasing(eraser.user()),
                                    scene.id + ": the erase of King Crimson three chunks off did not take Requiem to the "
                                            + "holder: " + GerInvasionGameTests.where(user) + ", erasing "
                                            + Kc.erasing(eraser.user()));
                            break;
                        }
                        helper.assertTrue(witnesses(user, eraser.user()),
                                scene.id + ": the holder in his Requiem does not witness the erase");
                        Set<UUID> shown = Set.of(user.getUUID(), eraser.user().getUUID());
                        helper.assertTrue(GerInvasion.overlayRecipients(server, user.getUUID()).equals(shown)
                                        && GerInvasionGameTests.overlay(holder.received()) == Boolean.TRUE
                                        && GerInvasionGameTests.overlay(eraser.received()) == Boolean.TRUE,
                                scene.id + ": the cosmos is not for the holder and the eraser: recipients "
                                        + GerInvasion.overlayRecipients(server, user.getUUID()));
                        stage = 2;
                    }
                    case 2 -> {
                        ServerPlayer user = holder.user();
                        helper.assertTrue(taken(server, user) && Kc.erasing(eraser.user())
                                        && witnesses(user, eraser.user()),
                                scene.id + ": the holder's control did not last " + (lasted + 1) + " ticks of the erase: "
                                        + GerInvasionGameTests.where(user) + ", erasing " + Kc.erasing(eraser.user()));
                        if (++lasted >= HOLD_TICKS) {
                            Kc.end(eraser.user());
                            waited = 0;
                            stage = 3;
                        }
                    }
                    case 3 -> {
                        ServerPlayer user = holder.user();
                        if (GerInvasionGameTests.controlled(user) != null) {
                            helper.assertTrue(++waited < PATIENCE_TICKS,
                                    scene.id + ": the control was not handed back after the erase ended: "
                                            + GerInvasionGameTests.where(user));
                            break;
                        }
                        helper.assertTrue(GoldExperienceRequiemAddon.activeStand(user) != null
                                        && !GerInvasion.holdsGivenControl(server, user.getUUID())
                                        && !witnessesAnything(user, eraser.user())
                                        && GerInvasion.overlayRecipients(server, user.getUUID()).isEmpty()
                                        && GerInvasionGameTests.overlay(holder.received()) == Boolean.FALSE
                                        && GerInvasionGameTests.overlay(eraser.received()) == Boolean.FALSE,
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
     * An erase begins six chunks from the holder and does nothing to him; its eraser comes to three chunks and Requiem
     * is taken to the holder, once; the eraser goes back to six and the holder keeps his control, who now sees nothing of
     * him; the control goes back only when the erase is over.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 400, batch = "ger_kc_erase_walk")
    public static void anEraserWhoWalksInAndOutOfFourChunksIsMetOnlyWhileHeIsWithinThem(GameTestHelper helper) {
        new Sequence(helper, "kc-erase/walk", 350) {
            private final Vec3 middle = GerInvasionGameTests.chunkMiddle(scene);
            private Actor holder;
            private Actor eraser;
            private int stage;
            private int settled;
            private int waited;
            private int lasted;

            {
                scene.force(eastOf(middle, 3));
                scene.force(eastOf(middle, 6));
            }

            private void walkTo(int chunks) {
                Vec3 at = eastOf(middle, chunks);
                eraser.user().moveTo(at.x, at.y, at.z, 0, 0);
                waited = 0;
            }

            @Override
            boolean step() {
                MinecraftServer server = scene.level.getServer();
                tick(eraser);
                switch (stage) {
                    case 0 -> {
                        if (holder == null) {
                            holder = scene.actor(middle, 0, null);
                            eraser = eraser(scene, eastOf(middle, 6));
                            GerInvasionGameTests.away(scene, holder);
                        }
                        if (++settled < SETTLE_TICKS) {
                            break;
                        }
                        scene.premise(Kc.begin(eraser.user()), "the erase of King Crimson begins");
                        stage = 1;
                    }
                    case 1 -> {
                        ServerPlayer user = holder.user();
                        helper.assertTrue(Kc.erasing(eraser.user())
                                        && GoldExperienceRequiemAddon.activeStand(user) == null
                                        && GerInvasionGameTests.controlled(user) == null
                                        && !GerInvasion.holdsGivenControl(server, user.getUUID())
                                        && !witnessesAnything(user, eraser.user())
                                        && GerInvasion.overlayRecipients(server, user.getUUID()).isEmpty(),
                                scene.id + ": an erase six chunks off took the holder into his Requiem or let him witness "
                                        + "it, after " + (lasted + 1) + " ticks: " + GerInvasionGameTests.where(user));
                        if (++lasted >= HOLD_TICKS) {
                            walkTo(3);
                            stage = 2;
                        }
                    }
                    case 2 -> {
                        ServerPlayer user = holder.user();
                        if (!taken(server, user)) {
                            helper.assertTrue(++waited < PATIENCE_TICKS && Kc.erasing(eraser.user()),
                                    scene.id + ": the eraser who came within four chunks did not take Requiem to the "
                                            + "holder: " + GerInvasionGameTests.where(user));
                            break;
                        }
                        helper.assertTrue(witnesses(user, eraser.user())
                                        && GerInvasion.overlayRecipients(server, user.getUUID())
                                                .equals(Set.of(user.getUUID(), eraser.user().getUUID())),
                                scene.id + ": the holder in his Requiem does not witness the eraser who came near");
                        walkTo(6);
                        stage = 3;
                    }
                    case 3 -> {
                        ServerPlayer user = holder.user();
                        // the invasion follows the eraser in the server's own tick, after this one
                        if (witnessesAnything(user, eraser.user())
                                || !GerInvasion.overlayRecipients(server, user.getUUID()).isEmpty()) {
                            helper.assertTrue(++waited < PATIENCE_TICKS,
                                    scene.id + ": the holder still witnesses the eraser who went six chunks off, or the "
                                            + "cosmos stays for " + GerInvasion.overlayRecipients(server, user.getUUID()));
                            break;
                        }
                        helper.assertTrue(taken(server, user) && Kc.erasing(eraser.user()),
                                scene.id + ": the eraser's leaving took the holder out of his Requiem: "
                                        + GerInvasionGameTests.where(user));
                        lasted = 0;
                        stage = 4;
                    }
                    case 4 -> {
                        ServerPlayer user = holder.user();
                        helper.assertTrue(taken(server, user) && !witnessesAnything(user, eraser.user()),
                                scene.id + ": the holder's control did not stay with the eraser out of reach: "
                                        + GerInvasionGameTests.where(user));
                        if (++lasted >= HOLD_TICKS) {
                            Kc.end(eraser.user());
                            waited = 0;
                            stage = 5;
                        }
                    }
                    case 5 -> {
                        ServerPlayer user = holder.user();
                        if (GerInvasionGameTests.controlled(user) != null) {
                            helper.assertTrue(++waited < PATIENCE_TICKS,
                                    scene.id + ": the control was not handed back after the erase ended: "
                                            + GerInvasionGameTests.where(user));
                            break;
                        }
                        helper.assertTrue(GoldExperienceRequiemAddon.activeStand(user) != null
                                        && !GerInvasion.holdsGivenControl(server, user.getUUID()),
                                scene.id + ": at the end of the erase Requiem did not stay out: "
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
     * Two erases run, begun after the holder's first use, both in the chunks that go back: one of an eraser four chunks
     * east of Requiem, which stands at its holder, and one of an eraser six chunks west of it. A press of Return to Zero
     * ends the first and leaves the second.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 300, batch = "ger_kc_erase_press")
    public static void aReturnToZeroEndsTheEraseWithinFourChunksOfRequiemAndLeavesTheOneBeyond(GameTestHelper helper) {
        new Sequence(helper, "kc-erase/press", 250) {
            private final Vec3 middle = GerInvasionGameTests.chunkMiddle(scene);
            private Actor holder;
            private Actor within;
            private Actor beyond;
            private GerRtzUses uses;
            private int stage;
            private int waited;

            {
                scene.force(eastOf(middle, WITHIN_CHUNKS));
                scene.force(eastOf(middle, -BEYOND_CHUNKS));
            }

            @Override
            boolean step() {
                switch (stage) {
                    case 0 -> {
                        holder = scene.actor(middle, 0, null);
                        // a Stand does not stay far from its user: the erasers are put far from them both instead
                        within = eraser(scene, eastOf(middle, WITHIN_CHUNKS));
                        beyond = eraser(scene, eastOf(middle, -BEYOND_CHUNKS));
                        int stand = holder.stand().chunkPosition().x;
                        scene.premise(within.user().chunkPosition().x - stand == WITHIN_CHUNKS
                                        && stand - beyond.user().chunkPosition().x == BEYOND_CHUNKS,
                                "the erasers stand four and six chunks from Requiem, inside the chunks that go back");
                        uses = new GerRtzUses(scene, holder);
                        stage = 1;
                    }
                    case 1 -> {
                        if (!uses.begun() || !uses.mayZero()) {
                            break;
                        }
                        scene.premise(Kc.begin(within.user()) && Kc.begin(beyond.user()),
                                "both erases begin after the first use");
                        GerRtzTimeStatesGameTests.releaseReturnToZero(holder);
                        helper.assertTrue(GerRtzTimeStatesGameTests.pressReturnToZero(scene, holder),
                                scene.id + ": the press of Return to Zero was not taken: "
                                        + GerRtzTimeStatesGameTests.keyAnswer(scene, holder,
                                                GoldExperienceRequiemAddon.GER_RETURN_TO_ZERO_NAME));
                        stage = 2;
                    }
                    case 2 -> {
                        // the press is performed in the Stand's own tick
                        if (GerRtzRewindService.isRunning(holder.user())) {
                            helper.assertTrue(++waited < PATIENCE_TICKS,
                                    scene.id + ": the press did not go off: " + GerRtzRewindService.lastRefusalForTests());
                            break;
                        }
                        helper.assertTrue(GerRtzRewindService.lastRefusalForTests().isEmpty(),
                                scene.id + ": the press zeroed nothing: " + GerRtzRewindService.lastRefusalForTests());
                        helper.assertTrue(!Kc.erasing(within.user()),
                                scene.id + ": the erase four chunks from Requiem went on after the press");
                        helper.assertTrue(Kc.erasing(beyond.user()),
                                scene.id + ": the erase six chunks from Requiem was ended by the press");
                        waited = 0;
                        stage = 3;
                    }
                    case 3 -> {
                        helper.assertTrue(Kc.erasing(beyond.user()) && !Kc.erasing(within.user()),
                                scene.id + ": the erase beyond four chunks did not go on after the press");
                        if (++waited >= HOLD_TICKS) {
                            return true;
                        }
                    }
                    default -> throw new IllegalStateException();
                }
                return false;
            }
        }.start();
    }
}
