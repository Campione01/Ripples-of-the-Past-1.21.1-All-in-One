package rotp.addons.twoh.overwrite.past;

import java.util.Locale;

import net.minecraft.util.StringRepresentable;

/** The kinds of things a being's past is made of, in the order of the specification. */
public enum PastKind implements StringRepresentable {
    ORIGIN(Group.ORIGIN),
    OWNER(Group.TIES),
    NAME(Group.TIES),
    CONVERSION(Group.ORIGIN),
    GRUDGE(Group.TIES),
    VILLAGER(Group.TIES),
    AGE(Group.ORIGIN),
    RIDING(Group.TIES),
    POWERS(Group.ORIGIN),
    WOUND(Group.RECENT),
    HEALING(Group.RECENT),
    EFFECT(Group.RECENT),
    KILL(Group.TIES),
    CHASE(Group.RECENT),
    CARE(Group.RECENT),
    TAMED(Group.TIES),
    THING(Group.RECENT),
    MOVE(Group.RECENT),
    FALL(Group.RECENT),
    BLAST(Group.RECENT),
    BLOCKS(Group.RECENT),
    REWRITTEN(Group.TIES);

    /** The groups the page filters by. */
    public enum Group { RECENT, TIES, ORIGIN }

    private final Group group;
    private final String name = name().toLowerCase(Locale.ROOT);

    PastKind(Group group) {
        this.group = group;
    }

    public Group group() {
        return group;
    }

    /** Where a being comes from and whose it is cost the same however long ago it was. */
    boolean isAgeless() {
        return ordinal() <= POWERS.ordinal() || this == TAMED;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
