package rotp.addons.twoh.client.overwrite;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;

import org.slf4j.Logger;

import rotp.addons.twoh.net.OverwriteWire.HoldKey;

/**
 * His own choices for overtime (audit C8; design 1105, 1146, 1210): time stop runs on into overtime by itself, and
 * Heaven runs on into overtime by itself. The server keeps them (TwohOvertimePreferences, both on by default), takes
 * both in one overwrite_prefs and says what it keeps in overwrite_prefs_state (at login, on respawn and after each
 * change). Until that arrives this client shows what it last sent for the same world and player (a toggle must never
 * put back the other's default over what he chose before).
 */
public final class OwPrefs {
    private static final Logger LOGGER = LogUtils.getLogger();

    public enum Pref { AUTO_OVERTIME, AUTO_REALM_OVERTIME }

    /** The values as the server keeps them. */
    public record Values(boolean autoOvertime, boolean autoRealmOvertime) {
        public static final Values DEFAULT = new Values(true, true);

        public boolean get(Pref pref) {
            return switch (pref) {
                case AUTO_OVERTIME -> autoOvertime;
                case AUTO_REALM_OVERTIME -> autoRealmOvertime;
            };
        }

        public Values with(Pref pref, boolean value) {
            return switch (pref) {
                case AUTO_OVERTIME -> new Values(value, autoRealmOvertime);
                case AUTO_REALM_OVERTIME -> new Values(autoOvertime, value);
            };
        }
    }

    /** Where the values live between games: a file under the game directory, or memory in the checks. */
    public interface Store {
        Map<String, Values> load();

        void save(Map<String, Values> all);
    }

    @Nullable
    private static Store store;
    @Nullable
    private static Map<String, Values> all;
    private static String owner = "";
    private static boolean confirmed;
    private static Map<HoldKey, Integer> holds = Map.of();

    private OwPrefs() {}

    public static void install(Store installed) {
        store = installed;
        all = null;
    }

    private static Map<String, Values> all() {
        if (all == null) {
            all = new HashMap<>(store != null ? store.load() : Map.of());
        }
        return all;
    }

    /** The world and player the values belong to; another one reads its own (or the defaults). */
    public static void owner(String key) {
        if (!key.equals(owner)) {
            owner = key;
            confirmed = false;
            holds = Map.of();
        }
    }

    /** The server sends the whole table. Only the toggles belong in the local file. */
    public static void acceptHolds(Map<HoldKey, Integer> server) {
        // How long a state lasts is part of its price.
        if (!holds.equals(server)) OwQuotes.invalidate();
        holds = Map.copyOf(server);
    }

    public static int holdSeconds(HoldKey key) {
        return holds.getOrDefault(key, 0);
    }

    public static Values values() {
        return all().getOrDefault(owner, Values.DEFAULT);
    }

    /** The server said what it keeps: that is what shows and what a toggle builds on. */
    public static void fromServer(Values server) {
        confirmed = true;
        keep(server);
    }

    /**
     * The server's values for {@code ownerKey}'s world and player, which may come before the page has ever been open
     * in this world (at login): they are kept under that owner, not the one the page last showed.
     */
    public static void fromServer(String ownerKey, Values server) {
        owner(ownerKey);
        fromServer(server);
    }

    /** Whether the values shown are the server's own, not only what this client last sent. */
    public static boolean confirmed() {
        return confirmed;
    }

    /** He toggled one: all go to the server as they now are, and are kept for this world and player. */
    public static void set(Pref pref, boolean value) {
        Values next = values().with(pref, value);
        keep(next);
        OwRequests.prefs(next.autoOvertime(), next.autoRealmOvertime());
    }

    private static void keep(Values values) {
        Map<String, Values> map = all();
        if (!values.equals(map.get(owner))) {
            map.put(owner, values);
            if (store != null) {
                store.save(Map.copyOf(map));
            }
        }
    }

    // ---------------------------------------------------------------------------------------------- the file
    /** A JSON file of owner key to [autoOvertime, autoRealmOvertime]; older files have a third value. A bad file reads as empty. */
    public static Store file(Path path) {
        return new Store() {
            @Override
            public Map<String, Values> load() {
                Map<String, Values> out = new HashMap<>();
                if (!Files.isRegularFile(path)) {
                    return out;
                }
                try {
                    JsonObject json = new Gson().fromJson(Files.readString(path, StandardCharsets.UTF_8),
                            JsonObject.class);
                    if (json == null) {
                        return out;
                    }
                    for (Map.Entry<String, JsonElement> e : json.entrySet()) {
                        if (e.getValue() instanceof JsonArray a && a.size() >= 2) {
                            out.put(e.getKey(), new Values(a.get(0).getAsBoolean(), a.get(1).getAsBoolean()));
                        }
                    }
                } catch (IOException | RuntimeException e) {
                    LOGGER.warn("Overwrite preferences file unreadable, using the defaults: {}", e.getMessage());
                }
                return out;
            }

            @Override
            public void save(Map<String, Values> values) {
                JsonObject json = new JsonObject();
                values.forEach((key, v) -> {
                    JsonArray a = new JsonArray();
                    a.add(v.autoOvertime());
                    a.add(v.autoRealmOvertime());
                    json.add(key, a);
                });
                try {
                    Files.createDirectories(path.getParent());
                    Files.writeString(path, new Gson().toJson(json), StandardCharsets.UTF_8);
                } catch (IOException e) {
                    LOGGER.warn("Overwrite preferences not saved: {}", e.getMessage());
                }
            }
        };
    }
}
