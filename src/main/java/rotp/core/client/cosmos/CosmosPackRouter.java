package rotp.core.client.cosmos;

import static rotp.core.modcompat.RenderHook.Kind.CONSTRUCTOR;
import static rotp.core.modcompat.RenderHook.Kind.INSTANCE_METHOD;
import static rotp.core.modcompat.RenderHook.Kind.STATIC_METHOD;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.util.Optional;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import it.unimi.dsi.fastutil.objects.Object2IntFunction;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.modcompat.RenderHook;
import rotp.core.modcompat.RenderHook.Member;

/**
 * Which route the running shader pack gets for one effect, from what the pack declares in its id map and never from its name. A
 * marker is a name the pack maps to an entity id in its entity.properties; no such entity exists, the line is the declaration. A
 * reload makes a new pack object, so the answer is read again whenever that object changes. One router per effect: each keeps the
 * answer for its own marker.
 */
@OnlyIn(Dist.CLIENT)
public final class CosmosPackRouter {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String IRIS = "net/irisshaders/iris/";
    private static final String PACK = IRIS + "shaderpack/ShaderPack";
    private static final String ID_MAP = IRIS + "shaderpack/IdMap";
    private static final Member CURRENT_PACK = new Member(STATIC_METHOD, IRIS + "Iris", "getCurrentPack", "()Ljava/util/Optional;");
    private static final Member GET_ID_MAP = new Member(INSTANCE_METHOD, PACK, "getIdMap", "()L" + ID_MAP + ";");
    private static final Member GET_ENTITIES = new Member(INSTANCE_METHOD, ID_MAP, "getEntityIdMap",
            "()Lit/unimi/dsi/fastutil/objects/Object2IntFunction;");
    private static final Member NAME = new Member(CONSTRUCTOR, IRIS + "shaderpack/materialmap/NamespacedId", "<init>",
            "(Ljava/lang/String;Ljava/lang/String;)V");
    private static final RenderHook DECLARATIONS = new RenderHook("cosmos-iris-pack-routing", CURRENT_PACK);

    /** A name in the pack's entity id map. */
    public record Marker(String namespace, String path) {}

    /** Told each time the route of a new pack has been read: the id the pack gives the marker, the route, the extras' ids. */
    @FunctionalInterface
    public interface Listener {
        void read(int declaredId, CosmosPackRoute route, int[] extraIds);
    }

    private final String readFailure;
    private final Marker markerName;
    private final int markerId;
    private final Marker[] extraNames;
    private final Listener listener;
    private final int[] missingExtras;
    // The pack's own names for the markers, made the first time a pack is in use: nothing of Iris is touched before.
    private Object marker;
    private Object[] extras;
    private Reading read;

    private record Reading(Object pack, int declaredId, CosmosPackRoute route, int[] extraIds) {}

    /**
     * @param readFailure diagnostic context for a failed listener
     * @param extras more names read with the marker, only for a pack that declares the marker; see {@link #extraId}
     */
    public CosmosPackRouter(String readFailure, Marker marker, int markerId, Listener listener, Marker... extras) {
        this.readFailure = readFailure;
        this.markerName = marker;
        this.markerId = markerId;
        this.listener = listener;
        this.extraNames = extras.clone();
        this.missingExtras = blankExtras(extras.length);
    }

    /** The route of an effect that has no marker: only no shaders and the general route. */
    public static CosmosPackRoute general() {
        return CosmosPackRoute.general(ClientRenderCompatibility.snapshot().irisShaderPackInUse());
    }

    public CosmosPackRoute route() {
        if (!ClientRenderCompatibility.snapshot().irisShaderPackInUse()) {
            read = null;
            return CosmosPackRoute.NO_SHADERS;
        }
        if (DECLARATIONS.isUnavailable()) return generalFallback();
        Declarations access = Declarations.ACCESS;
        if (access == null) return generalFallback();
        Reading next;
        try {
            Object pack = access.currentPack();
            if (pack == null) return generalFallback();
            if (read != null && pack == read.pack()
                    && (read.route() != CosmosPackRoute.DECLARED || CosmosEntityIds.available())) {
                return read.route();
            }
            if (marker == null) {
                Object[] names = new Object[extraNames.length];
                for (int i = 0; i < extraNames.length; i++) {
                    names[i] = access.name(extraNames[i]);
                }
                marker = access.name(markerName);
                extras = names;
            }
            Object2IntFunction<Object> entities = access.entities(pack);
            int declared = entities.getInt(marker);
            CosmosPackRoute route = CosmosPackRoute.choose(true, declared, markerId);
            int[] ids = missingExtras;
            if (route == CosmosPackRoute.DECLARED) {
                if (CosmosEntityIds.available()) {
                    ids = blankExtras(extras.length);
                    for (int i = 0; i < extras.length; i++) {
                        ids[i] = entities.getInt(extras[i]);
                    }
                } else {
                    route = CosmosPackRoute.UNDECLARED;
                }
            }
            next = new Reading(pack, declared, route, ids);
        } catch (Throwable failure) {
            DECLARATIONS.failCall(CURRENT_PACK, failure);
            return generalFallback();
        }
        read = next;
        if (listener != null) {
            try {
                listener.read(next.declaredId(), next.route(), next.extraIds().clone());
            } catch (RuntimeException | LinkageError failure) {
                LOGGER.debug(readFailure, failure);
                return generalFallback();
            }
        }
        return next.route();
    }

    private CosmosPackRoute generalFallback() {
        read = null;
        return CosmosPackRoute.UNDECLARED;
    }

    /**
     * The id the pack last read gives the extra name {@code index}, -1 when it gives none or does not declare the marker. Read
     * with {@link #route}, so ask that first.
     */
    public int extraId(int index) {
        return (read == null ? missingExtras : read.extraIds())[index];
    }

    private static int[] blankExtras(int count) {
        int[] ids = new int[count];
        java.util.Arrays.fill(ids, -1);
        return ids;
    }

    private record Declarations(MethodHandle getPack, MethodHandle getIdMap, MethodHandle getEntities, MethodHandle named) {
        private static final Declarations ACCESS = resolve();

        private static Declarations resolve() {
            try {
                return new Declarations(
                        CURRENT_PACK.resolve(),
                        GET_ID_MAP.resolve().asType(MethodType.methodType(Object.class, Object.class)),
                        GET_ENTITIES.resolve()
                                .asType(MethodType.methodType(Object2IntFunction.class, Object.class)),
                        NAME.resolve().asType(MethodType.methodType(Object.class, String.class, String.class)));
            } catch (ReflectiveOperationException failure) {
                DECLARATIONS.fail(failure.getMessage());
                return null;
            }
        }

        private Object name(Marker marker) throws Throwable {
            return (Object) named.invokeExact(marker.namespace(), marker.path());
        }

        private Object currentPack() throws Throwable {
            return ((Optional<?>) getPack.invokeExact()).orElse(null);
        }

        @SuppressWarnings("unchecked")
        private Object2IntFunction<Object> entities(Object pack) throws Throwable {
            Object map = (Object) getIdMap.invokeExact(pack);
            return (Object2IntFunction<Object>) getEntities.invokeExact(map);
        }
    }
}
