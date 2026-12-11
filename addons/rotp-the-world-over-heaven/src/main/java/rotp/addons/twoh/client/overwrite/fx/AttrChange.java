package rotp.addons.twoh.client.overwrite.fx;

import rotp.addons.twoh.net.AttributeEditorPayloads.ChangeKind;

/** The picture of a growth or Curios slot change (overwrite_attribute_change v1), without the game. */
public enum AttrChange {
    GROW_UP, GROW_YOUNG, SLOT_GAINED, SLOT_LOST, NONE;

    /** Growth 0 is adult and 1 young; a slot change by its count; nothing when nothing changed. */
    public static AttrChange of(ChangeKind kind, int before, int after) {
        if (before == after) {
            return NONE;
        }
        return switch (kind) {
            case GROWTH -> after == 0 ? GROW_UP : GROW_YOUNG;
            case CURIOS_SLOT -> after > before ? SLOT_GAINED : SLOT_LOST;
        };
    }
}
