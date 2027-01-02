package com.cheaptrick.addon.net;

import com.cheaptrick.addon.net.CheapTrickNetwork.CarrierPacket;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;

public final class ClientState {
    @Nullable
    private static volatile CarrierPacket carried;

    private ClientState() {}

    static void receive(CarrierPacket packet) {
        carried = packet;
    }

    public static boolean isCarrier(UUID id) {
        CarrierPacket now = carried;
        return now != null && id.equals(now.carrier());
    }

    /** Whether it is on somebody's back, wherever they are. */
    public static boolean isCarried() {
        CarrierPacket now = carried;
        return now != null && now.carrier() != null;
    }

    /** The look the carrier picked, a skin id; empty for the default. */
    public static Optional<ResourceLocation> look() {
        CarrierPacket now = carried;
        return now != null ? now.look() : Optional.empty();
    }

    public static void clear() {
        carried = null;
    }
}
