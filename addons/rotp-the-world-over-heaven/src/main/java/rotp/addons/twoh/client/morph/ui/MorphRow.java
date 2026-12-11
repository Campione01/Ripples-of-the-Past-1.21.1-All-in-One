package rotp.addons.twoh.client.morph.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

import javax.annotation.Nullable;

import rotp.core.api.skillbar.SkillBarExtraRow;

import net.minecraft.resources.ResourceLocation;

/**
 * The morph's row on the core's skill bar (ADDENDUM-61 3; core API rotp.core.api.skillbar, morph\HANDOFF-SKILLBAR.md):
 * "Form: &lt;species&gt;" and one slot per ability the server synced, each with its name, its picture, the cooldown
 * share still to run and whether it fires now. A press sends that slot's index on the wire, not its place in the row
 * (a form with only a secondary ability shows one slot that is slot 1). No form, or no ability synced: no row.
 */
public final class MorphRow {
    private MorphRow() {}

    /** The row for a player in {@code species} now, pressing through {@code press}; null when there is none. */
    @Nullable
    public static SkillBarExtraRow row(@Nullable ResourceLocation species, @Nullable MorphRowState.Snapshot snap,
            long now, IntConsumer press) {
        if (species == null) {
            return null;
        }
        List<MorphRowState.View> views = MorphRowState.views(snap, now);
        if (views.isEmpty()) {
            return null;
        }
        List<SkillBarExtraRow.Slot> slots = new ArrayList<>(views.size());
        for (MorphRowState.View v : views) {
            int wire = v.wire();
            slots.add(new SkillBarExtraRow.Slot(MorphRowText.icon(v.ability(), species),
                    MorphRowText.name(v.ability(), species), v.cooldown(), v.ready(), () -> press.accept(wire)));
        }
        return new SkillBarExtraRow(MorphRowText.title(species), slots);
    }
}
