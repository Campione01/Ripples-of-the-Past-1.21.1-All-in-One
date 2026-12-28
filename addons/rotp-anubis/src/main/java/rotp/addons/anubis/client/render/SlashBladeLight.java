package rotp.addons.anubis.client.render;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.api.HandTime;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.client.fx.FxTime;
import rotp.addons.anubis.client.fx.LookSettings;
import rotp.addons.anubis.client.fx.Mood;
import rotp.addons.anubis.client.fx.Moods;
import rotp.addons.anubis.client.fx.Strokes;
import rotp.addons.anubis.host.Hosts;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The cold light on a blade of SlashBlade, and the second blade behind it. Those draw themselves, out of a model of their own; the mod
 * tells everybody just before it draws a part, and then a strip of ours is laid along the edge of one its holder has out, and any that is
 * out is noted for {@link BladeShade}. Nothing of theirs is changed, and the mod need not be there.
 */
final class SlashBladeLight {
    private static final String MOD_ID = "slashblade";
    private static final String PACKAGE = "mods.flammpfeil.slashblade.";
    private static final Set<String> BLADES = Set.of("blade", "blade_damaged");
    private static final String SCABBARD = "sheath";
    /** Of the length of the blade. */
    private static final float CELL_SHARE = 0.016F;
    private static final int EDGE_SLICES = 40;
    /** The strip shows from both sides, a trace before the steel. */
    private static final float THICKER_SHARE = 0.15F;
    private static final float LEAST_SHARE = 0.5F;
    /** To find the blade itself in a part that has guard and grip as well. */
    private static final int SECTIONS = 160;
    private static final float STEEL_FROM_SHARE = 0.1F;
    private static final float STEEL_TO_SHARE = 0.5F;
    private static final float HILT_FROM_SHARE = 0.25F;
    private static final float HILT_WIDER = 1.4F;
    private static final float HILT_THICKER = 1.3F;
    /** A blade that lies so in its scabbard is on its way in or out; one that only passes by lies more aslant or farther aside. */
    private static final float MOST_ASLANT_RADIANS = 20 * Mth.DEG_TO_RAD;
    private static final float MOST_ASIDE_SHARE = 0.12F;
    /** The glass melts away over a little of the blade, and has to be gone at the mouth of the scabbard. */
    private static final float GONE_WITHIN_SHARE = 0.035F;
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * The cutting edge of one model, in its own space.
     *
     * @param places from the guard to the point, at equal distances
     * @param halfThick for each place, how far to either side of it the strip lies: on the steel, and a trace before it
     */
    private record Edge(List<Vector3f> places, float cell, List<Float> halfThick) {}

    /**
     * Who is drawn now with what they have.
     *
     * @param body null when nobody has it
     * @param bare whether the blade that is drawn is out for certain, whatever its mod says of combos
     * @param ageTicks of one that nobody has
     */
    private record Drawer(@Nullable LivingEntity body, boolean firstPerson, boolean bare, float ageTicks) {
        Drawer(LivingEntity body, boolean firstPerson) {
            this(body, firstPerson, false, 0);
        }

        boolean isHolder(ItemStack blade) {
            return body != null && body.getMainHandItem() == blade;
        }

        /** What a Stand has in hand is a copy of a bare blade. */
        boolean isStandWith(ItemStack blade) {
            return body instanceof StandEntity && SwordStacks.isDisplay(blade) && (isHolder(blade) || body.getOffhandItem() == blade);
        }
    }

    private record Painted(String part, ResourceLocation picture) {}

    /** @param root on the middle line, where the steel comes out of the hilt; in the scabbard that is at its mouth @param point its other end */
    private record Blade(SolidSword solid, Vector3f root, Vector3f point) {
        /**
         * How much of it is out, from the root, 0 to 1. Both parts lie in one place of the model when the blade is in.
         *
         * @param toScabbard from the space of the model as the blade is drawn to that as the scabbard is
         */
        float outOfScabbard(Matrix4f toScabbard) {
            Vector3f rootThere = toScabbard.transformPosition(new Vector3f(root));
            Vector3f pointThere = toScabbard.transformPosition(new Vector3f(point));
            Vector3f lies = new Vector3f(point).sub(root);
            // Where the middle line of a blade that is in would be, as deep as the point is now.
            float deep = Mth.clamp((pointThere.x - root.x) / lies.x, 0, 1);
            Vector3f aside = new Vector3f(root).lerp(point, deep).sub(pointThere);
            if (pointThere.x >= root.x || new Vector3f(pointThere).sub(rootThere).angle(lies) > MOST_ASLANT_RADIANS
                    || Mth.length(aside.y, aside.z) > MOST_ASIDE_SHARE * lies.length()) {
                return 1;
            }
            return rootThere.x <= root.x ? 0 : (rootThere.x - root.x) / (rootThere.x - pointThere.x);
        }
    }

    private record Noted(ItemStack stack, Blade blade, BladeShade.Seen seen) {}

    /** By that mod's own model: it reads them anew with every reload. */
    private static final Map<Object, Map<String, Optional<Edge>>> EDGES = new IdentityHashMap<>();
    private static final Map<Object, Map<Painted, Optional<Blade>>> STEEL = new IdentityHashMap<>();
    /** Whose hands are drawn now. */
    @Nullable
    private static Drawer drawer;
    /** The last one with a second blade; its scabbard is drawn after it. */
    @Nullable
    private static Noted noted;

    private final Class<? extends Event> partIsDrawn;
    private final MethodHandle stack;
    private final MethodHandle target;
    private final MethodHandle model;
    private final MethodHandle picture;
    private final MethodHandle pose;
    private final MethodHandle buffers;
    private final MethodHandle light;
    private final MethodHandle groups;
    private final MethodHandle groupName;
    private final MethodHandle faces;
    private final MethodHandle corners;
    private final MethodHandle x;
    private final MethodHandle y;
    private final MethodHandle z;
    private final MethodHandle places;
    private final MethodHandle u;
    private final MethodHandle v;
    /** It has answered in a way we do not know: its blades stay as they are from then on. */
    private boolean silent;

    private SlashBladeLight() throws ReflectiveOperationException {
        ClassLoader loader = SlashBladeLight.class.getClassLoader();
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        partIsDrawn = Class.forName(PACKAGE + "event.client.RenderOverrideEvent", false, loader).asSubclass(Event.class);
        stack = lookup.unreflect(partIsDrawn.getMethod("getStack"));
        target = lookup.unreflect(partIsDrawn.getMethod("getOriginalTarget"));
        model = lookup.unreflect(partIsDrawn.getMethod("getModel"));
        picture = lookup.unreflect(partIsDrawn.getMethod("getTexture"));
        pose = lookup.unreflect(partIsDrawn.getMethod("getPoseStack"));
        buffers = lookup.unreflect(partIsDrawn.getMethod("getBuffer"));
        light = lookup.unreflect(partIsDrawn.getMethod("getPackedLightIn"));
        String shapes = PACKAGE + "client.renderer.model.obj.";
        groups = getter(lookup, Class.forName(shapes + "WavefrontObject", false, loader).getField("groupObjects"));
        Class<?> group = Class.forName(shapes + "GroupObject", false, loader);
        groupName = getter(lookup, group.getField("name"));
        faces = getter(lookup, group.getField("faces"));
        Class<?> face = Class.forName(shapes + "Face", false, loader);
        corners = getter(lookup, face.getField("vertices"));
        places = getter(lookup, face.getField("textureCoordinates"));
        Class<?> place = Class.forName(shapes + "TextureCoordinate", false, loader);
        u = getter(lookup, place.getField("u"));
        v = getter(lookup, place.getField("v"));
        Class<?> corner = Class.forName(shapes + "Vertex", false, loader);
        x = getter(lookup, corner.getField("x"));
        y = getter(lookup, corner.getField("y"));
        z = getter(lookup, corner.getField("z"));
    }

    private static MethodHandle getter(MethodHandles.Lookup lookup, Field field) throws IllegalAccessException {
        return lookup.unreflectGetter(field);
    }

    /** While the mod is built. If SlashBlade has another shape than we know, the log says so and its blades have nothing of ours. */
    static void registerIfThere() {
        if (!ModList.get().isLoaded(MOD_ID)) {
            return;
        }
        try {
            SlashBladeLight known = new SlashBladeLight();
            listen(known.partIsDrawn, known::onPart);
        } catch (ReflectiveOperationException | LinkageError unknown) {
            LOGGER.warn("This SlashBlade is not the one Anubis knows; no light will run along its blades and none has a second one", unknown);
            return;
        }
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (RenderLivingEvent.Pre<?, ?> event) -> drawer = new Drawer(event.getEntity(), false));
        NeoForge.EVENT_BUS.addListener((RenderLivingEvent.Post<?, ?> event) -> {
            drawer = null;
            noted = null;
        });
    }

    static void forgetAll() {
        EDGES.clear();
        STEEL.clear();
        noted = null;
    }

    private static <E extends Event> void listen(Class<E> event, Consumer<Event> listener) {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, event, listener::accept);
    }

    /** Runs whatever draws something that this body holds. */
    static void during(LivingEntity body, boolean firstPerson, Runnable draws) {
        during(new Drawer(body, firstPerson), draws);
    }

    /**
     * Runs whatever draws a blade that is out for certain.
     *
     * @param body whoever has it, or null when nobody does
     * @param ageTicks how long it has been there, when nobody has it
     */
    static void duringBare(@Nullable LivingEntity body, float ageTicks, Runnable draws) {
        during(new Drawer(body, false, true, ageTicks), draws);
    }

    private static void during(Drawer now, Runnable draws) {
        Drawer before = drawer;
        Noted notedBefore = noted;
        drawer = now;
        try {
            draws.run();
        } finally {
            drawer = before;
            // A bare blade has no scabbard to come after it.
            noted = notedBefore;
        }
    }

    private void onPart(Event event) {
        Drawer whose = drawer;
        if (silent || whose == null) {
            return;
        }
        try {
            ItemStack blade = (ItemStack) stack.invoke(event);
            String part = (String) target.invoke(event);
            if (SCABBARD.equals(part) && noted != null && noted.stack == blade) {
                hideInScabbard(noted, ((PoseStack) pose.invoke(event)).last());
                noted = null;
            }
            if (!BLADES.contains(part) || !OurModels.livesIn(blade)) {
                return;
            }
            noted = null;
            // What hangs at their belt or lies in another slot is drawn as well: only the very stack in the main hand is out.
            boolean theyHaveItOut = whose.isHolder(blade) && Dwelling.of(blade) != null && isOut(whose.body, blade);
            PoseStack.Pose here = ((PoseStack) pose.invoke(event)).last();
            int lightHere = (int) light.invoke(event);
            MultiBufferSource into = (MultiBufferSource) buffers.invoke(event);
            if (theyHaveItOut || whose.bare || whose.isStandWith(blade)) {
                Blade steel = steel(model.invoke(event), part, (ResourceLocation) picture.invoke(event));
                BladeShade.Seen seen = steel == null ? null : noteShade(whose, steel.solid, here, into, lightHere);
                noted = seen == null ? null : new Noted(blade, steel, seen);
                if (steel != null && whose.body != null) {
                    BladeCoats.draw(whose.body, steel.solid, 1, here, into, lightHere, whose.firstPerson);
                }
            }
            if (!theyHaveItOut) {
                return;
            }
            float partialTick = FxTime.partialOf(whose.body);
            Mood mood = Moods.of(whose.body);
            float run = SwordPaint.run(mood, false, null, Strokes.since(whose.body, InteractionHand.MAIN_HAND, partialTick), partialTick);
            if (run < 0 || run > 1) {
                return;
            }
            Edge edge = edge(model.invoke(event), part);
            if (edge != null) {
                draw(edge, run, here, into, lightHere);
            }
        } catch (VirtualMachineError fatal) {
            throw fatal;
        } catch (Throwable unknown) {
            silent = true;
            LOGGER.error("SlashBlade draws its blades in a way Anubis does not know; they have no light and no second blade from now on", unknown);
        }
    }

    /** It always stands over the back: these are swung about before one's own eyes as well, and there it trails behind the stroke. */
    @Nullable
    private static BladeShade.Seen noteShade(Drawer whose, SolidSword solid, PoseStack.Pose pose, MultiBufferSource buffers, int light) {
        if (whose.body == null) {
            return BladeShade.noteAlone(solid, whose.ageTicks, pose, light);
        }
        float partialTick = FxTime.partialOf(whose.body);
        Mood mood = Moods.of(whose.body);
        return BladeShade.note(solid, whose.firstPerson, false, mood.shadeOut(partialTick), 1, mood.ticks(partialTick), pose, buffers, light);
    }

    /** A combo runs on while the blade slides in, and for some it is in all the time: no glass beside the scabbard. */
    private static void hideInScabbard(Noted noted, PoseStack.Pose scabbard) {
        float out = noted.blade.outOfScabbard(BladeShade.toView(scabbard).invert().mul(noted.seen.toView()));
        if (out < 1) {
            BladeShade.endAt(noted.seen, out - GONE_WITHIN_SHARE);
        }
    }

    private static boolean isOut(LivingEntity body, ItemStack blade) {
        return Hosts.kindOf(blade).isDrawn(body, InteractionHand.MAIN_HAND, blade, new HandTime(0, body.swinging, true));
    }

    private static void draw(Edge edge, float run, PoseStack.Pose pose, MultiBufferSource buffers, int light) {
        VertexConsumer texels = buffers.getBuffer(AnubisRenderTypes.TEXELS);
        List<Integer> tones = LookSettings.spirit().run();
        int cells = edge.places.size() - 1;
        for (int i = 0; i < cells; i++) {
            int step = ColdLight.step((i + 0.5F) / cells, run);
            if (step == ColdLight.NONE || ColdLight.share(step) < LEAST_SHARE) {
                continue;
            }
            Vector3f from = edge.places.get(i);
            Vector3f to = edge.places.get(i + 1);
            Vector3f along = new Vector3f(to).sub(from).normalize();
            Vector3f inward = new Vector3f(0, 0, 1).cross(along).normalize();
            if (inward.y > 0) {
                inward.negate();
            }
            inward.mul(edge.cell);
            int argb = Tones.argb(ColdLight.tone(tones, step), 1);
            int lit = Tones.atLeast(light, ColdLight.light(step));
            for (int side = -1; side <= 1; side += 2) {
                Vector3f fromThere = new Vector3f(from).add(0, 0, side * edge.halfThick.get(i));
                Vector3f toThere = new Vector3f(to).add(0, 0, side * edge.halfThick.get(i + 1));
                Vector3f[] corners = {fromThere, toThere, new Vector3f(toThere).add(inward), new Vector3f(fromThere).add(inward)};
                for (Vector3f corner : corners) {
                    texels.addVertex(pose, corner.x, corner.y, corner.z).setColor(argb).setUv(0.5F, 0.5F)
                            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(lit).setNormal(pose, 0, 0, side);
                }
            }
        }
    }

    // -- Reading the edge off the model --------------------------------------------------------------------------------------------

    @Nullable
    private Edge edge(Object shape, String part) throws Throwable {
        Map<String, Optional<Edge>> known = EDGES.computeIfAbsent(shape, unused -> new HashMap<>());
        Optional<Edge> edge = known.get(part);
        if (edge == null) {
            edge = Optional.ofNullable(read(shape, part));
            known.put(part, edge);
            if (edge.isEmpty()) {
                LOGGER.info("No edge found on the part {} of a blade of SlashBlade; no light runs along it", part);
            }
        }
        return edge.orElse(null);
    }

    /** All their blades lie along x with the point at the lower end and cut toward +y. */
    @Nullable
    private Edge read(Object shape, String part) throws Throwable {
        List<Vector3f[]> lines = new ArrayList<>();
        float least = Float.POSITIVE_INFINITY;
        float most = Float.NEGATIVE_INFINITY;
        float lowest = Float.POSITIVE_INFINITY;
        float highest = Float.NEGATIVE_INFINITY;
        for (Object group : (List<?>) groups.invoke(shape)) {
            if (!part.equalsIgnoreCase((String) groupName.invoke(group))) {
                continue;
            }
            for (Object face : (List<?>) faces.invoke(group)) {
                Object[] around = (Object[]) corners.invoke(face);
                Vector3f before = at(around[around.length - 1]);
                for (Object corner : around) {
                    Vector3f now = at(corner);
                    lines.add(new Vector3f[] {before, now});
                    before = now;
                    least = Math.min(least, now.x);
                    most = Math.max(most, now.x);
                    lowest = Math.min(lowest, now.y);
                    highest = Math.max(highest, now.y);
                }
            }
        }
        float length = most - least;
        if (lines.isEmpty() || length <= 0 || highest - lowest > length) {
            return null;
        }
        float root = root(lines, least, length);
        int cells = Math.max(1, Math.round((root - least) / (CELL_SHARE * length)));
        List<Vector3f> places = new ArrayList<>(cells + 1);
        for (int i = 0; i <= cells; i++) {
            float along = Mth.lerp((float) i / cells, root, least + 1e-3F * length);
            places.add(new Vector3f(along, highestAt(lines, along), 0));
        }
        return new Edge(List.copyOf(places), CELL_SHARE * length, halfThick(lines, places, length));
    }

    /** The guard belongs to the same part and is hardly longer than a cell: a single place that lies on it goes by those beside it. */
    private static List<Float> halfThick(List<Vector3f[]> lines, List<Vector3f> places, float length) {
        float[] steel = new float[places.size()];
        for (int i = 0; i < steel.length; i++) {
            steel[i] = thickestAt(lines, places.get(i).x);
        }
        List<Float> halfThick = new ArrayList<>(steel.length);
        for (int i = 0; i < steel.length; i++) {
            boolean isBetween = i > 0 && i < steel.length - 1;
            float there = isBetween ? Math.min(steel[i], Math.max(steel[i - 1], steel[i + 1])) : steel[i];
            halfThick.add(there * (1 + THICKER_SHARE) + 1e-3F * length);
        }
        return List.copyOf(halfThick);
    }

    /** Where the steel comes out of the guard: seen from the point, the first place that is much wider than the blade. */
    private static float root(List<Vector3f[]> lines, float least, float length) {
        float[] wide = new float[EDGE_SLICES];
        for (int i = 0; i < EDGE_SLICES; i++) {
            float along = least + (i + 0.5F) / EDGE_SLICES * length;
            wide[i] = highestAt(lines, along) + highestAt(mirrored(lines), along);
        }
        float[] outer = Arrays.copyOfRange(wide, EDGE_SLICES / 10, EDGE_SLICES / 2);
        Arrays.sort(outer);
        float blade = outer[outer.length / 2];
        for (int i = EDGE_SLICES / 2; i < EDGE_SLICES; i++) {
            if (wide[i] > 1.4F * blade) {
                return least + (float) i / EDGE_SLICES * length;
            }
        }
        return least + length;
    }

    private static List<Vector3f[]> mirrored(List<Vector3f[]> lines) {
        return lines.stream().map(line -> new Vector3f[] {new Vector3f(line[0].x, -line[0].y, 0), new Vector3f(line[1].x, -line[1].y, 0)}).toList();
    }

    private static float highestAt(List<Vector3f[]> lines, float along) {
        float highest = Float.NEGATIVE_INFINITY;
        for (Vector3f[] line : lines) {
            float from = line[0].x;
            float to = line[1].x;
            if (Math.min(from, to) <= along && along <= Math.max(from, to)) {
                float share = from == to ? 0 : (along - from) / (to - from);
                highest = Math.max(highest, Mth.lerp(share, line[0].y, line[1].y));
            }
        }
        return highest == Float.NEGATIVE_INFINITY ? 0 : highest;
    }

    private static float thickestAt(List<Vector3f[]> lines, float along) {
        float thickest = 0;
        for (Vector3f[] line : lines) {
            float from = line[0].x;
            float to = line[1].x;
            if (Math.min(from, to) <= along && along <= Math.max(from, to)) {
                float share = from == to ? 0 : (along - from) / (to - from);
                thickest = Math.max(thickest, Math.abs(Mth.lerp(share, line[0].z, line[1].z)));
            }
        }
        return thickest;
    }

    // -- Reading the blade itself ------------------------------------------------------------------------------------------------

    @Nullable
    private Blade steel(Object shape, String part, ResourceLocation painted) throws Throwable {
        Map<Painted, Optional<Blade>> known = STEEL.computeIfAbsent(shape, unused -> new HashMap<>());
        Painted key = new Painted(part, painted);
        Optional<Blade> steel = known.get(key);
        if (steel == null) {
            steel = Optional.ofNullable(steel(triangles(shape, part, Skin.read(painted))));
            known.put(key, steel);
            if (steel.isEmpty()) {
                LOGGER.info("Nothing tells the steel from the hilt on the part {} of a blade of SlashBlade, {}; it has no second one", part,
                        painted);
            }
        }
        return steel.orElse(null);
    }

    /** Those with something on them. A picture that cannot be read counts as whole. */
    private List<Vector3f[]> triangles(Object shape, String part, @Nullable Skin skin) throws Throwable {
        List<Vector3f[]> triangles = new ArrayList<>();
        for (Object group : (List<?>) groups.invoke(shape)) {
            if (!part.equalsIgnoreCase((String) groupName.invoke(group))) {
                continue;
            }
            for (Object face : (List<?>) faces.invoke(group)) {
                Object[] around = (Object[]) corners.invoke(face);
                Object[] on = (Object[]) places.invoke(face);
                for (int i = 1; i + 1 < around.length; i++) {
                    if (skin == null || on == null || on.length < around.length || isPainted(skin, on[0], on[i], on[i + 1])) {
                        triangles.add(new Vector3f[] {at(around[0]), at(around[i]), at(around[i + 1])});
                    }
                }
            }
        }
        return triangles;
    }

    private boolean isPainted(Skin skin, Object one, Object other, Object third) throws Throwable {
        return Skin.isSeen(skin.abgr(((float) u.invoke(one) + (float) u.invoke(other) + (float) u.invoke(third)) / 3,
                ((float) v.invoke(one) + (float) v.invoke(other) + (float) v.invoke(third)) / 3));
    }

    @Nullable
    private static Blade steel(List<Vector3f[]> triangles) {
        float least = Float.POSITIVE_INFINITY;
        float most = Float.NEGATIVE_INFINITY;
        for (Vector3f[] triangle : triangles) {
            for (Vector3f corner : triangle) {
                least = Math.min(least, corner.x);
                most = Math.max(most, corner.x);
            }
        }
        float root = most > least ? hiltAt(triangles, least, most - least) : Float.NaN;
        if (Float.isNaN(root)) {
            return null;
        }
        List<SolidSword.Face> faces = new ArrayList<>(triangles.size());
        for (Vector3f[] triangle : triangles) {
            faces.add(new SolidSword.Face(triangle, (triangle[0].x + triangle[1].x + triangle[2].x) / 3 < root));
        }
        SolidSword solid = new SolidSword(faces, new Vector3f(), new Vector3f(-1, 0, 0), new Vector3f(0, 1, 0), new Vector3f(0, 0, -1), -root,
                -least, false);
        return new Blade(solid, middleAt(triangles, root), middleAt(triangles, least + 1e-3F * (most - least)));
    }

    private static Vector3f middleAt(List<Vector3f[]> triangles, float along) {
        float low = Float.POSITIVE_INFINITY;
        float top = Float.NEGATIVE_INFINITY;
        for (Vector3f[] triangle : triangles) {
            for (int k = 0; k < 3; k++) {
                Vector3f from = triangle[k];
                Vector3f to = triangle[(k + 1) % 3];
                if (from.x != to.x && Math.min(from.x, to.x) <= along && along <= Math.max(from.x, to.x)) {
                    float side = Mth.lerp((along - from.x) / (to.x - from.x), from.y, to.y);
                    low = Math.min(low, side);
                    top = Math.max(top, side);
                }
            }
        }
        return new Vector3f(along, low <= top ? (low + top) / 2 : 0, 0);
    }

    /**
     * The last place, seen from the point, at which there is only blade: behind it something is wider or thicker, a collar, a guard or the
     * grip. NaN when nothing is. The light along the edge has a rule of its own, for whole blades with a broad guard.
     */
    private static float hiltAt(List<Vector3f[]> triangles, float least, float length) {
        float[] wide = new float[SECTIONS];
        float[] thick = new float[SECTIONS];
        for (int i = 0; i < SECTIONS; i++) {
            float along = least + (i + 0.5F) / SECTIONS * length;
            float low = Float.POSITIVE_INFINITY;
            float top = Float.NEGATIVE_INFINITY;
            float behind = Float.POSITIVE_INFINITY;
            float before = Float.NEGATIVE_INFINITY;
            for (Vector3f[] triangle : triangles) {
                for (int k = 0; k < 3; k++) {
                    Vector3f from = triangle[k];
                    Vector3f to = triangle[(k + 1) % 3];
                    if (from.x != to.x && Math.min(from.x, to.x) <= along && along <= Math.max(from.x, to.x)) {
                        float share = (along - from.x) / (to.x - from.x);
                        low = Math.min(low, Mth.lerp(share, from.y, to.y));
                        top = Math.max(top, Mth.lerp(share, from.y, to.y));
                        behind = Math.min(behind, Mth.lerp(share, from.z, to.z));
                        before = Math.max(before, Mth.lerp(share, from.z, to.z));
                    }
                }
            }
            wide[i] = Math.max(0, top - low);
            thick[i] = Math.max(0, before - behind);
        }
        float mostWide = HILT_WIDER * usual(wide);
        float mostThick = HILT_THICKER * usual(thick);
        for (int i = (int) (HILT_FROM_SHARE * SECTIONS); i < SECTIONS; i++) {
            if (wide[i] > mostWide || thick[i] > mostThick) {
                return least + (i - 0.5F) / SECTIONS * length;
            }
        }
        return Float.NaN;
    }

    /** What most of the steel has. */
    private static float usual(float[] sections) {
        float[] steel = Arrays.copyOfRange(sections, (int) (STEEL_FROM_SHARE * SECTIONS), (int) (STEEL_TO_SHARE * SECTIONS));
        Arrays.sort(steel);
        return steel[steel.length / 2];
    }

    private Vector3f at(Object corner) throws Throwable {
        return new Vector3f((float) x.invoke(corner), (float) y.invoke(corner), (float) z.invoke(corner));
    }
}
