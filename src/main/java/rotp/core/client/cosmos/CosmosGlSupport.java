package rotp.core.client.cosmos;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GLCapabilities;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Whether this OpenGL context can run the cosmos effects, judged once for all of them. Minecraft asks for a 3.2 core context, and
 * some drivers then report 3.2.0 although the same card offers every call below through ARB extensions; asking for OpenGL 4.5
 * alone would switch the effects off there. A feature is supported when the context is OpenGL 4.5 or offers every extension and
 * entry point its code calls. The shaders are GLSL 4.50: a driver that will not compile or link one switches its feature off for
 * the session, and says why once. Entry points that OpenGL 3.2 core already has are not listed.
 */
@OnlyIn(Dist.CLIENT)
final class CosmosGlSupport {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Failures FAILURES = new Failures();
    private static volatile Probe probe;

    private CosmosGlSupport() {}

    /**
     * What each part of the effects calls. The names are fields of LWJGL's {@code GLCapabilities}: an extension flag, or an entry
     * point as its pointer. A flag follows the entry points that stand on it; the buffer target of shader storage has no call of
     * its own, so its flag stands alone.
     */
    enum Feature {
        /** {@link CosmosDepthMask}: copying the world depth and moving the marker texels. */
        DEPTH_MASK(null,
                "GL_ARB_direct_state_access", "glGetTextureLevelParameteriv", "glCreateTextures", "glTextureParameteri",
                "glCreateFramebuffers", "glNamedFramebufferTexture", "glNamedFramebufferDrawBuffer",
                "glNamedFramebufferReadBuffer", "glCheckNamedFramebufferStatus", "glCreateVertexArrays",
                "GL_ARB_texture_storage", "glTextureStorage2D",
                "GL_ARB_copy_image", "glCopyImageSubData",
                "GL_ARB_clear_texture", "glClearTexImage",
                "GL_ARB_sampler_objects", "glBindSampler",
                "GL_ARB_separate_shader_objects", "glProgramUniform2i", "glProgramUniform1f"),
        /** {@link CosmosDepthMask#measure}, the diagnostics' counting on the GPU: the copy's needs and compute over a buffer. */
        DEPTH_READBACK(DEPTH_MASK,
                "glCreateBuffers", "glNamedBufferData", "glGetNamedBufferParameteriv", "glNamedBufferSubData",
                "glGetNamedBufferSubData",
                "GL_ARB_compute_shader", "glDispatchCompute",
                "GL_ARB_shader_storage_buffer_object",
                "GL_ARB_shader_image_load_store", "glMemoryBarrier",
                "glProgramUniform1i"),
        /** {@link CosmosShellAtlas}: filling the void shell's atlas. */
        SHELL_ATLAS(null,
                "GL_ARB_direct_state_access", "glCreateTextures", "glTextureParameteri", "glCreateFramebuffers",
                "glNamedFramebufferTexture", "glNamedFramebufferDrawBuffer", "glCheckNamedFramebufferStatus",
                "glClearNamedFramebufferfv", "glCreateVertexArrays", "glCreateBuffers", "glEnableVertexArrayAttrib",
                "GL_ARB_texture_storage", "glTextureStorage2D",
                "GL_ARB_buffer_storage", "glNamedBufferStorage",
                "GL_ARB_vertex_attrib_binding", "glVertexArrayVertexBuffer", "glVertexArrayAttribFormat",
                "glVertexArrayAttribBinding", "glVertexArrayBindingDivisor",
                "GL_ARB_separate_shader_objects", "glProgramUniform4f");

        private final List<String> required;

        Feature(Feature base, String... own) {
            List<String> names = new ArrayList<>();
            if (base != null) names.addAll(base.required);
            names.addAll(List.of(own));
            required = List.copyOf(names);
        }

        /** What a context other than OpenGL 4.5 must offer. */
        List<String> required() {
            return required;
        }
    }

    /** What a context offers: whether it is OpenGL 4.5, and which of the listed names it has. */
    record Snapshot(boolean openGl45, Set<String> offered) {
        Snapshot {
            offered = Set.copyOf(offered);
        }
    }

    static boolean supports(Feature feature, Snapshot snapshot) {
        return snapshot.openGl45() || snapshot.offered().containsAll(feature.required());
    }

    /** What {@code snapshot} lacks of {@code feature}'s names: nothing for OpenGL 4.5. */
    static List<String> missing(Feature feature, Snapshot snapshot) {
        if (snapshot.openGl45()) return List.of();
        return feature.required().stream().filter(name -> !snapshot.offered().contains(name)).toList();
    }

    /** The features a driver would not compile or link a shader for. */
    static final class Failures {
        private final Set<Feature> refused = ConcurrentHashMap.newKeySet();

        /** True for the first refusal of {@code feature}: the only one worth a log line. */
        boolean refuse(Feature feature) {
            return refused.add(feature);
        }

        boolean refused(Feature feature) {
            return refused.contains(feature);
        }
    }

    static boolean usable(Feature feature, Snapshot snapshot, Failures failures) {
        return !failures.refused(feature) && supports(feature, snapshot);
    }

    /** Reads the listed names off LWJGL's capabilities, or an object with the same public fields; a pointer counts when set. */
    static Snapshot read(Object capabilities, boolean openGl45) {
        Set<String> offered = new HashSet<>();
        for (Feature feature : Feature.values()) {
            for (String name : feature.required()) {
                if (offers(capabilities, name)) offered.add(name);
            }
        }
        return new Snapshot(openGl45, offered);
    }

    private static boolean offers(Object capabilities, String name) {
        try {
            Field field = capabilities.getClass().getField(name);
            return field.getType() == long.class ? field.getLong(capabilities) != 0L : field.getBoolean(capabilities);
        } catch (ReflectiveOperationException | IllegalArgumentException absent) {
            return false;
        }
    }

    static String describe(Snapshot snapshot) {
        StringBuilder text = new StringBuilder();
        for (Feature feature : Feature.values()) {
            if (!text.isEmpty()) text.append("; ");
            text.append(feature).append(": ");
            List<String> missing = missing(feature, snapshot);
            if (snapshot.openGl45()) text.append("OpenGL 4.5");
            else if (missing.isEmpty()) text.append("ARB extensions");
            else text.append("missing ").append(missing);
        }
        return text.toString();
    }

    private record Probe(GLCapabilities capabilities, Snapshot snapshot) {}

    /** What the current context offers, read once per context. */
    static Snapshot current() {
        GLCapabilities capabilities = GL.getCapabilities();
        Probe known = probe;
        if (known != null && known.capabilities() == capabilities) return known.snapshot();
        Snapshot snapshot = read(capabilities, capabilities.OpenGL45);
        probe = new Probe(capabilities, snapshot);
        LOGGER.info("Cosmos effects on OpenGL {}: {}", version(), describe(snapshot));
        return snapshot;
    }

    /** Whether {@code feature} can run on the current context; on the render thread. */
    static boolean supported(Feature feature) {
        return usable(feature, current(), FAILURES);
    }

    /** Switches {@code feature} off for the session, says why the first time, and returns what the caller throws. */
    static IllegalStateException failed(Feature feature, String driverLog) {
        if (FAILURES.refuse(feature)) {
            LOGGER.warn("Cosmos {} is off for this session: its shader did not compile or link on OpenGL {}. Driver log: {}",
                    feature, version(), driverLog);
        }
        return new IllegalStateException(driverLog);
    }

    /** Why {@code feature} is not supported, for the exception that says so. */
    static String reason(Feature feature) {
        if (FAILURES.refused(feature)) return "its shader did not compile or link on this driver";
        return "OpenGL " + version() + " lacks " + missing(feature, current());
    }

    private static String version() {
        return String.valueOf(GL11C.glGetString(GL11C.GL_VERSION));
    }
}
