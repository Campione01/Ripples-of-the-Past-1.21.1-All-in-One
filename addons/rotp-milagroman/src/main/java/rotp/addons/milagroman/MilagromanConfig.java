package rotp.addons.milagroman;

import net.minecraft.SharedConstants;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class MilagromanConfig {
    static final int DAY_TICKS = SharedConstants.TICKS_PER_GAME_DAY;

    public static final ModConfigSpec SPEC;
    static final ModConfigSpec.IntValue DUPE_INTERVAL_DAYS;
    static final ModConfigSpec.IntValue DUPE_INTERVAL_SECONDS;
    static final ModConfigSpec.DoubleValue BURIAL_DAMAGE;
    static final ModConfigSpec.IntValue VILLAGER_CURSE_PERCENT;
    static final ModConfigSpec.IntValue TRADES_PER_DAY;
    static final ModConfigSpec.BooleanValue PASSES_TO_PLAYERS;

    static {
        var builder = new ModConfigSpec.Builder();
        builder.push("curse");
        DUPE_INTERVAL_DAYS = builder
                .comment("How many Minecraft days between duplication cycles (default 3). Ignored if dupeIntervalSeconds > 0 or command override is set.")
                .defineInRange("dupeIntervalDays", 3, 1, 30);
        DUPE_INTERVAL_SECONDS = builder
                .comment("If > 0, use this many seconds between duplications instead of days. Can also be set with /milagroman interval <seconds>.")
                .defineInRange("dupeIntervalSeconds", 0, 0, 86400);
        BURIAL_DAMAGE = builder
                .comment("Health points (half hearts) of damage dealt every second while the inventory is completely full.")
                .defineInRange("burialDamage", 1.0, 0.0, 20.0);
        VILLAGER_CURSE_PERCENT = builder
                .comment("Chance in percent, once a minute for the whole server, that a villager near a player is cursed while nobody has the curse. 0: only by command.")
                .defineInRange("villagerCursePercent", 8, 0, 100);
        TRADES_PER_DAY = builder
                .comment("How many trades a day are paid with cursed money at most.")
                .defineInRange("tradesPerDay", 64, 0, 4096);
        PASSES_TO_PLAYERS = builder
                .comment("Whether the curse can pass from one player to another.")
                .define("passesToPlayers", true);
        builder.pop();
        SPEC = builder.build();
    }

    // Set by command for as long as the server runs. 0: the settings hold.
    private static int commandIntervalSeconds;

    private MilagromanConfig() {}

    static void setCommandInterval(int seconds) {
        commandIntervalSeconds = Math.max(0, seconds);
    }

    static long dupeIntervalTicks() {
        int seconds = commandIntervalSeconds > 0 ? commandIntervalSeconds : DUPE_INTERVAL_SECONDS.get();
        return seconds > 0 ? seconds * (long) SharedConstants.TICKS_PER_SECOND : DUPE_INTERVAL_DAYS.get() * (long) DAY_TICKS;
    }
}
