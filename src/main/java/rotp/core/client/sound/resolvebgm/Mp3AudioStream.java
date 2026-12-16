package rotp.core.client.sound.resolvebgm;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import javax.sound.sampled.AudioFormat;

import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.BitstreamException;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.DecoderException;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;
import net.minecraft.client.sounds.AudioStream;

/** An MP3 file as 16-bit PCM, decoded one MPEG frame at a time by JLayer as the sound engine asks for more. */
final class Mp3AudioStream implements AudioStream {
	private final InputStream input;
	private final Bitstream bits;
	private final Decoder decoder = new Decoder();
	private final AudioFormat format;
	private short[] samples = new short[0];
	private int length;
	private int position;
	private boolean ended;

	Mp3AudioStream(InputStream input) throws IOException {
		this.input = input;
		this.bits = new Bitstream(input);
		// the format is the first frame's: the engine asks for it before it reads anything
		if (!decodeNext()) {
			throw new IOException("No MPEG audio frame in the file");
		}
		format = new AudioFormat(decoder.getOutputFrequency(), 16, decoder.getOutputChannels(), true, false);
	}

	private boolean decodeNext() throws IOException {
		try {
			Header header = bits.readFrame();
			if (header == null) {
				return false;
			}
			SampleBuffer frame = (SampleBuffer) decoder.decodeFrame(header, bits);
			bits.closeFrame();
			samples = frame.getBuffer();
			length = frame.getBufferLength();
			position = 0;
			return true;
		}
		catch (BitstreamException | DecoderException e) {
			throw new IOException("Undecodable MPEG frame", e);
		}
		catch (RuntimeException e) {
			// JLayer can run off its tables on a damaged frame
			throw new IOException("Undecodable MPEG frame", e);
		}
	}

	@Override
	public AudioFormat getFormat() {
		return format;
	}

	@Override
	public ByteBuffer read(int size) throws IOException {
		int frameBytes = 2 * format.getChannels();
		ByteBuffer out = ByteBuffer.allocateDirect(Math.max(frameBytes, size - size % frameBytes)).order(ByteOrder.LITTLE_ENDIAN);
		while (out.remaining() >= 2) {
			if (position >= length) {
				if (ended) {
					break;
				}
				try {
					if (!decodeNext()) {
						ended = true;
						break;
					}
				}
				catch (IOException e) {
					// a damaged frame later on ends the music there instead of failing every read after it
					ended = true;
					if (out.position() == 0) {
						throw e;
					}
					break;
				}
				continue;
			}
			int count = Math.min(length - position, out.remaining() / 2);
			for (int i = 0; i < count; i++) {
				out.putShort(samples[position++]);
			}
		}
		out.flip();
		return out;
	}

	@Override
	public void close() throws IOException {
		try {
			bits.close();
		}
		catch (BitstreamException e) {
			throw new IOException(e);
		}
		finally {
			input.close();
		}
	}
}
