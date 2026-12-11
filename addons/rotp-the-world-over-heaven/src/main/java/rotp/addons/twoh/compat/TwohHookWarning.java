package rotp.addons.twoh.compat;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

public final class TwohHookWarning {
    private static final Logger LOGGER = LogUtils.getLogger();

    public static void unavailable(String branch, String owner, String method, String descriptor, String detail) {
        LOGGER.warn("[rotp_twoh] hook unavailable: {} -> {}#{}{} ({})", branch, owner, method, descriptor, detail);
    }

    private TwohHookWarning() {}
}
