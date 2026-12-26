package rotp.core.subsystems.fate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.api.fate.FateClip;
import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.FateNode;
import rotp.core.api.fate.Ledger;
import rotp.core.api.fate.LedgerRecording;
import rotp.core.api.fate.LedgerRequest;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.WholeWorldSession;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/**
 * A ledger being written. Changes of the same subject and kind within {@link #COALESCE_TICKS} ticks become one node at
 * the last of them with the final result, so a barrage is one injury and a node is a moment somebody can see.
 */
final class LedgerRecordingImpl implements LedgerRecording {
	static final int COALESCE_TICKS = 10;
	/** An injury of this much health, or of this share of the subject's maximum, is a moment worth a phantom. */
	static final float LARGE_INJURY = 4.0F;
	static final float LARGE_INJURY_SHARE = 0.2F;

	private final FateRuntime runtime;
	private final LedgerRequest request;
	private final UUID id = UUID.randomUUID();
	private final List<FateNode> nodes = new ArrayList<>();
	/** Mod data paths that turned out to change all the time: the subject's own process, not nodes. */
	private final Set<String> continuous = new HashSet<>();
	private long landing;
	private long bytes;
	private boolean open = true;
	private boolean waiting;
	private Detail detail = Detail.FULL;

	LedgerRecordingImpl(FateRuntime runtime, LedgerRequest request) {
		this.runtime = runtime;
		this.request = request;
		this.landing = runtime.gameTime();
	}

	@Override
	public UUID id() {
		return id;
	}

	@Override
	public ResourceLocation source() {
		return request.source();
	}

	@Nullable
	HistorySession reach() {
		return request.reach();
	}

	@Override
	public boolean open() {
		return open;
	}

	@Override
	public int offset() {
		return (int) Math.max(0L, runtime.gameTime() - landing);
	}

	@Override
	public int nodes() {
		return nodes.size();
	}

	@Override
	public long bytes() {
		return bytes;
	}

	@Override
	public Detail detail() {
		return detail;
	}

	/** Whether a change that happens now becomes a node. */
	boolean takes() {
		return open && !waiting && detail != Detail.STOPPED;
	}

	/** Players everywhere; creatures where the session reaches. */
	boolean follows(LivingEntity subject) {
		if (FateRuntime.isRealPlayer(subject)) {
			return true;
		}
		if (!(subject instanceof Mob) || subject.getType().is(FateLedger.EXEMPT)) {
			return false;
		}
		WholeWorldSession reach = request.reach();
		return reach == null || reach.reaches(subject.level().dimension(), subject.chunkPosition());
	}

	/** Whether the session's rewind puts a block back: a use of a block it does not reach still stands. */
	boolean reaches(ResourceKey<Level> dimension, BlockPos pos) {
		WholeWorldSession reach = request.reach();
		return reach == null || reach.reaches(dimension, new ChunkPos(pos));
	}

	// ---- nodes

	/** @param clipOf the subject, if this kind of node may carry a clip */
	void add(FateNode raw, @Nullable LivingEntity clipOf) {
		FateNode node = raw.at(offset());
		String key = coalesceKey(node);
		if (key != null) {
			for (int index = nodes.size() - 1; index >= 0; index--) {
				FateNode earlier = nodes.get(index);
				if (node.offset() - earlier.offset() > COALESCE_TICKS) {
					break;
				}
				if (Objects.equals(earlier.subject(), node.subject()) && key.equals(coalesceKey(earlier))) {
					if (node.kind().equals(FateKinds.BLOCK_USE) && !BlockUses.sameKind(earlier.payload(), node.payload())) {
						break;
					}
					nodes.remove(index);
					bytes -= earlier.bytes();
					node = merge(earlier, node);
					break;
				}
			}
			if (node.kind().equals(FateKinds.BLOCK_USE) && BlockUses.empty(node.payload())) {
				// what he put in he took out again: no use is left
				return;
			}
		}
		if (clipOf != null && node.clip() == null && detail == Detail.FULL && wantsClip(node)) {
			node = node.withClip(runtime.ring.take(clipOf));
		}
		nodes.add(node);
		bytes += node.bytes();
	}

	/** A node of the ledger coming due in this loop: recorded again as itself, at the moment it came due. */
	void reapplied(FateNode node, @Nullable LivingEntity subject) {
		FateNode copy = node.at(offset());
		if (copy.clip() != null) {
			// the moment as it came this time, not the one of a loop that is gone
			copy = copy.withClip(detail == Detail.FULL && subject != null ? runtime.ring.take(subject) : null);
		}
		nodes.add(copy);
		bytes += copy.bytes();
	}

	private static boolean wantsClip(FateNode node) {
		if (node.kind().equals(FateKinds.DEATH)) {
			return true;
		}
		if (!node.kind().equals(FateKinds.INJURY)) {
			return false;
		}
		float lost = node.payload().getFloat("Lost");
		float max = node.payload().getFloat("MaxHealth");
		return lost >= LARGE_INJURY || (max > 0.0F && lost >= max * LARGE_INJURY_SHARE);
	}

	@Nullable
	private static String coalesceKey(FateNode node) {
		ResourceLocation kind = node.kind();
		CompoundTag payload = node.payload();
		if (kind.equals(FateKinds.INJURY)) {
			return kind.getPath() + hit(payload);
		}
		if (kind.equals(FateKinds.HELP) || kind.equals(FateKinds.EXPERIENCE_SPENT)) {
			return kind.getPath();
		}
		if (kind.equals(FateKinds.EFFECT_GAINED) || kind.equals(FateKinds.EFFECT_LOST)) {
			return kind.getPath() + '|' + payload.getString("Effect") + hit(payload);
		}
		if (kind.equals(FateKinds.ITEMS_USED)) {
			return kind.getPath() + '|' + payload.getString("How") + '|' + payload.getCompound("Item");
		}
		if (kind.equals(FateKinds.DURABILITY)) {
			return kind.getPath() + '|' + payload.getString("Role") + '|' + payload.getString("Item");
		}
		if (kind.equals(FateKinds.MOD_DATA)) {
			return kind.getPath() + '|' + payload.getString("Attachment");
		}
		if (kind.equals(FateKinds.BLOCK_USE)) {
			return kind.getPath() + '|' + payload.getString("Dimension") + '|' + payload.getInt("X") + ','
					+ payload.getInt("Y") + ',' + payload.getInt("Z");
		}
		return null;
	}

	// what a declared attack recorded is a part of its hit: it stands apart from what other hits recorded
	private static String hit(CompoundTag payload) {
		return payload.contains(FateKinds.HIT) ? "|" + payload.getLong(FateKinds.HIT) : "";
	}

	// the later result stands; amounts used up add
	private static FateNode merge(FateNode earlier, FateNode later) {
		ResourceLocation kind = later.kind();
		CompoundTag payload = later.payload().copy();
		if (kind.equals(FateKinds.INJURY)) {
			payload.putFloat("Lost", earlier.payload().getFloat("Lost") + later.payload().getFloat("Lost"));
		}
		else if (kind.equals(FateKinds.ITEMS_USED)) {
			payload.putInt("Count", earlier.payload().getInt("Count") + later.payload().getInt("Count"));
		}
		else if (kind.equals(FateKinds.DURABILITY)) {
			payload.putInt("Damage", earlier.payload().getInt("Damage") + later.payload().getInt("Damage"));
		}
		else if (kind.equals(FateKinds.EXPERIENCE_SPENT)) {
			payload.putInt("Levels", earlier.payload().getInt("Levels") + later.payload().getInt("Levels"));
		}
		else if (kind.equals(FateKinds.MOD_DATA)) {
			mergeModData(earlier.payload(), payload);
		}
		else if (kind.equals(FateKinds.BLOCK_USE)) {
			payload = BlockUses.merge(earlier.payload(), later.payload());
		}
		FateClip clip = earlier.clip() != null ? earlier.clip() : later.clip();
		return new FateNode(kind, later.subject(), later.offset(), payload, later.cause(), clip);
	}

	// a path set earlier and not touched later is still set; one removed later is removed
	private static void mergeModData(CompoundTag earlier, CompoundTag later) {
		CompoundTag set = later.getCompound("Set");
		ListTag removed = later.getList("Removed", Tag.TAG_STRING);
		Set<String> gone = new HashSet<>();
		for (int index = 0; index < removed.size(); index++) {
			gone.add(removed.getString(index));
		}
		CompoundTag before = earlier.getCompound("Set");
		for (String path : before.getAllKeys()) {
			if (!set.contains(path) && !gone.contains(path)) {
				set.put(path, before.get(path).copy());
			}
		}
		ListTag removedBefore = earlier.getList("Removed", Tag.TAG_STRING);
		for (int index = 0; index < removedBefore.size(); index++) {
			String path = removedBefore.getString(index);
			if (!set.contains(path) && gone.add(path)) {
				removed.add(removedBefore.get(index).copy());
			}
		}
		later.put("Set", set);
		later.put("Removed", removed);
	}

	/** See {@link FateLedger#takeBack}. */
	int takeBack(long since, Predicate<FateNode> undone) {
		int before = nodes.size();
		nodes.removeIf(node -> {
			boolean goes = landing + node.offset() > since && undone.test(node);
			if (goes) {
				bytes -= node.bytes();
				if (node.clip() != null) {
					node.clip().close();
				}
			}
			return goes;
		});
		return before - nodes.size();
	}

	/** The last node of that kind and subject recorded in this tick, to add to (a death's drops). */
	@Nullable
	FateNode lastOf(UUID subject, ResourceLocation kind) {
		int now = offset();
		for (int index = nodes.size() - 1; index >= 0; index--) {
			FateNode node = nodes.get(index);
			if (node.offset() < now) {
				break;
			}
			if (subject.equals(node.subject()) && node.kind().equals(kind)) {
				return node;
			}
		}
		return null;
	}

	/** A mod data path changes all the time: none of its changes is a node. */
	void continuous(UUID subject, String attachment, String path) {
		continuous.add(subject + "|" + attachment + '|' + ModDataDiff.encode(path));
	}

	private List<FateNode> withoutContinuous() {
		if (continuous.isEmpty()) {
			return nodes;
		}
		List<FateNode> kept = new ArrayList<>(nodes.size());
		for (FateNode node : nodes) {
			if (!node.kind().equals(FateKinds.MOD_DATA)) {
				kept.add(node);
				continue;
			}
			String prefix = node.subject() + "|" + node.payload().getString("Attachment") + '|';
			CompoundTag payload = node.payload().copy();
			CompoundTag set = payload.getCompound("Set");
			for (String path : List.copyOf(set.getAllKeys())) {
				if (continuous.contains(prefix + path)) {
					set.remove(path);
				}
			}
			ListTag removed = payload.getList("Removed", Tag.TAG_STRING);
			removed.removeIf(path -> continuous.contains(prefix + path.getAsString()));
			if (!set.isEmpty() || !removed.isEmpty()) {
				kept.add(new FateNode(node.kind(), node.subject(), node.offset(), payload, node.cause(), node.clip()));
			}
		}
		return kept;
	}

	// ---- the cap

	void dropClips() {
		for (int index = 0; index < nodes.size(); index++) {
			FateNode node = nodes.get(index);
			if (node.clip() != null) {
				bytes -= node.clip().bytes();
				node.clip().close();
				nodes.set(index, node.withClip(null));
			}
		}
		detail = Detail.NO_CLIPS;
	}

	void stop() {
		detail = Detail.STOPPED;
	}

	// ---- the span

	@Override
	public Ledger cut() {
		Ledger ledger = Ledger.of(request.source(), withoutContinuous(), offset(), detail == Detail.STOPPED);
		waiting = true;
		runtime.refreshFlags();
		return ledger;
	}

	@Override
	public void resume() {
		if (open && waiting) {
			waiting = false;
			runtime.refreshFlags();
		}
	}

	@Override
	public void restart() {
		if (!open) {
			return;
		}
		nodes.clear();
		continuous.clear();
		bytes = 0L;
		landing = runtime.gameTime();
		waiting = false;
		detail = Detail.FULL;
		runtime.refreshFlags();
	}

	@Override
	public void close() {
		if (!open) {
			return;
		}
		open = false;
		nodes.clear();
		continuous.clear();
		bytes = 0L;
		runtime.closed(this);
	}
}
