package rotp.core.client.sound.resolvebgm;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ServiceConfigurationError;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

import javax.sound.sampled.AudioFormat;

import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.JOrbisAudioStream;
import rotp.core.core.JojoMod;

/**
 * The player's files as the sound engine reads a streamed sound: 16-bit PCM, a little at a time, so a file is never
 * whole in memory. OGG through Minecraft's own decoder, WAV through the Java runtime's, MP3 through JLayer.
 */
public final class ResolveBgmStreams {
	private static final int READ_AHEAD = 64 * 1024;

	private ResolveBgmStreams() {}

	/** A file's stream; a looping one opens the file again at its end. */
	public static AudioStream open(Path file, boolean looping) throws IOException {
		AudioStream first = openOnce(file);
		return looping ? new LoopingFile(file, first) : first;
	}

	/**
	 * The file's stream, opened on {@code executor}. When it cannot be, {@code failed} runs once and {@code fallback}'s stream
	 * plays instead (the Stand's own OST), or, when it gives null or fails as well, a stream with no sound in it.
	 */
	public static CompletableFuture<AudioStream> openOr(Path file, boolean looping, Executor executor, Runnable failed,
			Supplier<CompletableFuture<AudioStream>> fallback) {
		return CompletableFuture.supplyAsync(() -> {
			try {
				return open(file, looping);
			}
			catch (IOException e) {
				throw new CompletionException(e);
			}
		}, executor).exceptionallyCompose(error -> {
			JojoMod.LOGGER.warn("Cannot play the Resolve music file {}", file.getFileName(), error);
			failed.run();
			CompletableFuture<AudioStream> other = fallback.get();
			// the engine plays a stream only once it arrives: a failed future would keep its channel, one of eight, for good
			return other != null ? other : CompletableFuture.completedFuture(new Silence());
		}).exceptionally(error -> {
			// the Stand's OST failed too (a resource pack's track that does not decode)
			JojoMod.LOGGER.warn("Cannot play the Stand's OST in place of the Resolve music file {}", file.getFileName(), error);
			return new Silence();
		});
	}

	/** No sound, ended from its start: the engine plays it, it stops at once and its channel is free again. */
	static final class Silence implements AudioStream {
		private static final AudioFormat FORMAT = new AudioFormat(44100, 16, 1, true, false);

		@Override
		public AudioFormat getFormat() {
			return FORMAT;
		}

		@Override
		public ByteBuffer read(int size) {
			return ByteBuffer.allocateDirect(0);
		}

		@Override
		public void close() {}
	}

	static AudioStream openOnce(Path file) throws IOException {
		ResolveBgmChoice.Format format = ResolveBgmChoice.formatOf(file.getFileName().toString());
		if (format == null) {
			throw new IOException("Not a format the Resolve music plays: " + file.getFileName());
		}
		InputStream input = new BufferedInputStream(Files.newInputStream(file), READ_AHEAD);
		AudioStream stream = null;
		try {
			stream = switch (format) {
				case OGG -> new JOrbisAudioStream(input);
				case WAV -> wav(input);
				case MP3 -> new Mp3AudioStream(input);
			};
			checkPlayable(stream.getFormat());
			return stream;
		}
		catch (IOException | RuntimeException e) {
			if (stream != null) {
				stream.close();
			}
			input.close();
			throw e instanceof IOException io ? io : new IOException("Cannot decode " + file.getFileName(), e);
		}
	}

	private static AudioStream wav(InputStream input) throws IOException {
		try {
			return WavAudioStream.open(input);
		}
		// the runtime's sound readers are a part of Java a trimmed runtime may lack: then only WAV is refused
		catch (LinkageError | ServiceConfigurationError e) {
			throw new IOException("This Java runtime reads no WAV files", e);
		}
	}

	// what OpenAL takes: 16-bit PCM in one or two channels (a 5.1 file would fail on the sound thread instead)
	private static void checkPlayable(AudioFormat format) throws IOException {
		if (format.getChannels() < 1 || format.getChannels() > 2 || format.getSampleSizeInBits() != 16 || format.getSampleRate() <= 0) {
			throw new IOException("Unplayable audio format " + format);
		}
	}

	// the file again from its start at its end, where a looping vanilla stream would keep the whole file in memory
	private static final class LoopingFile implements AudioStream {
		private final Path file;
		private final AudioFormat format;
		private AudioStream stream;
		private boolean ended;

		LoopingFile(Path file, AudioStream first) {
			this.file = file;
			this.stream = first;
			this.format = first.getFormat();
		}

		@Override
		public AudioFormat getFormat() {
			return format;
		}

		@Override
		public ByteBuffer read(int size) throws IOException {
			if (ended) {
				return ByteBuffer.allocateDirect(0);
			}
			ByteBuffer bytes = stream.read(size);
			if (bytes.hasRemaining()) {
				return bytes;
			}
			stream.close();
			try {
				stream = openOnce(file);
			}
			catch (IOException e) {
				// gone or broken since it started: the music ends here
				ended = true;
				return bytes;
			}
			if (!stream.getFormat().matches(format)) {
				ended = true;
				return bytes;
			}
			bytes = stream.read(size);
			// a file with no sound in it would loop on nothing
			ended = !bytes.hasRemaining();
			return bytes;
		}

		@Override
		public void close() throws IOException {
			stream.close();
		}
	}
}
