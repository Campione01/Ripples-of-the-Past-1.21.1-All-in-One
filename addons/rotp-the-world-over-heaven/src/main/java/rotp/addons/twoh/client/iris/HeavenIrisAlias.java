package rotp.addons.twoh.client.iris;

import java.lang.invoke.MethodHandle;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.jetbrains.annotations.Nullable;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.twoh.client.realm.HeavenRealm;
import rotp.addons.twoh.compat.TwohIrisHooks;

/** Reuse the overworld pipeline when Iris maps the Heaven realm to the same program folder. */
public final class HeavenIrisAlias {
    private static boolean unavailable;
    @Nullable private static Access access;
    private static WeakReference<Object> decidedFor = new WeakReference<>(null);
    private static boolean shared;

    private HeavenIrisAlias() {}

    public static Object key(Object dimension) {
        if (unavailable || dimension == null) return dimension;

        TwohIrisHooks.Member calling = TwohIrisHooks.MAKE_ID;
        try {
            Access bindings = access;
            if (bindings == null) {
                // Called only inside Iris's pipeline manager, after the mixin's bytecode checks.
                bindings = Access.bind(dimension.getClass().getClassLoader());
                access = bindings;
            }
            if (!bindings.realmId().equals(dimension)) return dimension;

            calling = TwohIrisHooks.CURRENT_PACK;
            Object pack = ((Optional<?>) bindings.currentPack().invoke()).orElse(null);
            if (pack == null) return dimension;
            if (decidedFor.get() != pack) {
                calling = TwohIrisHooks.DIMENSION_MAP;
                Map<?, ?> map = (Map<?, ?>) bindings.dimensionMap().invoke(pack);
                shared = sameProgramFolder(map, bindings.realmId(), bindings.overworldId(), bindings.anyId());
                decidedFor = new WeakReference<>(pack);
            }
            return shared ? bindings.overworldId() : dimension;
        } catch (Throwable failure) {
            TwohIrisHooks.warn(TwohIrisHooks.ALIAS_BRANCH, calling, failure);
            unavailable = true;
            return dimension;
        }
    }

    public static boolean sameProgramFolder(Map<?, ?> dimensionMap, Object realm, Object overworld, Object any) {
        return Objects.equals(folder(dimensionMap, realm, any), folder(dimensionMap, overworld, any));
    }

    private static Object folder(Map<?, ?> dimensionMap, Object dimension, Object any) {
        return dimensionMap.containsKey(dimension) ? dimensionMap.get(dimension)
                : Objects.requireNonNullElse(dimensionMap.get(any), "");
    }

    private record Access(Object realmId, Object overworldId, Object anyId, MethodHandle currentPack,
                          MethodHandle dimensionMap) {
        static Access bind(ClassLoader loader) throws Throwable {
            MethodHandle make = TwohIrisHooks.MAKE_ID.bind(loader);
            ResourceLocation realm = HeavenRealm.DIMENSION.location();
            return new Access(make.invoke(realm.getNamespace(), realm.getPath()), make.invoke("minecraft", "overworld"),
                    make.invoke("*", "*"), TwohIrisHooks.CURRENT_PACK.bind(loader), TwohIrisHooks.DIMENSION_MAP.bind(loader));
        }
    }
}
