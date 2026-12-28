package rotp.addons.ger.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Client;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.network.GerAnswerPayloads;
import rotp.core.api.time.TimeEraseWitnesses;
import rotp.core.api.time.event.BitesTheDustDetonateEvent;
import rotp.core.api.time.event.TimeEraseRunningEvent;
import rotp.core.api.time.event.TimeEraseStartEvent;
import rotp.core.impl.stands._entitybase.StandEntityManualControlToggle;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;

/**
 * What Requiem answers by itself through the core's events: a bomb that would go off, and, since the owner's R773 rule,
 * no erase: an erase that starts or runs is not answered by it at any range, and what its holder witnesses of an erase
 * is only the one his Requiem is in. Each test has its own batch: a summoned Requiem answers within chunks, across scenes.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerCoreAnswersGameTests {
    private GerCoreAnswersGameTests() {}

    private static Husk husk(GerMeleeGameTestScene scene, Vec3 position) {
        Husk husk = EntityType.HUSK.create(scene.level);
        husk.setNoAi(true);
        husk.setPersistenceRequired();
        return scene.add(husk, position);
    }

    /** A place whose chunk is this many chunks east of the user's. */
    private static Vec3 chunksAway(LivingEntity user, int chunks) {
        return user.position().add(16.0D * chunks, 0.0D, 0.0D);
    }

    private static boolean startAnswered(GerMeleeGameTestScene scene, LivingEntity eraser, LivingEntity user,
            int chunks, TimeEraseStartEvent.Kind kind) {
        return NeoForge.EVENT_BUS.post(new TimeEraseStartEvent(eraser, scene.level, chunksAway(user, chunks),
                scene.level.getGameTime(), 100, kind)).isCanceled();
    }

    private static void blockedDetonation(GameTestHelper helper, Actor actor, Husk bomber) {
        try (var ignored = GerBlockedDimension.block(helper.getLevel())) {
            helper.assertTrue(BitesTheDustDetonateEvent.postOutcome(bomber, actor.user(), null)
                            == BitesTheDustDetonateEvent.Outcome.DETONATE,
                    "Requiem held or defused Bites the Dust where zeroing is blocked");
        }
    }

    /** The owner: the bomb is gone at the moment it would go off, and nothing happens. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100, batch = "ger_answers_bomb")
    public static void theBombOnASummonedRequiemsUserIsDefused(GameTestHelper helper) {
        new Sequence(helper, "answers/bomb", 100) {
            @Override
            boolean step() {
                Actor actor = scene.actor();
                Husk bomber = husk(scene, scene.origin.add(0, 0, 3));
                blockedDetonation(helper, actor, bomber);
                BitesTheDustDetonateEvent.Outcome summoned =
                        BitesTheDustDetonateEvent.postOutcome(bomber, actor.user(), null);
                scene.log("summoned: " + summoned);
                helper.assertTrue(summoned == BitesTheDustDetonateEvent.Outcome.DEFUSED,
                        scene.id + ": the bomb on a summoned Requiem's user is " + summoned + ", not defused");
                helper.assertTrue(!BitesTheDustDetonateEvent.post(bomber, actor.user(), null),
                        scene.id + ": the bomb went off on a summoned Requiem's user");
                actor.type().forceUnsummon(actor.user(), actor.power());
                BitesTheDustDetonateEvent.Outcome away =
                        BitesTheDustDetonateEvent.postOutcome(bomber, actor.user(), null);
                helper.assertTrue(away == BitesTheDustDetonateEvent.Outcome.DETONATE,
                        scene.id + ": with Requiem away the bomb is " + away);
                return true;
            }
        }.start();
    }

    /** The owner, R773: Requiem no longer returns an erase to zero by itself, a full one or a step, near or far. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100, batch = "ger_answers_erase_start")
    public static void aStartingEraseIsNotAnsweredByRequiemAtAnyRange(GameTestHelper helper) {
        new Sequence(helper, "answers/erase-start", 100) {
            @Override
            boolean step() {
                Actor actor = scene.actor();
                Husk eraser = husk(scene, scene.origin.add(0, 0, 3));
                StringBuilder answered = new StringBuilder();
                for (TimeEraseStartEvent.Kind kind : TimeEraseStartEvent.Kind.values()) {
                    for (int chunks : new int[] {0, 1, 4, 5, 8, 9}) {
                        if (startAnswered(scene, eraser, actor.user(), chunks, kind)) {
                            answered.append(kind).append(" at ").append(chunks).append(" chunks; ");
                        }
                    }
                }
                helper.assertTrue(answered.length() == 0,
                        scene.id + ": a summoned Requiem returned a starting erase to zero: " + answered);
                return true;
            }
        }.start();
    }

    /** The owner, R773: an eraser who comes near a summoned Requiem in a running erase is no longer thrown out of it. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100, batch = "ger_answers_erase_running")
    public static void anEraserWhoComesNearInARunningEraseIsNotThrownOut(GameTestHelper helper) {
        new Sequence(helper, "answers/erase-running", 100) {
            @Override
            boolean step() {
                Actor actor = scene.actor();
                // not in the level: the event reads only where he is
                Husk eraser = EntityType.HUSK.create(scene.level);
                StringBuilder thrownOut = new StringBuilder();
                int ticks = 20;
                for (int chunks : new int[] {5, 4, 1, 0}) {
                    Vec3 at = chunksAway(actor.user(), chunks);
                    eraser.setPos(at.x, at.y, at.z);
                    TimeEraseRunningEvent event = TimeEraseRunningEvent.post(eraser, ticks++);
                    if (event.isCanceled() || event.getAnsweredBy() != null) {
                        thrownOut.append("at ").append(chunks).append(" chunks by ").append(event.getAnsweredBy())
                                .append("; ");
                    }
                }
                helper.assertTrue(thrownOut.length() == 0,
                        scene.id + ": an eraser in a running erase was thrown out: " + thrownOut);
                helper.assertTrue(actor.received().stream().noneMatch(payload ->
                                payload instanceof GerAnswerPayloads.FlashPayload flash && flash.userId() == eraser.getId()),
                        scene.id + ": Requiem's gold effect was shown on the eraser");
                return true;
            }
        }.start();
    }

    /**
     * The owner, R773: a Requiem holder is an ordinary witness of an erase, and sees the eraser, keeps his place and acts
     * freely in it only with his Requiem in his own control, and only within its four chunks, in its dimension.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100, batch = "ger_answers_witness")
    public static void aRequiemHolderWitnessesOnlyTheEraseHisRequiemIsIn(GameTestHelper helper) {
        new Sequence(helper, "answers/witness", 100) {
            private Actor holder;
            private Client other;
            private Husk eraser;
            private int stage;

            private String answers(Player witness, LivingEntity of) {
                return "sees " + TimeEraseWitnesses.seesEraser(witness, of)
                        + ", keeps his place " + TimeEraseWitnesses.keepsPlace(witness, of)
                        + ", acts freely " + TimeEraseWitnesses.actsFreely(witness, of);
            }

            private boolean witnesses(Player witness, LivingEntity of) {
                return TimeEraseWitnesses.seesEraser(witness, of)
                        && TimeEraseWitnesses.keepsPlace(witness, of)
                        && TimeEraseWitnesses.actsFreely(witness, of);
            }

            private boolean witnessesAnything(Player witness, LivingEntity of) {
                return TimeEraseWitnesses.seesEraser(witness, of)
                        || TimeEraseWitnesses.keepsPlace(witness, of)
                        || TimeEraseWitnesses.actsFreely(witness, of);
            }

            private void eraserAt(int chunks) {
                Vec3 at = chunksAway(holder.user(), chunks);
                eraser.setPos(at.x, at.y, at.z);
            }

            @Override
            boolean step() {
                switch (stage) {
                    case 0 -> {
                        holder = scene.actor();
                        other = scene.client(scene.origin.add(0, 0, 3));
                        // not in the level: the witnesses read only where he is
                        eraser = EntityType.HUSK.create(scene.level);
                        eraserAt(1);
                        scene.premise(GoldExperienceRequiemAddon.activeStand(holder.user()) != null
                                        && EntityComponentController.getControlTarget(holder.user()) != holder.stand(),
                                "the holder has his Requiem out and is not in control of it");
                        helper.assertTrue(!witnessesAnything(holder.user(), eraser),
                                scene.id + ": a Requiem holder who does not control his Requiem witnesses an erase: "
                                        + answers(holder.user(), eraser));
                        stage = 1;
                    }
                    case 1 -> {
                        StandEntityManualControlToggle.on(scene.level, holder.stand());
                        scene.premise(EntityComponentController.getControlTarget(holder.user()) == holder.stand(),
                                "the holder controls his Requiem");
                        helper.assertTrue(witnesses(holder.user(), eraser),
                                scene.id + ": a holder who controls his Requiem does not witness an erase 1 chunk off: "
                                        + answers(holder.user(), eraser));
                        eraserAt(4);
                        helper.assertTrue(witnesses(holder.user(), eraser),
                                scene.id + ": ... nor 4 chunks off: " + answers(holder.user(), eraser));
                        eraserAt(5);
                        helper.assertTrue(!witnessesAnything(holder.user(), eraser),
                                scene.id + ": ... but he witnesses an erase 5 chunks off: " + answers(holder.user(), eraser));
                        helper.assertTrue(!witnessesAnything(other.player(), eraser),
                                scene.id + ": a player without Requiem witnesses the erase: " + answers(other.player(), eraser));
                        stage = 2;
                    }
                    case 2 -> {
                        ServerLevel nether = scene.level.getServer().getLevel(Level.NETHER);
                        scene.premise(nether != null, "the Nether is loaded");
                        Husk there = EntityType.HUSK.create(nether);
                        Vec3 at = chunksAway(holder.user(), 1);
                        there.setPos(at.x, at.y, at.z);
                        helper.assertTrue(!witnessesAnything(holder.user(), there),
                                scene.id + ": a holder witnesses the erase of one in another dimension: "
                                        + answers(holder.user(), there));
                        eraserAt(1);
                        holder.type().forceUnsummon(holder.user(), holder.power());
                        helper.assertTrue(!witnessesAnything(holder.user(), eraser),
                                scene.id + ": with his Stand away a Requiem holder witnesses the erase: "
                                        + answers(holder.user(), eraser));
                        return true;
                    }
                    default -> throw new IllegalStateException();
                }
                return false;
            }
        }.start();
    }
}
