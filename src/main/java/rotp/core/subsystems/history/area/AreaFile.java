package rotp.core.subsystems.history.area;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.Deflater;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.neoforged.neoforge.common.IOUtilities;

/** A file of a noted place or of a write: a small header that can be read alone, then everything else, packed. */
final class AreaFile {
	private static final int BUFFER_BYTES = 1 << 16;

	private AreaFile() {}

	/** The whole file is there and on the disk when this returns; if it throws, there is no new file. */
	static void write(Path file, AreaHeader header, CompoundTag body) throws IOException {
		Files.createDirectories(file.getParent());
		IOUtilities.atomicWrite(file, out -> {
			DataOutputStream plain = new DataOutputStream(new BufferedOutputStream(out, BUFFER_BYTES));
			NbtIo.write(header.save(), plain);
			plain.flush();
			// closing ends the packing only: the stream given here keeps the file open until it is on the disk
			try (DataOutputStream packed = new DataOutputStream(new BufferedOutputStream(new FastGzip(out), BUFFER_BYTES))) {
				NbtIo.write(body, packed);
			}
		});
	}

	static AreaHeader readHeader(Path file) throws IOException {
		try (DataInputStream in = open(file)) {
			return AreaHeader.load(NbtIo.read(in, NbtAccounter.unlimitedHeap()));
		}
		catch (RuntimeException exception) {
			throw new IOException("Damaged or unknown header in " + file, exception);
		}
	}

	static CompoundTag readBody(Path file) throws IOException {
		try (DataInputStream in = open(file)) {
			NbtIo.read(in, NbtAccounter.unlimitedHeap());
			return NbtIo.read(new DataInputStream(new BufferedInputStream(new GZIPInputStream(in, BUFFER_BYTES),
					BUFFER_BYTES)), NbtAccounter.unlimitedHeap());
		}
		catch (RuntimeException exception) {
			throw new IOException("Damaged file " + file, exception);
		}
	}

	private static DataInputStream open(Path file) throws IOException {
		return new DataInputStream(new BufferedInputStream(Files.newInputStream(file), BUFFER_BYTES));
	}

	/** Written on the server thread, so packed quickly rather than tightly. */
	private static final class FastGzip extends GZIPOutputStream {
		private FastGzip(OutputStream out) throws IOException {
			super(out, BUFFER_BYTES);
			def.setLevel(Deflater.BEST_SPEED);
		}
	}
}
