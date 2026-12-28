package rotp.addons.twoh.client.overwrite.page;

import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.AttrCatalogue;
import rotp.addons.twoh.client.overwrite.IndividualTimeStates;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwQuotes;
import rotp.addons.twoh.client.overwrite.WriteReceipts.Receipt;
import rotp.addons.twoh.client.overwrite.past.ToldPast;

import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;

/**
 * An open page session as the rules of its rows and drafts see it, whoever shows it: the page, or the lines beside a
 * target. The rules draw nothing and know no screen. Client thread.
 */
public interface PageSession {
    /** The snapshot as the server last sent it. */
    OwModel.Page page();

    /** The server's catalogue of operations. */
    List<OpDef> operations();

    /** The world's game time in ticks, which the server's answers are dated by. */
    long gameTime();

    /** The server's word on this very order, null while there is none; asking for it here is what makes the server say it. */
    @Nullable
    OwQuotes.Answer answer(OwQuotes.Key order);

    /** Whether the server answers for this order at all. */
    boolean answers(OwQuotes.Key order);

    /** The number of the newest answer to a write of his; one with a higher number came later. */
    long lastReceipt();

    /** The answers that came after the one of that number, oldest first. */
    List<Receipt> receiptsAfter(long seq);

    /** The answers that are still fresh to what he asked for at {@code asked} (game time), newest first. */
    List<Receipt> receiptsSince(long asked);

    /** What the target has of attributes and slots, null until the server has sent it; asking makes it do so. */
    @Nullable
    AttrCatalogue.View catalogue(TargetKind kind, int row);

    /** Its past, null until the server has told it and for what has none; asking makes it do so. */
    @Nullable
    ToldPast past(TargetKind kind, int row, boolean whole);

    /** The world he is in; null outside one. */
    @Nullable
    Level level();

    /** The enchantments of the world he is in; null outside one. */
    @Nullable
    Registry<Enchantment> enchantments();

    /** The target's body in the world he is in; null when it has none there: a block, a Stand's row, one who is elsewhere. */
    @Nullable
    Entity body(TargetKind kind, int row);

    /** The time of its own that the target has now; null when it has none, or no body in this world. */
    @Nullable
    IndividualTimeStates.State timeOf(TargetKind kind, int row);

    Places places();

    /** How long he lets an operation last that takes a time, in seconds; 0 for as long as it goes, and for any other. */
    int holdSeconds(OpDef op);

    /** What he is speaking just now, in the words of a button that waits for its end; null while he is not. */
    @Nullable
    Component speaking();

    /** The parts of the Saint's Corpse he holds, as the bits of CorpsePart. */
    int corpseParts();

    /** What he chose last and finds again in the next operation. */
    Kept kept();

    final class Kept {
        /** Shared by the ways to write an attribute: its value, its percent, on or off. */
        @Nullable
        ResourceLocation attribute;
        /** The kind of Curios slot; "" for none yet. */
        String slot = "";
    }
}
