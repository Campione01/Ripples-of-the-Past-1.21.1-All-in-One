package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.canonfx.infuse.InfuseFx;
import rotp.addons.twoh.client.canonfx.rift.RiftFx;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;

/**
 * Hands the encyclopedia effects' data to the effects lane's entry points (realm\CANON-FX.md 11.4): the area-scope
 * zones of world_zones, overwrite_fx DISSOLVE, corpse_power's full-power flag and the full-power bit of another holder.
 * realm_fx, RIFT and RIFT_END included, goes to the realm lane's own receiver (HeavenRealmReceiver). The entry points sit behind {@link Sink} so the routing can be checked without the
 * renderer's state; the payloads' field names stay in the hooks adapter, which passes plain values here.
 */
public final class CanonForward {
    /** One zone of the sync, as the routing reads it. */
    public record Zone(long id, @Nullable String scope, @Nullable BlockPos centre, int radius) {}

    /** The effects lane's entry points, as RiftFx and InfuseFx declare them. */
    public interface Sink {
        void zones(List<Zone> areaZones);

        void dissolve(int entityId);

        void localFullPower(boolean on);

        void fullPower(int holderEntityId, boolean on);
    }

    /** The real entry points; those that need the level do nothing without one. */
    public static final Sink STATE = new Sink() {
        @Override
        public void zones(List<Zone> areaZones) {
            List<RiftFx.Zone> zones = new ArrayList<>(areaZones.size());
            for (Zone z : areaZones) {
                zones.add(new RiftFx.Zone(z.id(), z.centre(), z.radius()));
            }
            RiftFx.zones(zones);
        }

        @Override
        public void dissolve(int entityId) {
            ClientLevel level = Minecraft.getInstance().level;
            if (level != null) {
                InfuseFx.dissolve(level, entityId);
            }
        }

        @Override
        public void localFullPower(boolean on) {
            RiftFx.localFullPower(on);
        }

        @Override
        public void fullPower(int holderEntityId, boolean on) {
            RiftFx.fullPower(holderEntityId, on);
        }
    };

    private CanonForward() {}

    /**
     * world_zones: the area-scope zones with a centre. Every sync is passed on, an empty one too, since the sync holds
     * all of the dimension's zones and a zone left out is gone.
     */
    public static void zones(List<Zone> zones, Sink sink) {
        List<Zone> area = new ArrayList<>();
        for (Zone z : zones) {
            if ("RADIUS".equals(z.scope()) && z.centre() != null) {
                area.add(z);
            }
        }
        sink.zones(area);
    }

    /** overwrite_fx: true when the kind was DISSOLVE (each target with an entity dissolves), which is no charge's. */
    public static boolean fx(@Nullable String kind, List<Integer> entityIds, Sink sink) {
        if (!"DISSOLVE".equals(kind)) {
            return false;
        }
        for (int id : entityIds) {
            if (id >= 0) {
                sink.dissolve(id);
            }
        }
        return true;
    }

    /** corpse_power, beside the HUD pips: the local holder's own rifts at his feet. */
    public static void corpse(boolean fullPower, Sink sink) {
        sink.localFullPower(fullPower);
    }

    /** Another holder's full-power bit, by his entity id. */
    public static void standFullPower(int holderEntityId, boolean fullPower, Sink sink) {
        sink.fullPower(holderEntityId, fullPower);
    }
}
