package rotp.core.client.entityrender.stand.aura;

import java.io.IOException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.mojang.blaze3d.shaders.AbstractUniform;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;

import net.minecraft.SharedConstants;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import org.joml.Vector3f;
import rotp.core.api.client.render.EntityMaskCompositeContext;
import rotp.core.config.client.StandAuraLook;
import rotp.core.config.client.StandAuraSettings;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * How the aura answers to a body's movement: bodies moved tick by tick, asked for in frames as the game draws them, and the
 * uniforms their aura's shader gets. No window: what is set is noted, not drawn.
 */
public final class StandAuraMotionSmokeTest {
    /** Sprinting: 5.612 blocks a second. */
    private static final double SPRINT_BLOCKS_PER_TICK = 0.2806;
    private static final float BLOCK_SCALE = 0.4F;
    private static final Vec3 RIGHT = new Vec3(1, 0, 0);

    private static Camera camera;

    private StandAuraMotionSmokeTest() {}

    public static void main(String[] args) throws Exception {
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Minecraft minecraft = allocate(Minecraft.class);
        set(Minecraft.class, null, "instance", minecraft);
        GameRenderer renderer = allocate(GameRenderer.class);
        set(Minecraft.class, minecraft, "gameRenderer", renderer);
        camera = allocate(Camera.class);
        set(GameRenderer.class, renderer, "mainCamera", camera);
        look(0);

        atRestAndSwitchedOffNothingDiffers();
        everyFrameRateGivesTheSameCurve();
        eachSpeedHasItsShare();
        itAnswersSoonerThanItSettles();
        aTeleportANewBodyAndAPause();
        itStaysWithinItsBounds();
        aStandGoesWithItsUserAndNotWithTheirLook();
        stepsAndTheOwnEyes();
        System.out.println("StandAuraMotionSmokeTest passed");
    }

    private static void atRestAndSwitchedOffNothingDiffers() throws Exception {
        for (StandAuraLook look : StandAuraLook.values()) {
            StandAuraSettings settings = new StandAuraSettings();
            settings.choose(look);
            Entity body = body();
            Map<String, List<Float>> still = uniforms(StandAuraDrawing.of(settings, false), body, 0.3F);
            check(still.get("uTrail").equals(List.of(0.0F, 0.0F)) && still.get("uEdgeAlphaBase").equals(List.of(settings.edgeAlphaBase))
                            && still.get("uEdgeAlphaFlow").equals(List.of(settings.edgeAlphaFlow)),
                    look + " at rest is not drawn with its own numbers");
            for (int tick = 0; tick < 5; tick++) {
                still = uniforms(StandAuraDrawing.of(settings, false), body, 0.3F);
                same(look + " of a body that stands", still, uniforms(drawing(settings, body), body, 0.3F));
                body.tickCount++;
            }
            for (int tick = 0; tick < 20; tick++) {
                step(body, RIGHT.scale(SPRINT_BLOCKS_PER_TICK));
                drawing(settings, body);
            }
            still = uniforms(StandAuraDrawing.of(settings, false), body, 0.3F);
            Map<String, List<Float>> moving = uniforms(drawing(settings, body), body, 0.3F);
            check(moving.get("uTrail").get(0) < -0.1F && moving.get("uTime").get(0) > still.get("uTime").get(0)
                            && moving.get("uEdgeAlphaBase").get(0) >= still.get("uEdgeAlphaBase").get(0),
                    look + " does not answer to a sprint: " + moving);
            settings.reactToMovement = false;
            same(look + " switched off", still, uniforms(drawing(settings, body), body, 0.3F));
            settings.reactToMovement = true;
            same("an add-on's scene, moving", uniforms(StandAuraDrawing.of(settings, true), body, 0.3F),
                    uniforms(StandAuraDrawing.of(settings, true, body), body, 0.3F));
            for (int tick = 0; tick < 45; tick++) {
                body.tickCount++;
                drawing(settings, body);
            }
            still = uniforms(StandAuraDrawing.of(settings, false), body, 0.3F);
            Map<String, List<Float>> settled = uniforms(drawing(settings, body), body, 0.3F);
            // the patterns stay ahead by what they have flowed: only their moment is another
            still.remove("uTime");
            settled.remove("uTime");
            same(look + " settled after a sprint", still, settled);
        }
    }

    /** Two seconds in 300ths: a tick has 15, a frame 10 at 30 frames a second, 5 at 60, 1 at 300. */
    private static void everyFrameRateGivesTheSameCurve() throws Exception {
        List<List<Float>> slowest = curve(10);
        check(slowest.equals(every(2, curve(5))) && slowest.equals(every(10, curve(1))), "the frame rate changes the curve");
        check(slowest.stream().anyMatch(values -> values.get(0) < -0.15F), "the curve compared is a flat one");
    }

    private static List<List<Float>> curve(int partsPerFrame) throws Exception {
        StandAuraSettings settings = new StandAuraSettings();
        Entity body = body();
        List<List<Float>> values = new ArrayList<>();
        for (int part = 0; part <= 600; part += partsPerFrame) {
            while (body.tickCount - 100 < part / 15) {
                step(body, body.tickCount - 100 < 20 ? RIGHT.scale(SPRINT_BLOCKS_PER_TICK) : Vec3.ZERO);
            }
            float partialTick = part % 15 / 15.0F;
            StandAuraDrawing drawing = drawing(settings, body);
            float[] trail = trail(drawing, partialTick);
            values.add(List.of(trail[0], trail[1], drawing.motion().edge(partialTick), drawing.seconds(body.tickCount, partialTick)));
        }
        return values;
    }

    private static <T> List<T> every(int step, List<T> values) {
        List<T> kept = new ArrayList<>();
        for (int i = 0; i < values.size(); i += step) {
            kept.add(values.get(i));
        }
        return kept;
    }

    private static void eachSpeedHasItsShare() throws Exception {
        float walk = lengthAt(0.2159);
        float sprint = lengthAt(SPRINT_BLOCKS_PER_TICK);
        check(walk > 0.21F && walk < 0.235F, "walking trails by " + walk);
        check(sprint > 0.36F && sprint < 0.38F, "sprinting trails by " + sprint);
        check(Math.abs(lengthAt(0.3929) - 0.42F) < 1.0E-5F && Math.abs(lengthAt(1.6) - 0.42F) < 1.0E-5F,
                "Speed II trails by " + lengthAt(0.3929) + ", a flight by " + lengthAt(1.6));
        check(lengthAt(0.0648) < 0.03F, "sneaking trails by " + lengthAt(0.0648));
        float before = 0;
        for (int thousandths = 0; thousandths <= 420; thousandths += 5) {
            float length = lengthAt(thousandths / 1000.0);
            check(length >= before - 1.0E-6F && length - before < 0.015F,
                    "at " + thousandths / 1000.0 + " blocks a tick it goes from " + before + " to " + length);
            before = length;
        }
    }

    /** How much longer the band is behind a body that has long gone at this speed. */
    private static float lengthAt(double blocksPerTick) throws Exception {
        StandAuraSettings settings = new StandAuraSettings();
        Entity body = body();
        drawing(settings, body);
        for (int tick = 0; tick < 60; tick++) {
            step(body, RIGHT.scale(blocksPerTick));
            drawing(settings, body);
        }
        return -trail(drawing(settings, body), 1.0F)[0];
    }

    private static void itAnswersSoonerThanItSettles() throws Exception {
        StandAuraSettings settings = new StandAuraSettings();
        Entity body = body();
        drawing(settings, body);
        float[] rising = new float[40];
        float[] settling = new float[40];
        for (float[] part : new float[][] {rising, settling}) {
            for (int tick = 0; tick < part.length; tick++) {
                step(body, part == rising ? RIGHT.scale(SPRINT_BLOCKS_PER_TICK) : Vec3.ZERO);
                part[tick] = -trail(drawing(settings, body), 1.0F)[0];
            }
        }
        float whole = rising[39];
        int up = 0;
        while (rising[up] < whole / 2) {
            up++;
        }
        int down = 0;
        while (settling[down] > whole / 2) {
            down++;
        }
        check(up >= 2 && up < down && down <= 10, "half of it is there after " + up + " ticks and gone after " + down);
        for (int tick = 1; tick < settling.length; tick++) {
            check(rising[tick] >= rising[tick - 1] && settling[tick] <= settling[tick - 1], "the trail swings");
        }
        check(settling[39] == 0.0F, "two seconds after a sprint it still trails by " + settling[39]);
    }

    private static void aTeleportANewBodyAndAPause() throws Exception {
        StandAuraSettings settings = new StandAuraSettings();
        Entity body = body();
        sprint(settings, body, 20);
        float[] running = trail(drawing(settings, body), 0.7F);
        float[] paused = trail(drawing(settings, body), 0.7F);
        check(running[0] < -0.1F && running[0] == paused[0] && running[1] == paused[1], "a body whose time stands moves its aura");

        float before = drawing(settings, body).seconds(body.tickCount, 1.0F);
        step(body, new Vec3(40, 3, -25));
        StandAuraDrawing after = drawing(settings, body);
        resting("a teleport", after);
        float flowed = after.seconds(body.tickCount, 0.0F) - before;
        check(Math.abs(flowed) < 1.0E-4F, "the pattern jumps by " + flowed + " seconds at a teleport");

        sprint(settings, body, 20);
        Entity reborn = body();
        reborn.setId(body.getId());
        set(Entity.class, reborn, "position", body.position().add(2, 0, 0));
        reborn.tickCount = body.tickCount + 1;
        resting("another body with the same id", drawing(settings, reborn));

        sprint(settings, body, 20);
        body.tickCount += 30;
        set(Entity.class, body, "position", body.position().add(9, 0, 0));
        resting("a body not seen for a second and a half", drawing(settings, body));

        sprint(settings, body, 20);
        body.tickCount = 3;
        resting("a body whose ticks went back", drawing(settings, body));
        sprint(settings, body, 20);
        StandAuraMotion.clear();
        resting("a body after the world was left", drawing(settings, body));
    }

    private static void resting(String what, StandAuraDrawing drawing) {
        for (float partialTick : new float[] {0.0F, 0.5F, 1.0F}) {
            float[] trail = trail(drawing, partialTick);
            check(trail[0] == 0.0F && trail[1] == 0.0F && drawing.motion().edge(partialTick) == 1.0F,
                    what + " does not begin from rest");
        }
    }

    private static void itStaysWithinItsBounds() throws Exception {
        StandAuraSettings settings = new StandAuraSettings();
        for (Vec3 way : new Vec3[] {new Vec3(0.13, 0, 0.1), new Vec3(0.39, 0, 0), new Vec3(1.2, -1.1, 0.6), new Vec3(0, -3.92, 0),
                new Vec3(2.9, 0, 2.9)}) {
            Entity body = body();
            drawing(settings, body);
            for (int tick = 0; tick < 40; tick++) {
                step(body, tick < 25 ? way : way.scale(-0.5));
                look(tick * 37);
                StandAuraDrawing drawing = drawing(settings, body);
                for (float partialTick : new float[] {0.0F, 0.4F, 1.0F}) {
                    float[] trail = trail(drawing, partialTick);
                    double length = Math.hypot(trail[0], trail[1]);
                    float longest = drawing.motion().longest(BLOCK_SCALE);
                    check(length <= StandAuraMotion.STRENGTH + 1.0E-6 && 1 + length <= longest + 1.0E-6
                                    && longest <= 1 + StandAuraMotion.STRENGTH + 1.0E-6F
                                    && drawing.motion().edge(partialTick) <= 1 + StandAuraMotion.EDGE_GAIN + 1.0E-6F,
                            way + " trails by " + length + ", with room for " + longest);
                    float still = StandAuraMaskCompositor.bandReach(StandAuraDrawing.of(settings, false), 2.6F, BLOCK_SCALE)
                            - StandAuraMaskCompositor.OUTLINE_LEAD;
                    float reach = StandAuraMaskCompositor.bandReach(drawing, 2.6F, BLOCK_SCALE) - StandAuraMaskCompositor.OUTLINE_LEAD;
                    check(reach >= Math.min(still * (1 + length), StandAuraMaskCompositor.WIDEST) - 1.0E-6,
                            way + " is cut off: the band goes " + still * (1 + length) + " far, the mask " + reach);
                }
                float[] far = drawing.motion().trail(1.0F, camera.getLeftVector(), camera.getUpVector(), 0.02F);
                check(far[0] == 0.0F && far[1] == 0.0F && drawing.motion().longest(0.02F) == 1.0F, "a far and small body trails");
            }
            look(0);
        }
        Entity body = body();
        drawing(settings, body);
        for (int tick = 0; tick < 25; tick++) {
            step(body, new Vec3(0, 0, -SPRINT_BLOCKS_PER_TICK));
            drawing(settings, body);
        }
        StandAuraDrawing away = drawing(settings, body);
        float[] trail = trail(away, 1.0F);
        check(Math.hypot(trail[0], trail[1]) < 1.0E-6 && away.motion().edge(1.0F) > 1.1F,
                "straight away from the camera the band trails, or the edge does not answer");
    }

    private static void aStandGoesWithItsUserAndNotWithTheirLook() throws Exception {
        StandAuraSettings settings = new StandAuraSettings();
        LivingEntity user = body();
        FixtureStand stand = allocate(FixtureStand.class);
        stand.user = user;
        stand.tickCount = 100;
        for (int tick = 0; tick < 40; tick++) {
            user.setYRot(tick * 25);
            besideItsUser(stand);
            float speed = drawing(settings, stand).motion().speed(1.0F);
            check(speed < 1.0E-3F, "a Stand trails by its user's turning on the spot: " + speed);
        }
        Entity alone = body();
        drawing(settings, alone);
        for (int tick = 0; tick < 25; tick++) {
            Vec3 way = RIGHT.scale(SPRINT_BLOCKS_PER_TICK);
            step(user, way);
            step(alone, way);
            besideItsUser(stand);
            float stands = trail(drawing(settings, stand), 1.0F)[0];
            float own = trail(drawing(settings, alone), 1.0F)[0];
            check(Math.abs(stands - own) < 1.0E-4F, "a Stand does not trail as its user: " + stands + ", not " + own);
        }
        stand.user = null;
        for (int tick = 0; tick < 45; tick++) {
            stand.tickCount++;
            drawing(settings, stand);
        }
        resting("a Stand that stays behind", drawing(settings, stand));
        step(stand, new Vec3(0, 0.6, 0));
        check(trail(drawing(settings, stand), 1.0F)[1] < 0.0F, "a Stand steered by itself does not trail");

        FixtureStand called = allocate(FixtureStand.class);
        for (int tick = 0; tick < 8; tick++) {
            step(called, new Vec3(0.2, 0, 0));
            resting("a Stand that is being called", drawing(settings, called));
        }
    }

    /** Behind their right, turned as they look. */
    private static void besideItsUser(FixtureStand stand) throws Exception {
        Vec3 offset = new Vec3(-0.75, 0.2, -0.75).yRot((float) Math.toRadians(-stand.user.getYRot()));
        set(Entity.class, stand, "position", stand.user.position().add(offset));
        stand.tickCount++;
    }

    private static void stepsAndTheOwnEyes() throws Exception {
        StandAuraSettings settings = new StandAuraSettings();
        Entity body = body();
        drawing(settings, body);
        set(Entity.class, body, "onGround", true);
        step(body, new Vec3(0, 0.6, 0));
        resting("a step up", drawing(settings, body));
        set(Entity.class, body, "onGround", false);
        step(body, new Vec3(0, 0.42, 0));
        check(trail(drawing(settings, body), 1.0F)[1] < 0.0F, "a jump does not trail downward");

        sprint(settings, body, 20);
        set(Camera.class, camera, "entity", body);
        resting("the body one looks out of", drawing(settings, body));
        set(Camera.class, camera, "detached", true);
        check(trail(drawing(settings, body), 1.0F)[0] < -0.1F, "one's own body seen from outside does not trail");
        set(Camera.class, camera, "detached", false);
        set(Camera.class, camera, "entity", null);
    }

    private static void sprint(StandAuraSettings settings, Entity body, int ticks) throws Exception {
        drawing(settings, body);
        for (int tick = 0; tick < ticks; tick++) {
            step(body, RIGHT.scale(SPRINT_BLOCKS_PER_TICK));
            drawing(settings, body);
        }
    }

    /** One tick of the body, by this way. */
    private static void step(Entity body, Vec3 way) throws Exception {
        set(Entity.class, body, "position", body.position().add(way));
        body.tickCount++;
    }

    /** As the compositor asks for it, once a body and frame. */
    private static StandAuraDrawing drawing(StandAuraSettings settings, Entity body) {
        return StandAuraDrawing.of(settings, false, body);
    }

    private static float[] trail(StandAuraDrawing drawing, float partialTick) {
        return drawing.motion().trail(partialTick, camera.getLeftVector(), camera.getUpVector(), BLOCK_SCALE);
    }

    /** Turns the camera; at 0 it looks along -z, +x to its right. */
    private static void look(double degrees) throws Exception {
        float turn = (float) Math.toRadians(degrees);
        float tilt = (float) Math.toRadians(degrees / 5 % 60);
        set(Camera.class, camera, "left", new Vector3f(-1, 0, 0).rotateX(tilt).rotateY(turn));
        set(Camera.class, camera, "up", new Vector3f(0, 1, 0).rotateX(tilt).rotateY(turn));
    }

    private static LivingEntity body() throws Exception {
        LivingEntity body = allocate(ArmorStand.class);
        set(Entity.class, body, "position", Vec3.ZERO);
        body.tickCount = 100;
        return body;
    }

    private static Map<String, List<Float>> uniforms(StandAuraDrawing drawing, Entity body, float partialTick) throws Exception {
        EntityMaskCompositeContext context = allocate(EntityMaskCompositeContext.class);
        set(EntityMaskCompositeContext.class, context, "entities", List.of(body));
        set(EntityMaskCompositeContext.class, context, "partialTick", partialTick);
        set(EntityMaskCompositeContext.class, context, "auraThicknessScale", 1.3F);
        set(EntityMaskCompositeContext.class, context, "blockScale", BLOCK_SCALE);
        NotedShader shader = allocate(NotedShader.class);
        shader.values = new TreeMap<>();
        StandAuraShaders.applyCompositeUniforms(shader, context, drawing, 0x8C6BE0, 0.75F,
                StandAuraMaskCompositor.bandReach(drawing, 1.3F, BLOCK_SCALE), StandAuraMaskCompositor.trail(context, drawing));
        return shader.values;
    }

    private static void same(String what, Map<String, List<Float>> expected, Map<String, List<Float>> got) {
        check(expected.size() > 25 && expected.equals(got), what + " differs: " + got + ", not " + expected);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Field instance = unsafe.getDeclaredField("theUnsafe");
        instance.setAccessible(true);
        T made = type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(instance.get(null), type));
        if (made instanceof Entity entity) {
            set(Entity.class, entity, "position", Vec3.ZERO);
        }
        return made;
    }

    private static void set(Class<?> type, Object target, String name, Object value) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    /** Never constructed, only allocated, as the Stand below. */
    private static final class NotedShader extends ShaderInstance {
        private Map<String, List<Float>> values;

        private NotedShader() throws IOException {
            super(ResourceProvider.EMPTY, "", DefaultVertexFormat.POSITION);
        }

        @Override
        public AbstractUniform safeGetUniform(String name) {
            return new AbstractUniform() {
                @Override
                public void set(float x) {
                    values.put(name, List.of(x));
                }

                @Override
                public void set(float x, float y) {
                    values.put(name, List.of(x, y));
                }

                @Override
                public void set(float x, float y, float z) {
                    values.put(name, List.of(x, y, z));
                }
            };
        }
    }

    private static final class FixtureStand extends StandEntity {
        private LivingEntity user;

        private FixtureStand() {
            super(null, null);
        }

        @Override
        public LivingEntity getUser() {
            return user;
        }

        @Override
        public boolean isFollowingUser() {
            return user != null;
        }
    }
}
