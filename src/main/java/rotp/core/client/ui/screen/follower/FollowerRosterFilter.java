package rotp.core.client.ui.screen.follower;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import javax.annotation.Nullable;

import rotp.core.api.creature.FollowerRow;
import rotp.core.client.ui.utils.SearchQuery;

/**
 * The overall panel's search and what Pick all takes: the search keeps a follower by its own name, its kind's name and id,
 * its Stand's name, and {@code mod:} by its kind's mod, as the lifeform menu's does. Pick all takes the rows the search
 * keeps that may be ordered, after those already picked, up to the most one order may name.
 */
final class FollowerRosterFilter {
	private FollowerRosterFilter() {}

	static boolean matches(SearchQuery query, FollowerRow row, String kindName, @Nullable String standName) {
		if (query.isEmpty()) {
			return true;
		}
		String kindId = row.type().toString();
		String shown = row.name() != null ? row.name().getString() : kindName;
		String modName = SearchQuery.modName(SearchQuery.namespace(kindId));
		return standName != null ? query.matchesId(shown, kindId, modName, kindName, standName)
				: query.matchesId(shown, kindId, modName, kindName);
	}

	/** The rows the search keeps, in the server's order. */
	static List<FollowerRow> shown(List<FollowerRow> rows, SearchQuery query, Function<FollowerRow, String> kindName,
			Function<FollowerRow, String> standName) {
		if (query.isEmpty()) {
			return rows;
		}
		return rows.stream().filter(row -> matches(query, row, kindName.apply(row), standName.apply(row))).toList();
	}

	/** The picked after Pick all: those already picked, then each shown row that may be ordered, up to {@code max}. */
	static Set<UUID> pickAll(Collection<FollowerRow> shown, Set<UUID> picked, int max) {
		Set<UUID> next = new LinkedHashSet<>(picked);
		for (FollowerRow row : shown) {
			if (next.size() >= max) {
				break;
			}
			if (row.orderable()) {
				next.add(row.id());
			}
		}
		return next;
	}
}
