package rotp.addons.stand_bearing_creatures.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Stream;

import com.mojang.logging.LogUtils;
import rotp.core.config.editor.ConfigChoices;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.standpower.datapack.DataDrivenStandsLoader;

import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;

@EventBusSubscriber(modid = MobsWithPowersAddon.MOD_ID)
public final class MobStandChecklist {
    private MobStandChecklist() {}

    static Stream<String> ids() {
        return Stream.concat(JojoRegistries.DEFAULT_STANDS_REG.keySet().stream(),
                DataDrivenStandsLoader.serverDatapackStandIds()).distinct().map(Object::toString);
    }

    static List<ConfigChoices.Choice> choices(MinecraftServer server) {
        var choices = new ArrayList<>(ConfigChoices.stands().choices(server));
        DataDrivenStandsLoader.serverDatapackStandIds().filter(id -> !JojoRegistries.DEFAULT_STANDS_REG.containsKey(id))
                .sorted().forEach(id -> choices.add(new ConfigChoices.Choice(id.toString(), id.toString(),
                        Util.makeDescriptionId("stand", id), ConfigChoices.IconKind.STAND, null)));
        return choices;
    }

    @SubscribeEvent
    public static void onServerStart(ServerAboutToStartEvent event) {
        includeNewStands();
    }

    @SubscribeEvent
    public static void onReload(OnDatapackSyncEvent event) {
        if (event.getPlayer() == null) {
            includeNewStands();
        }
    }

    // A saved list holds only checked IDs. Remember which IDs have been offered so installing another add-on
    // gives just its new Stands their defaults, without rechecking a Stand the owner deliberately unticked.
    private static void includeNewStands() {
        Path file = FMLPaths.CONFIGDIR.get().resolve("rotp_mwp-known-stands.txt");
        try {
            boolean first = Files.notExists(file);
            var known = new TreeSet<String>();
            if (first) {
                // The COMMON file already covers the registry. Data packs arrive after it loads.
                JojoRegistries.DEFAULT_STANDS_REG.keySet().forEach(id -> known.add(id.toString()));
            }
            else {
                known.addAll(Files.readAllLines(file));
            }
            var setting = MobPowerConfig.ALLOWED_STANDS_FOR_MOBS;
            var checked = new ArrayList<String>(setting.get());
            for (String id : MobPowerConfig.defaultStands()) {
                if (!known.contains(id) && !checked.contains(id)) {
                    checked.add(id);
                }
            }
            boolean changed = !checked.equals(setting.get());
            if (changed) {
                setting.set(checked);
            }
            // Only the old shipped list duplicated Catch the Rainbow's checkbox. Leave custom blocks intact.
            var blocked = MobPowerConfig.BLOCKED_STANDS_FOR_MOBS;
            if (first && blocked.get().equals(List.of("rotp_wr:weather_report", "rotp_ctr:catch_the_rainbow",
                    "rotp_lovers:lovers"))) {
                blocked.set(blocked.getDefault());
                changed = true;
            }
            if (changed) {
                MobPowerConfig.SPEC.save();
            }
            if (known.addAll(ids().toList()) || first) {
                Files.write(file, known);
            }
        }
        catch (IOException error) {
            LogUtils.getLogger().error("Could not update the known mob Stands in {}", file, error);
        }
    }
}
