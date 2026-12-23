package rotp.core.subsystems.history.image;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

/**
 * Saved data kept as its serialized bytes: a fifth to a tenth of the heap a tag tree takes, and the unit the session's
 * memory cap counts.
 */
public final class TagBytes {
	private final byte[] bytes;
	private int contentHash;

	int contentHash() {
		if (contentHash == 0) {
			int hash = Arrays.hashCode(bytes);
			contentHash = hash != 0 ? hash : 1;
		}
		return contentHash;
	}

	private TagBytes(byte[] bytes) {
		this.bytes = bytes;
	}

	public static TagBytes of(CompoundTag tag) {
		ByteArrayOutputStream out = new ByteArrayOutputStream(512);
		try (DataOutputStream data = new DataOutputStream(out)) {
			NbtIo.write(tag, data);
		}
		catch (IOException exception) {
			throw new UncheckedIOException(exception);
		}
		return new TagBytes(out.toByteArray());
	}

	public static TagBytes ofRaw(byte[] bytes) {
		return new TagBytes(bytes.clone());
	}

	public CompoundTag decode() {
		try (DataInputStream data = new DataInputStream(new ByteArrayInputStream(bytes))) {
			return NbtIo.read(data, NbtAccounter.unlimitedHeap());
		}
		catch (IOException exception) {
			throw new UncheckedIOException(exception);
		}
	}

	public int size() {
		return bytes.length;
	}

	/** Whether these bytes stand in it somewhere: a name of plain letters that is not there is in none of its tags. */
	public boolean contains(byte[] part) {
		for (int start = 0; start <= bytes.length - part.length; start++) {
			if (bytes[start] == part[0] && Arrays.equals(bytes, start, start + part.length, part, 0, part.length)) {
				return true;
			}
		}
		return false;
	}

	public byte[] raw() {
		return bytes.clone();
	}

	public boolean sameBytes(TagBytes other) {
		return Arrays.equals(bytes, other.bytes);
	}

	/**
	 * Whether both hold the same data. Equal bytes say yes at once; unequal bytes can still be the same data written in
	 * another key order, so the tags decide.
	 */
	public boolean sameData(TagBytes other) {
		return Arrays.equals(bytes, other.bytes) || decode().equals(other.decode());
	}

	public boolean sameData(CompoundTag other) {
		return decode().equals(other);
	}
}
