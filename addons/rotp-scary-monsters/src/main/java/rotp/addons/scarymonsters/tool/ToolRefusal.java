package rotp.addons.scarymonsters.tool;

import java.util.Locale;

public enum ToolRefusal {
    EMPTY_HAND, BLOCK_ITEM, NO_DURABILITY, UNBREAKABLE, MOD_MANAGED, ENCHANTED, ALREADY,
    BLACKLISTED, CAP_FULL, NOT_YOURS;

    public String translationKey() {
        return "scary_monsters.dinosaurize_tool.refused." + name().toLowerCase(Locale.ROOT);
    }
}
