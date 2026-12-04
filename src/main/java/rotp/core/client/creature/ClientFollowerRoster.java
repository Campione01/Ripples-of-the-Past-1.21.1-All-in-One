package rotp.core.client.creature;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.creature.FollowerRow;
import rotp.core.network.s2c.TrFollowerRosterPacket.Aimed;

import net.minecraft.Util;
import net.minecraft.network.chat.Component;

/**
 * This client's copy of its player's follower rows, as the server last answered his open follower panel
 * (TrFollowerRosterPacket): all of them on a full answer, else the rows answered replace their own. The panels ask while
 * open and drop the copy when they close.
 */
public final class ClientFollowerRoster {
	private static List<FollowerRow> rows = List.of();
	private static int version;
	private static long receivedAt;
	@Nullable private static Aimed aimed;
	@Nullable private static Component notice;
	private static boolean noticeRefused;
	private static int noticeVersion;

	private ClientFollowerRoster() {}

	public static void receive(boolean full, List<FollowerRow> answered, @Nullable Component answer, boolean refused) {
		receive(full, answered, answer, refused, null);
	}

	public static void receive(boolean full, List<FollowerRow> answered, @Nullable Component answer, boolean refused,
			@Nullable Aimed panelAim) {
		aimed = panelAim;
		if (full) {
			rows = keepOrder(rows, answered);
		}
		else if (!answered.isEmpty()) {
			List<FollowerRow> next = new ArrayList<>(rows);
			for (FollowerRow row : answered) {
				int at = indexOf(next, row.id());
				if (at >= 0) {
					next.set(at, row);
				}
				else {
					next.add(row);
				}
			}
			rows = List.copyOf(next);
		}
		version++;
		receivedAt = Util.getMillis();
		if (answer != null) {
			notice = answer;
			noticeRefused = refused;
			noticeVersion++;
		}
	}

	/**
	 * A full answer's rows in the order the panel already shows them: the server sorts by distance, so each answer would
	 * move the rows under the player's cursor. A row still there keeps its place with its new state, one that left is
	 * dropped, one that came is added at the end. A panel that opens again starts from nothing, so it is sorted afresh.
	 */
	public static List<FollowerRow> keepOrder(List<FollowerRow> shown, List<FollowerRow> answered) {
		if (shown.isEmpty()) {
			return List.copyOf(answered);
		}
		java.util.Map<UUID, FollowerRow> byId = new java.util.LinkedHashMap<>();
		for (FollowerRow row : answered) {
			byId.put(row.id(), row);
		}
		List<FollowerRow> kept = new ArrayList<>(answered.size());
		for (FollowerRow row : shown) {
			FollowerRow now = byId.remove(row.id());
			if (now != null) {
				kept.add(now);
			}
		}
		kept.addAll(byId.values());
		return List.copyOf(kept);
	}

	private static int indexOf(List<FollowerRow> list, UUID id) {
		for (int i = 0; i < list.size(); i++) {
			if (list.get(i).id().equals(id)) {
				return i;
			}
		}
		return -1;
	}

	public static List<FollowerRow> rows() {
		return rows;
	}

	@Nullable
	public static Aimed aimed() {
		return aimed;
	}

	@Nullable
	public static FollowerRow row(UUID id) {
		int at = indexOf(rows, id);
		return at >= 0 ? rows.get(at) : null;
	}

	/** Grows with every answer, so a screen sees that the rows changed. */
	public static int version() {
		return version;
	}

	/** When the last answer came (Util.getMillis), for the countdowns between answers. */
	public static long receivedAt() {
		return receivedAt;
	}

	/** What became of what the player last asked, if he asked something. */
	@Nullable
	public static Component notice() {
		return notice;
	}

	public static boolean noticeRefused() {
		return noticeRefused;
	}

	/** Grows with every new notice. */
	public static int noticeVersion() {
		return noticeVersion;
	}

	public static void clear() {
		rows = List.of();
		aimed = null;
		notice = null;
		version++;
	}
}
