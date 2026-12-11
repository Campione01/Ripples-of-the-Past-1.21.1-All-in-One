package rotp.addons.scarymonsters.skill;

import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.kind.DinosaurKind.KindList;

/**
 * Make Dinosaur's cost and cap classes (owner 2026-11-25: 「視使用對象不同而消耗不同，同時不同種類的轉化有上限，但可以隨覺悟進化而增加」,
 * design 0.6.4): one by list and size, plus the source classes with a cap of their own. The defaults are the design's
 * table; the server's numbers are in {@code makeDinosaur.costs}.
 */
public enum CostClass {
    LIVING_SMALL("livingSmall", 15.0D, 4, List.of(1, 2, 3, 4)),
    LIVING_MEDIUM("livingMedium", 30.0D, 2, List.of(1, 2, 3, 4)),
    LIVING_LARGE("livingLarge", 60.0D, 1, List.of(2, 4)),
    OBJECT_SMALL("objectSmall", 10.0D, 4, List.of(1, 2, 3, 4)),
    OBJECT_MEDIUM("objectMedium", 20.0D, 3, List.of(1, 2, 3, 4)),
    OBJECT_LARGE("objectLarge", 40.0D, 1, List.of(2, 4)),
    CONTAINER("container", 15.0D, 2, List.of(1, 2, 3, 4)),
    SLEEPABLE("sleepable", 15.0D, 1, List.of(2, 4)),
    VEHICLE("vehicle", 10.0D, 2, List.of(2, 4)),
    EXPLOSIVE("explosive", 30.0D, 1, List.of(2, 4)),
    RIDE_FLIGHT("rideFlight", 30.0D, 1, List.of(4));

    private final String id;
    private final double stamina;
    private final int cap;
    private final List<Integer> rises;

    CostClass(String id, double stamina, int cap, List<Integer> rises) {
        this.id = id;
        this.stamina = stamina;
        this.cap = cap;
        this.rises = rises;
    }

    /** Its config section and name. */
    public String id() {
        return id;
    }

    public double defaultStamina() {
        return stamina;
    }

    public int defaultCap() {
        return cap;
    }

    /** The Resolve levels at which its cap grows by one. */
    public List<Integer> defaultRises() {
        return rises;
    }

    public String translationKey() {
        return "scary_monsters.cost_class." + id;
    }

    public static CostClass base(KindList list, ScaryDinosaurType size) {
        boolean living = list == KindList.LIVING;
        return switch (size) {
            case SMALL -> living ? LIVING_SMALL : OBJECT_SMALL;
            case MEDIUM -> living ? LIVING_MEDIUM : OBJECT_MEDIUM;
            case LARGE -> living ? LIVING_LARGE : OBJECT_LARGE;
        };
    }

    @Nullable
    public static CostClass byId(String id) {
        for (CostClass costClass : values()) {
            if (costClass.id.equals(id)) return costClass;
        }
        return null;
    }
}
