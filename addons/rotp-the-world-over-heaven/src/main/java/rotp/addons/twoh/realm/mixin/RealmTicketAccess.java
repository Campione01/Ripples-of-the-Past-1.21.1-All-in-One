package rotp.addons.twoh.realm.mixin;

import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.Ticket;
import net.minecraft.util.SortedArraySet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The chunk tickets on one chunk (private and protected in vanilla), for the tests that check what a transfer asked for. */
@Mixin(DistanceManager.class)
public interface RealmTicketAccess {
    @Invoker("getTickets")
    SortedArraySet<Ticket<?>> twoh$tickets(long chunk);

    @Invoker("getTicketDebugString")
    String twoh$ticketDebug(long chunk);
}
