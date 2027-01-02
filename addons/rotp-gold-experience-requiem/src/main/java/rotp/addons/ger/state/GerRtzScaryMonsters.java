package rotp.addons.ger.state;

import com.mojang.logging.LogUtils;

import rotp.addons.ger.state.GerRtzMark.MadeOf;
import rotp.addons.scarymonsters.api.DinosaurTurnEvent;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import net.minecraft.world.entity.Entity;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/**
 * Who has become a dinosaur since a mark, and what has come out of one, where Scary Monsters is loaded. It posts none of the
 * game's own conversion events, on which others take what the creature wears.
 */
public final class GerRtzScaryMonsters {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String SCARY_MONSTERS_MOD_ID = "scary_monsters";

    private GerRtzScaryMonsters() {}

    public static void listen() {
        if (!ModList.get().isLoaded(SCARY_MONSTERS_MOD_ID)) {
            return;
        }
        try {
            ScaryMonstersBridge.listen();
        }
        catch (LinkageError exception) {
            LOGGER.warn("This Scary Monsters does not tell what it turns into dinosaurs: after a Return to Zero it can be there twice",
                    exception);
        }
    }

    // Keep references to optional Scary Monsters classes behind the loaded-mod check.
    private static final class ScaryMonstersBridge {
        private ScaryMonstersBridge() {}

        private static void listen() {
            NeoForge.EVENT_BUS.addListener(DinosaurTurnEvent.class, ScaryMonstersBridge::onTurn);
        }

        private static void onTurn(DinosaurTurnEvent event) {
            Entity from = event.getFrom();
            Entity into = event.getInto();
            GerRtzMarkEvents.tellEachMark(from != null ? from : into, (mark, hostile) -> {
                if (!mark.opened()) {
                    return;
                }
                if (from != null && into != null) {
                    mark.converted(from.getUUID(), into.getUUID(), hostile);
                }
                else if (into != null) {
                    mark.dinosaurMade(into.getUUID(), new MadeOf(event.getBlock(), event.getCarrier()));
                }
                if (from instanceof ScaryDinosaurEntity) {
                    mark.dinosaurRefilled(from.getUUID());
                }
                if (into instanceof ScaryDinosaurEntity) {
                    mark.dinosaurRefilled(into.getUUID());
                }
            });
        }
    }
}
