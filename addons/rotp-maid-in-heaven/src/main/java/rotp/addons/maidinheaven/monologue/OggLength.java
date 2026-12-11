package rotp.addons.maidinheaven.monologue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * The length of an Ogg Vorbis file (plain Java): channels and sample rate from the Vorbis identification header on the
 * first page, the sample count from the granule position of the last page of that stream.
 */
public final class OggLength {
    public static final int MAX_BYTES = 8 * 1024 * 1024;

    public record Info(int channels, int sampleRate, long samples) {
        public long millis() {
            return sampleRate > 0 ? samples * 1000L / sampleRate : -1L;
        }

        public boolean mono() {
            return channels == 1;
        }
    }

    private OggLength() {}

    public static Optional<Info> read(InputStream stream) throws IOException {
        byte[] data = stream.readNBytes(MAX_BYTES + 1);
        return data.length > MAX_BYTES ? Optional.empty() : read(data);
    }

    public static Optional<Info> read(byte[] data) {
        int channels = -1;
        int rate = -1;
        long serial = Long.MIN_VALUE;
        long granule = -1L;
        int at = 0;
        while (at + 27 <= data.length) {
            if (data[at] != 'O' || data[at + 1] != 'g' || data[at + 2] != 'g' || data[at + 3] != 'S') {
                return Optional.empty();
            }
            long pageGranule = le(data, at + 6, 8);
            long pageSerial = le(data, at + 14, 4);
            int segments = data[at + 26] & 0xFF;
            int bodyAt = at + 27 + segments;
            if (bodyAt > data.length) {
                return Optional.empty();
            }
            int bodySize = 0;
            for (int i = 0; i < segments; i++) {
                bodySize += data[at + 27 + i] & 0xFF;
            }
            if (bodyAt + bodySize > data.length) {
                return Optional.empty();
            }
            if (serial == Long.MIN_VALUE) {
                // the identification header: packet type 1, "vorbis", version, channels, rate
                if (bodySize < 16 || data[bodyAt] != 1
                        || !"vorbis".equals(new String(data, bodyAt + 1, 6, StandardCharsets.US_ASCII))) {
                    return Optional.empty();
                }
                serial = pageSerial;
                channels = data[bodyAt + 11] & 0xFF;
                rate = (int) le(data, bodyAt + 12, 4);
            }
            else if (pageSerial == serial && pageGranule != -1L) {
                granule = pageGranule;
            }
            at = bodyAt + bodySize;
        }
        return channels > 0 && rate > 0 && granule > 0
                ? Optional.of(new Info(channels, rate, granule)) : Optional.empty();
    }

    private static long le(byte[] data, int at, int length) {
        long value = 0L;
        for (int i = length - 1; i >= 0; i--) {
            value = value << 8 | data[at + i] & 0xFFL;
        }
        return value;
    }
}
