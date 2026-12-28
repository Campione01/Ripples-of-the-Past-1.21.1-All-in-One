package rotp.addons.twoh.overwrite.taken;

import java.util.List;
import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.RealityOverwriteEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.net.OverwriteWire.FxKind;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.addons.twoh.overwrite.taken.TakenHitGameTests.Body;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;
import rotp.core.powersystem.standpower.StandPower;

/** Letting go on the hit just taken: what it changes and shows, what is paid, and that a refusal says why and changes nothing. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TakenHitWriteGameTests {
    private static final String BATCH = TakenHitGameTests.BATCH;
    private static final String SPOKEN_BATCH = "twohTakenHitWrite";
    /** From the press until he has spoken. */
    private static final int SPOKEN_TICKS = SelfOverwriteAct.MIDDLE.chargeTicks() + 1;

    private TakenHitWriteGameTests() {}

    @GameTest(template = "empty", batch = SPOKEN_BATCH)
    public static void takenBlowIsWrittenAndPaidOnceByLettingGo(GameTestHelper helper) {
        var victim = waiting(helper);
        TwohSoulEnergy.set(victim, 100);
        float full = victim.getHealth();
        var hit = struck(victim);
        letGo(helper, victim, hit.id(), null);
        helper.runAfterDelay(SPOKEN_TICKS - 1, () -> helper.assertTrue(victim.getHealth() < full && TwohSoulEnergy.get(victim) == 100,
                "It was written before he had spoken"));
        helper.runAfterDelay(SPOKEN_TICKS, () -> {
            told(helper, victim, null);
            shown(helper, victim, 1);
            TakenHitGameTests.same(helper, victim.getHealth(), full, "Health after the write");
            helper.assertValueEqual(TwohSoulEnergy.get(victim), 100 - hit.price(), "Souls after the write");
            helper.assertTrue(TwohRewindJournal.exemptsEntity(victim.serverLevel(), victim.getUUID(), victim.level().getGameTime() - 2),
                    "A rewind would take the write back");
            letGo(helper, victim, hit.id(), "rotp_twoh.hit_taken.none");
            shown(helper, victim, 1);
            helper.assertValueEqual(TwohSoulEnergy.get(victim), 100 - hit.price(), "Souls after a second press");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = SPOKEN_BATCH)
    public static void takenBlowStaysOnOfferWhenItCannotBeWritten(GameTestHelper helper) {
        var victim = waiting(helper);
        victim.body(100);
        victim.pass(1);
        var first = struck(victim);
        float health = victim.getHealth();
        TwohSoulEnergy.set(victim, first.price() - 1);
        letGo(helper, victim, first.id(), "message.rotp_twoh.quick.no_souls");
        untouched(helper, victim, first.id(), health, first.price() - 1);
        var disabled = TwohConfig.value(TwohConfig.DISABLED_OPERATIONS);
        try {
            TwohConfig.DISABLED_OPERATIONS.set(List.of(TakenHitWrite.OPERATION.toString()));
            helper.assertTrue(TakenHits.offer(victim).isEmpty(), "A server that disabled the write still offers it");
        } finally {
            TwohConfig.DISABLED_OPERATIONS.set(disabled);
        }
        TwohSoulEnergy.set(victim, 100);
        Consumer<RealityOverwriteEvent.Pre> veto = event -> {
            if (event.user() == victim && event.operation().equals(TakenHitWrite.OPERATION)) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(RealityOverwriteEvent.Pre.class, veto);
        letGo(helper, victim, first.id(), null);
        helper.runAfterDelay(SPOKEN_TICKS, () -> {
            NeoForge.EVENT_BUS.unregister(veto);
            told(helper, victim, "overwrite.rotp_twoh.state.no_permission");
            shown(helper, victim, 0);
            untouched(helper, victim, first.id(), health, 100);
            var power = StandPower.get(victim);
            power.getPowerType().forceUnsummon(victim, power);
            victim.hitBy(victim.foe("Second"));
            var second = victim.offered();
            helper.assertTrue(second.id() != first.id(), "A refused press still holds its blow");
            letGo(helper, victim, second.id(), null);
            helper.assertTrue(power.isSummoned(), "His Stand stayed away");
            helper.runAfterDelay(SPOKEN_TICKS, () -> {
                TakenHitGameTests.same(helper, victim.getHealth(), health, "Health after the write");
                helper.assertValueEqual(TwohSoulEnergy.get(victim), 100 - second.price(), "Souls after the write");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenBlowOfARunningWriteIsTheOneThatIsPaid(GameTestHelper helper) {
        TakenHitGameTests.scene(helper, victim -> {
            victim.body(100);
            TwohSoulEnergy.set(victim, 100);
            victim.hitBy(victim.foe("First"));
            var write = TakenHitWrite.press(victim, victim.offered().id()).orElseThrow();
            long price = write.hit().orElseThrow().price();
            victim.pass(27);
            float later = victim.hitBy(victim.foe("Second"));
            var end = write.finish();
            helper.assertTrue(end.code() == ResultCode.SUCCESS && end.souls() == price, "The end of the write: " + end);
            TakenHitGameTests.same(helper, victim.getHealth(), 100 - later, "Health with the blow that came meanwhile");
            helper.assertTrue(write.finish().code() == ResultCode.TARGET_LOST && write.hit().isEmpty(), "The write ended twice");

            var givenUp = TakenHitWrite.press(victim, victim.offered().id()).orElseThrow();
            givenUp.cancel();
            helper.assertTrue(givenUp.finish().code() == ResultCode.TARGET_LOST, "A write that was given up went on");
            TakenHitGameTests.same(helper, victim.offered().back(), later, "Points on offer after the write was given up");
            helper.assertValueEqual(TwohSoulEnergy.get(victim), 100 - price, "Souls after one write");
        });
    }

    /** The Stand comes after the blow: once it is out, its aura stops one as light as this. */
    private static TakenHitView struck(Body victim) {
        victim.hitBy(victim.foe("First"));
        victim.summon(TheWorldOverHeavenAddon.TWOH.get());
        return victim.offered();
    }

    private static void untouched(GameTestHelper helper, Body victim, int id, float health, long souls) {
        helper.assertTrue(TwohSoulEnergy.get(victim) == souls && victim.getHealth() == health && victim.offered().id() == id,
                "Something changed although it was refused");
    }

    /** Somebody who stays until the test ends. */
    private static Body waiting(GameTestHelper helper) {
        var victim = new Body(helper, "HitTaken", 0);
        helper.testInfo.addListener(victim);
        victim.stand(TheWorldOverHeavenAddon.TWOH.get());
        return victim;
    }

    /** As the client does it, and the one line it is told at once; null for none. */
    private static void letGo(GameTestHelper helper, Body victim, int id, @Nullable String told) {
        victim.lines();
        NetworkRegistry.handleModdedPayload(victim.connection, new ServerboundCustomPayloadPacket(new TakenHitPressPayload(id)));
        told(helper, victim, told);
    }

    /** How often his client was told to play a finished write on him, up to the last line it was told. */
    private static void shown(GameTestHelper helper, Body victim, int times) {
        long shown = victim.pictures.stream().filter(fx -> fx.kind() == FxKind.SUCCESS
                && fx.targets().getFirst().entityId() == victim.getId()).count();
        helper.assertTrue(shown == times, "The write showed on him " + shown + " times instead of " + times);
    }

    private static void told(GameTestHelper helper, Body victim, @Nullable String told) {
        var lines = victim.lines();
        helper.assertTrue(told == null ? lines.isEmpty() : lines.size() == 1
                && lines.getFirst().getContents() instanceof TranslatableContents line && line.getKey().equals(told),
                "Told " + lines + " instead of " + told);
    }
}
