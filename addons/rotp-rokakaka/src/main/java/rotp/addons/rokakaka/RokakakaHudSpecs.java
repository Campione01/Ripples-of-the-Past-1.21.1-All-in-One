package rotp.addons.rokakaka;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import rotp.core.client.ui.hud_layout.HudAnchor;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudFrame;
import rotp.core.client.ui.hud_layout.HudPreview;
import rotp.core.client.ui.hud_layout.HudRef;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.hud_layout.HudStack;
import rotp.core.client.ui.hud_layout.HudTier;

/**
 * The fixed Rokakaka HUD elements as the core HUD layout knows them: ids, stacks and the default boxes RokakakaHud
 * draws in at scale 1. Packing moves them out of the way (under boss bars and effect icons, past the off-hand slot and
 * the attack indicators) and the player may place them. No client class here, so the GameTests pack these very specs.
 */
public final class RokakakaHudSpecs {
    private RokakakaHudSpecs() {}

    public static final String BADGE = "rotp_rokakaka:disease_badge";
    public static final String FIGURE = "rotp_rokakaka:zone_figure";
    public static final String PAIRING = "rotp_rokakaka:pairing_bar";
    public static final String CONTACT = "rotp_rokakaka:contact_bar";
    public static final List<String> IDS = List.of(BADGE, FIGURE, PAIRING, CONTACT);

    static final int ICON = 16;
    static final int BAR_WIDTH = 91;
    // a 16-letter player name in the vanilla font; longer contact names are clipped
    static final int CONTACT_TEXT_MAX = 96;

    /** 24 x 24 under the right edge (GAMEPLAY-SUGGESTIONS 2.4); packing puts it below vanilla's effect icons. */
    static HudBox badge(HudFrame frame) {
        return new HudBox(frame.width() - 34, 6, 24, 24);
    }

    /** The 20 x 28 figure 7 right of the hotbar (418 of 640), and the brain count beside it with its shadow. */
    static HudBox figure(HudFrame frame, @Nullable Component brain) {
        int width = brain == null ? 20 : 40 + frame.textWidth(brain) + 1;
        return new HudBox(frame.ref(HudRef.HOTBAR).right() + 7, frame.height() - 32, width, 28);
    }

    /** Wall Eyes countdown under the crosshair: the label, and 2 below it the 91 x 5 boss-bar strip. */
    static HudBox pairing(HudFrame frame, Component label) {
        int width = Math.max(BAR_WIDTH, frame.textWidth(label));
        return new HudBox(frame.width() / 2 - width / 2, frame.height() / 2 + 16, width, 16);
    }

    /** New fruit: the fruit's icon and the partner's name (null: the longest name) in the pairing bar's place. */
    static HudBox contact(HudFrame frame, @Nullable Component name) {
        int text = name == null ? CONTACT_TEXT_MAX : Math.min(CONTACT_TEXT_MAX, frame.textWidth(name));
        int width = ICON + 3 + text;
        return new HudBox(frame.width() / 2 - width / 2, frame.height() / 2 + 16, width, ICON);
    }

    /** The element's box this frame from the text it shows (null where it has none). */
    static HudBox box(String id, HudFrame frame, @Nullable Component text) {
        return switch (id) {
            case BADGE -> badge(frame);
            case FIGURE -> figure(frame, text);
            case PAIRING -> pairing(frame, text);
            case CONTACT -> contact(frame, text);
            default -> throw new IllegalArgumentException(id);
        };
    }

    /**
     * {@code visible} is the drawer's own test; {@code text} what it shows now, or a sample while it is hidden (the
     * editor); {@code widest} the widest it can show, which packing keeps free for a part that comes and goes.
     */
    static HudSpec spec(String id, BooleanSupplier visible, Supplier<Component> text, Supplier<Component> widest,
                        @Nullable HudPreview preview) {
        var spec = HudSpec.builder(id, RokakakaAddon.MOD_ID).tags("any").visible(visible).preview(preview)
                .box(frame -> box(id, frame, text.get())).reserved(frame -> box(id, frame, widest.get()));
        return switch (id) {
            case BADGE -> spec.anchor(HudAnchor.TOP_RIGHT).stack(HudStack.TOP_RIGHT, HudTier.PERSISTENT).build();
            case FIGURE -> spec.anchor(new HudAnchor(HudRef.HOTBAR, 1, 1, 0, 1, false))
                    .stack(HudStack.HOTBAR_RIGHT, HudTier.PERSISTENT).build();
            case PAIRING, CONTACT -> spec.anchor(HudAnchor.below(HudRef.CROSSHAIR))
                    .stack(HudStack.CROSSHAIR_BELOW, HudTier.TRANSIENT).build();
            default -> throw new IllegalArgumentException(id);
        };
    }
}
