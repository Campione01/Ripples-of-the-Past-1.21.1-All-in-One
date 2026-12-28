package rotp.addons.twoh.client.overwrite;

import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwModel.Preset;

/**
 * What a tap of X writes into the world now: the chosen quick-write's rule, or an add-on's area when {@code rule} is null.
 * A slot carries no price on the wire; the armed payload's total is the server's quote of what that slot holds.
 */
public record WorldPick(@Nullable WorldModel.Order rule, long cost) {
    @Nullable
    public static WorldPick of(int presetSlot, long armedTotal, List<Preset> presets) {
        for (Preset preset : presets) {
            if (preset.slot() == presetSlot) {
                return preset.world() != null || preset.writesArea() ? new WorldPick(preset.world(), armedTotal) : null;
            }
        }
        return null;
    }
}
