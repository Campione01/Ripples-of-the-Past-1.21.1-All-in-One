package rotp.core.client.cosmos;

import static org.lwjgl.opengl.GL45C.*;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

import org.lwjgl.system.MemoryStack;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.core.client.cosmos.CosmosGlSupport.Feature;
import rotp.core.client.shader.ModShaders;

/**
 * Where an effect's void shell shows, kept before the shell's depth is moved. A pack takes what lies at the far plane for its sky,
 * so before its composites the shell's marker depth moves to a plain distance; the copy of the depth from before the move says
 * where the shell was, whatever comes in front of it later, and the effect paints its cosmos over the final image there. The
 * rewrite touches only texels that hold one of this mask's marker depths: each effect moves its own shell alone. One instance per
 * effect.
 */
@OnlyIn(Dist.CLIENT)
public final class CosmosDepthMask {
    private static final String VERTEX = """
            #version 450 core
            void main() {
                vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
            }
            """;
    private static final int READBACK_COUNTERS = 5;

    private final String markerTest;
    private int program;
    private int vao;
    private int framebuffer;
    private int copy;
    private int readbackProgram;
    private int readbackBuffer;
    private int copyWidth;
    private int copyHeight;
    private int copyFormat;

    /** @param markerBits the depth bits ({@link CosmosShellDepth#bits}) a texel of this effect's shell may read back as */
    public CosmosDepthMask(int... markerBits) {
        if (markerBits.length == 0) throw new IllegalArgumentException("a depth mask needs a marker");
        StringBuilder test = new StringBuilder("bool isMarker(uint bits) { return ");
        for (int i = 0; i < markerBits.length; i++) {
            if (i > 0) test.append(" || ");
            test.append("bits == 0x").append(Integer.toHexString(markerBits[i])).append('u');
        }
        this.markerTest = test.append("; }\n").toString();
    }

    private String fragment() {
        return "#version 450 core\n"
                + "layout(binding = 0) uniform sampler2D originalDepth;\n"
                + "layout(location = 0) uniform ivec2 regionOrigin;\n"
                + "layout(location = 1) uniform float replacementDepth;\n"
                + markerTest
                + "void main() {\n"
                + "    ivec2 p = ivec2(gl_FragCoord.xy) - regionOrigin;\n"
                + "    if (!isMarker(floatBitsToUint(texelFetch(originalDepth, p, 0).r))) discard;\n"
                + "    gl_FragDepth = replacementDepth;\n"
                + "}\n";
    }

    private String readback() {
        return "#version 450 core\n"
                + "layout(local_size_x = 8, local_size_y = 8) in;\n"
                + "layout(binding = 0) uniform sampler2D originalDepth;\n"
                + "layout(binding = 1) uniform sampler2D currentDepth;\n"
                + "layout(location = 0) uniform ivec2 regionOrigin;\n"
                + "layout(location = 1) uniform ivec2 regionSize;\n"
                + "layout(location = 2) uniform float replacementDepth;\n"
                + "layout(location = 3) uniform bool rewriting;\n"
                + "layout(std430, binding = 0) buffer Counts {\n"
                + "    uint sampled, markers, markerChanged, rewritten, otherChanged;\n"
                + "};\n"
                + markerTest
                + "void main() {\n"
                + "    ivec2 p = ivec2(gl_GlobalInvocationID.xy);\n"
                + "    if (any(greaterThanEqual(p, regionSize))) return;\n"
                + "    if (gl_LocalInvocationIndex == 0u) {\n"
                + "        ivec2 covered = min(ivec2(gl_WorkGroupSize.xy), regionSize - p);\n"
                + "        atomicAdd(sampled, uint(covered.x * covered.y));\n"
                + "    }\n"
                + "    uint beforeBits = floatBitsToUint(texelFetch(originalDepth, p, 0).r);\n"
                + "    float after = texelFetch(currentDepth, p + regionOrigin, 0).r;\n"
                + "    bool changed = beforeBits != floatBitsToUint(after);\n"
                + "    if (isMarker(beforeBits)) {\n"
                + "        atomicAdd(markers, 1u);\n"
                + "        if (changed) {\n"
                + "            atomicAdd(markerChanged, 1u);\n"
                + "            if (rewriting && abs(after - replacementDepth) <= 1.2e-7) atomicAdd(rewritten, 1u);\n"
                + "        }\n"
                + "    } else if (changed) {\n"
                + "        atomicAdd(otherChanged, 1u);\n"
                + "    }\n"
                + "}\n";
    }

    /** The copy of the depth from before the shell moved, 0 when there is none. */
    public int copy() {
        return copy;
    }

    /** Gives the copy away: whoever takes it owns and deletes it, and the next capture allocates one of its own. */
    public int handOver() {
        int taken = copy;
        copy = 0;
        return taken;
    }

    public int width() {
        return copyWidth;
    }

    public int height() {
        return copyHeight;
    }

    public int format() {
        return copyFormat;
    }

    /** The sized internal format of a depth texture, as the copy must match it; throws for a format that cannot be copied. */
    public static int sizedFormat(int depth) {
        int format = glGetTextureLevelParameteri(depth, 0, GL_TEXTURE_INTERNAL_FORMAT);
        if (format == GL_DEPTH_COMPONENT) {
            int bits = glGetTextureLevelParameteri(depth, 0, GL_TEXTURE_DEPTH_SIZE);
            int type = glGetTextureLevelParameteri(depth, 0, GL_TEXTURE_DEPTH_TYPE);
            if (bits == 24 && type == GL_UNSIGNED_NORMALIZED) format = GL_DEPTH_COMPONENT24;
            else if (bits == 32) format = type == GL_FLOAT ? GL_DEPTH_COMPONENT32F : GL_DEPTH_COMPONENT32;
        }
        if (format != GL_DEPTH_COMPONENT24 && format != GL_DEPTH_COMPONENT32 && format != GL_DEPTH_COMPONENT32F
                && format != GL_DEPTH24_STENCIL8 && format != GL_DEPTH32F_STENCIL8) {
            throw new IllegalStateException("Unsupported void depth format 0x" + Integer.toHexString(format));
        }
        return format;
    }

    /**
     * Copies the region of the world depth into the mask and, when {@code rewriting}, moves the marker texels of the world depth to
     * {@code replacement}. A rejected copy classifies no pixels: the copy is cleared first, never left with the last frame's marker.
     * Throws on any failure; the region must lie inside {@code depth}.
     */
    public void capture(int depth, int x, int y, int width, int height, float replacement, boolean rewriting,
            IntBuffer viewport, MemoryStack stack) {
        int format = sizedFormat(depth);
        ensureCopy(width, height, format);
        if (rewriting) {
            ensureDrawResources();
            tellStandQueue(replacement);
        }
        clearCopy(format);
        glCopyImageSubData(depth, GL_TEXTURE_2D, 0, x, y, 0, copy, GL_TEXTURE_2D, 0, 0, 0, 0, width, height, 1);
        if (rewriting) {
            glNamedFramebufferTexture(framebuffer, GL_DEPTH_ATTACHMENT, depth, 0);
            if (glCheckNamedFramebufferStatus(framebuffer, GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Void depth framebuffer incomplete");
            }
            draw(x, y, width, height, replacement, viewport, stack);
        }
    }

    private static void tellStandQueue(float movedTo) {
        ModShaders shaders = ModShaders.getInstance();
        if (shaders != null && shaders.standTranslucencyFramebuffer != null) {
            shaders.standTranslucencyFramebuffer.beforeShellDepthMoves(movedTo);
        }
    }

    /**
     * Compiles the program and allocates a copy the size of {@code source}'s filled extent, exercising the program against owned
     * scratch storage, never the world's depth. Returns the copy's format; throws on any failure.
     */
    public int warmUp(int source) {
        int scratch = 0;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            int[] extent = CosmosRenderExtent.of(
                    glGetTextureLevelParameteri(source, 0, GL_TEXTURE_WIDTH), glGetTextureLevelParameteri(source, 0, GL_TEXTURE_HEIGHT));
            int width = extent[0];
            int height = extent[1];
            int format = sizedFormat(source);
            ensureCopy(width, height, format);
            ensureDrawResources();
            clearCopy(format);
            scratch = glCreateTextures(GL_TEXTURE_2D);
            glTextureStorage2D(scratch, 1, format, 1, 1);
            glNamedFramebufferTexture(framebuffer, GL_DEPTH_ATTACHMENT, scratch, 0);
            if (glCheckNamedFramebufferStatus(framebuffer, GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Warm-up depth framebuffer incomplete");
            }
            IntBuffer viewport = stack.mallocInt(4);
            glGetIntegerv(GL_VIEWPORT, viewport);
            draw(0, 0, 1, 1, 0.5F, viewport, stack);
            return format;
        } finally {
            if (framebuffer != 0) glNamedFramebufferTexture(framebuffer, GL_DEPTH_ATTACHMENT, 0, 0);
            if (scratch != 0) glDeleteTextures(scratch);
        }
    }

    private static void clearCopyOf(int copy, int format) {
        int clearFormat = format == GL_DEPTH24_STENCIL8 || format == GL_DEPTH32F_STENCIL8
                ? GL_DEPTH_STENCIL : GL_DEPTH_COMPONENT;
        int clearType = format == GL_DEPTH24_STENCIL8 ? GL_UNSIGNED_INT_24_8
                : format == GL_DEPTH32F_STENCIL8 ? GL_FLOAT_32_UNSIGNED_INT_24_8_REV : GL_FLOAT;
        glClearTexImage(copy, 0, clearFormat, clearType, (ByteBuffer) null);
    }

    private void clearCopy(int format) {
        clearCopyOf(copy, format);
    }

    private void ensureCopy(int width, int height, int format) {
        if (copy != 0 && (width != copyWidth || height != copyHeight || format != copyFormat)) {
            glDeleteTextures(copy);
            copy = 0;
        }
        if (copy == 0) {
            copy = glCreateTextures(GL_TEXTURE_2D);
            glTextureStorage2D(copy, 1, format, width, height);
            glTextureParameteri(copy, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTextureParameteri(copy, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTextureParameteri(copy, GL_TEXTURE_COMPARE_MODE, GL_NONE);
            copyWidth = width;
            copyHeight = height;
            copyFormat = format;
        }
    }

    private void ensureDrawResources() {
        if (framebuffer == 0) {
            framebuffer = glCreateFramebuffers();
            glNamedFramebufferDrawBuffer(framebuffer, GL_NONE);
            glNamedFramebufferReadBuffer(framebuffer, GL_NONE);
        }
        if (program != 0) return;
        int vertex = compile(Feature.DEPTH_MASK, GL_VERTEX_SHADER, VERTEX);
        int fragment = 0;
        int candidate = 0;
        try {
            fragment = compile(Feature.DEPTH_MASK, GL_FRAGMENT_SHADER, fragment());
            candidate = glCreateProgram();
            glAttachShader(candidate, vertex);
            glAttachShader(candidate, fragment);
            glLinkProgram(candidate);
            if (glGetProgrami(candidate, GL_LINK_STATUS) != GL_TRUE) {
                throw CosmosGlSupport.failed(Feature.DEPTH_MASK, glGetProgramInfoLog(candidate));
            }
            vao = glCreateVertexArrays();
            program = candidate;
        } finally {
            glDeleteShader(vertex);
            if (fragment != 0) glDeleteShader(fragment);
            if (candidate != program && candidate != 0) glDeleteProgram(candidate);
        }
    }

    private static int compile(Feature feature, int type, String source) {
        int shader = glCreateShader(type);
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_TRUE) return shader;
        String message = glGetShaderInfoLog(shader);
        glDeleteShader(shader);
        throw CosmosGlSupport.failed(feature, message);
    }

    private void draw(int x, int y, int width, int height, float replacement, IntBuffer viewport, MemoryStack stack) {
        int oldDraw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        int oldProgram = glGetInteger(GL_CURRENT_PROGRAM);
        int oldVao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int oldTextureUnit = glGetInteger(GL_ACTIVE_TEXTURE);
        int oldSampler = glGetIntegeri(GL_SAMPLER_BINDING, 0);
        int oldDepthFunc = glGetInteger(GL_DEPTH_FUNC);
        boolean oldDepthMask = glGetBoolean(GL_DEPTH_WRITEMASK);
        boolean oldDepthTest = glIsEnabled(GL_DEPTH_TEST), oldCull = glIsEnabled(GL_CULL_FACE);
        boolean oldScissor = glIsEnabled(GL_SCISSOR_TEST), oldStencil = glIsEnabled(GL_STENCIL_TEST);
        IntBuffer polygon = stack.callocInt(2);
        glGetIntegerv(GL_POLYGON_MODE, polygon);
        var depthRange = stack.mallocDouble(2);
        glGetDoublev(GL_DEPTH_RANGE, depthRange);
        RenderSystem.activeTexture(GL_TEXTURE0);
        int oldTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
        try {
            GlStateManager._glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
            // A depth-only FBO with GL_NONE draw buffers disables color writes without changing MRT masks.
            RenderSystem.viewport(x, y, width, height);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL_ALWAYS);
            RenderSystem.depthMask(true);
            RenderSystem.disableCull();
            RenderSystem.disableScissor();
            glDisable(GL_STENCIL_TEST);
            glDepthRange(0.0, 1.0);
            glPolygonMode(GL_FRONT_AND_BACK, GL_FILL);
            GlStateManager._bindTexture(copy);
            glBindSampler(0, 0);
            glBindVertexArray(vao);
            GlStateManager._glUseProgram(program);
            glProgramUniform2i(program, 0, x, y);
            glProgramUniform1f(program, 1, replacement);
            glDrawArrays(GL_TRIANGLES, 0, 3);
        } finally {
            GlStateManager._glUseProgram(oldProgram);
            glBindVertexArray(oldVao);
            glBindSampler(0, oldSampler);
            GlStateManager._bindTexture(oldTexture);
            RenderSystem.activeTexture(oldTextureUnit);
            glPolygonMode(GL_FRONT_AND_BACK, polygon.get(0));
            glDepthRange(depthRange.get(0), depthRange.get(1));
            if (oldStencil) glEnable(GL_STENCIL_TEST);
            if (oldScissor) GlStateManager._enableScissorTest();
            if (oldCull) RenderSystem.enableCull();
            RenderSystem.depthMask(oldDepthMask);
            RenderSystem.depthFunc(oldDepthFunc);
            if (!oldDepthTest) RenderSystem.disableDepthTest();
            RenderSystem.viewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
            GlStateManager._glBindFramebuffer(GL_DRAW_FRAMEBUFFER, oldDraw);
        }
    }

    /**
     * Diagnostics: counts, on the GPU, the region's texels, the markers in the copy, the markers the world depth changed, those now
     * at {@code replacement}, and the other texels that changed. Synchronous; returns the five counts.
     */
    public int[] measure(int depth, int x, int y, int width, int height, float replacement, boolean rewriting, MemoryStack stack) {
        if (!CosmosGlSupport.supported(Feature.DEPTH_READBACK)) {
            throw new IllegalStateException("Void depth GPU readback unavailable: " + CosmosGlSupport.reason(Feature.DEPTH_READBACK));
        }
        ensureReadbackResources();
        IntBuffer counts = stack.callocInt(READBACK_COUNTERS);
        glNamedBufferSubData(readbackBuffer, 0, counts);

        int oldProgram = glGetInteger(GL_CURRENT_PROGRAM);
        int oldGenericBuffer = glGetInteger(GL_SHADER_STORAGE_BUFFER_BINDING);
        int oldIndexedBuffer = glGetIntegeri(GL_SHADER_STORAGE_BUFFER_BINDING, 0);
        long oldStart = glGetInteger64i(GL_SHADER_STORAGE_BUFFER_START, 0);
        long oldSize = glGetInteger64i(GL_SHADER_STORAGE_BUFFER_SIZE, 0);
        int oldTextureUnit = glGetInteger(GL_ACTIVE_TEXTURE);
        int oldSampler0 = glGetIntegeri(GL_SAMPLER_BINDING, 0);
        int oldSampler1 = glGetIntegeri(GL_SAMPLER_BINDING, 1);
        // Keep texture changes local to this dispatch, including when Iris caches a non-2D target on a unit.
        glActiveTexture(GL_TEXTURE0);
        int oldTexture0 = glGetInteger(GL_TEXTURE_BINDING_2D);
        glActiveTexture(GL_TEXTURE1);
        int oldTexture1 = glGetInteger(GL_TEXTURE_BINDING_2D);
        try {
            glBindTexture(GL_TEXTURE_2D, depth);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, copy);
            glBindSampler(0, 0);
            glBindSampler(1, 0);
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, readbackBuffer);
            GlStateManager._glUseProgram(readbackProgram);
            glProgramUniform2i(readbackProgram, 0, x, y);
            glProgramUniform2i(readbackProgram, 1, width, height);
            glProgramUniform1f(readbackProgram, 2, replacement);
            glProgramUniform1i(readbackProgram, 3, rewriting ? 1 : 0);
            glDispatchCompute((width + 7) / 8, (height + 7) / 8, 1);
            glMemoryBarrier(GL_BUFFER_UPDATE_BARRIER_BIT);
            glGetNamedBufferSubData(readbackBuffer, 0, counts);
        } finally {
            GlStateManager._glUseProgram(oldProgram);
            if (oldSize > 0) glBindBufferRange(GL_SHADER_STORAGE_BUFFER, 0, oldIndexedBuffer, oldStart, oldSize);
            else glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, oldIndexedBuffer);
            glBindBuffer(GL_SHADER_STORAGE_BUFFER, oldGenericBuffer);
            glBindSampler(0, oldSampler0);
            glBindSampler(1, oldSampler1);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, oldTexture0);
            glActiveTexture(GL_TEXTURE1);
            glBindTexture(GL_TEXTURE_2D, oldTexture1);
            glActiveTexture(oldTextureUnit);
        }
        if (counts.get(0) != width * height) {
            throw new IllegalStateException("Void depth GPU readback did not sample the full region: " + counts.get(0));
        }
        return new int[] {counts.get(0), counts.get(1), counts.get(2), counts.get(3), counts.get(4)};
    }

    private void ensureReadbackResources() {
        if (readbackProgram != 0) return;
        int shader = compile(Feature.DEPTH_READBACK, GL_COMPUTE_SHADER, readback());
        int candidate = 0, buffer = 0;
        try {
            candidate = glCreateProgram();
            glAttachShader(candidate, shader);
            glLinkProgram(candidate);
            if (glGetProgrami(candidate, GL_LINK_STATUS) != GL_TRUE) {
                throw CosmosGlSupport.failed(Feature.DEPTH_READBACK, glGetProgramInfoLog(candidate));
            }
            buffer = glCreateBuffers();
            int bytes = READBACK_COUNTERS * Integer.BYTES;
            glNamedBufferData(buffer, bytes, GL_DYNAMIC_READ);
            if (glGetNamedBufferParameteri(buffer, GL_BUFFER_SIZE) != bytes) {
                throw new IllegalStateException("Void depth GPU readback counter storage unavailable");
            }
            readbackBuffer = buffer;
            readbackProgram = candidate;
        } finally {
            glDeleteShader(shader);
            if (candidate != readbackProgram && candidate != 0) glDeleteProgram(candidate);
            if (buffer != readbackBuffer && buffer != 0) glDeleteBuffers(buffer);
        }
    }

    /**
     * Whether the copy and the rewrite can run: OpenGL 4.5, or every extension and entry point they call. False for good once the
     * driver has refused to compile or link the rewrite's program.
     */
    public static boolean supported() {
        return CosmosGlSupport.supported(Feature.DEPTH_MASK);
    }

    public void close() {
        RenderSystem.assertOnRenderThread();
        if (copy != 0) glDeleteTextures(copy);
        if (framebuffer != 0) glDeleteFramebuffers(framebuffer);
        if (vao != 0) glDeleteVertexArrays(vao);
        if (program != 0) glDeleteProgram(program);
        if (readbackProgram != 0) glDeleteProgram(readbackProgram);
        if (readbackBuffer != 0) glDeleteBuffers(readbackBuffer);
        copy = framebuffer = vao = program = readbackProgram = readbackBuffer = 0;
    }
}
