package rotp.addons.anubis.client.fx;

import java.util.List;
import java.util.Locale;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.TranslatableEnum;
import rotp.addons.anubis.AnubisAddon;

/**
 * The two ways the sword, its spirit and their light look: as the manga draws them, or as the anime does. Everybody chooses for their
 * own eyes; the fight is the same.
 */
public enum SpiritLook implements TranslatableEnum {
    MANGA("anubis", 0, 0, 8, List.of(0x7767AD, 0x8F8ABF, 0x9DA3C7),
            List.of(0xF6FAFF, 0xF6FAFF, 0xDBE7F6, 0xB4C4E4, 0x9A9FD2, 0x8580BD, 0x7167A6, 0x625690), 0xDDEBFA),
    /** With its mouth open it needs more room above its holder's head, and looks down less. */
    ANIME("anubis_anime", 3, 1, 6, List.of(0x9C4E9E, 0xB57ABF, 0xC7A6CE),
            List.of(0xFFF6FD, 0xFFF6FD, 0xF6D9F0, 0xE6B0E2, 0xCF8BD0, 0xB56BBB, 0x9A52A3, 0x7F3F8B), 0xF0E2FA);

    private final ResourceLocation skin;
    private final float standsHigherUnits;
    private final float standsFartherBackUnits;
    private final float looksDownAtMostDegrees;
    private final List<Integer> sheen;
    private final List<Integer> run;
    private final int gleam;

    SpiritLook(String skin, float standsHigherUnits, float standsFartherBackUnits, float looksDownAtMostDegrees, List<Integer> sheen,
            List<Integer> run, int gleam) {
        this.skin = AnubisAddon.id(skin);
        this.standsHigherUnits = standsHigherUnits;
        this.standsFartherBackUnits = standsFartherBackUnits;
        this.looksDownAtMostDegrees = looksDownAtMostDegrees;
        this.sheen = sheen;
        this.run = run;
        this.gleam = gleam;
    }

    @Override
    public Component getTranslatedName() {
        return Component.translatable(LookSettings.KEY + "." + name().toLowerCase(Locale.ROOT));
    }

    /** The Stand skin with its figure. */
    public ResourceLocation skin() {
        return skin;
    }

    /** Than the figure of the manga, behind its holder. */
    public float standsHigherUnits() {
        return standsHigherUnits;
    }

    public float standsFartherBackUnits() {
        return standsFartherBackUnits;
    }

    /** Its muzzle is right above its holder's head. */
    public float looksDownAtMostDegrees() {
        return looksDownAtMostDegrees;
    }

    /** The light on the back of its own blade, from the guard outward. */
    public List<Integer> sheen() {
        return sheen;
    }

    /** The light that runs along an edge, from its head backward. */
    public List<Integer> run() {
        return run;
    }

    /** The cold light that lies still: on the ridge when it has learnt something, and where the blade enters a wall. */
    public int gleam() {
        return gleam;
    }
}
