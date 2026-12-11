package rotp.addons.stand_bearing_creatures.entity.tactic;

import java.util.List;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import net.minecraft.world.entity.Mob;
import rotp.core.api.stand.StandSlots;
import rotp.core.init.ModSpecialActions;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

final class FriendlySupportLineup {
    private static final int SWITCH_TICKS = 60;

    enum Entry {
        NATIVE, COMBAT_RETURN, SUPPORT, IN_PLACE_SUPPORT
    }

    private final Mob mob;
    @Nullable
    private Manifestation selected;
    @Nullable
    private SupportAction action;
    @Nullable
    private SwitchLock switchLock;
    @Nullable
    private StandPower combatReturn;

    FriendlySupportLineup(Mob mob) {
        this.mob = mob;
    }

    void advance() {
        if (selected != null && !selected.isCurrent(mob)) {
            clearSelection();
        }
        if (action != null && !action.barraging() && now() >= action.visibleUntil()) {
            action = null;
        }
        if (switchLock != null && now() >= switchLock.until()) {
            switchLock = null;
        }
    }

    void clearManifestation() {
        clearSelection();
        switchLock = null;
    }

    void clearSelection() {
        selected = null;
        action = null;
        combatReturn = null;
    }

    @Nullable
    StandPower current() {
        if (selected != null && manifested(selected.power())) {
            return selected.power();
        }
        return StandSlots.powers(mob).stream().filter(FriendlySupportLineup::manifested).findFirst().orElse(null);
    }

    boolean returnsCombatTo(StandPower power) {
        return combatReturn == power && FriendlyStandSupport.Kind.of(power) == null
                || StandSlots.powers(mob).stream().anyMatch(other -> other != power
                        && FriendlyStandSupport.supportOnly(other) && manifested(other));
    }

    boolean resumesManagedSupport(StandPower power) {
        return selected != null && selected.supportOrigin() && returnsCombatTo(power);
    }

    boolean mayHandoff(StandPower power, Entry entry, boolean emergency) {
        if (entry == Entry.IN_PLACE_SUPPORT) {
            return true;
        }
        if (switchLock != null && switchLock.slot() != StandSlots.slotOf(power)) {
            return false;
        }
        return action == null || action.stand() == power.getSummonedStandEntity()
                || !action.barraging() && emergency;
    }

    boolean barraging() {
        return action != null && action.barraging();
    }

    boolean actionKeepsOut(StandPower power) {
        return action != null && action.stand() == power.getSummonedStandEntity();
    }

    boolean recallProtected(StandPower power) {
        return switchLock != null && switchLock.slot() == StandSlots.slotOf(power) || actionKeepsOut(power);
    }

    boolean handoff(StandPower power, Entry entry, boolean emergency, int displayTicks, BooleanSupplier activate) {
        if (!mayHandoff(power, entry, emergency)) {
            return false;
        }
        boolean exclusive = entry == Entry.SUPPORT || entry == Entry.COMBAT_RETURN;
        List<StandPower> outgoing = exclusive ? StandSlots.powers(mob).stream()
                .filter(other -> other != power && (manifested(other) || nativeRetractionSource(other))).toList()
                : List.of();
        if ((!outgoing.isEmpty() && switchLock != null) || !activate.getAsBoolean()) {
            return false;
        }
        if (entry == Entry.IN_PLACE_SUPPORT) {
            return true;
        }
        if (!outgoing.isEmpty()) {
            switchLock = new SwitchLock(StandSlots.slotOf(power), now() + SWITCH_TICKS);
            for (StandPower other : outgoing) {
                StandSlots.unsummon(mob, StandSlots.slotOf(other));
            }
        }
        if (entry == Entry.NATIVE && selected != null) {
            return true;
        }
        var stand = power.getSummonedStandEntity();
        var instance = power.getStandInstance().orElse(null);
        if (stand == null || instance == null) {
            clearSelection();
            return true;
        }
        boolean support = entry == Entry.SUPPORT;
        selected = new Manifestation(power, instance, stand, support);
        action = support && (displayTicks > 0 || CrazyDiamondSupportBarrage.isActive(stand))
                ? new SupportAction(stand, now() + displayTicks) : null;
        combatReturn = support && FriendlyStandSupport.Kind.of(power) != null
                && !FriendlyStandSupport.supportOnly(power) ? outgoing.stream()
                .filter(other -> FriendlyStandSupport.Kind.of(other) == null)
                .findFirst().orElse(null) : null;
        return true;
    }

    private boolean nativeRetractionSource(StandPower power) {
        return selected != null && selected.power() == power && !selected.supportOrigin()
                && unsummoning(selected.stand());
    }

    private long now() {
        return mob.level().getGameTime();
    }

    static boolean manifested(StandPower power) {
        StandEntity stand = power.getSummonedStandEntity();
        return power.isSummoned() && stand != null && stand.isAlive() && !unsummoning(stand);
    }

    static boolean unsummoning(StandEntity stand) {
        var action = stand.getCurStandAction();
        return action != null && action.ability == ModSpecialActions.STAND_UNSUMMON.get();
    }

    private record Manifestation(StandPower power, StandInstance instance, StandEntity stand, boolean supportOrigin) {
        boolean isCurrent(Mob mob) {
            return StandSlots.power(mob, StandSlots.slotOf(power)) == power && power.isSummoned() && stand.isAlive()
                    && (!supportOrigin || !unsummoning(stand)) && power.getSummonedStandEntity() == stand
                    && power.getStandInstance().orElse(null) == instance;
        }
    }

    private record SwitchLock(int slot, long until) {}

    private record SupportAction(StandEntity stand, long visibleUntil) {
        boolean barraging() {
            return CrazyDiamondSupportBarrage.isActive(stand);
        }
    }
}
