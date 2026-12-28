package rotp.addons.twoh.client.overwrite.quick;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import javax.annotation.Nullable;

import com.mojang.blaze3d.platform.Window;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.TwohStands;
import rotp.addons.twoh.client.overwrite.OwHud;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.client.overwrite.line.LineOffer;
import rotp.addons.twoh.client.overwrite.line.LinePress;
import rotp.core.api.client.WorldOnScreen.Area;
import rotp.core.api.skillbar.SelectionWheelRing;
import rotp.core.api.skillbar.SelectionWheelRings;
import rotp.core.client.input.controlscheme.WheelRingRules;
import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.WheelRingStyle;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * The {@link QuickRow} as the skill wheel takes it: his second ring there, one place for each seat, so that no quick write
 * changes its angle when another comes or goes. Letting go of the wheel chooses one for the key, as it chooses a skill, and
 * writes nothing. The strip draws these entries as well; the two can show nothing different. Client thread only.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class QuickRing {
    private static final ResourceLocation SOUL = TheWorldOverHeavenAddon.id("hud/soul");
    private static final String ID_PREFIX = "quick/";

    /** What a place was made of; it is made anew when any of it is another. */
    private record Facts(@Nullable QuickEntry entry, @Nullable Component target, LineOffer offer) {}

    private static List<Facts> facts = List.of();
    @Nullable
    private static SelectionWheelRing ring;
    private static List<SelectionWheelRing.Entry> there = List.of();
    private static Map<ResourceLocation, LineOffer.State> states = Map.of();
    /** The wheel has asked for the ring since the last tick: it is open. */
    private static boolean asked;
    private static boolean open;

    private QuickRing() {}

    /** Whether the wheel stands open with this ring on it. */
    public static boolean isOpen() {
        return asked || open;
    }

    /** Whether the open wheel lies over any of this part of the screen, as nearly as it can be told from outside of it. */
    public static boolean covers(Area part) {
        if (!isOpen()) {
            return false;
        }
        Window window = Minecraft.getInstance().getWindow();
        double radius = (UiLook.classic() ? WheelRingRules.CLASSIC : WheelRingRules.R775).discRadius()
                * (window.getGuiScaledHeight() < WheelRingStyle.SMALL_SCREEN_HEIGHT ? WheelRingStyle.SMALL_SCALE_TWO_RINGS : 1);
        double x = Math.max(0, Math.abs(part.centreX() - window.getGuiScaledWidth() / 2.0) - part.width() / 2);
        double y = Math.max(0, Math.abs(part.centreY() - window.getGuiScaledHeight() / 2.0) - part.height() / 2);
        return Math.hypot(x, y) < radius;
    }

    /** Every seat with what is in it now; null while there are none. The same object until something about one changes. */
    @Nullable
    public static SelectionWheelRing ring() {
        QuickRow row = QuickWrites.row();
        if (row.seats().isEmpty()) {
            return null;
        }
        List<Facts> now = row.seats().stream().map(seat -> {
            QuickEntry entry = row.entry(seat.id());
            return new Facts(entry, entry == null ? null : row.target(seat.id()), row.offer(seat.id()));
        }).toList();
        if (ring == null || !now.equals(facts)) {
            facts = now;
            List<SelectionWheelRing.Entry> places = new ArrayList<>();
            for (int i = 0; i < now.size(); i++) {
                places.add(place(row.seats().get(i), now.get(i)));
            }
            ring = new SelectionWheelRing(places, QuickRing::pick);
            there = ring.places().stream().filter(place -> !place.isEmpty()).toList();
            states = IntStream.range(0, now.size()).boxed().collect(Collectors.toUnmodifiableMap(i -> id(row.seats().get(i).id()),
                    i -> now.get(i).offer().state()));
        }
        return ring;
    }

    /** The ring's places that have something in them now, in the order of the row: what the strip shows. */
    public static List<SelectionWheelRing.Entry> there() {
        return ring() == null ? List.of() : there;
    }

    /**
     * Whether the write at one of these places can be done to what he aims at now. For the strip, which does it there; in the
     * wheel he may choose any of them, for something else.
     */
    public static LineOffer.State state(SelectionWheelRing.Entry place) {
        return states.getOrDefault(place.id(), LineOffer.State.REFUSED);
    }

    private static SelectionWheelRing.Entry place(QuickSeat seat, Facts now) {
        QuickEntry entry = now.entry();
        if (entry == null) {
            return SelectionWheelRing.Entry.empty(null).withNumber(seat.number());
        }
        SelectionWheelRing.Entry place = SelectionWheelRing.Entry.of(id(seat.id()), entry.icon(), entry.says())
                .withNumber(seat.number());
        if (now.target() != null) {
            place = place.withLines(now.target());
        }
        if (entry.lock() != null) {
            // the line says this in place of the target, and what is closed shows by its padlock
            place = place.withLockedReason(now.target() != null ? now.target() : Component.empty());
        }
        LineOffer offer = now.offer();
        if (offer.priced() && offer.souls() > 0) {
            place = place.withPrice(new SelectionWheelRing.Price(SOUL, Component.literal(OwText.souls(offer.souls())),
                    offer.state() != LineOffer.State.SHORT));
        }
        return entry.runsOut() ? place.withTimeLeft(entry.left()) : place;
    }

    /** The id that a place has in the ring, for the entry of the row that sits there. */
    public static ResourceLocation id(String seat) {
        return TheWorldOverHeavenAddon.id(ID_PREFIX + seat);
    }

    private static void pick(SelectionWheelRing.Entry place) {
        for (QuickSeat seat : QuickWrites.row().seats()) {
            if (id(seat.id()).equals(place.id())) {
                LinePress press = QuickWrites.row().pick(seat.id());
                if (press.why() != null) {
                    OwHud.say(press.why(), true);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        if (asked) {
            QuickWrites.row().tick();
        }
        else if (open) {
            QuickWrites.row().rest();
        }
        open = asked;
        asked = false;
    }

    /** Puts the ring on the wheel of his Stand's skills, and on no other wheel. */
    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        SelectionWheelRings.register(TheWorldOverHeavenAddon.id("quick"), (player, power) -> {
            if (!(player instanceof LocalPlayer) || !(power instanceof StandPower) || !TwohStands.isTwoh(player)
                    || OwState.twohDisabled()) {
                return null;
            }
            asked = true;
            return ring();
        });
    }
}
