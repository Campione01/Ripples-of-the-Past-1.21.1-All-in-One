package rotp.addons.scarymonsters.skill;

import java.util.EnumSet;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.ScaryMonstersConfig.CostSettings;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.kind.DinosaurKind;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.addons.scarymonsters.kind.DinosaurKind.KindList;
import rotp.addons.scarymonsters.kind.SourceClass;
import rotp.addons.scarymonsters.state.SkillDinosaurData;
import rotp.core.powersystem.standpower.StandPower;

/**
 * What a Make Dinosaur conversion costs and how many its user may have (owner 2026-11-25, design 0.6.4): stamina by
 * its classes, paid when it succeeds (an uncommon object costs more); a cap per class that rises with Resolve, counting
 * his live skill dinosaurs; a source counts against every class it belongs to. The virus stays free and uncapped.
 */
public final class MakeDinosaurCosts {
    private MakeDinosaurCosts() {}

    public static CostSettings settings(CostClass costClass) {
        return ScaryMonstersConfig.COSTS.get(costClass);
    }

    /**
     * The classes a conversion counts against: its list and size class, the source classes with a cap of their own,
     * and ride-flight when its kind is a large flyer that carries a rider.
     */
    public static Set<CostClass> classesOf(KindList list, ScaryDinosaurType size, Set<SourceClass> sources,
            @Nullable DinosaurKind kind) {
        Set<CostClass> classes = EnumSet.of(CostClass.base(list, size));
        if (sources.contains(SourceClass.CONTAINER)) classes.add(CostClass.CONTAINER);
        if (sources.contains(SourceClass.SLEEPABLE)) classes.add(CostClass.SLEEPABLE);
        if (sources.contains(SourceClass.VEHICLE)) classes.add(CostClass.VEHICLE);
        if (sources.contains(SourceClass.EXPLOSIVE)) classes.add(CostClass.EXPLOSIVE);
        if (kind != null && kind.body() == Body.FLYING && kind.rideable() && size == ScaryDinosaurType.LARGE) {
            classes.add(CostClass.RIDE_FLIGHT);
        }
        return classes;
    }

    /** The stamina a conversion of these classes costs; an uncommon object costs the server's factor more. */
    public static float stamina(Set<CostClass> classes, boolean uncommon) {
        double total = 0.0D;
        for (CostClass costClass : classes) total += settings(costClass).stamina().get();
        return (float) (uncommon ? total * ScaryMonstersConfig.UNCOMMON_COST_FACTOR.get() : total);
    }

    /** A class's cap at this Resolve level: its base, one more at each of its rises reached. */
    public static int cap(CostClass costClass, int resolve) {
        CostSettings settings = settings(costClass);
        int cap = settings.cap().get();
        for (Integer level : settings.capRises().get()) {
            if (level != null && level <= resolve) cap++;
        }
        return cap;
    }

    /** The next Resolve level at which a class's cap grows, or -1 when it no longer grows. */
    public static int nextRise(CostClass costClass, int resolve) {
        int next = -1;
        for (Integer level : settings(costClass).capRises().get()) {
            if (level != null && level > resolve && (next < 0 || level < next)) next = level;
        }
        return next;
    }

    public static int resolve(ServerPlayer user) {
        StandPower power = StandPower.get(user);
        return power != null ? power.getResolveLevel() : 0;
    }

    public static int used(ServerPlayer user, CostClass costClass) {
        return SkillDinosaurData.get(user.serverLevel()).count(user.getUUID(), costClass);
    }

    /** Why the user may not make one more of these classes ("Explosive dinosaurs: 1 of 1 (more at Resolve 2)"), or null. */
    @Nullable
    public static Component capRefusal(ServerPlayer user, Set<CostClass> classes) {
        int resolve = resolve(user);
        for (CostClass costClass : classes) {
            int used = used(user, costClass);
            int cap = cap(costClass, resolve);
            if (used < cap) continue;
            int next = nextRise(costClass, resolve);
            Component name = Component.translatable(costClass.translationKey());
            return next < 0 ? Component.translatable("scary_monsters.make_dinosaur.refused.cap", name, used, cap)
                    : Component.translatable("scary_monsters.make_dinosaur.refused.cap_more", name, used, cap, next);
        }
        return null;
    }
}
