package rotp.addons.scarymonsters.api;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.core.api.history.AreaHistory;

/**
 * Something has just gone on as a dinosaur, or a dinosaur as what it was made of. Posted on the server game bus, for whoever keeps
 * a mark to go back to. A dinosaur that poses as its source is one that has turned back, though it stays in the level, hidden; as
 * it takes its source in again, that has turned into it once more. Not told of: a player caught in a dinosaur, one born of a shot,
 * and the block or item that a dinosaur gives back at its end.
 */
public final class DinosaurTurnEvent extends Event {
    @Nullable private final Entity from;
    @Nullable private final Entity into;
    @Nullable private final GlobalPos block;
    @Nullable private final UUID carrier;

    private DinosaurTurnEvent(@Nullable Entity from, @Nullable Entity into, @Nullable GlobalPos block, @Nullable UUID carrier) {
        this.from = from;
        this.into = into;
        this.block = block;
        this.carrier = carrier;
    }

    /** A creature or a thing into a dinosaur, or back. The memory of places hears of it too. */
    public static void tell(Entity from, Entity into) {
        AreaHistory.turnedInto(from, into);
        NeoForge.EVENT_BUS.post(new DinosaurTurnEvent(from, into, null, null));
    }

    public static void tellBlockTurned(BlockPos block, ScaryDinosaurEntity into) {
        NeoForge.EVENT_BUS.post(new DinosaurTurnEvent(null, into, GlobalPos.of(into.level().dimension(), block), null));
    }

    public static void tellPosesAsBlock(ScaryDinosaurEntity from, BlockPos block) {
        NeoForge.EVENT_BUS.post(new DinosaurTurnEvent(from, null, GlobalPos.of(from.level().dimension(), block), null));
    }

    public static void tellCarriedItemTurned(ServerPlayer carrier, ScaryDinosaurEntity into) {
        NeoForge.EVENT_BUS.post(new DinosaurTurnEvent(null, into, null, carrier.getUUID()));
    }

    /** Null if it was a block or a carried item. It may be in the level for a moment yet. */
    @Nullable
    public Entity getFrom() {
        return from;
    }

    /** Null if it is a block now. */
    @Nullable
    public Entity getInto() {
        return into;
    }

    /** Where the block stands or stood; null if there is none in it. */
    @Nullable
    public GlobalPos getBlock() {
        return block;
    }

    /** The player in whose hand the item was; null if there is none in it. */
    @Nullable
    public UUID getCarrier() {
        return carrier;
    }
}
