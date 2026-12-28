package rotp.addons.kingcrimson.client.gl;

import static org.lwjgl.opengl.GL33C.*;

import java.lang.ref.Reference;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * King Crimson's only way to upload a texture from client memory. Vanilla's NativeImage.upload sets GL_UNPACK_ROW_LENGTH,
 * GL_UNPACK_SKIP_PIXELS and GL_UNPACK_SKIP_ROWS for every sprite and glyph it uploads and leaves them set (a resource
 * reload uploads every atlas between two frames; the Unicode font uploads new glyphs at any time), so a raw glTexImage or
 * glTexSubImage that trusts the defaults reads its pixels from past the end of its own buffer and the driver dies there.
 * Each upload here first checks that its buffer holds every byte the given size, format, type and row alignment read (a
 * short one is refused, with one WARN per kind of upload, and the texture is left as it was), then runs with no unpack
 * buffer bound and the default unpacking, and puts back the state it found. Uploads of a null pointer (storage only, they
 * read nothing) need none of this and stay where they are; a source contract keeps every other upload inside this class.
 * The caller's buffer stays reachable until its upload returns: compiled code may let go of it once its address is
 * taken, and a buffer from ByteBuffer.allocateDirect frees its memory when it is collected.
 */
@OnlyIn(Dist.CLIENT)
public final class GlUnpack {
    private static final Logger LOGGER = LoggerFactory.getLogger(GlUnpack.class);
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    private GlUnpack() {}

    /** The GL calls this class makes, so a contract can run the whole sequence without a GL context. */
    interface Backend {
        int getInteger(int pname);

        void pixelStore(int pname, int value);

        void bindUnpackBuffer(int buffer);

        void texImage2D(int target, int level, int internal, int w, int h, int format, int type, Buffer data);

        void texSubImage2D(int target, int level, int x, int y, int w, int h, int format, int type, Buffer data);

        void texImage3D(int target, int level, int internal, int w, int h, int d, int format, int type, Buffer data);

        void warn(String message);
    }

    /** glTexImage2D with a pixel buffer; false (nothing uploaded) when the buffer is shorter than the image. */
    public static boolean texImage2D(int target, int level, int internal, int w, int h, int format, int type, Buffer data,
            int alignment) {
        return texImage2D(Lwjgl.INSTANCE, target, level, internal, w, h, format, type, data, alignment);
    }

    /** glTexSubImage2D with a pixel buffer; false (nothing uploaded) when the buffer is shorter than the region. */
    public static boolean texSubImage2D(int target, int level, int x, int y, int w, int h, int format, int type,
            Buffer data, int alignment) {
        return texSubImage2D(Lwjgl.INSTANCE, target, level, x, y, w, h, format, type, data, alignment);
    }

    /** glTexImage3D with a pixel buffer; false (nothing uploaded) when the buffer is shorter than the volume. */
    public static boolean texImage3D(int target, int level, int internal, int w, int h, int d, int format, int type,
            Buffer data, int alignment) {
        return texImage3D(Lwjgl.INSTANCE, target, level, internal, w, h, d, format, type, data, alignment);
    }

    static boolean texImage2D(Backend gl, int target, int level, int internal, int w, int h, int format, int type,
            Buffer data, int alignment) {
        if (!holds(gl, data, w, h, 1, format, type, alignment, "texImage2D", target)) {
            return false;
        }
        try {
            unpacking(gl, alignment, () -> gl.texImage2D(target, level, internal, w, h, format, type, data));
        } finally {
            Reference.reachabilityFence(data);
        }
        return true;
    }

    static boolean texSubImage2D(Backend gl, int target, int level, int x, int y, int w, int h, int format, int type,
            Buffer data, int alignment) {
        if (!holds(gl, data, w, h, 1, format, type, alignment, "texSubImage2D", target)) {
            return false;
        }
        try {
            unpacking(gl, alignment, () -> gl.texSubImage2D(target, level, x, y, w, h, format, type, data));
        } finally {
            Reference.reachabilityFence(data);
        }
        return true;
    }

    static boolean texImage3D(Backend gl, int target, int level, int internal, int w, int h, int d, int format, int type,
            Buffer data, int alignment) {
        if (!holds(gl, data, w, h, d, format, type, alignment, "texImage3D", target)) {
            return false;
        }
        try {
            unpacking(gl, alignment, () -> gl.texImage3D(target, level, internal, w, h, d, format, type, data));
        } finally {
            Reference.reachabilityFence(data);
        }
        return true;
    }

    /**
     * The bytes an upload of w x h x d pixels reads with the default unpacking at this row alignment: every row but the
     * last padded to the alignment; -1 for a format or type this class does not know.
     */
    public static long bytesRead(int w, int h, int d, int format, int type, int alignment) {
        int components = switch (format) {
            case GL_RED, GL_GREEN, GL_BLUE, GL_RED_INTEGER, GL_DEPTH_COMPONENT -> 1;
            case GL_RG, GL_RG_INTEGER -> 2;
            case GL_RGB, GL_BGR, GL_RGB_INTEGER -> 3;
            case GL_RGBA, GL_BGRA, GL_RGBA_INTEGER -> 4;
            default -> -1;
        };
        int size = switch (type) {
            case GL_UNSIGNED_BYTE, GL_BYTE -> 1;
            case GL_UNSIGNED_SHORT, GL_SHORT, GL_HALF_FLOAT -> 2;
            case GL_UNSIGNED_INT, GL_INT, GL_FLOAT -> 4;
            default -> -1;
        };
        if (components < 0 || size < 0 || w < 0 || h < 0 || d < 0 || alignment <= 0) {
            return -1;
        }
        if (w == 0 || h == 0 || d == 0) {
            return 0;
        }
        long row = (long) w * components * size;
        long stride = (row + alignment - 1) / alignment * alignment;
        return stride * ((long) h * d - 1) + row;
    }

    private static long bytes(Buffer data) {
        int shift = data instanceof ByteBuffer ? 0 : data instanceof ShortBuffer ? 1
                : data instanceof FloatBuffer || data instanceof IntBuffer ? 2 : -1;
        return shift < 0 || !data.isDirect() ? -1 : (long) data.remaining() << shift;
    }

    private static boolean holds(Backend gl, Buffer data, int w, int h, int d, int format, int type, int alignment,
            String call, int target) {
        long needed = bytesRead(w, h, d, format, type, alignment);
        long held = data == null ? -1 : bytes(data);
        if (needed >= 0 && held >= needed) {
            return true;
        }
        String kind = call + " " + target + " " + w + "x" + h + "x" + d + " " + format + "/" + type;
        if (WARNED.add(kind)) {
            gl.warn("King Crimson GL: refused a " + kind + " upload: the buffer holds " + held + " bytes, the upload reads "
                    + needed + " (format " + format + ", type " + type + ", alignment " + alignment
                    + "); the texture keeps what it had");
        }
        return false;
    }

    /** Runs {@code upload} with the default unpacking at {@code alignment}, then restores what it found. */
    private static void unpacking(Backend gl, int alignment, Runnable upload) {
        int buffer = gl.getInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
        int[] found = {gl.getInteger(GL_UNPACK_ALIGNMENT), gl.getInteger(GL_UNPACK_ROW_LENGTH),
                gl.getInteger(GL_UNPACK_SKIP_ROWS), gl.getInteger(GL_UNPACK_SKIP_PIXELS),
                gl.getInteger(GL_UNPACK_IMAGE_HEIGHT), gl.getInteger(GL_UNPACK_SKIP_IMAGES)};
        gl.bindUnpackBuffer(0);
        gl.pixelStore(GL_UNPACK_ALIGNMENT, alignment);
        gl.pixelStore(GL_UNPACK_ROW_LENGTH, 0);
        gl.pixelStore(GL_UNPACK_SKIP_ROWS, 0);
        gl.pixelStore(GL_UNPACK_SKIP_PIXELS, 0);
        gl.pixelStore(GL_UNPACK_IMAGE_HEIGHT, 0);
        gl.pixelStore(GL_UNPACK_SKIP_IMAGES, 0);
        try {
            upload.run();
        } finally {
            gl.bindUnpackBuffer(buffer);
            gl.pixelStore(GL_UNPACK_ALIGNMENT, found[0]);
            gl.pixelStore(GL_UNPACK_ROW_LENGTH, found[1]);
            gl.pixelStore(GL_UNPACK_SKIP_ROWS, found[2]);
            gl.pixelStore(GL_UNPACK_SKIP_PIXELS, found[3]);
            gl.pixelStore(GL_UNPACK_IMAGE_HEIGHT, found[4]);
            gl.pixelStore(GL_UNPACK_SKIP_IMAGES, found[5]);
        }
    }

    /** The real calls: plain LWJGL on the current context. */
    private static final class Lwjgl implements Backend {
        static final Lwjgl INSTANCE = new Lwjgl();

        @Override
        public int getInteger(int pname) {
            return glGetInteger(pname);
        }

        @Override
        public void pixelStore(int pname, int value) {
            glPixelStorei(pname, value);
        }

        @Override
        public void bindUnpackBuffer(int buffer) {
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, buffer);
        }

        @Override
        public void texImage2D(int target, int level, int internal, int w, int h, int format, int type, Buffer data) {
            nglTexImage2D(target, level, internal, w, h, 0, format, type, MemoryUtil.memAddress(data));
        }

        @Override
        public void texSubImage2D(int target, int level, int x, int y, int w, int h, int format, int type, Buffer data) {
            nglTexSubImage2D(target, level, x, y, w, h, format, type, MemoryUtil.memAddress(data));
        }

        @Override
        public void texImage3D(int target, int level, int internal, int w, int h, int d, int format, int type,
                Buffer data) {
            nglTexImage3D(target, level, internal, w, h, d, 0, format, type, MemoryUtil.memAddress(data));
        }

        @Override
        public void warn(String message) {
            LOGGER.warn(message);
        }
    }
}
