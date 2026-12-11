package rotp.addons.twoh.overwrite;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import javax.annotation.Nullable;

import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * A Stand move's own name, read from its Stand's moveset. The Truth Page names the moves a single-skill seal can pick
 * with it (OwRows), and the tests that need no client read the same names here.
 */
public final class StandMoveNames {
    private static final String ENCODED = "_encoded/";

    private StandMoveNames() {}

    /** The move's own name from its Stand's moveset; the move's name in the id when this side lacks either. */
    public static Component of(@Nullable ResourceLocation stand, ResourceLocation move) {
        String path = move.getPath();
        int split = stand != null && move.getNamespace().equals(stand.getNamespace())
                && path.startsWith(stand.getPath() + "/") ? stand.getPath().length() : path.indexOf('/');
        if (split <= 0) {
            return Component.literal(move.toString());
        }
        String ability = decoded(path.substring(split + 1));
        StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(
                ResourceLocation.fromNamespaceAndPath(move.getNamespace(), path.substring(0, split)));
        try {
            Ability found = type != null && type.getBaseMoveset() != null
                    ? type.getBaseMoveset().getAbility(ability) : null;
            if (found != null) {
                return Component.translatableWithFallback(found.getTranslationKey(), ability);
            }
        }
        catch (RuntimeException ignored) {
            // a moveset this side cannot build still names the move by its id
        }
        return Component.literal(ability);
    }

    private static String decoded(String name) {
        if (!name.startsWith(ENCODED)) {
            return name;
        }
        try {
            return new String(HexFormat.of().parseHex(name.substring(ENCODED.length())), StandardCharsets.UTF_8);
        }
        catch (IllegalArgumentException e) {
            return name;
        }
    }
}
