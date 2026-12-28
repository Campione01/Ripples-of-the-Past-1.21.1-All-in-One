package rotp.addons.twoh.client.overwrite.line;

import net.minecraft.network.chat.Component;

/**
 * What a rewrite is about. Where too much can be rewritten for one list, a view names these first, in this order, and only
 * those that hold something for the target.
 */
public enum LineClass {
    LIFE("gui.rotp_twoh.page.stat.health"),
    TRAITS("gui.rotp_twoh.lines.class.traits"),
    FORM("gui.rotp_twoh.lines.class.form"),
    BODY("gui.rotp_twoh.lines.class.body"),
    STATUS("gui.rotp_twoh.lines.class.status"),
    WILL("overwrite.rotp_twoh.group.will"),
    RELATIONS("gui.rotp_twoh.lines.class.relations"),
    TIME("overwrite.rotp_twoh.group.time"),
    POSITION("overwrite.rotp_twoh.group.position"),
    /** What it has lived through is told in whole sentences: they never stand among the short names, however few there are. */
    PAST("past.rotp_twoh.title"),
    STAND("gui.rotp_twoh.page.stat.stand"),
    CORPSE("gui.rotp_twoh.lines.class.corpse"),
    ITEMS("gui.rotp_twoh.form.filter.items");

    private final String key;

    LineClass(String key) {
        this.key = key;
    }

    /** Its name, two characters in Chinese. */
    public Component words() {
        return Component.translatable(key);
    }
}
