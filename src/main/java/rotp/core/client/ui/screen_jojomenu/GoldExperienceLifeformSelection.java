package rotp.core.client.ui.screen_jojomenu;

import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.network.c2s.ClGELifeformButtonPacket;
import rotp.core.network.c2s.ClGELifeformGenePacket;
import rotp.core.network.c2s.ClGELifeformUiPacket;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * What Choose Lifeform tells the server of the choice, in the order the server reads it: OPEN as the window opens (the
 * roster, the gene library and the point details come while it is open), the choice as a click makes it (a kind, one of
 * its forms, or a gene), CLOSE as it goes. Switching tabs, looking around or closing without a click sends no choice:
 * the server keeps its own.
 */
final class GoldExperienceLifeformSelection {
    private GoldExperienceLifeformSelection() {}

    static void open(Consumer<CustomPacketPayload> sender) {
        sender.accept(new ClGELifeformUiPacket(ClGELifeformUiPacket.Action.OPEN, ""));
    }

    /**
     * The click's choice, before the window closes. In the Genes tab: the gene chosen, by its UUID. Else the kind chosen, also when it is
     * the kind chosen before: the server's taking it clears a gene chosen before (a gene packet always names a gene, so
     * there is no gene packet for "none"); the user's {@code state} takes the kind at once, so a Create pressed before the
     * server answers makes it. Nothing when the choice is not one the window lists.
     *
     * @return whether a choice went
     */
    static boolean done(boolean genesTab, @Nullable String kindId, boolean kindListed, @Nullable String geneId,
            boolean geneListed, @Nullable GoldExperienceLifeformState state, Consumer<CustomPacketPayload> sender) {
        if (genesTab) {
            UUID gene = geneId != null && geneListed ? uuid(geneId) : null;
            if (gene == null) {
                return false;
            }
            sender.accept(new ClGELifeformGenePacket(ClGELifeformGenePacket.Action.SELECT, gene));
            return true;
        }
        if (kindId == null || !kindListed) {
            return false;
        }
        sender.accept(new ClGELifeformButtonPacket(kindId));
        if (state != null) {
            state.setSelectedFromSync(kindId);
        }
        return true;
    }

    /**
     * A form's choice from a kind's strip, before the window closes: the kind with its appearance ({@code null}: the
     * kind's own) and its age. The state keeps them for the next Create and sends the kind, as {@link #done} does.
     * Nothing when the kind is not one the window lists.
     *
     * @return whether a choice went
     */
    static boolean form(String kindId, boolean kindListed, @Nullable String appearanceId, boolean baby,
            @Nullable GoldExperienceLifeformState state, Consumer<CustomPacketPayload> sender) {
        if (!kindListed || state == null) {
            return false;
        }
        sender.accept(state.selectionRequest(kindId, appearanceId, baby));
        return true;
    }

    static void close(Consumer<CustomPacketPayload> sender) {
        sender.accept(new ClGELifeformUiPacket(ClGELifeformUiPacket.Action.CLOSE, ""));
    }

    @Nullable
    private static UUID uuid(String id) {
        try {
            return UUID.fromString(id);
        }
        catch (IllegalArgumentException notAnId) {
            return null;
        }
    }
}
