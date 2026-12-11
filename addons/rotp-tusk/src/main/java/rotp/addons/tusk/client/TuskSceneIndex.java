package rotp.addons.tusk.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.NailAirBladeEntity;
import rotp.addons.tusk.entity.TuskEntity;

/**
 * The few entities Tusk's client scenes look at, found in one walk of the loaded entities per tick (before every other
 * Tusk tick listener). Scene ticks and render callbacks read these short lists instead of walking the whole level, so
 * a level with no Tusk in it costs them nothing.
 */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class TuskSceneIndex {
    private static final List<TuskEntity> STANDS = new ArrayList<>();
    private static final List<NailAirBladeEntity> SHEETS = new ArrayList<>();
    private static final List<EnderDragon> DRAGONS = new ArrayList<>();
    private static final List<TuskEntity> STANDS_VIEW = Collections.unmodifiableList(STANDS);
    private static final List<NailAirBladeEntity> SHEETS_VIEW = Collections.unmodifiableList(SHEETS);
    private static final List<EnderDragon> DRAGONS_VIEW = Collections.unmodifiableList(DRAGONS);
    @Nullable private static ClientLevel level;

    private TuskSceneIndex() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void tick(ClientTickEvent.Pre event) {
        rebuild(Minecraft.getInstance().level);
    }

    private static void rebuild(@Nullable ClientLevel world) {
        STANDS.clear();
        SHEETS.clear();
        DRAGONS.clear();
        level = world;
        if (world == null) {
            return;
        }
        for (Entity entity : world.entitiesForRendering()) {
            if (entity instanceof TuskEntity stand) {
                STANDS.add(stand);
            } else if (entity instanceof NailAirBladeEntity sheet) {
                SHEETS.add(sheet);
            } else if (entity instanceof EnderDragon dragon) {
                DRAGONS.add(dragon);
            }
        }
    }

    /** Still in the client's current level: an entry can be removed between the tick and a frame. */
    public static boolean live(Entity entity) {
        return !entity.isRemoved() && entity.level() == level && level == Minecraft.getInstance().level;
    }

    public static List<TuskEntity> stands() {
        return STANDS_VIEW;
    }

    public static List<NailAirBladeEntity> sheets() {
        return SHEETS_VIEW;
    }

    public static List<EnderDragon> dragons() {
        return DRAGONS_VIEW;
    }
}
