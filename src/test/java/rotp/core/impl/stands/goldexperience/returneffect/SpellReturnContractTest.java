package rotp.core.impl.stands.goldexperience.returneffect;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import rotp.core.impl.stands.goldexperience.returneffect.LifeformReturnEffect.CastProgress;

public final class SpellReturnContractTest {
    private SpellReturnContractTest() {}

    public static void main(String[] args) throws IOException, ReflectiveOperationException {
        noTargetOrFailedPreconditions();
        instantAndLongCasts();
        continuousCadence();
        cancellationPreservesUse();
        System.out.println("Iron's Spells return cast lifecycle passed");
        verifyOptionalBindings(args);
    }

    private static void noTargetOrFailedPreconditions() {
        FakeCaster missingTarget = new FakeCaster(0);
        missingTarget.hasTarget = false;
        check(SpellReturnCast.start(missingTarget, false) == null, "a target is required");
        check(missingTarget.calls.isEmpty(), "no spell hooks may run without a target");

        FakeCaster rejected = new FakeCaster(20);
        rejected.conditionsMet = false;
        check(SpellReturnCast.start(rejected, false) == null, "failed precondition must leave the scroll intact");
        check(rejected.calls.equals(List.of("check")), "only the precondition may run on rejection");
    }

    private static void instantAndLongCasts() {
        FakeCaster instant = new FakeCaster(0);
        SpellReturnCast instantCast = SpellReturnCast.start(instant, false);
        check(instantCast != null && !instantCast.consumed(), "starting an instant cast only prepares it");
        check(instantCast.tick() == CastProgress.USED && instantCast.consumed(), "instant cast must finish");
        check(instant.calls.equals(List.of("check", "precast", "tick:0", "cast:0", "complete")),
                "instant cast hook order changed: " + instant.calls);

        FakeCaster windup = new FakeCaster(3);
        SpellReturnCast longCast = SpellReturnCast.start(windup, false);
        check(longCast != null && longCast.tick() == CastProgress.RUNNING && longCast.tick() == CastProgress.RUNNING,
                "long spell must stay active during windup");
        check(!longCast.consumed() && !windup.calls.contains("cast:0"), "windup cannot emit the spell");
        check(longCast.tick() == CastProgress.USED && longCast.consumed(), "long spell must emit at the end");
        longCast.cancel();
        check(longCast.tick() == CastProgress.USED && windup.calls.equals(
                List.of("check", "precast", "tick:2", "tick:1", "tick:0", "cast:0", "complete")),
                "long spell must emit and complete once: " + windup.calls);
    }

    private static void continuousCadence() {
        FakeCaster channel = new FakeCaster(30);
        SpellReturnCast cast = SpellReturnCast.start(channel, true);
        check(cast != null, "channel must start");
        check(cast.tick() == CastProgress.RUNNING && cast.consumed(), "channel must emit its first pulse");
        for (int i = 1; i < 29; i++) {
            check(cast.tick() == CastProgress.RUNNING, "channel ended before its timer");
        }
        check(cast.tick() == CastProgress.USED && cast.consumed(), "channel must finish at zero");
        check(channel.calls.stream().filter(call -> call.startsWith("cast:")).toList()
                        .equals(List.of("cast:29", "cast:19", "cast:9")),
                "continuous pulse cadence changed: " + channel.calls);
        check(channel.calls.getLast().equals("complete"), "channel must complete after its last tick");

        FakeCaster shortChannel = new FakeCaster(5);
        SpellReturnCast tooShort = SpellReturnCast.start(shortChannel, true);
        check(tooShort != null, "short channel must start");
        for (int i = 0; i < 4; i++) {
            check(tooShort.tick() == CastProgress.RUNNING, "short channel ended before its timer");
        }
        check(tooShort.tick() == CastProgress.FAILED && !tooShort.consumed(), "a channel with no pulses is unused");
    }

    private static void cancellationPreservesUse() {
        FakeCaster lostTarget = new FakeCaster(3);
        SpellReturnCast interrupted = SpellReturnCast.start(lostTarget, false);
        check(interrupted != null && interrupted.tick() == CastProgress.RUNNING, "windup must start");
        lostTarget.hasTarget = false;
        check(interrupted.tick() == CastProgress.FAILED && !interrupted.consumed(),
                "target loss before emission must leave the scroll intact");
        check(lostTarget.calls.equals(List.of("check", "precast", "tick:2", "cancel")), "target-loss cleanup changed");

        FakeCaster partial = new FakeCaster(20);
        SpellReturnCast cancelled = SpellReturnCast.start(partial, true);
        check(cancelled != null && cancelled.tick() == CastProgress.RUNNING, "channel must start");
        cancelled.cancel();
        cancelled.cancel();
        check(cancelled.tick() == CastProgress.FAILED && cancelled.consumed(), "cancel must retain partial use");
        check(partial.calls.equals(List.of("check", "precast", "tick:19", "cast:19", "cancel")),
                "cancellation must complete once and stop all later pulses");
    }

    private static void verifyOptionalBindings(String[] args) throws IOException, ReflectiveOperationException {
        if (args.length > 2) {
            throw new IllegalArgumentException("Expected [irons-spellbooks-jar] [irons-lib-jar]");
        }
        if (args.length == 0 || !Files.isRegularFile(Path.of(args[0]))) {
            System.out.println("Iron's Spells signature check skipped (JAR absent)");
            return;
        }

        List<URL> jars = new ArrayList<>();
        jars.add(Path.of(args[0]).toUri().toURL());
        if (args.length == 2 && Files.isRegularFile(Path.of(args[1]))) {
            jars.add(Path.of(args[1]).toUri().toURL());
        }
        try (URLClassLoader loader = new URLClassLoader(jars.toArray(URL[]::new),
                SpellReturnContractTest.class.getClassLoader())) {
            SpellReturn.verifyBindings(loader);
        }
        System.out.println("Iron's Spells signature check passed");
    }

    private static void check(boolean passed, String message) {
        if (!passed) {
            throw new AssertionError(message);
        }
    }

    private static final class FakeCaster implements SpellReturnCast.Caster {
        private final List<String> calls = new ArrayList<>();
        private int remaining;
        private boolean hasTarget = true;
        private boolean conditionsMet = true;
        private boolean aimed;

        private FakeCaster(int remaining) {
            this.remaining = remaining;
        }

        @Override
        public boolean withAim(SpellReturnCast.Step step) throws ReflectiveOperationException {
            if (!hasTarget) {
                return false;
            }
            aimed = true;
            try {
                return step.run();
            } finally {
                aimed = false;
            }
        }

        @Override
        public boolean start() {
            check(aimed, "precast needs aim");
            calls.add("check");
            if (conditionsMet) {
                calls.add("precast");
            }
            return conditionsMet;
        }

        @Override
        public int advance() {
            check(aimed, "cast tick needs aim");
            remaining = Math.max(0, remaining - 1);
            calls.add("tick:" + remaining);
            return remaining;
        }

        @Override
        public void emit() {
            check(aimed, "cast needs aim");
            calls.add("cast:" + remaining);
        }

        @Override
        public void finish(boolean cancelled) {
            calls.add(cancelled ? "cancel" : "complete");
        }
    }
}