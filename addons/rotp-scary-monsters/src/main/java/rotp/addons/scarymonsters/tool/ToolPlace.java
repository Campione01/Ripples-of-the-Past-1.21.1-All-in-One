package rotp.addons.scarymonsters.tool;

import java.util.Locale;

public enum ToolPlace {
    MAIN_HAND, OFF_HAND, HEAD, CHEST, LEGS, FEET, INVENTORY, INSIDE_ITEM, ENDER_CHEST,
    OTHER_PLAYER, MOB, CONTAINER, GROUND, UNKNOWN;

    public String translationKey() {
        return "scary_monsters.dinosaurize_tool.place." + name().toLowerCase(Locale.ROOT);
    }
}
