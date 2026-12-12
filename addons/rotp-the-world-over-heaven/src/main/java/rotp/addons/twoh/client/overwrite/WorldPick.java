package rotp.addons.twoh.client.overwrite;

import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwModel.Assignment;
import rotp.addons.twoh.client.overwrite.OwModel.Preset;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;

/**
 * The world write that holding X casts now (owner decision 10): the chosen quick-write's world rule, else the world
 * rule or time flow chosen on the page. {@code opIndex} is -1 for a world rule. A quick-write slot carries no price on
 * the wire; the armed payload's total is the server's quote of the rule that slot armed, the same number a pinned
 * assignment carries as its cost.
 */
public record WorldPick(@Nullable WorldModel.Order rule, int opIndex, long cost) {
    @Nullable
    public static WorldPick of(int presetSlot, long armedTotal, List<Preset> presets, List<Assignment> pinned) {
        if (presetSlot >= 0) {
            for (Preset preset : presets) {
                if (preset.slot() == presetSlot) {
                    return preset.world() != null ? new WorldPick(preset.world(), -1, armedTotal) : null;
                }
            }
            return null;
        }
        for (Assignment assignment : pinned) {
            if (assignment.target() == TargetKind.WORLD) {
                return new WorldPick(assignment.world(), assignment.world() != null ? -1 : assignment.opIndex(),
                        assignment.cost());
            }
        }
        return null;
    }
}
