package rotp.addons.twoh.client.overwrite.fx.preview;

import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.client.overwrite.OwModel.Preset;
import rotp.addons.twoh.client.overwrite.quick.QuickRing;
import rotp.addons.twoh.client.overwrite.quick.QuickWrites;
import rotp.addons.twoh.client.overwrite.quick.SlotsSource;
import rotp.addons.twoh.overwrite.area.AreaOverwrites;
import rotp.addons.twoh.overwrite.area.AreaPreviewChoicePayload;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.api.skillbar.SelectionWheelRings;

/**
 * Whether the player has a noted place chosen to go back to, on the page or in a quick slot. While they have, the blocks
 * that a write would change show themselves in the world ({@link PreviewFx}). Client thread.
 */
public final class PreviewChoice {
    /** So long after it was last said, a choice is over by itself: a screen that is gone does not say so. */
    private static final int KEPT_TICKS = 3;

    private static @Nullable String place;
    private static int number;
    private static int unsaidTicks;
    /** The skill wheel pointed at something on its ring at the last tick. */
    private static boolean inWheel;

    private PreviewChoice() {}

    /**
     * To be said every frame, or every tick at least, while this operation is chosen; any other than the return to a noted
     * place ends the choice before. The first time tells the server, all others cost nothing.
     *
     * @param inputs what is chosen for it, as it would be sent with the write
     */
    public static void chosen(ResourceLocation operation, Map<String, WriteRequest.Input> inputs) {
        if (!operation.equals(AreaOverwrites.RETURN)) {
            noLongerChosen();
            return;
        }
        unsaidTicks = 0;
        String now = inputs.get(AreaOverwrites.PLACE_INPUT) instanceof WriteRequest.Selection selected ? selected.key() : "";
        if (now.equals(place)) return;
        place = now;
        PreviewFx.end();
        send(new AreaPreviewChoicePayload(++number, true, now));
    }

    /** The same for what a quick slot holds; null, as any other write in it, ends the choice before. */
    public static void chosen(@Nullable Preset slot) {
        var held = slot == null ? null : slot.external();
        if (held == null) noLongerChosen();
        else chosen(held.operationId(), held.parameters().inputs());
    }

    /** Nothing is chosen any more. May be said at any time and as often as one likes. */
    public static void noLongerChosen() {
        if (place == null) return;
        place = null;
        PreviewFx.end();
        send(new AreaPreviewChoicePayload(number, false, ""));
    }

    /** Whether the player has the return to a noted place chosen now. */
    public static boolean stands() {
        return place != null;
    }

    static void tick() {
        // the wheel is the core's and says nothing by itself
        var pointedAt = SelectionWheelRings.pointedAt();
        if (pointedAt != null) chosen(slotOf(pointedAt));
        else if (inWheel) noLongerChosen();
        inWheel = pointedAt != null;
        if (place != null && ++unsaidTicks > KEPT_TICKS) noLongerChosen();
    }

    private static @Nullable Preset slotOf(ResourceLocation entry) {
        for (var seat : QuickWrites.row().seats()) {
            if (QuickRing.id(seat.id()).equals(entry)) return SlotsSource.slot(seat.id());
        }
        return null;
    }

    /** The connection is over, and what was chosen with it. */
    static void forget() {
        place = null;
        PreviewFx.end();
    }

    /** Whether what the server tells is an answer to the choice that stands. */
    static boolean isStill(int choice) {
        return place != null && choice == number;
    }

    private static void send(AreaPreviewChoicePayload choice) {
        var connection = Minecraft.getInstance().getConnection();
        if (connection != null && connection.hasChannel(AreaPreviewChoicePayload.TYPE)) PacketDistributor.sendToServer(choice);
    }
}
