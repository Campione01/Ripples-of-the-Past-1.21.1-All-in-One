package com.cheaptrick.addon.net;

import java.util.UUID;
import javax.annotation.Nullable;

public final class ClientState {
    @Nullable
    private static volatile UUID carrier;

    private ClientState() {}

    static void receive(@Nullable UUID id) {
        carrier = id;
    }

    public static boolean isCarrier(UUID id) {
        return id.equals(carrier);
    }

    public static void clear() {
        carrier = null;
    }
}
