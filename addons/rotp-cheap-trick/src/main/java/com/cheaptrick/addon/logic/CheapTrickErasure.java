package com.cheaptrick.addon.logic;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.compat.TwohCompat;
import com.cheaptrick.addon.data.CheapTrickData;
import com.cheaptrick.addon.entity.CheapTrickEntity;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import rotp.core.api.stand.AppearedStands;
import rotp.core.api.time.event.RewindAppliedEvent;

/** Cheap Trick erased by The World Over Heaven: it never comes again by nature in this world, and no rewind undoes that. */
@EventBusSubscriber(modid = CheapTrickAddon.MOD_ID)
public final class CheapTrickErasure {
    /** The servers in whose worlds it was erased at the end of the last tick: the world's list goes back with a whole world. */
    private static final Set<MinecraftServer> ERASED = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<MinecraftServer> REWOUND = Collections.newSetFromMap(new WeakHashMap<>());

    private CheapTrickErasure() {}

    /**
     * It is erased, wherever it is, and nobody is hurt.
     *
     * @param by the user of The World Over Heaven; null: nobody to name
     * @return false when there is no Cheap Trick
     */
    public static boolean erase(MinecraftServer server, @Nullable LivingEntity by) {
        if (!CheapTrickData.get(server).exists()) {
            return false;
        }
        CheapTrickEntity body = CheapTrickBodies.find(server);
        CheapTrickManager.assign(server, null);
        // Only now does a client draw the body by itself, which was on a back until then.
        if (body != null) {
            TwohCompat.showErasure(by, body);
        }
        AppearedStands.neverAgain(server, CheapTrickAddon.CHEAP_TRICK.getId());
        return true;
    }

    @SubscribeEvent
    public static void onRewind(RewindAppliedEvent event) {
        REWOUND.add(event.getLevel().getServer());
    }

    /** At the end of a tick. An operator who takes it off the list lets it come again; a rewind does not. */
    static void settle(MinecraftServer server) {
        boolean erased = AppearedStands.isNeverAgain(server, CheapTrickAddon.CHEAP_TRICK.getId());
        if (REWOUND.remove(server) && !erased && ERASED.contains(server)) {
            CheapTrickManager.assign(server, null);
            AppearedStands.neverAgain(server, CheapTrickAddon.CHEAP_TRICK.getId());
        }
        else if (erased) {
            ERASED.add(server);
        }
        else {
            ERASED.remove(server);
        }
    }
}
