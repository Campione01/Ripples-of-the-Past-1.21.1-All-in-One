package rotp.addons.twoh.client.canonfx.blink;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * A Stand that held an enchanted item crashed the blink's afterimage at the item's first vertex. The afterimage is drawn
 * into one batch with a single shared buffer, which ends the builder of the render type asked for before whenever another
 * is asked for, and an enchanted item asks for its glint beside its own type and writes every vertex into both. {@link
 * GhostRoute} keeps the glint's draws out of the batch. The probe is that batch (as 1.21.1's BufferSource behaves with no
 * fixed buffers) with the two consumers an enchanted item holds at once, driven through the route; GhostBuffers puts the
 * real render types and formats into the route (TwohSourceContract holds it to that). The picture is the REVERIFY row.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GhostRouteGameTests {
    private enum Format { ENTITY, OUTLINE, GLINT }

    /** A render type as the batch and the route see it. */
    private record Type(String name, Format format) {}

    private static final Type BODY = new Type("the Stand's body", Format.ENTITY);
    private static final Type SWORD = new Type("the sword", Format.ENTITY);
    private static final Type OUTLINE = new Type("an outline", Format.OUTLINE);
    private static final Type GLINT = new Type("the entity glint", Format.GLINT);
    private static final Type ARMOR_GLINT = new Type("an armor glint", Format.GLINT);
    private static final Type MOD_GLINT = new Type("a mod's imbued glint", Format.GLINT);

    private GhostRouteGameTests() {}

    @GameTest(template = "empty", batch = "twoh_ghost_route")
    public static void aGlintAskedForBesideTheItemsTypeTakesItsVerticesAndOnlyTheItemIsDrawn(GameTestHelper helper) {
        OneBuffer batch = new OneBuffer();
        GhostRoute<Type, Format, Sink> route = route(batch);
        Sink glint = route.get(GLINT);
        Sink sword = route.get(SWORD);
        String failure = writeBoth(glint, sword, 4);
        helper.assertTrue(failure == null, "the glint was ended under the sword's own consumer: " + failure);
        batch.endBatch();
        helper.assertTrue(batch.drawn.equals(Map.of(SWORD.name(), 4)), "the batch must draw the sword's 4 vertices and nothing "
                + "else, drew " + batch.drawn);
        helper.assertTrue(batch.asked.equals(List.of(SWORD.name())), "the batch was asked for " + batch.asked
                + "; it is asked for the sword alone, never for the glint");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_ghost_route")
    public static void aConsumerHeldWhenTheGlintIsAskedForStaysOpen(GameTestHelper helper) {
        OneBuffer batch = new OneBuffer();
        GhostRoute<Type, Format, Sink> route = route(batch);
        Sink sword = route.get(SWORD);
        sword.vertex();
        Sink glint = route.get(GLINT);
        String failure = writeBoth(sword, glint, 3);
        helper.assertTrue(failure == null, "the sword's consumer was ended under it by asking for the glint: " + failure);
        batch.endBatch();
        helper.assertTrue(batch.drawn.equals(Map.of(SWORD.name(), 4)), "the batch must draw the sword's 4 vertices and nothing "
                + "else, drew " + batch.drawn);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_ghost_route")
    public static void everythingButAGlintReachesTheBatchAsAskedAndAGlintOfAnyKindDoesNot(GameTestHelper helper) {
        OneBuffer batch = new OneBuffer();
        GhostRoute<Type, Format, Sink> route = route(batch);
        for (Type type : List.of(BODY, GLINT, SWORD, ARMOR_GLINT, OUTLINE, MOD_GLINT)) {
            route.get(type).vertex();
        }
        batch.endBatch();
        helper.assertTrue(batch.asked.equals(List.of(BODY.name(), SWORD.name(), OUTLINE.name())), "the batch must be asked "
                + "for the body, the sword and the outline in that order and for no glint, was asked for " + batch.asked);
        Map<String, Integer> expected = new LinkedHashMap<>();
        for (Type type : List.of(BODY, SWORD, OUTLINE)) {
            expected.put(type.name(), 1);
        }
        helper.assertTrue(batch.drawn.equals(expected), "the batch must draw one vertex of each of the three, drew " + batch.drawn);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_ghost_route")
    public static void theProbeFailsWhenTheGlintIsNotKeptOut(GameTestHelper helper) {
        OneBuffer batch = new OneBuffer();
        GhostRoute<Type, Format, Sink> keepsAll = new GhostRoute<>(Type::format, null, batch::get, Nothing::new);
        Sink glint = keepsAll.get(GLINT);
        Sink sword = keepsAll.get(SWORD);
        helper.assertTrue(writeBoth(glint, sword, 1) != null, "a glint held beside its item's own type must fail on the batch "
                + "of one buffer, or the probes above prove nothing");
        helper.succeed();
    }

    private static GhostRoute<Type, Format, Sink> route(OneBuffer batch) {
        return new GhostRoute<>(Type::format, Format.GLINT, batch::get, Nothing::new);
    }

    /** What an enchanted item's doubled consumer does per vertex: the same vertex into both, the first consumer first. */
    private static String writeBoth(Sink first, Sink second, int vertices) {
        try {
            for (int i = 0; i < vertices; i++) {
                first.vertex();
                second.vertex();
            }
            return null;
        } catch (IllegalStateException ended) {
            return ended.getMessage();
        }
    }

    private interface Sink {
        void vertex();
    }

    /** A builder of the batch: it takes vertices until the batch ends it, and refuses them after. */
    private static final class Builder implements Sink {
        private boolean building = true;
        private int vertices;

        @Override
        public void vertex() {
            if (!building) {
                throw new IllegalStateException("Not building!");
            }
            vertices++;
        }
    }

    private static final class Nothing implements Sink {
        @Override
        public void vertex() {}
    }

    /** 1.21.1's BufferSource with no fixed buffers: one open builder on the shared buffer, and a new type ends the open one. */
    private static final class OneBuffer {
        private final Map<Type, Builder> started = new HashMap<>();
        private Type open;
        private final List<String> asked = new ArrayList<>();
        private final Map<String, Integer> drawn = new LinkedHashMap<>();

        Sink get(Type type) {
            asked.add(type.name());
            Builder builder = started.get(type);
            if (builder != null) {
                return builder;
            }
            if (open != null) {
                end(open);
            }
            builder = new Builder();
            started.put(type, builder);
            open = type;
            return builder;
        }

        void endBatch() {
            if (open != null) {
                end(open);
            }
        }

        private void end(Type type) {
            Builder builder = started.remove(type);
            if (builder != null) {
                builder.building = false;
                if (builder.vertices > 0) {
                    drawn.merge(type.name(), builder.vertices, Integer::sum);
                }
            }
            if (type.equals(open)) {
                open = null;
            }
        }
    }
}
