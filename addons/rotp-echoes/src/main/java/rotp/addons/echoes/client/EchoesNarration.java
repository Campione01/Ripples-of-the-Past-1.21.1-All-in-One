package rotp.addons.echoes.client;

import java.util.Locale;
import java.util.function.Function;

import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.echoes.client.EchoesSoundIndex.Row;
import rotp.addons.echoes.state.EchoesOnomatopoeia;

/**
 * What the narrator says for the sound row or the word the keys or the mouse are on, as the drawn lists have no widgets
 * of their own; kept free of client classes so the module's tests can check it.
 */
public final class EchoesNarration {
    public static final String HEADING_FOLDED = "rotp_echoes.narration.sound_select.heading_folded";
    public static final String HEADING_OPEN = "rotp_echoes.narration.sound_select.heading_open";

    private EchoesNarration() {}

    public static Component soundRow(Row row, Function<ResourceLocation, String> shownName) {
        if (row.heading()) {
            return row.folded()
                    ? Component.translatableWithFallback(HEADING_FOLDED, "%s, folded", row.modName())
                    : Component.translatableWithFallback(HEADING_OPEN, "%s, open", row.modName());
        }
        return Component.literal(shownName.apply(row.sound()));
    }

    public static Component word(EchoesOnomatopoeia word) {
        return CommonComponents.joinForNarration(Component.translatable(kindKey(word.type())),
                Component.translatable(word.translationKey()));
    }

    public static String kindKey(EchoesOnomatopoeia.Type type) {
        return "rotp_echoes.onomatopoeia.type." + type.name().toLowerCase(Locale.ROOT);
    }

    /** Vanilla's "Selected list row %s out of %s", counted from one. */
    public static Component position(int index, int size) {
        return Component.translatable("narrator.position.list", index + 1, size);
    }
}
