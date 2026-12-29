package rotp.addons.kingcrimson.compat.voxy;

import static org.lwjgl.opengl.GL45C.*;

import org.lwjgl.system.MemoryStack;

/** Both passes test the same untouched depths. No temporary depth value has to be unique in the world. */
final class KcVoxyShellPass {
    private static final String VERTEX = """
            #version 450 core
            void main() {
                vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                gl_Position = vec4(p * 2.0 - 1.0, 0.5, 1.0);
            }
            """;
    private static final String FRAGMENT = """
            #version 450 core
            layout(binding = 0) uniform sampler2D original;
            layout(binding = 1) uniform sampler2D opaque;
            layout(location = 0) uniform ivec4 region;
            layout(location = 1) uniform float depth;
            void main() {
                vec2 p = gl_FragCoord.xy - vec2(region.xy);
                if (texelFetch(original, ivec2(p), 0).r != 1.0) discard;
                ivec2 lod = ivec2(p * vec2(textureSize(opaque, 0)) / vec2(region.zw));
                if (texelFetch(opaque, lod, 0).r >= 1.0) discard;
                gl_FragDepth = depth;
            }
            """;

    private final int[] region = new int[4];
    private int program;
    private int vao;
    private int framebuffer;
    private int sampler;
    private int original;
    private int world;
    private int width;
    private int height;
    private int opaque;

    boolean prepared(int depth, int w, int h) {
        return original != 0 && world == depth && width == w && height == h;
    }

    void prepare(int depth, int w, int h, int format) {
        if (program == 0) {
            program = glCreateProgram();
            attach(GL_VERTEX_SHADER, VERTEX);
            attach(GL_FRAGMENT_SHADER, FRAGMENT);
            glLinkProgram(program);
            if (glGetProgrami(program, GL_LINK_STATUS) != GL_TRUE) {
                throw new IllegalStateException(glGetProgramInfoLog(program));
            }
            vao = glCreateVertexArrays();
            sampler = glCreateSamplers();
            glSamplerParameteri(sampler, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glSamplerParameteri(sampler, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            framebuffer = glCreateFramebuffers();
            // A depth-only draw target leaves every one of the pack's colour masks alone.
            glNamedFramebufferDrawBuffer(framebuffer, GL_NONE);
            glNamedFramebufferReadBuffer(framebuffer, GL_NONE);
        }
        if (original != 0) glDeleteTextures(original);
        original = glCreateTextures(GL_TEXTURE_2D);
        glTextureStorage2D(original, 1, format, w, h);
        glTextureParameteri(original, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTextureParameteri(original, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        world = depth;
        width = w;
        height = h;
    }

    private void attach(int type, String source) {
        int shader = glCreateShader(type);
        try {
            glShaderSource(shader, source);
            glCompileShader(shader);
            if (glGetShaderi(shader, GL_COMPILE_STATUS) != GL_TRUE) {
                throw new IllegalStateException(glGetShaderInfoLog(shader));
            }
            glAttachShader(program, shader);
        } finally {
            glDeleteShader(shader);
        }
    }

    void cover(int lod, int[] scaled) {
        glGetIntegerv(GL_VIEWPORT, region);
        if (scaled != null) {
            region[2] = Math.min(region[2], scaled[0]);
            region[3] = Math.min(region[3], scaled[1]);
        }
        int x = region[0], y = region[1], w = region[2], h = region[3];
        if (x < 0 || y < 0 || w <= 0 || h <= 0 || x + w > width || y + h > height) {
            throw new IllegalStateException("Shell viewport outside world depth");
        }
        opaque = lod;
        glCopyImageSubData(world, GL_TEXTURE_2D, 0, x, y, 0, original, GL_TEXTURE_2D, 0, 0, 0, 0, w, h, 1);
        glNamedFramebufferTexture(framebuffer, GL_DEPTH_ATTACHMENT, world, 0);
        if (glCheckNamedFramebufferStatus(framebuffer, GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
            glNamedFramebufferTexture(framebuffer, GL_DEPTH_ATTACHMENT, 0, 0);
            throw new IllegalStateException("Incomplete shell depth framebuffer");
        }
        draw(0.0F);
    }

    void restore() {
        try {
            draw(1.0F);
        } finally {
            glNamedFramebufferTexture(framebuffer, GL_DEPTH_ATTACHMENT, 0, 0);
        }
    }

    private void draw(float depth) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            int oldDraw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
            int oldProgram = glGetInteger(GL_CURRENT_PROGRAM);
            int oldVao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
            int unit = glGetInteger(GL_ACTIVE_TEXTURE);
            int sampler0 = glGetIntegeri(GL_SAMPLER_BINDING, 0);
            int sampler1 = glGetIntegeri(GL_SAMPLER_BINDING, 1);
            int func = glGetInteger(GL_DEPTH_FUNC);
            boolean write = glGetBoolean(GL_DEPTH_WRITEMASK);
            boolean test = glIsEnabled(GL_DEPTH_TEST), cull = glIsEnabled(GL_CULL_FACE);
            boolean scissor = glIsEnabledi(GL_SCISSOR_TEST, 0), stencil = glIsEnabled(GL_STENCIL_TEST);
            boolean offset = glIsEnabled(GL_POLYGON_OFFSET_FILL);
            var polygon = stack.mallocInt(2);
            glGetIntegerv(GL_POLYGON_MODE, polygon);
            var viewport = stack.mallocFloat(4);
            glGetFloati_v(GL_VIEWPORT, 0, viewport);
            glActiveTexture(GL_TEXTURE0);
            int texture0 = glGetInteger(GL_TEXTURE_BINDING_2D);
            glActiveTexture(GL_TEXTURE1);
            int texture1 = glGetInteger(GL_TEXTURE_BINDING_2D);
            try {
                glBindTexture(GL_TEXTURE_2D, opaque);
                glActiveTexture(GL_TEXTURE0);
                glBindTexture(GL_TEXTURE_2D, original);
                glBindSampler(0, sampler);
                glBindSampler(1, sampler);
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
                glViewportIndexedf(0, region[0], region[1], region[2], region[3]);
                glEnable(GL_DEPTH_TEST);
                glDepthFunc(GL_ALWAYS);
                glDepthMask(true);
                glDisable(GL_CULL_FACE);
                glDisablei(GL_SCISSOR_TEST, 0);
                glDisable(GL_STENCIL_TEST);
                glDisable(GL_POLYGON_OFFSET_FILL);
                glPolygonMode(GL_FRONT_AND_BACK, GL_FILL);
                glBindVertexArray(vao);
                glUseProgram(program);
                glUniform4iv(0, region);
                glUniform1f(1, depth);
                glDrawArrays(GL_TRIANGLES, 0, 3);
            } finally {
                glUseProgram(oldProgram);
                glBindVertexArray(oldVao);
                glPolygonMode(GL_FRONT_AND_BACK, polygon.get(0));
                if (offset) glEnable(GL_POLYGON_OFFSET_FILL);
                if (stencil) glEnable(GL_STENCIL_TEST);
                if (scissor) glEnablei(GL_SCISSOR_TEST, 0);
                if (cull) glEnable(GL_CULL_FACE);
                glDepthMask(write);
                glDepthFunc(func);
                if (!test) glDisable(GL_DEPTH_TEST);
                glViewportIndexedfv(0, viewport);
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, oldDraw);
                glBindSampler(0, sampler0);
                glBindSampler(1, sampler1);
                glBindTexture(GL_TEXTURE_2D, texture0);
                glActiveTexture(GL_TEXTURE1);
                glBindTexture(GL_TEXTURE_2D, texture1);
                glActiveTexture(unit);
            }
        }
    }

    void close() {
        if (original != 0) glDeleteTextures(original);
        if (sampler != 0) glDeleteSamplers(sampler);
        if (framebuffer != 0) glDeleteFramebuffers(framebuffer);
        if (vao != 0) glDeleteVertexArrays(vao);
        if (program != 0) glDeleteProgram(program);
        original = sampler = framebuffer = vao = program = 0;
    }
}
