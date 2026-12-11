package rotp.addons.twoh.api;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;
import rotp.addons.twoh.blackhole.BlackHoleEntity;

/** Server-side protection hooks for the black hole. */
public abstract class BlackHoleEvent extends Event implements ICancellableEvent {
    private final ServerPlayer owner;

    private BlackHoleEvent(ServerPlayer owner) {
        this.owner = owner;
    }

    public ServerPlayer getOwner() {
        return owner;
    }

    /** A placement check. Preview probes must be handled without side effects. */
    public static final class Pre extends BlackHoleEvent {
        private final Vec3 centre;
        private final boolean preview;

        public Pre(ServerPlayer owner, Vec3 centre, boolean preview) {
            super(owner);
            this.centre = centre;
            this.preview = preview;
        }

        public Vec3 getCentre() {
            return centre;
        }

        public boolean isPreview() {
            return preview;
        }
    }

    /** The first time this entity is caught. A veto exempts it for the lifetime of the hole. */
    public static final class Pull extends BlackHoleEvent {
        private final BlackHoleEntity hole;
        private final Entity target;

        public Pull(ServerPlayer owner, BlackHoleEntity hole, Entity target) {
            super(owner);
            this.hole = hole;
            this.target = target;
        }

        public BlackHoleEntity getHole() {
            return hole;
        }

        public Entity getTarget() {
            return target;
        }
    }
}
