package rotp.addons.kingcrimson.compat.voxy;

/** What the mixins call. The classes behind it are package-private; mixin code runs from the target's own class. */
public final class KcVoxyHooks {
    public static final String SODIUM_RENDER = "render(Lnet/caffeinemc/mods/sodium/client/render/chunk/ChunkRenderMatrices;"
            + "Lnet/caffeinemc/mods/sodium/client/gl/device/CommandList;"
            + "Lnet/caffeinemc/mods/sodium/client/render/chunk/lists/ChunkRenderListIterable;"
            + "Lnet/caffeinemc/mods/sodium/client/render/chunk/terrain/TerrainRenderPass;"
            + "Lnet/caffeinemc/mods/sodium/client/render/viewport/CameraTransform;Z)V";

    private KcVoxyHooks() {}

    public static boolean live() {
        return KcVoxyFar.live();
    }

    public static boolean erasing() {
        return KcVoxyFar.erasing();
    }

    public static void onListsHeld() {
        KcVoxyFar.onListsHeld();
    }

    public static void bindBuffers() {
        KcVoxyFar.bindBuffers();
    }

    public static int shellEntityId(int id) {
        return KcVoxyFar.shellEntityId(id);
    }

    public static void opaqueReady(Object pipeline, int source) {
        KcVoxyDepth.opaqueReady(pipeline, source);
    }

    public static Object compileGuarded(Object builder, java.util.Map<Object, String> sources) {
        return KcVoxyCompileGuard.compile(builder, sources);
    }

    public static void onRenderOpaque() {
        if (KcVoxyStatus.probe()) {
            KcVoxyProbe.onRenderOpaque();
        }
        KcVoxyTrace.voxyHead();
    }

    public static void onRenderOpaqueEnd() {
        KcVoxyTrace.voxyReturn();
    }
}
