package rotp.addons.ger.gametest;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.entity.GerStandEntity;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Client;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.network.GerInvasionPayloads.OverlayPayload;
import rotp.addons.ger.state.GerInvasion;
import rotp.addons.ger.state.GerReach;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.core.api.time.TimeEraseWitnesses;
import rotp.core.api.time.event.TimeEraseRunningEvent;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * The owner, R773: a stop that holds a Requiem holder, or an eraser who comes within four chunks of him in an erase, takes
 * his Requiem out if it is away and gives it his control, once; where he goes on from there is his. It sees and moves in the
 * stop and the erase where he does not, Over Heaven's absolute stop included, with Requiem's cosmos for the picture of the
 * time he is in, for him and for the one who made it, except under that absolute stop. When it is over, the control that was
 * moved is handed back and the Stand stays out. The same four chunks decide what a press of Return to Zero takes.
 * Each test has its own batch: a stop holds whole chunks, and a summoned Requiem answers within chunks, across scenes.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerInvasionGameTests {
    private static final int STOP_ID = 77_401;
    private static final int OTHER_STOP_ID = 77_402;
    private static final int THIRD_STOP_ID = 77_403;
    private static final int STOP_CHUNK_RANGE = 8;
    private static final int MARK_CHUNK_RADIUS = GerMeleeGameTestScene.MARK_CHUNK_RADIUS;
    private static final short MANUAL_KEY = 410;
    private static final String MANUAL_CONTROL = "manual_control";
    private static final int BLOCKS_PER_CHUNK = 16;
    private static final int SETTLE_TICKS = 5;
    private static final int HOLD_TICKS = 8;

    private GerInvasionGameTests() {}

    private static TimeStopState stops(GerMeleeGameTestScene scene) {
        return scene.level.getData(ModDataAttachmentTypes.TIME_STOP.get());
    }

    private static MinecraftServer server(GerMeleeGameTestScene scene) {
        return scene.level.getServer();
    }

    /** The time stop, as an ordinary one a user of The World holds, over the chunks around the covered player. */
    private static void ordinaryStop(GerMeleeGameTestScene scene, int id, ServerPlayer covered, ServerPlayer stopper) {
        scene.premise(stops(scene).tryPutInstance(new TimeStopState.Instance(id, 300, 300,
                        covered.chunkPosition(), STOP_CHUNK_RANGE, stopper.getId(), "ger_invasion")),
                "the stop " + id + " starts");
    }

    /** Over Heaven's kind: absolute, held by its owner, and put and ended within a tick. */
    private static void absoluteStop(GerMeleeGameTestScene scene, ServerPlayer covered, ServerPlayer owner) {
        int ownerId = owner.getId();
        scene.premise(stops(scene).tryPutInstance(new TimeStopState.Instance(ownerId, 100, 100,
                                covered.chunkPosition(), 2, ownerId, "ger_invasion").withAbsolute(true)),
                "the absolute stop starts");
        scene.onClose(() -> stops(scene).endAbsoluteStopForDepartingOwner(owner));
    }

    private static Actor worldUser(GerMeleeGameTestScene scene, Vec3 position) {
        // a stop ends once no user with a time stop holds it
        Actor user = scene.standUser(position, 0, ModStands.THE_WORLD.get(), false);
        scene.premise(user.power().getAbility("time_stop").isAbilityUnlocked(user.power()),
                "The World's user has its time stop");
        return user;
    }

    static void away(GerMeleeGameTestScene scene, Actor holder) {
        holder.type().forceUnsummon(holder.user(), holder.power());
        scene.premise(GoldExperienceRequiemAddon.activeStand(holder.user()) == null && !holder.power().isSummoned(),
                "Requiem is away");
    }

    static GerStandEntity controlled(ServerPlayer user) {
        return EntityComponentController.getControlTarget(user) instanceof GerStandEntity stand
                && stand == GoldExperienceRequiemAddon.activeStand(user) ? stand : null;
    }

    /** What the server last told this player of the cosmos overlay: true on, false off, null nothing. */
    static Boolean overlay(List<Object> received) {
        Boolean last = null;
        for (Object packet : List.copyOf(received)) {
            if (packet instanceof OverlayPayload payload) {
                last = payload.on();
            }
        }
        return last;
    }

    /** The key of the last action-bar line this player was sent, or null. */
    static String notice(List<Object> received) {
        String last = null;
        for (Object packet : List.copyOf(received)) {
            if (packet instanceof ClientboundSystemChatPacket chat && chat.overlay()
                    && chat.content().getContents() instanceof TranslatableContents contents) {
                last = contents.getKey();
            }
        }
        return last;
    }

    private static AbilityConditionCheck freshKey(GerMeleeGameTestScene scene, StandPower power, String name) {
        Ability base = power.getAbility(name);
        scene.premise(base != null, "the moveset has " + name);
        var moves = power.updateAvailableMoves();
        moves.update(power, power.getMoveset());
        AbilityConditionCheck key = moves.getContextVariationContainer(base);
        scene.premise(key != null && key.ability == base, name + " resolves to itself");
        return key;
    }

    /** As the server takes the control key: the slot's check, then the press. */
    private static boolean pressControlKey(GerMeleeGameTestScene scene, Actor actor) {
        AbilityConditionCheck key = freshKey(scene, actor.power(), MANUAL_CONTROL);
        boolean taken = AbilityInput.withConditionCheck(key, actor.user(), InputMethod.CLICK);
        if (taken) {
            AbilityInput.keyPress(MANUAL_KEY, key.ability, actor.user(), null, InputMethod.CLICK, 0,
                    BufferingState.clickCanBuffer(), key.ability.getAbilityId());
        }
        return taken;
    }

    /** The middle of the chunk the scene's origin is in, so that a Stand beside its holder stands in that chunk too. */
    static Vec3 chunkMiddle(GerMeleeGameTestScene scene) {
        double half = BLOCKS_PER_CHUNK / 2.0D;
        return new Vec3(Math.floor(scene.origin.x / BLOCKS_PER_CHUNK) * BLOCKS_PER_CHUNK + half, scene.origin.y,
                Math.floor(scene.origin.z / BLOCKS_PER_CHUNK) * BLOCKS_PER_CHUNK + half);
    }

    static String where(ServerPlayer user) {
        GerStandEntity stand = GoldExperienceRequiemAddon.activeStand(user);
        return "his Requiem " + (stand == null ? "is away" : "is out") + ", control with "
                + EntityComponentController.getControlTarget(user);
    }

    /**
     * Spec 3 and 2: a stop of The World's user holds the holder, whose Requiem is away. His Requiem comes out and takes his
     * control; he stays held and it moves, and he sees through it. Requiem's cosmos is the picture of the stop for him and
     * for the stopper, and for no one else. When the stop ends, control goes back to his body and Requiem stays out.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_invasion_stop")
    public static void aStopThatHoldsAHolderWithHisRequiemAwaySummonsItAndGivesItHisControl(GameTestHelper helper) {
        new Sequence(helper, "invasion/stop", 150) {
            private Actor holder;
            private Actor stopper;
            private Client bystander;
            private int stage;
            private int lasted;

            @Override
            boolean step() {
                MinecraftServer server = server(scene);
                switch (stage) {
                    case 0 -> {
                        holder = scene.actor();
                        stopper = worldUser(scene, scene.origin.add(-2.0D, 0.0D, 0.0D));
                        bystander = scene.client(scene.origin.add(0.0D, 0.0D, 3.0D));
                        scene.onClose(() -> stops(scene).removeInstance(STOP_ID));
                        away(scene, holder);
                        stage = 1;
                    }
                    case 1 -> {
                        ordinaryStop(scene, STOP_ID, holder.user(), stopper.user());
                        scene.premise(stops(scene).shouldFreeze(holder.user()), "the stop holds the holder");
                        GerInvasion.tick(server);
                        ServerPlayer user = holder.user();
                        GerStandEntity stand = GoldExperienceRequiemAddon.activeStand(user);
                        helper.assertTrue(stand != null && controlled(user) == stand
                                        && GerInvasion.holdsGivenControl(server, user.getUUID()),
                                scene.id + ": a stop on the holder took his Requiem to him and gave it his control: "
                                        + where(user));
                        helper.assertTrue("geraddon.invasion.taken.stop".equals(notice(holder.received())),
                                scene.id + ": the holder was not told why the stop moved him into his Requiem: "
                                        + notice(holder.received()));
                        helper.assertTrue(stops(scene).shouldFreeze(user) && !stops(scene).shouldFreeze(stand),
                                scene.id + ": the holder is held " + stops(scene).shouldFreeze(user)
                                        + " and his Requiem moves " + !stops(scene).shouldFreeze(stand));
                        TimeStopState.Awareness awareness = stops(scene).canPlayerSeeAndMove(user);
                        helper.assertTrue(awareness.canSee() && !awareness.canMove(),
                                scene.id + ": the holder sees through his Requiem and does not move: " + awareness);
                        helper.assertTrue(GerReach.reference(user) == stand,
                                scene.id + ": the stand is where Requiem is for the reach");
                        Set<UUID> shown = Set.of(user.getUUID(), stopper.user().getUUID());
                        helper.assertTrue(GerInvasion.overlayRecipients(server, user.getUUID()).equals(shown)
                                        && overlay(holder.received()) == Boolean.TRUE
                                        && overlay(stopper.received()) == Boolean.TRUE,
                                scene.id + ": the cosmos is shown to the holder and the stopper: recipients "
                                        + GerInvasion.overlayRecipients(server, user.getUUID()) + ", holder told "
                                        + overlay(holder.received()) + ", stopper told " + overlay(stopper.received()));
                        helper.assertTrue(overlay(bystander.received()) == null,
                                scene.id + ": the cosmos was shown to one who is neither: told "
                                        + overlay(bystander.received()));
                        stage = 2;
                    }
                    case 2 -> {
                        // the control the stop gave must outlast the tick it was given in, as the level goes on
                        ServerPlayer holding = holder.user();
                        if (++lasted <= HOLD_TICKS) {
                            helper.assertTrue(controlled(holding) != null
                                            && GerInvasion.holdsGivenControl(server, holding.getUUID())
                                            && overlay(holder.received()) == Boolean.TRUE
                                            && overlay(stopper.received()) == Boolean.TRUE,
                                    scene.id + ": the control the stop gave was gone " + lasted + " ticks into the stop: "
                                            + where(holding) + ", holder told " + overlay(holder.received()));
                            break;
                        }
                        stops(scene).removeInstance(STOP_ID);
                        scene.premise(!stops(scene).shouldFreeze(holder.user()), "the holder is free");
                        GerInvasion.tick(server);
                        ServerPlayer user = holder.user();
                        helper.assertTrue(GoldExperienceRequiemAddon.activeStand(user) != null
                                        && controlled(user) == null
                                        && !GerInvasion.holdsGivenControl(server, user.getUUID()),
                                scene.id + ": at the end of the stop control goes back to his body and Requiem stays out: "
                                        + where(user));
                        helper.assertTrue(GerInvasion.overlayRecipients(server, user.getUUID()).isEmpty()
                                        && overlay(holder.received()) == Boolean.FALSE
                                        && overlay(stopper.received()) == Boolean.FALSE,
                                scene.id + ": the cosmos is taken off at the end of the stop: holder told "
                                        + overlay(holder.received()) + ", stopper told " + overlay(stopper.received()));
                        return true;
                    }
                    default -> throw new IllegalStateException();
                }
                return false;
            }
        }.start();
    }

    /**
     * Spec 3, the Over Heaven case: an absolute stop holds the holder as it holds anyone, and still his Requiem is brought
     * out and given his control, and moves in it; but its cosmos is not put over that stop, for anyone.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_invasion_absolute")
    public static void anAbsoluteStopHoldsTheHolderAndStillGivesHisRequiemItsControlWithoutTheCosmos(
            GameTestHelper helper) {
        new Sequence(helper, "invasion/absolute", 150) {
            private Actor holder;
            private Actor owner;
            private int stage;
            private int lasted;

            @Override
            boolean step() {
                MinecraftServer server = server(scene);
                switch (stage) {
                    case 0 -> {
                        holder = scene.actor();
                        owner = worldUser(scene, scene.origin.add(-2.0D, 0.0D, 0.0D));
                        away(scene, holder);
                        stage = 1;
                    }
                    case 1 -> {
                        absoluteStop(scene, holder.user(), owner.user());
                        scene.premise(stops(scene).shouldFreeze(holder.user()),
                                "the absolute stop holds the holder as it holds anyone");
                        GerInvasion.tick(server);
                        ServerPlayer user = holder.user();
                        GerStandEntity stand = GoldExperienceRequiemAddon.activeStand(user);
                        helper.assertTrue(stand != null && controlled(user) == stand
                                        && GerInvasion.holdsGivenControl(server, user.getUUID()),
                                scene.id + ": an absolute stop on the holder took his Requiem to him and gave it his "
                                        + "control: " + where(user));
                        helper.assertTrue(stops(scene).shouldFreeze(user) && !stops(scene).shouldFreeze(stand),
                                scene.id + ": under the absolute stop the holder is held "
                                        + stops(scene).shouldFreeze(user) + " and his Requiem moves "
                                        + !stops(scene).shouldFreeze(stand));
                        TimeStopState.Awareness awareness = stops(scene).canPlayerSeeAndMove(user);
                        helper.assertTrue(awareness.canSee() && !awareness.canMove(),
                                scene.id + ": the holder sees through his Requiem under the absolute stop and does not "
                                        + "move: " + awareness);
                        helper.assertTrue(GerInvasion.overlayRecipients(server, user.getUUID()).isEmpty()
                                        && overlay(holder.received()) == null && overlay(owner.received()) == null,
                                scene.id + ": the cosmos was put over an absolute stop: recipients "
                                        + GerInvasion.overlayRecipients(server, user.getUUID()) + ", holder told "
                                        + overlay(holder.received()) + ", owner told " + overlay(owner.received()));
                        stage = 2;
                    }
                    case 2 -> {
                        ServerPlayer holding = holder.user();
                        if (++lasted <= HOLD_TICKS) {
                            helper.assertTrue(controlled(holding) != null
                                            && GerInvasion.holdsGivenControl(server, holding.getUUID())
                                            && stops(scene).shouldFreeze(holding),
                                    scene.id + ": the control the absolute stop gave was gone " + lasted
                                            + " ticks into the stop: " + where(holding));
                            break;
                        }
                        stops(scene).endAbsoluteStopForDepartingOwner(owner.user());
                        GerInvasion.tick(server);
                        ServerPlayer user = holder.user();
                        helper.assertTrue(GoldExperienceRequiemAddon.activeStand(user) != null && controlled(user) == null,
                                scene.id + ": at the end of the absolute stop control goes back to his body and Requiem "
                                        + "stays out: " + where(user));
                        return true;
                    }
                    default -> throw new IllegalStateException();
                }
                return false;
            }
        }.start();
    }

    /**
     * Spec 4 and 7: in a stop the holder presses the control key back to his body, which stays held, and the cosmos goes
     * with his control. The same key, still in the stop, takes his Requiem again, and the cosmos returns. A control that
     * is his own choice is not handed back when the stop ends.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_invasion_key")
    public static void theControlKeyTakesTheHolderBackToHisBodyInAStopAndTakesHisRequiemAgain(GameTestHelper helper) {
        new Sequence(helper, "invasion/key", 150) {
            private Actor holder;
            private Actor stopper;
            private int stage;
            private int settled;

            @Override
            boolean step() {
                MinecraftServer server = server(scene);
                switch (stage) {
                    case 0 -> {
                        if (holder == null) {
                            holder = scene.actor();
                            stopper = worldUser(scene, scene.origin.add(-2.0D, 0.0D, 0.0D));
                            scene.onClose(() -> {
                                stops(scene).removeInstance(STOP_ID);
                                AbilityInput.keyRelease(MANUAL_KEY, holder.user());
                            });
                        }
                        // The scene's new player is tracked by the level a few ticks after he joins, and a Stand that
                        // its user starts to see is taken off manual control (StandEntity.startSeenByPlayer).
                        if (++settled < SETTLE_TICKS) {
                            break;
                        }
                        ordinaryStop(scene, STOP_ID, holder.user(), stopper.user());
                        scene.premise(stops(scene).shouldFreeze(holder.user()), "the stop holds the holder");
                        stage = 1;
                    }
                    case 1 -> {
                        GerInvasion.tick(server);
                        ServerPlayer user = holder.user();
                        GerStandEntity stand = GoldExperienceRequiemAddon.activeStand(user);
                        scene.premise(stand != null && controlled(user) == stand
                                        && overlay(holder.received()) == Boolean.TRUE,
                                "the stop took the holder into his Requiem: " + where(user));
                        helper.assertTrue(pressControlKey(scene, holder),
                                scene.id + ": the control key was refused to the held holder with his Requiem moving");
                        stage = 2;
                    }
                    case 2 -> {
                        GerInvasion.tick(server);
                        ServerPlayer user = holder.user();
                        helper.assertTrue(GoldExperienceRequiemAddon.activeStand(user) != null
                                        && controlled(user) == null && stops(scene).shouldFreeze(user)
                                        && !GerInvasion.holdsGivenControl(server, user.getUUID()),
                                scene.id + ": the key did not take the held holder back to his body: " + where(user)
                                        + ", held " + stops(scene).shouldFreeze(user));
                        helper.assertTrue(GerInvasion.overlayRecipients(server, user.getUUID()).isEmpty()
                                        && overlay(holder.received()) == Boolean.FALSE
                                        && overlay(stopper.received()) == Boolean.FALSE,
                                scene.id + ": the cosmos stayed after the holder went back to his body: holder told "
                                        + overlay(holder.received()) + ", stopper told " + overlay(stopper.received()));
                        stage = 3;
                    }
                    case 3 -> {
                        // later ticks of the same stop do not take him in again
                        GerInvasion.tick(server);
                        helper.assertTrue(controlled(holder.user()) == null,
                                scene.id + ": the stop took the holder into his Requiem again by itself: "
                                        + where(holder.user()));
                        helper.assertTrue(pressControlKey(scene, holder),
                                scene.id + ": the control key was refused to the held holder the second time");
                        stage = 4;
                    }
                    case 4 -> {
                        GerInvasion.tick(server);
                        ServerPlayer user = holder.user();
                        helper.assertTrue(controlled(user) != null && stops(scene).shouldFreeze(user)
                                        && !GerInvasion.holdsGivenControl(server, user.getUUID()),
                                scene.id + ": the key did not take his Requiem again in the stop: " + where(user));
                        helper.assertTrue(overlay(holder.received()) == Boolean.TRUE
                                        && overlay(stopper.received()) == Boolean.TRUE,
                                scene.id + ": the cosmos did not come back with his control: holder told "
                                        + overlay(holder.received()) + ", stopper told " + overlay(stopper.received()));
                        stops(scene).removeInstance(STOP_ID);
                        stage = 5;
                    }
                    case 5 -> {
                        GerInvasion.tick(server);
                        ServerPlayer user = holder.user();
                        helper.assertTrue(controlled(user) != null
                                        && overlay(holder.received()) == Boolean.FALSE
                                        && overlay(stopper.received()) == Boolean.FALSE,
                                scene.id + ": a control the holder took himself was handed back at the end of the stop, "
                                        + "or the cosmos stayed: " + where(user) + ", holder told "
                                        + overlay(holder.received()));
                        return true;
                    }
                    default -> throw new IllegalStateException();
                }
                return false;
            }
        }.start();
    }

    /**
     * Spec 5 and 9: an eraser's erase that runs within four chunks of the holder takes his Requiem out and gives it his
     * control, once, and he sees the eraser and keeps his place and acts in it through his Requiem; an eraser five chunks
     * off does none of it. Cosmos for the holder and the eraser; at the end of the erase control goes back.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 300, batch = "ger_invasion_erase")
    public static void anEraserWithinFourChunksTakesRequiemToTheHolderAndOneFiveChunksAwayDoesNot(
            GameTestHelper helper) {
        new Sequence(helper, "invasion/erase", 250) {
            private Actor holder;
            private Client near;
            private Client far;
            private int stage;
            private int silent;
            private final Vec3 middle = chunkMiddle(scene);

            {
                scene.force(middle.add(4 * BLOCKS_PER_CHUNK, 0.0D, 0.0D));
                scene.force(middle.add(5 * BLOCKS_PER_CHUNK, 0.0D, 0.0D));
            }

            private boolean witnesses(ServerPlayer witness, ServerPlayer eraser) {
                return TimeEraseWitnesses.seesEraser(witness, eraser)
                        && TimeEraseWitnesses.keepsPlace(witness, eraser)
                        && TimeEraseWitnesses.actsFreely(witness, eraser);
            }

            @Override
            boolean step() {
                MinecraftServer server = server(scene);
                switch (stage) {
                    case 0 -> {
                        holder = scene.actor(middle, 0, null);
                        near = scene.client(middle.add(4 * BLOCKS_PER_CHUNK, 0.0D, 0.0D));
                        far = scene.client(middle.add(5 * BLOCKS_PER_CHUNK, 0.0D, 0.0D));
                        away(scene, holder);
                        int apartNear = near.player().chunkPosition().x - holder.user().chunkPosition().x;
                        int apartFar = far.player().chunkPosition().x - holder.user().chunkPosition().x;
                        scene.premise(apartNear == 4 && apartFar == 5
                                        && near.player().chunkPosition().z == holder.user().chunkPosition().z,
                                "the erasers stand four and five chunks from the holder: " + apartNear + ", " + apartFar);
                        stage = 1;
                    }
                    case 1 -> {
                        TimeEraseRunningEvent.post(far.player(), 20);
                        GerInvasion.tick(server);
                        ServerPlayer user = holder.user();
                        helper.assertTrue(GoldExperienceRequiemAddon.activeStand(user) == null
                                        && controlled(user) == null
                                        && !GerInvasion.holdsGivenControl(server, user.getUUID())
                                        && !witnesses(user, far.player())
                                        && GerInvasion.overlayRecipients(server, user.getUUID()).isEmpty()
                                        && overlay(far.received()) == null,
                                scene.id + ": an erase five chunks off took the holder into his Requiem: " + where(user)
                                        + ", he witnesses it " + witnesses(user, far.player()));
                        stage = 2;
                    }
                    case 2 -> {
                        TimeEraseRunningEvent.post(far.player(), 21);
                        TimeEraseRunningEvent.post(near.player(), 5);
                        GerInvasion.tick(server);
                        ServerPlayer user = holder.user();
                        GerStandEntity stand = GoldExperienceRequiemAddon.activeStand(user);
                        helper.assertTrue(stand != null && controlled(user) == stand
                                        && GerInvasion.holdsGivenControl(server, user.getUUID()),
                                scene.id + ": an eraser who came within four chunks did not take Requiem to the holder "
                                        + "and give it his control: " + where(user));
                        helper.assertTrue("geraddon.invasion.taken.erase".equals(notice(holder.received())),
                                scene.id + ": the holder was not told why the erase moved him into his Requiem: "
                                        + notice(holder.received()));
                        helper.assertTrue(GerInvasion.invadesErase(user, near.player()) && witnesses(user, near.player())
                                        && !GerInvasion.invadesErase(user, far.player())
                                        && !witnesses(user, far.player()),
                                scene.id + ": the holder in his Requiem witnesses the near erase "
                                        + witnesses(user, near.player()) + " and the far one "
                                        + witnesses(user, far.player()));
                        helper.assertTrue(GerInvasion.overlayRecipients(server, user.getUUID())
                                                .equals(Set.of(user.getUUID(), near.player().getUUID()))
                                        && overlay(holder.received()) == Boolean.TRUE
                                        && overlay(near.received()) == Boolean.TRUE
                                        && overlay(far.received()) == null,
                                scene.id + ": the cosmos is for the holder and the near eraser: recipients "
                                        + GerInvasion.overlayRecipients(server, user.getUUID()) + ", holder told "
                                        + overlay(holder.received()) + ", near told " + overlay(near.received())
                                        + ", far told " + overlay(far.received()));
                        stage = 3;
                    }
                    case 3 -> {
                        TimeEraseRunningEvent.post(near.player(), 6);
                        GerInvasion.tick(server);
                        helper.assertTrue(controlled(holder.user()) != null,
                                scene.id + ": the erase went on and the holder was not in his Requiem: "
                                        + where(holder.user()));
                        silent = 0;
                        stage = 4;
                    }
                    case 4 -> {
                        // the eraser's erase posts each tick it runs: two ticks without it and it is over
                        GerInvasion.tick(server);
                        if (++silent < 3) {
                            break;
                        }
                        ServerPlayer user = holder.user();
                        helper.assertTrue(GoldExperienceRequiemAddon.activeStand(user) != null
                                        && controlled(user) == null
                                        && !GerInvasion.holdsGivenControl(server, user.getUUID()),
                                scene.id + ": at the end of the erase control goes back to his body and Requiem stays "
                                        + "out: " + where(user));
                        helper.assertTrue(overlay(holder.received()) == Boolean.FALSE
                                        && overlay(near.received()) == Boolean.FALSE,
                                scene.id + ": the cosmos is taken off at the end of the erase: holder told "
                                        + overlay(holder.received()) + ", near told " + overlay(near.received()));
                        return true;
                    }
                    default -> throw new IllegalStateException();
                }
                return false;
            }
        }.start();
    }

    /** Spec 10: the measure of every such answer: same dimension, chunk coordinates at most four apart. */
    @GameTest(template = "empty", batch = "ger_invasion_reach")
    public static void theReachIsFourChunksInTheSameDimension(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerLevel nether = level.getServer().getLevel(Level.NETHER);
        helper.assertTrue(nether != null, "the Nether is loaded in the test server");
        Husk holder = at(level, 0, 0);
        StringBuilder wrong = new StringBuilder();
        for (int x = -6; x <= 6; x++) {
            for (int z = -6; z <= 6; z++) {
                boolean expected = Math.abs(x) <= GerReach.CHUNKS && Math.abs(z) <= GerReach.CHUNKS;
                if (GerReach.within(holder, at(level, x, z)) != expected) {
                    wrong.append('(').append(x).append(',').append(z).append(") ");
                }
            }
        }
        helper.assertTrue(wrong.length() == 0,
                "the reach is not four chunks both ways, in every direction, where it says otherwise: " + wrong);
        helper.assertTrue(GerReach.within(holder, at(level, 4, 4)) && !GerReach.within(holder, at(level, 5, 0))
                        && !GerReach.within(holder, at(level, 0, -5)),
                "just inside and just outside the four chunks");
        helper.assertTrue(!GerReach.within(holder, at(nether, 0, 0)) && !GerReach.within(holder, at(nether, 1, 1)),
                "the same chunk in another dimension is not within the reach");
        ResourceKey<Level> overworld = level.dimension();
        helper.assertTrue(GerReach.within(overworld, new ChunkPos(Integer.MAX_VALUE - 4, 0),
                                overworld, new ChunkPos(Integer.MAX_VALUE, 0))
                        && !GerReach.within(overworld, new ChunkPos(Integer.MAX_VALUE, 0),
                                overworld, new ChunkPos(Integer.MIN_VALUE, 0)),
                "the distance of chunks at the ends of the coordinates overflowed");
        helper.succeed();
    }

    /** A creature not in the level, in the chunk this many chunks from chunk 0,0 of the level's dimension. */
    private static Husk at(ServerLevel level, int chunkX, int chunkZ) {
        Husk husk = EntityType.HUSK.create(level);
        husk.setPos(chunkX * 16.0D + 8.0D, 64.0D, chunkZ * 16.0D + 8.0D);
        return husk;
    }

    /**
     * Spec 6: a stop that holds the holder after his mark is not answered by Return to Zero by itself: his mark stays, no
     * rewind starts and the stop runs, whatever the ticks that pass.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_invasion_no_auto")
    public static void aStopAfterTheMarkIsNotAnsweredByReturnToZeroByItself(GameTestHelper helper) {
        new Sequence(helper, "invasion/no-auto", 150) {
            private static final int WATCHED_TICKS = 10;
            private Actor holder;
            private Actor stopper;
            private int stoppedAt;
            private int stage;

            @Override
            boolean step() {
                switch (stage) {
                    case 0 -> {
                        holder = scene.actor();
                        stopper = worldUser(scene, scene.origin.add(-2.0D, 0.0D, 0.0D));
                        scene.onClose(() -> stops(scene).removeInstance(STOP_ID));
                        scene.premise(GerRtzRewindService.setMark(scene.level, holder.user(), MARK_CHUNK_RADIUS)
                                        == GerRtzRewindService.Result.SUCCESS,
                                "the mark is set");
                        stage = 1;
                    }
                    case 1 -> {
                        ordinaryStop(scene, STOP_ID, holder.user(), stopper.user());
                        scene.premise(stops(scene).shouldFreeze(holder.user()), "a stop after the mark holds the holder");
                        stoppedAt = tick;
                        stage = 2;
                    }
                    case 2 -> {
                        ServerPlayer user = holder.user();
                        helper.assertTrue(GerRtzRewindService.hasMark(user)
                                        && !GerRtzRewindService.hasActivePresentation(user)
                                        && stops(scene).getInstance(STOP_ID).isPresent()
                                        && stops(scene).shouldFreeze(user),
                                scene.id + ": the stop was answered; his mark kept " + GerRtzRewindService.hasMark(user)
                                        + ", a rewind began " + GerRtzRewindService.hasActivePresentation(user)
                                        + ", the stop runs " + stops(scene).getInstance(STOP_ID).isPresent()
                                        + ", the holder held " + stops(scene).shouldFreeze(user));
                        return tick - stoppedAt >= WATCHED_TICKS;
                    }
                    default -> throw new IllegalStateException();
                }
                return false;
            }
        }.start();
    }

    /**
     * Spec 6 and 10: a press of Return to Zero ends the stops of the stoppers within four chunks of his Requiem, counted
     * where they stand as it goes off, and leaves the stops of those beyond them. Requiem is the point they are counted
     * from while it is out: it stands a chunk north of its holder here, so a stopper four chunks south of him is beyond
     * four, and one five chunks north of him is within.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 300, batch = "ger_invasion_rtz_stop")
    public static void aReturnToZeroEndsTheStopsWithinFourChunksOfRequiemAndLeavesTheOthers(GameTestHelper helper) {
        new Sequence(helper, "invasion/rtz-stop", 250) {
            private Actor holder;
            private Actor east;
            private Actor south;
            private Actor north;
            private int stage;

            {
                scene.force(scene.origin.add(0.0D, 0.0D, BLOCKS_PER_CHUNK));
                scene.force(scene.origin.add(4 * BLOCKS_PER_CHUNK, 0.0D, 0.0D));
                scene.force(scene.origin.add(0.0D, 0.0D, -4 * BLOCKS_PER_CHUNK));
                scene.force(scene.origin.add(0.0D, 0.0D, 5 * BLOCKS_PER_CHUNK));
            }

            @Override
            boolean step() {
                switch (stage) {
                    case 0 -> {
                        holder = scene.actor();
                        // Requiem stands one chunk north of its holder
                        holder.stand().moveTo(holder.user().getX(), holder.user().getY(),
                                holder.user().getZ() + BLOCKS_PER_CHUNK, 0, 0);
                        east = worldUser(scene, scene.origin.add(4 * BLOCKS_PER_CHUNK, 0.0D, 0.0D));
                        south = worldUser(scene, scene.origin.add(0.0D, 0.0D, -4 * BLOCKS_PER_CHUNK));
                        north = worldUser(scene, scene.origin.add(0.0D, 0.0D, 5 * BLOCKS_PER_CHUNK));
                        scene.onClose(() -> {
                            stops(scene).removeInstance(STOP_ID);
                            stops(scene).removeInstance(OTHER_STOP_ID);
                            stops(scene).removeInstance(THIRD_STOP_ID);
                        });
                        ChunkPos stand = holder.stand().chunkPosition();
                        scene.premise(stand.z == holder.user().chunkPosition().z + 1
                                        && Math.abs(east.user().chunkPosition().x - stand.x) == 4
                                        && stand.z - south.user().chunkPosition().z == 5
                                        && north.user().chunkPosition().z - stand.z == 4,
                                "the stoppers stand where the test counts them from Requiem");
                        scene.premise(GerRtzRewindService.setMark(scene.level, holder.user(), MARK_CHUNK_RADIUS)
                                        == GerRtzRewindService.Result.SUCCESS,
                                "the mark is set");
                        stage = 1;
                    }
                    case 1 -> {
                        ordinaryStop(scene, STOP_ID, holder.user(), east.user());
                        ordinaryStop(scene, OTHER_STOP_ID, holder.user(), south.user());
                        ordinaryStop(scene, THIRD_STOP_ID, holder.user(), north.user());
                        scene.premise(stops(scene).shouldFreeze(holder.user()), "the stops hold the holder");
                        boolean taken = GerRtzTimeStatesGameTests.pressReturnToZero(scene, holder);
                        helper.assertTrue(taken && !GerRtzRewindService.hasMark(holder.user()),
                                scene.id + ": the press of the frozen holder did not go off: "
                                        + GerRtzRewindService.lastRefusalForTests());
                        helper.assertTrue(stops(scene).getInstance(STOP_ID).isEmpty()
                                        && stops(scene).getInstance(THIRD_STOP_ID).isEmpty(),
                                scene.id + ": the stops of the stoppers within four chunks of Requiem went on: east "
                                        + stops(scene).getInstance(STOP_ID).isPresent() + ", north "
                                        + stops(scene).getInstance(THIRD_STOP_ID).isPresent());
                        helper.assertTrue(stops(scene).getInstance(OTHER_STOP_ID).isPresent()
                                        && stops(scene).shouldFreeze(holder.user()),
                                scene.id + ": the stop of the stopper beyond four chunks of Requiem was ended, or the "
                                        + "holder was freed from it: running "
                                        + stops(scene).getInstance(OTHER_STOP_ID).isPresent());
                        stage = 2;
                    }
                    case 2 -> {
                        helper.assertTrue(stops(scene).getInstance(OTHER_STOP_ID).isPresent()
                                        && stops(scene).shouldFreeze(holder.user()),
                                scene.id + ": the stop beyond four chunks did not go on after the press");
                        return true;
                    }
                    default -> throw new IllegalStateException();
                }
                return false;
            }
        }.start();
    }
}
