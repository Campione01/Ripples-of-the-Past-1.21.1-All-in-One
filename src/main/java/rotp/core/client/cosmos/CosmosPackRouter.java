package rotp.core.client.cosmos;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Optional;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import it.unimi.dsi.fastutil.objects.Object2IntFunction;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.core.api.client.render.ClientRenderCompatibility;

/**
 * Which route the running shader pack gets for one effect, from what the pack declares in its id map and never from its name. A
 * marker is a name the pack maps to an entity id in its entity.properties; no such entity exists, the line is the declaration. A
 * reload makes a new pack object, so the answer is read again whenever that object changes. One router per effect: each keeps the
 * answer for its own marker.
 */
@OnlyIn(Dist.CLIENT)
public final class CosmosPackRouter {
    private static final Logger LOGGER = LogUtils.getLogger();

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
    // The pack's own names for the markers, made the first time a pack is in use: nothing of Iris is touched before.
    private boolean named;
    private Object marker;
    private Object[] extras;
    private Object readPack;
    private CosmosPackRoute readRoute = CosmosPackRoute.UNDECLARED;
    private int[] readExtras;

    /**
     * @param readFailure what the log says when the id map cannot be read for a pack; the route is then the general one
     * @param extras more names read with the marker, only for a pack that declares the marker; see {@link #extraId}
     */
    public CosmosPackRouter(String readFailure, Marker marker, int markerId, Listener listener, Marker... extras) {
        this.readFailure = readFailure;
        this.markerName = marker;
        this.markerId = markerId;
        this.listener = listener;
        this.extraNames = extras.clone();
        this.readExtras = blankExtras(extras.length);
    }

    /** The route of an effect that has no marker: only no shaders and the general route. */
    public static CosmosPackRoute general() {
        return CosmosPackRoute.general(ClientRenderCompatibility.snapshot().irisShaderPackInUse());
    }

    public CosmosPackRoute route() {
        if (!ClientRenderCompatibility.snapshot().irisShaderPackInUse()) {
            readPack = null;
            return CosmosPackRoute.NO_SHADERS;
        }
        Declarations access = Declarations.ACCESS;
        if (access == null) return CosmosPackRoute.UNDECLARED;
        if (!named) {
            named = true;
            marker = access.name(markerName);
            extras = new Object[extraNames.length];
            for (int i = 0; i < extraNames.length; i++) {
                extras[i] = access.name(extraNames[i]);
            }
        }
        if (marker == null) return CosmosPackRoute.UNDECLARED;
        try {
            Object pack = access.currentPack();
            if (pack != readPack) {
                readPack = pack;
                int declared = pack == null ? -1 : access.markerId(pack, marker);
                readRoute = CosmosPackRoute.choose(true, declared, markerId);
                int[] ids = blankExtras(extras.length);
                if (readRoute == CosmosPackRoute.DECLARED) {
                    for (int i = 0; i < extras.length; i++) {
                        ids[i] = access.markerId(pack, extras[i]);
                    }
                }
                readExtras = ids;
                if (listener != null) listener.read(declared, readRoute, ids.clone());
            }
            return readRoute;
        } catch (Throwable failure) {
            if (failure instanceof Error error && !(error instanceof LinkageError)) throw error;
            LOGGER.warn(readFailure, failure);
            readPack = null;
            readExtras = blankExtras(extras.length);
            return CosmosPackRoute.UNDECLARED;
        }
    }

    /**
     * The id the pack last read gives the extra name {@code index}, -1 when it gives none or does not declare the marker. Read
     * with {@link #route}, so ask that first.
     */
    public int extraId(int index) {
        return readExtras[index];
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
                ClassLoader loader = CosmosPackRouter.class.getClassLoader();
                Class<?> iris = loader.loadClass("net.irisshaders.iris.Iris");
                Class<?> pack = loader.loadClass("net.irisshaders.iris.shaderpack.ShaderPack");
                Class<?> idMap = loader.loadClass("net.irisshaders.iris.shaderpack.IdMap");
                Class<?> name = loader.loadClass("net.irisshaders.iris.shaderpack.materialmap.NamespacedId");
                var lookup = MethodHandles.publicLookup();
                return new Declarations(
                        lookup.findStatic(iris, "getCurrentPack", MethodType.methodType(Optional.class)),
                        lookup.findVirtual(pack, "getIdMap", MethodType.methodType(idMap)).asType(MethodType.methodType(Object.class, Object.class)),
                        lookup.findVirtual(idMap, "getEntityIdMap", MethodType.methodType(Object2IntFunction.class))
                                .asType(MethodType.methodType(Object2IntFunction.class, Object.class)),
                        lookup.findConstructor(name, MethodType.methodType(void.class, String.class, String.class)));
            } catch (Throwable failure) {
                if (failure instanceof Error error && !(error instanceof LinkageError)) throw error;
                LOGGER.warn("Cosmos effects cannot read shader pack id maps; every pack takes the general route.", failure);
                return null;
            }
        }

        private Object name(Marker marker) {
            try {
                return named.invoke(marker.namespace(), marker.path());
            } catch (Throwable failure) {
                if (failure instanceof Error error && !(error instanceof LinkageError)) throw error;
                LOGGER.warn("Cosmos effects cannot name the shader pack marker {}:{}.", marker.namespace(), marker.path(), failure);
                return null;
            }
        }

        private Object currentPack() throws Throwable {
            return ((Optional<?>) getPack.invokeExact()).orElse(null);
        }

        @SuppressWarnings("unchecked")
        private int markerId(Object pack, Object name) throws Throwable {
            Object map = (Object) getIdMap.invokeExact(pack);
            Object2IntFunction<Object> entities = (Object2IntFunction<Object>) getEntities.invokeExact(map);
            return entities.getInt(name);
        }
    }
}
