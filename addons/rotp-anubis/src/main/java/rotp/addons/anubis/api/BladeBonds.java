package rotp.addons.anubis.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import com.google.common.collect.MapMaker;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.grip.Grips;

/** Powers that work through the spirit's sword. */
public final class BladeBonds {
    public static final int BETWEEN_BLOWS_TICKS = 10;
    private static boolean applying;
    private static final List<BladeBond> BONDS = new ArrayList<>();
    private static final Map<LivingEntity, Long> LAST_BLOW = new MapMaker().weakKeys().makeMap();

    private BladeBonds() {}

    /** Register once in the work enqueued during common setup. */
    public static void register(BladeBond bond) {
        BONDS.add(bond);
    }

    /** Server. Count the target before any bond can hurt it again. */
    public static void onBlow(Wielder wielder, LivingEntity struck) {
        onBlow(wielder, struck, null);
    }

    private static boolean due(LivingEntity struck) {
        Long last = LAST_BLOW.get(struck);
        return last == null || struck.level().getGameTime() - last >= BETWEEN_BLOWS_TICKS;
    }

    public static void onBlow(Wielder wielder, LivingEntity struck, @Nullable BladeInfusion infusion) {
        boolean ordinary = due(struck);
        if (infusion == null && !ordinary) return;
        if (ordinary) LAST_BLOW.put(struck, struck.level().getGameTime());
        applying = true;
        try {
            if (ordinary && infusion instanceof LentInfusion lent) lent.combinedBlow(wielder, struck);
            else if (infusion != null) infusion.onStroke(wielder, struck);
            if (ordinary) {
                for (BladeBond bond : BONDS) {
                    if (bond == infusion && infusion instanceof LentInfusion) continue;
                    bond.onBlow(wielder, struck);
                }
            }
        } finally {
            applying = false;
        }
        Grips.updateInfusion(wielder);
    }

    /** Server. Damage dealt by a bond is not another blow with the sword. */
    public static boolean applying() {
        return applying;
    }

    /** Both sides. The smallest share applies. */
    public static float willShare(LivingEntity holder, ItemStack sword) {
        float share = 1;
        for (BladeBond bond : BONDS) {
            share = Math.min(share, bond.willShare(holder, sword));
        }
        return share;
    }

    /** Both sides. Every power must allow the holder to wield the blade. */
    public static boolean canWield(LivingEntity holder) {
        for (BladeBond bond : BONDS) {
            if (!bond.canWield(holder)) return false;
        }
        return true;
    }

    /** Server. What all powers together lay on the blade now, the one that is put into it for a while among them. */
    public static List<BladeCoat> coats(Wielder wielder) {
        List<BladeCoat> coats = new ArrayList<>();
        BladeInfusion infusion = BladeInfusions.runs(wielder.holder()) ? BladeInfusions.of(wielder.holder()) : null;
        if (infusion != null) {
            coats.add(infusion.coat(wielder));
        }
        for (BladeBond bond : BONDS) {
            coats.addAll(bond.coats(wielder));
        }
        return List.copyOf(coats);
    }

    /** Client. Any one power can hide the sword. */
    public static boolean isUnseen(LivingEntity holder) {
        for (BladeBond bond : BONDS) {
            if (bond.isUnseen(holder)) {
                return true;
            }
        }
        return false;
    }
}
