package rotp.addons.twoh.overwrite;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import rotp.addons.twoh.TwohConfig;

/** The server log's line for whatever was overwritten or taken back, as the config's overwriteLog promises it. Server side. */
public final class OverwriteLog {
    private static final Logger LOGGER = LogUtils.getLogger();

    private OverwriteLog() {}

    /**
     * A write that was carried out. {@code particulars}: what neither the operation nor its number says, empty for
     * nothing; {@code souls}: what it cost in the end.
     */
    public static void written(ServerPlayer author, ResourceLocation operation, String target, double magnitude,
            String particulars, long souls) {
        line("{} {} target={} dimension={} magnitude={} option={} souls={}", name(author), operation, target,
                author.level().dimension().location(), magnitude, particulars, souls);
    }

    /** A write that broke off with {@code failure} after {@code souls} were paid, which the caller has given back. Always logged. */
    public static void brokeOff(ServerPlayer author, ResourceLocation operation, long souls, Throwable failure) {
        LOGGER.error("[TWOH-OVERWRITE] {} of {} broke off; {} souls came back", operation, name(author), souls, failure);
    }

    /** A write that was taken back. {@code who}: a player by {@link #name}, his id where he is away, or an operator. */
    public static void undone(String who, String what) {
        line("{} took back {}", who, what);
    }

    public static String name(ServerPlayer player) {
        return player.getScoreboardName() + " (" + player.getUUID() + ")";
    }

    /** One line under the prefix the config names, or none while the switch is off. */
    public static void line(String message, Object... values) {
        if (TwohConfig.value(TwohConfig.OVERWRITE_LOG)) LOGGER.info("[TWOH-OVERWRITE] " + message, values);
    }
}
