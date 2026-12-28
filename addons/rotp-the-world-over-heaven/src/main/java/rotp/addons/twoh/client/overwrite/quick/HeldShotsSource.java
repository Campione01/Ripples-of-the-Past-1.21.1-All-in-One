package rotp.addons.twoh.client.overwrite.quick;

import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.ProjectileRelease;
import rotp.addons.twoh.client.overwrite.fx.HeldShots;
import rotp.addons.twoh.client.overwrite.fx.OwFx;
import rotp.addons.twoh.client.overwrite.line.LineOffer;
import rotp.addons.twoh.client.overwrite.line.LinePress;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The shots he holds still in the air, the last of the quick writes for as long as there are any. All of them fly at once,
 * to where he looks, and it costs nothing; the book lets them go one by one.
 */
public final class HeldShotsSource implements QuickSource {
    private static final String ID = "shots";
    private static final List<QuickSeat> SEATS = List.of(new QuickSeat(ID, 0));
    private static final ResourceLocation ARROW = ResourceLocation.withDefaultNamespace("textures/item/arrow.png");
    private static final ResourceLocation KNIFE =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "textures/item/knife.png");
    private static final List<QuickEntry> ARROWS = entry("arrows", ARROW);
    private static final List<QuickEntry> KNIVES = entry("any", KNIFE);
    private static final List<QuickEntry> OTHERS = entry("any", ARROW);

    private static List<QuickEntry> entry(String what, ResourceLocation icon) {
        return List.of(new QuickEntry(ID, Component.translatable("rotp_twoh.quick.release." + what), icon, QuickEntry.LASTS, null));
    }

    @Override
    public List<QuickSeat> seats() {
        return SEATS;
    }

    @Override
    public List<QuickEntry> entries() {
        HeldShots held = OwFx.heldShots();
        return switch (held) {
            case NONE -> List.of();
            case ARROWS -> ARROWS;
            case KNIVES -> KNIVES;
            case OTHERS -> OTHERS;
        };
    }

    @Override
    @Nullable
    public Component target(String id) {
        return null;
    }

    @Override
    public LineOffer offer(String id) {
        return LineOffer.ready(0, List.of());
    }

    @Override
    public LinePress cast(String id) {
        return ProjectileRelease.send(true) ? LinePress.SENT : LinePress.refused(null);
    }
}
