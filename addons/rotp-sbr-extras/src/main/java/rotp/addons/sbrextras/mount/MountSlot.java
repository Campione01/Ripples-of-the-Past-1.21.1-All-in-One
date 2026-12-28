package rotp.addons.sbrextras.mount;

import java.util.List;

import rotp.addons.sbrextras.ExtrasConfig.Feature;

/** Wardrobe indices are independent of the vanilla inventory and of slot visibility. */
public enum MountSlot {
    HEAD(Feature.CLOTHING_AND_TACK),
    CHEST(Feature.CLOTHING_AND_TACK),
    LEGS(Feature.CLOTHING_AND_TACK),
    PLATE(Feature.NUMBER_TAGS);

    public static final List<MountSlot> ORDER = List.of(HEAD, CHEST, LEGS, PLATE);

    private final Feature feature;

    MountSlot(Feature feature) {
        this.feature = feature;
    }

    public Feature feature() {
        return feature;
    }

    public int index() {
        return ORDER.indexOf(this);
    }

    public static MountSlot byIndex(int index) {
        return ORDER.get(index);
    }
}
