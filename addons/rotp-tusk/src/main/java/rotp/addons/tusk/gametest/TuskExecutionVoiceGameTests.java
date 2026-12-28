package rotp.addons.tusk.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.network.TuskExecutionVoicePayload;
import rotp.addons.tusk.network.TuskStopExecutionVoicePayload;
import rotp.addons.tusk.util.ExecutionVoiceTimeline;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskExecutionVoiceGameTests {
    private TuskExecutionVoiceGameTests() {}

    @GameTest(template = "empty", batch = "tusk_execution_rider", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void remoteExecutionFollowsTheRiderAndKeepsTheFightAudible(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var rider = TuskAct4NailGameTests.act4(helper, "TuskVoiceRider");
            var nearby = new TuskFixture(helper, "TuskVoiceNear");
            var stand = rider.stand();
            // Cross both the client's attenuation limit and the old server delivery limit in the same chunk.
            for (int distance : new int[] {96, 160}) {
                stand.setPos(rider.feet.add(0, distance, 0));
                nearby.owner.setPos(stand.position().add(2, 0, 0));
                var cue = distance == 96 ? TuskAddon.JOHNNY_LESSON5_ORA.get() : TuskAddon.JOHNNY_LESSON5_ORA2.get();
                ExecutionVoiceTimeline.play(stand, stand, cue);
                var local = rider.drainPayload(TuskExecutionVoicePayload.class);
                var spatial = nearby.drainPayload(TuskExecutionVoicePayload.class);
                helper.assertTrue(follows(local, rider.owner) && local.sound().equals(cue.getLocation())
                                && follows(spatial, stand) && spatial.sound().equals(local.sound())
                                && spatial.playback().equals(local.playback()) && local.elapsed() == 0 && spatial.elapsed() == 0,
                        "The rider and nearby observer need one synchronized line at their respective speakers");
                ExecutionVoiceTimeline.stopFor(stand);
                var riderStop = rider.drainPayload(TuskStopExecutionVoicePayload.class);
                var observerStop = nearby.drainPayload(TuskStopExecutionVoicePayload.class);
                helper.assertTrue(riderStop != null && riderStop.playback().equals(local.playback())
                                && riderStop.equals(observerStop),
                        "Cancelling Execution did not stop the same cue for both listeners");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_execution_approach", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void approachingTheBarrageStartsTheRemainingLineOnce(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var rider = TuskAct4NailGameTests.act4(helper, "TuskVoiceStart");
            var observer = new TuskFixture(helper, "TuskVoiceLate");
            var stand = rider.stand();
            observer.owner.setPos(stand.position().add(0, 96, 0));
            ExecutionVoiceTimeline.play(stand, stand, TuskAddon.JOHNNY_LESSON5_ORA.get());
            var original = rider.drainPayload(TuskExecutionVoicePayload.class);
            helper.assertTrue(original != null && !observer.drainForPayload(TuskExecutionVoicePayload.class),
                    "A silent pre-delivery used up the approaching listener's playback id");
            helper.startSequence().thenIdle(6).thenExecute(() -> {
                helper.assertTrue(!observer.drainForPayload(TuskExecutionVoicePayload.class),
                        "The timeline sent the line while the listener was still outside attenuation");
                observer.owner.setPos(stand.position().add(2, 0, 0));
            }).thenIdle(6).thenExecute(() -> {
                var resumed = observer.drainPayload(TuskExecutionVoicePayload.class);
                helper.assertTrue(follows(resumed, stand) && resumed.playback().equals(original.playback())
                                && resumed.sound().equals(original.sound()) && resumed.duration() == original.duration()
                                && resumed.elapsed() > 0 && resumed.elapsed() < resumed.duration(),
                        "The approaching listener did not join the active barrage at its current offset");
            }).thenIdle(6).thenExecute(() -> {
                helper.assertTrue(!observer.drainForPayload(TuskExecutionVoicePayload.class)
                                && !rider.drainForPayload(TuskExecutionVoicePayload.class),
                        "Approaching the Stand replayed its line");
                ExecutionVoiceTimeline.stopFor(stand);
            }).thenSucceed();
        });
    }

    private static boolean follows(TuskExecutionVoicePayload voice, LivingEntity entity) {
        return voice != null && voice.entityId() == entity.getId() && voice.speaker().equals(entity.getUUID())
                && voice.source() == SoundSource.VOICE && voice.position().distanceTo(entity.position()) < 0.5
                && voice.volume() > 0.0F && voice.pitch() > 0.0F;
    }
}
