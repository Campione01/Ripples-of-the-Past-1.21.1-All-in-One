package rotp.addons.kingcrimson.compat.voxy;

import static org.lwjgl.opengl.GL45C.*;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

import net.minecraft.client.Minecraft;
import rotp.core.client.cosmos.CosmosDepthMask;
import rotp.core.client.cosmos.CosmosRenderExtent;

/** The current Iris terrain pass's combined depth where available, otherwise its opaque depth. Render thread only. */
public final class KcVoxyDepth {
    private static final KcVoxyShellPass PASS = new KcVoxyShellPass();
    private static Access access;
    private static MethodHandle combined;
    private static int terrainDepth;

    private KcVoxyDepth() {}

    static void startFrame() {
        terrainDepth = 0;
    }

    static boolean available() {
        if (!KcVoxyStatus.shell()) return false;
        try {
            if (access == null) access = Access.bind();
            Object system = (Object) access.system.invokeExact();
            return system != null && (boolean) access.iris.invokeExact(system);
        } catch (Throwable failure) {
            if (failure instanceof Error error && !(failure instanceof LinkageError)) throw error;
            unavailable("Iris pipeline lookup", failure);
            return false;
        }
    }

    static void opaqueReady(Object pipeline, int source) {
        if (!KcVoxyStatus.shell()) return;
        var main = Minecraft.getInstance().getMainRenderTarget();
        int depth = main.getDepthTextureId();
        boolean erasing = KcVoxyFar.erasing();
        boolean prepared = PASS.prepared(depth, main.width, main.height);
        if (!erasing && prepared) return;
        if (KcVoxyFar.markedPack()) return;
        try {
            // Warm on ordinary terrain frames, including after a resize. The first erase can start before its own warm-up.
            if (!prepared) {
                PASS.prepare(depth, main.width, main.height, CosmosDepthMask.sizedFormat(depth));
            }
            if (!erasing || glGetNamedFramebufferAttachmentParameteri(source, GL_DEPTH_ATTACHMENT,
                    GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME) != depth) return;
            // Voxy leaves fb bound here. Its named blit to fbTranslucent does not change the draw binding.
            int opaque = glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT,
                    GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
            // This very pipeline has just copied opaque depth. Water writes into the copy before the shell samples it.
            terrainDepth = combinedOrOpaque(pipeline, opaque);
        } catch (RuntimeException | LinkageError failure) {
            unavailable("opaque depth", failure);
        }
    }

    private static int combinedOrOpaque(Object pipeline, int opaque) {
        if (!KcVoxyStatus.combined()) return opaque;
        try {
            if (combined == null) {
                combined = MethodHandles.publicLookup().findVirtual(pipeline.getClass(), "getSableOcclusionDepthTexture",
                        MethodType.methodType(int.class)).asType(MethodType.methodType(int.class, Object.class));
            }
            int texture = (int) combined.invokeExact(pipeline);
            return texture != 0 ? texture : opaque;
        } catch (Throwable failure) {
            if (failure instanceof Error error && !(failure instanceof LinkageError)) throw error;
            KcVoxyStatus.unavailable(new KcVoxyHostHooks.Problem(KcVoxyHostHooks.COMBINED, KcVoxyHostHooks.PIPELINE,
                    "getSableOcclusionDepthTexture", "()I", failure.toString()));
            return opaque;
        }
    }

    public static boolean beforeShell() {
        int lod = terrainDepth;
        terrainDepth = 0;
        // Set by this frame's own Voxy pass alone, so its depth is never one from before the guard stopped it.
        if (lod == 0 || !KcVoxyStatus.shell()) return false;
        var main = Minecraft.getInstance().getMainRenderTarget();
        if (!PASS.prepared(main.getDepthTextureId(), main.width, main.height)) return false;
        try {
            PASS.cover(lod, CosmosRenderExtent.scaledOrNull(main.width, main.height));
            return true;
        } catch (RuntimeException | LinkageError failure) {
            unavailable("shell depth", failure);
            return false;
        }
    }

    public static void afterShell() {
        PASS.restore();
    }

    private static void unavailable(String what, Throwable failure) {
        KcVoxyStatus.unavailable(new KcVoxyHostHooks.Problem(KcVoxyHostHooks.SHELL, KcVoxyHostHooks.PIPELINE,
                "postOpaquePreTranslucent", KcVoxyHostHooks.AFTER_OPAQUE, what + ": " + failure));
    }

    static void close() {
        terrainDepth = 0;
        PASS.close();
    }

    private record Access(MethodHandle system, MethodHandle iris) {
        static Access bind() throws ReflectiveOperationException {
            var lookup = MethodHandles.publicLookup();
            ClassLoader loader = KcVoxyDepth.class.getClassLoader();
            Class<?> getter = Class.forName(KcVoxyHostHooks.SYSTEM.replace('/', '.'), true, loader);
            Class<?> renderer = Class.forName(KcVoxyHostHooks.RENDER.replace('/', '.'), true, loader);
            return new Access(lookup.findStatic(getter, "getNullable", MethodType.methodType(renderer))
                    .asType(MethodType.methodType(Object.class)),
                    lookup.findVirtual(renderer, "isIrisPipeline", MethodType.methodType(boolean.class))
                            .asType(MethodType.methodType(boolean.class, Object.class)));
        }
    }
}
