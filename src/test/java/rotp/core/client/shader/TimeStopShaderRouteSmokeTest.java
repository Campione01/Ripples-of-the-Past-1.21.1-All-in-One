package rotp.core.client.shader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import rotp.core.client.ClientTimeStopClockSmokeTest;
import rotp.core.subsystems.timestop.TimeStopState;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;

public final class TimeStopShaderRouteSmokeTest {
    private TimeStopShaderRouteSmokeTest() {}

    public static void main(String[] args) {
        run();
        System.out.println("Time Stop shader route and timeline smoke test passed");
    }

    public static void run() {
        Set<ResourceLocation> checked = new HashSet<>();
        ResourceLocation route =
                TimeStopShaderManager.findNamespacedShaderRoute(
                        "test_addon:custom_time_stop",
                        path -> {
                            checked.add(path);
                            return path.equals(id(
                                    "test_addon",
                                    "shaders/post/"
                                            + "custom_time_stop.json"));
                        });
        check(id("test_addon", "custom_time_stop").equals(route),
                "existing namespaced route was not selected");
        check(checked.equals(Set.of(id(
                        "test_addon",
                        "shaders/post/custom_time_stop.json"))),
                "namespaced route checked the wrong PostChain path");

        check(TimeStopShaderManager.findNamespacedShaderRoute(
                        "test_addon:missing",
                        path -> false)
                        == null,
                "missing namespaced route did not fall back");
        check(TimeStopShaderManager.findNamespacedShaderRoute(
                        "the_world_time_stop",
                        path -> {
                            throw new AssertionError(
                                    "built-in route queried resources");
                        })
                        == null,
                "built-in route entered addon lookup");
        check(TimeStopShaderManager.findNamespacedShaderRoute(
                        "not a valid:route",
                        path -> {
                            throw new AssertionError(
                                    "invalid route queried resources");
                        })
                        == null,
                "invalid namespaced route did not fall back");
        check(TimeStopShaderManager.findNamespacedShaderRoute(
                        null,
                        path -> {
                            throw new AssertionError(
                                    "null route queried resources");
                        })
                        == null,
                "null route did not fall back");

        ClientTimeStopClockSmokeTest.run();
        verifyTimeline();
        verifyExtendableStopKeepsItsColour();
        verifyEndFadeAfterAnExtendableStop();
        verifyStartupUniformWiring();
        verifyExtensionWaitWiring();
    }

    private static void verifyTimeline() {
        int[] durations = {1, 3, 5, 64, 65, 99, 100, 101, 200};
        int samples = 0;
        for (int startup : new int[] {0, 35}) {
            for (int duration : durations) {
                TimeStopState.Instance instance = new TimeStopState.Instance(
                        1, duration, duration, new ChunkPos(0, 0),
                        1, 1, "the_world_time_stop").withStartupDelay(startup);
                TimeStopShaderManager manager = new TimeStopShaderManager();
                float previousRemaining = Float.POSITIVE_INFINITY;
                float previousSaturation = 0.0F;
                for (int elapsed = 0; elapsed < startup + duration; elapsed++) {
                    check(instance.isActive(), "visual timing shortened gameplay lifetime");
                    check(instance.ticksLeft() == duration - Math.max(elapsed - startup, 0),
                            "startup consumed gameplay duration");
                    for (int frame = 0; frame <= 100; frame++) {
                        float partial = frame / 100.0F;
                        int legacyLength = elapsed + instance.ticksLeft();
                        float legacyTicks = Math.min(legacyLength, elapsed + partial);
                        manager.updateTimeline(instance, legacyLength, elapsed, partial);
                        near(manager.length(), legacyLength, "opening-wave length changed");
                        near(manager.ticks(), legacyTicks, "opening-wave elapsed time changed");
                        near(manager.startupTicksLeft(), Math.max(startup - elapsed, 0),
                                "startup uniform did not count down");
                        check(openingWave(manager.length(), manager.ticks())
                                        == openingWave(legacyLength, legacyTicks),
                                "100-tick opening-wave threshold changed");

                        float remaining = manager.length() - manager.ticks()
                                + manager.startupTicksLeft();
                        near(remaining, startup + duration - elapsed - partial,
                                "end fade omitted remaining startup");
                        check(remaining <= previousRemaining + 0.0001F,
                                "end-fade time increased across frames or a tick boundary");
                        float saturation = saturation(remaining);
                        check(saturation + 0.0001F >= previousSaturation,
                                "saturation pulsed backward across frames or a tick boundary");
                        if (frame == 0 && elapsed > 0) {
                            near(remaining, previousRemaining, "end fade jumped at a tick boundary");
                            near(saturation, previousSaturation, "saturation jumped at a tick boundary");
                        }
                        if (startup == 0) {
                            check(Float.floatToIntBits(saturation)
                                            == Float.floatToIntBits(saturation(legacyLength - legacyTicks)),
                                    "no-startup fade changed");
                        }
                        previousRemaining = remaining;
                        previousSaturation = saturation;
                        samples++;
                    }
                    instance = instance.tickDown();
                }
                check(!instance.isActive(), "visual timing extended gameplay lifetime");
                near(previousRemaining, 0.0F, "fade did not finish at expiry");
                manager.updateTimeline(instance.withStartupDelay(35), 1, 0, 0);
                manager.reset();
                near(manager.startupTicksLeft(), 0.0F, "reset retained a stale startup uniform");
            }
        }
        System.out.println("Time Stop timeline samples checked: " + samples);
    }

    private static boolean openingWave(float length, float ticks) {
        return length >= 100.0F && ticks > 0.0F && ticks / 35.0F < 1.0F;
    }

    private static float saturation(float remaining) {
        return remaining < 5.0F
                ? 1.0F - Math.max(remaining, 0.0F) / 5.0F * (1.0F - 0.2F)
                : 0.2F;
    }

    private static void verifyStartupUniformWiring() {
        Path root = Path.of(System.getProperty("user.dir"));
        Path shaders = root.resolve("src/main/resources/assets/jojo_ripples/shaders/program");
        JsonObject program = JsonParser.parseString(read(shaders.resolve("time_stop.json")))
                .getAsJsonObject();
        int startupUniforms = 0;
        for (var element : program.getAsJsonArray("uniforms")) {
            JsonObject uniform = element.getAsJsonObject();
            if ("TSStartupTicksLeft".equals(uniform.get("name").getAsString())) {
                startupUniforms++;
                check("float".equals(uniform.get("type").getAsString())
                                && uniform.get("count").getAsInt() == 1
                                && uniform.getAsJsonArray("values").size() == 1,
                        "startup uniform shape changed");
                near(uniform.getAsJsonArray("values").get(0).getAsFloat(), 0,
                        "startup uniform needs a backward-compatible zero default");
            }
        }
        check(startupUniforms == 1, "startup uniform missing or duplicated");
        String fragment = read(shaders.resolve("time_stop.fsh"));
        check(fragment.contains("uniform float TSStartupTicksLeft;")
                        && fragment.contains("float timeLeft = TSLength - TSTicks + TSStartupTicksLeft;")
                        && fragment.contains("FadeInLength > 0.0 && timeLeft < FadeInLength"),
                "fragment fade is not wired to remaining startup");
        check(fragment.contains("TSLength >= 100.0 && tsEffectTiming < 1.0"),
                "opening-wave threshold must remain based on unchanged TSLength");
        Path javaRoot = root.resolve("src/main/java/rotp/core/client/shader");
        String postShader = read(javaRoot.resolve("TimeStopPostShader.java"));
        check(postShader.contains("safeGetUniform(\"TSStartupTicksLeft\").set(manager.startupTicksLeft())"),
                "post-chain uniform upload is missing");
        String manager = read(javaRoot.resolve("TimeStopShaderManager.java"));
        check(manager.contains("updateTimeline(instance, timelineLength, ClientTimeStopHandler.getTimeStopTicks(), partialTick)"),
                "live shader manager bypasses the tested timeline calculation");
    }

    // The countdown a client keeps of a stop that the server may extend runs out and waits at its last tick for the packet that
    // extends it: through that wait and the extension the end fade must not begin, as it would from the countdown alone.
    private static void verifyExtendableStopKeepsItsColour() {
        int samples = 0;
        for (int startup : new int[] {0, 35}) {
            TimeStopShaderManager manager = new TimeStopShaderManager();
            TimeStopState.Instance copy = new TimeStopState.Instance(
                    1, 20, 20, new ChunkPos(0, 0), 1, 1, "the_world_time_stop").withStartupDelay(startup);
            boolean countdownReachesFade = false;
            int elapsed = 0;
            for (int segment = 0; segment < 3; segment++) {
                int waiting = 0;
                while (waiting < 3) {
                    int timelineLength = elapsed + copy.ticksLeft();
                    for (int frame = 0; frame <= 100; frame++) {
                        float partial = frame / 100.0F;
                        manager.updateTimeline(copy, timelineLength, elapsed, partial);
                        countdownReachesFade |= manager.length() - manager.ticks() + manager.startupTicksLeft()
                                < TimeStopShaderManager.END_FADE_TICKS - 0.001F;
                        manager.keepEndFadeOff();
                        float remaining = manager.length() - manager.ticks() + manager.startupTicksLeft();
                        check(remaining >= TimeStopShaderManager.END_FADE_TICKS - 0.0001F,
                                "end fade began in a stop that may be extended: " + remaining + " left at tick " + elapsed);
                        near(saturation(remaining), 0.2F, "colour came back in a stop that may be extended");
                        samples++;
                    }
                    elapsed++;
                    TimeStopState.Instance next = copy.tickDown();
                    if (next.isActive()) {
                        copy = next;
                    }
                    else {
                        waiting++;
                    }
                }
                copy = copy.withTiming(20, copy.totalTicks() + 20);
            }
            check(countdownReachesFade, "the countdown alone no longer reaches the end fade: the guard is not tested");
        }
        System.out.println("Time Stop extendable-stop timeline samples checked: " + samples);
    }

    // Once a stop that was kept for an extension ends, the colour comes back over the end fade, from the colour of the stop it
    // follows, and the fade is over with the ticks it was given.
    private static void verifyEndFadeAfterAnExtendableStop() {
        TimeStopShaderManager manager = new TimeStopShaderManager();
        check(manager.endFadeTicksLeft() == 0, "a new shader manager began with an end fade");
        manager.beginEndFade();
        check(manager.endFadeTicksLeft() == (int) TimeStopShaderManager.END_FADE_TICKS, "the end fade did not begin with its length");
        float previousRemaining = Float.POSITIVE_INFINITY;
        float previousSaturation = 0.0F;
        int samples = 0;
        for (int tick = 0; tick < (int) TimeStopShaderManager.END_FADE_TICKS; tick++) {
            check(manager.endFadeTicksLeft() == (int) TimeStopShaderManager.END_FADE_TICKS - tick,
                    "the end fade did not count down by a tick: " + manager.endFadeTicksLeft() + " left at tick " + tick);
            for (int frame = 0; frame <= 100; frame++) {
                manager.updateEndFadeTimeline(frame / 100.0F);
                float remaining = manager.length() - manager.ticks() + manager.startupTicksLeft();
                float saturation = saturation(remaining);
                near(manager.effectLength(), 0.0F, "the end fade drew the opening wave again");
                check(remaining <= previousRemaining + 0.0001F, "end fade time increased across frames or a tick boundary");
                check(saturation + 0.0001F >= previousSaturation, "saturation pulsed backward across frames or a tick boundary");
                if (samples == 0) {
                    near(remaining, TimeStopShaderManager.END_FADE_TICKS, "the end fade did not begin where the stop left the colour");
                    near(saturation, 0.2F, "the end fade began with colour");
                }
                previousRemaining = remaining;
                previousSaturation = saturation;
                samples++;
            }
            manager.tickEndFade();
        }
        near(previousRemaining, 0.0F, "the end fade did not end with the colour back");
        near(previousSaturation, 1.0F, "the end fade did not end with the whole colour");
        check(manager.endFadeTicksLeft() == 0, "the end fade went on after its ticks");
        manager.tickEndFade();
        check(manager.endFadeTicksLeft() == 0, "the end fade ran below zero");
        manager.beginEndFade();
        manager.reset();
        check(manager.endFadeTicksLeft() == 0, "a reset kept the end fade of a stop");
        System.out.println("Time Stop end fade samples checked: " + samples);
    }

    private static void verifyExtensionWaitWiring() {
        Path root = Path.of(System.getProperty("user.dir"));
        Path shaders = root.resolve("src/main/resources/assets/jojo_ripples/shaders/program");
        JsonObject program = JsonParser.parseString(read(shaders.resolve("time_stop.json"))).getAsJsonObject();
        int fadeUniforms = 0;
        for (var element : program.getAsJsonArray("uniforms")) {
            JsonObject uniform = element.getAsJsonObject();
            if ("FadeInLength".equals(uniform.get("name").getAsString())) {
                fadeUniforms++;
                near(uniform.getAsJsonArray("values").get(0).getAsFloat(), TimeStopShaderManager.END_FADE_TICKS,
                        "the end fade of a stop that ended is not as long as the shader fades by");
            }
        }
        check(fadeUniforms == 1, "the end fade length uniform is missing or duplicated");

        Path java = root.resolve("src/main/java/rotp/core");
        String packet = read(java.resolve("network/s2c/TrTimeStopInstancePacket.java"));
        String handle = between(packet, "public void handle(", "public TrTimeStopInstancePacket(RegistryFriendlyByteBuf buf)");
        check(squeezed(handle).contains(squeezed("TimeStopState.putClientInstance(level, instance, payload.toClientSegment());")),
                "the client does not keep what the packet says of whether the stop may be extended");
        String ending = squeezed(between(handle, "boolean keptForExtension", "ClientTimeStopHandler.updateTimeStopTicksLeft();"));
        int says = ending.indexOf(squeezed("TimeStopState.getClientSegment(payload.id).mayExtend()"));
        int removes = ending.indexOf(squeezed("TimeStopState.removeClientInstance(payload.id);"));
        int fades = ending.indexOf(squeezed("beginEndFade();"));
        check(ending.contains(squeezed("payload.presentation != SegmentPresentation.SUSPEND_END")) && says >= 0 && says < removes
                        && removes < fades,
                "a stop kept for an extension, once ended, does not start the end fade after it is removed");

        String handler = read(java.resolve("client/ClientTimeStopHandler.java"));
        String clientTick = squeezed(between(handler, "public static void clientTick(", "public static void reset()"));
        check(clientTick.contains(squeezed("boolean paused = mc.isPaused(); if (!paused) { tickEndFade(); }"))
                        && clientTick.indexOf(squeezed("tickEndFade();")) < clientTick.indexOf(squeezed("boolean active = isTimeStoppedAtClientPlayer(mc);"))
                        && squeezed(handler).contains(squeezed("shaders.timeStopShaderManager.tickEndFade();")),
                "the client tick does not count the end fade down");

        String manager = read(java.resolve("client/shader/TimeStopShaderManager.java"));
        String update = squeezed(between(manager, "public void update(RenderLevelStageEvent event) {", "void updateTimeline("));
        check(update.contains(squeezed("if (TimeStopState.getClientSegment(instance.id()).mayExtend()) { keepEndFadeOff(); }")),
                "a stop that may be extended is shown with the end fade of its countdown");
        check(update.contains(squeezed("if (endFadeRunning() && !shouldSuppressShaderForAwareness()) {"))
                        && update.contains(squeezed("float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(true);"))
                        && update.contains(squeezed("updateEndFadeTimeline(partialTick);"))
                        && update.contains(squeezed("endFadeTicksLeft = 0; if (shouldSuppressShaderForAwareness()) {")),
                "the end fade is not drawn once the stop is gone, or is not ended by the next stop");
    }

    private static String squeezed(String text) {
        return text.replaceAll("\\s+", "");
    }

    private static String between(String source, String startToken, String endToken) {
        int start = source.indexOf(startToken);
        int end = source.indexOf(endToken, start);
        if (start < 0 || end < 0 || end <= start) {
            throw new AssertionError("failed to locate source contract between " + startToken + " and " + endToken);
        }
        return source.substring(start, end);
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        }
        catch (IOException error) {
            throw new AssertionError("failed to read " + path, error);
        }
    }

    private static void near(float actual, float expected, String message) {
        check(Math.abs(actual - expected) <= 0.0001F,
                message + ": expected=" + expected + ", actual=" + actual);
    }

    private static ResourceLocation id(
            String namespace, String path) {
        return ResourceLocation.fromNamespaceAndPath(
                namespace, path);
    }

    private static void check(
            boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
