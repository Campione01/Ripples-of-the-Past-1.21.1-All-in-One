package rotp.core.subsystems.history.image;

import java.util.function.Consumer;

import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;

/** Owned by a single server thread. Only the immutable bytes are shared, never the mutable index of an image. */
public final class HistoryImagePool {
	private final ObjectOpenHashSet<Entry> contents = new ObjectOpenHashSet<>();
	private long ownBytes;
	private long chainBytes;
	private long uniqueBytes;

	private static final class Entry {
		final TagBytes data;
		int own;
		int chained;

		Entry(TagBytes data) {
			this.data = data;
		}

		@Override
		public int hashCode() {
			return data.contentHash();
		}

		@Override
		public boolean equals(Object other) {
			return this == other || other instanceof Entry entry && data.sameBytes(entry.data);
		}
	}

	public long ownBytes() {
		return ownBytes;
	}

	public long chainBytes() {
		return chainBytes;
	}

	public long uniqueBytes() {
		return uniqueBytes;
	}

	private boolean empty() {
		return contents.isEmpty() && uniqueBytes == 0 && ownBytes == 0 && chainBytes == 0;
	}

	private String imbalance() {
		return "Unreleased history images: " + contents.size() + ", bytes: unique=" + uniqueBytes
				+ ", own=" + ownBytes + ", chain=" + chainBytes;
	}

	public void checkEmpty() {
		if (!empty()) throw new IllegalStateException(imbalance());
	}

	/** Called only after the last session closes. No image should outlive this server. */
	public void finish(boolean strict, Consumer<String> report) {
		if (empty()) return;
		String message = imbalance();
		contents.clear();
		uniqueBytes = ownBytes = chainBytes = 0L;
		if (strict) throw new IllegalStateException(message);
		report.accept(message);
	}

	/** Distinct bytes of one chain, even if another chain also holds them. */
	public static final class ChainImages {
		private final Reference2IntOpenHashMap<Entry> counts = new Reference2IntOpenHashMap<>();
		private long bytes;

		public long bytes() {
			return bytes;
		}

		private void add(Entry entry) {
			if (counts.addTo(entry, 1) == 0) bytes += entry.data.size();
		}

		private void remove(Entry entry) {
			if (last(counts, entry)) bytes -= entry.data.size();
		}
	}

	private static boolean last(Reference2IntOpenHashMap<Entry> counts, Entry entry) {
		int count = counts.getInt(entry);
		if (count <= 0) throw new IllegalStateException("Unowned history image");
		if (count == 1) counts.removeInt(entry);
		else counts.put(entry, count - 1);
		return count == 1;
	}

	public final class SessionImageRefs implements AutoCloseable {
		private final Reference2IntOpenHashMap<Entry> held = new Reference2IntOpenHashMap<>();
		private ChainImages chain;
		private long bytes;
		private boolean closed;

		public SessionImageRefs(ChainImages chain) {
			this.chain = chain;
		}

		public long bytes() {
			return bytes;
		}

		public TagBytes retain(TagBytes data) {
			if (closed) throw new IllegalStateException("Closed history sample");
			Entry entry = contents.addOrGet(new Entry(data));
			if (held.addTo(entry, 1) == 0) {
				int size = data.size();
				bytes += size;
				if (entry.own == 0 && entry.chained == 0) uniqueBytes += size;
				if (chain != null) {
					chain.add(entry);
					if (entry.chained++ == 0) chainBytes += size;
				}
				else if (entry.own++ == 0) ownBytes += size;
			}
			return entry.data;
		}

		public void release(TagBytes data) {
			Entry entry = contents.get(new Entry(data));
			if (entry == null || entry.data != data) throw new IllegalStateException("Unknown history image");
			if (last(held, entry)) drop(entry);
		}

		private void removeChained(Entry entry) {
			chain.remove(entry);
			if (--entry.chained == 0) chainBytes -= entry.data.size();
		}

		private void drop(Entry entry) {
			int size = entry.data.size();
			bytes -= size;
			if (chain != null) removeChained(entry);
			else if (--entry.own == 0) ownBytes -= size;
			if (entry.own == 0 && entry.chained == 0) {
				contents.remove(entry);
				uniqueBytes -= size;
			}
		}

		public long reclaimableChainBytes() {
			long released = 0L;
			for (Entry entry : held.keySet()) {
				if (entry.chained == 1) released += entry.data.size();
			}
			return released;
		}

		public long additionalOwnBytes() {
			long additional = 0L;
			for (Entry entry : held.keySet()) {
				if (entry.own == 0) additional += entry.data.size();
			}
			return additional;
		}

		public void transferToOwn() {
			if (chain == null || closed) throw new IllegalStateException("Invalid history landing");
			for (Entry entry : held.keySet()) {
				if (entry.own++ == 0) ownBytes += entry.data.size();
				removeChained(entry);
			}
			chain = null;
		}

		@Override
		public void close() {
			if (closed) return;
			closed = true;
			for (Entry entry : held.keySet()) drop(entry);
			held.clear();
			held.trim();
			chain = null;
		}
	}
}
