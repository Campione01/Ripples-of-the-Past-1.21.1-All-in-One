package rotp.core.api.interplay;

import java.util.Locale;

public enum Element {
    FIRE, COLD, WATER, ELECTRIC, LIGHT, HAMON, SPIN, EXPLOSION;

    public String id() { return name().toLowerCase(Locale.ROOT); }
}
