package rotp.addons.twoh;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import org.slf4j.Logger;

import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

public final class DiaryPaths {
    public enum Path { OVER_HEAVEN, WHITESNAKE, NONE }

    static final ResourceLocation THE_WORLD = ResourceLocation.parse("jojo_ripples:the_world");
    static final ResourceLocation WHITESNAKE = ResourceLocation.parse("rotp_whitesnake:whitesnake");
    static final ResourceLocation C_MOON = ResourceLocation.parse("rotp_cm:cmoon");
    static final ResourceLocation MADE_IN_HEAVEN = ResourceLocation.parse("rotp_mih:made_in_heaven");
    private static final ResourceLocation TWOH = ResourceLocation.parse("rotp_twoh:the_world_over_heaven");

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> LOGGED_INVALID_IDS = ConcurrentHashMap.newKeySet();
    private static volatile WhitesnakeStands whitesnakeStands = new WhitesnakeStands(List.of(), Set.of());

    private DiaryPaths() {}

    public static Path pathOf(@Nullable ResourceLocation standId) {
        if (standId == null) {
            return Path.NONE;
        }
        if (THE_WORLD.equals(standId) || TWOH.equals(standId)) {
            return Path.OVER_HEAVEN;
        }
        return TwohConfig.whitesnakePathStands().contains(standId) ? Path.WHITESNAKE : Path.NONE;
    }

    /**
     * Whether a right click on DIO's Diary reads its rite for this player: only The World's line (and TWOH, which is
     * told it needs The World) does; the client shuts the book on anyone else or shows the Whitesnake line's pages
     * (final acceptance G6-D8).
     */
    public static boolean readsRite(Player player) {
        StandPower power = StandPower.get(player);
        StandType stand = power == null ? null : power.getPowerType();
        return pathOf(stand == null ? null : stand.getId()) == Path.OVER_HEAVEN;
    }

    static Set<ResourceLocation> parseWhitesnakeStands(List<? extends String> configured) {
        WhitesnakeStands cached = whitesnakeStands;
        if (cached.configured().equals(configured)) {
            return cached.parsed();
        }
        Set<ResourceLocation> parsed = new HashSet<>();
        for (String id : configured) {
            ResourceLocation standId = ResourceLocation.tryParse(id);
            if (standId != null) {
                parsed.add(standId);
            }
            else if (LOGGED_INVALID_IDS.add(id)) {
                LOGGER.warn("Ignoring invalid TWOH whitesnakePathStands id '{}'", id);
            }
        }
        var updated = new WhitesnakeStands(List.copyOf(configured), Set.copyOf(parsed));
        whitesnakeStands = updated;
        return updated.parsed();
    }

    private record WhitesnakeStands(List<String> configured, Set<ResourceLocation> parsed) {}
}
