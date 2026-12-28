package rotp.core.config.editor.client;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import com.google.gson.JsonElement;

import rotp.core.config.editor.ConfigEditResult;
import rotp.core.config.editor.ConfigEditResult.Status;
import rotp.core.config.editor.ConfigEntry;

/**
 * The Stands page's rows: the server's, and the client's own rows a Stand's card shows (its client display group). Each
 * row is read and edited in its own store, so a card's client rows stay editable where the server's are read only.
 */
public final class StandsPageStore implements ConfigStore {
	private final ConfigStore server;
	private final ConfigStore client;
	private final Predicate<ConfigEntry> onCard;
	private @Nullable Set<String> clientKeys;

	/** {@code onCard}: whether a row of the client's store is on a Stand's card. */
	public StandsPageStore(ConfigStore server, ConfigStore client, Predicate<ConfigEntry> onCard) {
		this.server = server;
		this.client = client;
		this.onCard = onCard;
	}

	/** The store a row is read from and written to. */
	public ConfigStore storeFor(String key) {
		return clientKeys().contains(key) ? client : server;
	}

	// the client's rows are known at once and keep their keys while the screen is open
	private Set<String> clientKeys() {
		if (clientKeys == null) {
			Set<String> keys = new LinkedHashSet<>();
			client.entries().stream().filter(onCard).forEach(entry -> keys.add(entry.key()));
			clientKeys = keys;
		}
		return clientKeys;
	}

	/** The server's: the page's lock and its loading say what the server rows can do. */
	@Override
	public Access access() {
		return server.access();
	}

	@Override
	public List<ConfigEntry> entries() {
		List<ConfigEntry> entries = new ArrayList<>(server.entries());
		Set<String> keys = clientKeys();
		client.entries().stream().filter(entry -> keys.contains(entry.key())).forEach(entries::add);
		return entries;
	}

	@Override
	public @Nullable ConfigEntry entry(String key) {
		return storeFor(key).entry(key);
	}

	@Override
	public @Nullable JsonElement pending(String key) {
		return storeFor(key).pending(key);
	}

	@Override
	public boolean busy() {
		return server.busy() || client.busy();
	}

	@Override
	public @Nullable String refusal(String key) {
		return storeFor(key).refusal(key);
	}

	@Override
	public boolean set(String key, JsonElement value) {
		return storeFor(key).set(key, value);
	}

	@Override
	public boolean reset(String key) {
		return storeFor(key).reset(key);
	}

	/** The client's rows at once, then the server's, which call {@code done} when they are answered. */
	@Override
	public boolean resetKeys(List<String> keys, @Nullable Consumer<ConfigEditResult> done) {
		List<String> local = keys.stream().filter(clientKeys()::contains).toList();
		List<String> remote = keys.stream().filter(key -> !clientKeys().contains(key)).toList();
		if (remote.isEmpty()) {
			return client.resetKeys(local, done);
		}
		ConfigEditResult[] here = new ConfigEditResult[1];
		boolean any = !local.isEmpty() && client.resetKeys(local, result -> here[0] = result);
		if (refusedHere(here[0], done)) {
			return false;
		}
		return server.resetKeys(remote, done) || any;
	}

	// the client's part is saved at once: when it fails, that is the answer, and the server's part is not sent after it
	private static boolean refusedHere(@Nullable ConfigEditResult local, @Nullable Consumer<ConfigEditResult> done) {
		if (local == null || local.status() == Status.OK) {
			return false;
		}
		if (done != null) {
			done.accept(local);
		}
		return true;
	}

	@Override
	public boolean resetAll(Predicate<ConfigEntry> onPage, @Nullable Consumer<ConfigEditResult> done) {
		Predicate<ConfigEntry> local = entry -> clientKeys().contains(entry.key()) && onPage.test(entry);
		boolean remote = server.access() == Access.EDITABLE && server.entries().stream()
				.anyMatch(entry -> onPage.test(entry) && ConfigWidgetRules.isShown(entry) && ConfigWidgetRules.isModified(entry));
		if (!remote) {
			return client.resetAll(local, done);
		}
		ConfigEditResult[] here = new ConfigEditResult[1];
		boolean any = client.resetAll(local, result -> here[0] = result);
		if (refusedHere(here[0], done)) {
			return false;
		}
		return server.resetAll(onPage, done) || any;
	}

	@Override
	public void tick(long nowMillis) {
		server.tick(nowMillis);
		client.tick(nowMillis);
	}

	@Override
	public @Nullable Notice takeNotice() {
		Notice notice = server.takeNotice();
		return notice != null ? notice : client.takeNotice();
	}
}
