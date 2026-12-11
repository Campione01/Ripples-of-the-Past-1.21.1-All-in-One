package rotp.addons.scarymonsters.kind;

import java.util.Locale;

import javax.annotation.Nullable;

/**
 * The finer classes of a conversion's source (owner 2026-11-25, design 0.6.1): what the source was made for. A source
 * may have several (a TNT minecart is a vehicle and an explosive); a kind names the classes it is made for.
 */
public enum SourceClass {
    EXPLOSIVE, CONTAINER, SLEEPABLE, SEAT, VEHICLE, MOUNT, LIGHT, FIRE, REDSTONE, PLANT, WORKSTATION, DECORATION,
    MANNEQUIN;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    @Nullable
    public static SourceClass byId(String id) {
        for (SourceClass sourceClass : values()) {
            if (sourceClass.id().equals(id)) return sourceClass;
        }
        return null;
    }
}
