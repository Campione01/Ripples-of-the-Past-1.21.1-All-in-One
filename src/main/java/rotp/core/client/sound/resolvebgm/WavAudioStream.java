package rotp.core.client.sound.resolvebgm;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;

import net.minecraft.client.sounds.AudioStream;

/**
 * A WAV file as 16-bit PCM through the Java runtime's own javax.sound.sampled reader, converted when it holds another
 * sample size. Only {@link ResolveBgmStreams} loads this class, and only for a WAV file.
 */
final class WavAudioStream implements AudioStream {
	private final AudioInputStream audio;
	private final AudioFormat format;
	private final int frameBytes;

	private WavAudioStream(AudioInputStream audio, AudioFormat format) {
		this.audio = audio;
		this.format = format;
		this.frameBytes = 2 * format.getChannels();
	}

	/** {@code input} must support mark and reset, as the runtime's reader looks at the header first. */
	static WavAudioStream open(InputStream input) throws IOException {
		AudioInputStream source;
		try {
			source = AudioSystem.getAudioInputStream(input);
		}
		catch (UnsupportedAudioFileException e) {
			throw new IOException("Not a WAV file the Java runtime reads", e);
		}
		AudioFormat found = source.getFormat();
		AudioFormat pcm = new AudioFormat(found.getSampleRate(), 16, found.getChannels(), true, false);
		if (found.matches(pcm)) {
			return new WavAudioStream(source, pcm);
		}
		try {
			return new WavAudioStream(AudioSystem.getAudioInputStream(pcm, source), pcm);
		}
		catch (IllegalArgumentException e) {
			source.close();
			throw new IOException("No conversion of " + found + " to 16-bit PCM", e);
		}
	}

	@Override
	public AudioFormat getFormat() {
		return format;
	}

	@Override
	public ByteBuffer read(int size) throws IOException {
		byte[] bytes = new byte[Math.max(frameBytes, size - size % frameBytes)];
		int filled = 0;
		while (filled < bytes.length) {
			int read = audio.read(bytes, filled, bytes.length - filled);
			if (read <= 0) {
				break;
			}
			filled += read;
		}
		filled -= filled % frameBytes;
		ByteBuffer out = ByteBuffer.allocateDirect(filled).order(ByteOrder.LITTLE_ENDIAN);
		out.put(bytes, 0, filled).flip();
		return out;
	}

	@Override
	public void close() throws IOException {
		audio.close();
	}
}
