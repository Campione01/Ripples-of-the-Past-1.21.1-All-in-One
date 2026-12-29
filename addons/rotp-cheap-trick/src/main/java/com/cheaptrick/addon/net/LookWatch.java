package com.cheaptrick.addon.net;

import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;

/** When the carrier's client asks the server for the look picked on its skins tab: once for each change. */
public final class LookWatch {
    @Nullable
    private Optional<ResourceLocation> asked;

    /** Whether to ask now; {@code worn} is the look the server last named, both are empty for the default. */
    public boolean asks(boolean carrying, Optional<ResourceLocation> pick, Optional<ResourceLocation> worn) {
        if (!carrying || pick.equals(worn)) {
            asked = null;
            return false;
        }
        if (pick.equals(asked)) {
            return false;
        }
        asked = pick;
        return true;
    }
}
