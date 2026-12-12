package rotp.addons.bdth.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The ghost computer's terminal apart from drawing, free of client classes so a GameTest can run it: the scrollback,
 * the commands typed before (Up and Down), the pace the server answers at, and what a typed line becomes on the wire.
 * Words in the player's language are taken for the protocol's English ones, which the server alone understands.
 */
public final class GhostTerminal<L> {
    public static final int SCROLLBACK = 200;
    public static final int HISTORY = 30;
    /** The server answers one query per 4 ticks; a little more leaves room for a slow tick. */
    public static final long MIN_INTERVAL_MILLIS = 300L;
    /** The structure names the server's "structure" command takes (GhostComputerService), in its order. */
    public static final List<String> STRUCTURES = List.of("bastion_remnant", "buried_treasure", "desert_pyramid", "endcity",
            "fortress", "igloo", "jungle_pyramid", "mansion", "mineshaft", "monument", "nether_fossil", "ocean_ruin",
            "pillager_outpost", "ruined_portal", "shipwreck", "stronghold", "swamp_hut", "village");

    private final List<L> lines = new ArrayList<>();
    private final List<String> history = new ArrayList<>();
    private int historyAt;
    private String draft = "";
    private long lastSent = Long.MIN_VALUE;

    public void add(L line) {
        lines.add(line);
        while (lines.size() > SCROLLBACK) {
            lines.remove(0);
        }
    }

    public List<L> lines() {
        return lines;
    }

    public void remember(String typed) {
        if (history.isEmpty() || !history.get(history.size() - 1).equals(typed)) {
            history.add(typed);
            while (history.size() > HISTORY) {
                history.remove(0);
            }
        }
        historyAt = history.size();
        draft = "";
    }

    /** The command typed before the one shown (Up); the line being typed is kept to come back to. */
    public String older(String current) {
        if (historyAt == history.size()) {
            draft = current;
        }
        if (historyAt > 0) {
            historyAt--;
        }
        return history.isEmpty() ? current : history.get(historyAt);
    }

    /** The command typed after the one shown (Down), and past the last one the line that was being typed. */
    public String newer(String current) {
        if (historyAt >= history.size()) {
            return current;
        }
        historyAt++;
        return historyAt == history.size() ? draft : history.get(historyAt);
    }

    public boolean maySend(long nowMillis) {
        return lastSent == Long.MIN_VALUE || nowMillis - lastSent >= MIN_INTERVAL_MILLIS;
    }

    public void sent(long nowMillis) {
        lastSent = nowMillis;
    }

    /**
     * The query the server is sent for a typed line: the first word through {@code commands} (a name in any shown
     * language, lower case, to its protocol word), a structure's name through {@code structures}, and a structure's
     * name typed alone as a search for it. Anything else goes as typed.
     */
    public static String toProtocol(String typed, Map<String, String> commands, Map<String, String> structures) {
        String line = typed.trim();
        String lower = line.toLowerCase(Locale.ROOT);
        String alone = structures.get(lower);
        if (alone != null) {
            return "structure " + alone;
        }
        String[] parts = line.split("\\s+", 2);
        String word = parts[0].toLowerCase(Locale.ROOT);
        String command = commands.getOrDefault(word, word);
        String argument = parts.length > 1 ? parts[1].trim() : "";
        if (command.equals("structure")) {
            argument = structures.getOrDefault(argument.toLowerCase(Locale.ROOT), argument);
        }
        return argument.isEmpty() ? command : command + " " + argument;
    }
}
