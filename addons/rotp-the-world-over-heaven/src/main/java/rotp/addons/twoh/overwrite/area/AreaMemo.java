package rotp.addons.twoh.overwrite.area;

import java.util.List;
import java.util.Locale;

import net.minecraft.SharedConstants;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringUtil;
import rotp.core.api.overwrite.OperationSchema.Label;

/**
 * What the core keeps for us with a noted place or an area write, so that its writer knows it again.
 *
 * @param name     what the writer called the place; empty if nothing
 * @param biome    the id of the biome at its centre
 * @param dayTicks the level's day time when it was noted, in ticks
 * @param seconds  how far back the place went; 0 for a noted one
 */
record AreaMemo(String name, String biome, long dayTicks, int seconds) {
    private static final String WORDS = "overwrite.rotp_twoh.area.";
    private static final int NAME_CHARACTERS = 64;

    static AreaMemo noted(ServerLevel level, BlockPos centre, String typed) {
        String name = StringUtil.filterText(typed).strip();
        return new AreaMemo(name.substring(0, name.offsetByCodePoints(0, Math.min(name.codePointCount(0, name.length()),
                NAME_CHARACTERS))), level.getBiome(centre).getRegisteredName(), level.getDayTime(), 0);
    }

    /** @param ticksAgo how far back the moment lay that the place has gone to, from the press */
    static AreaMemo wentBack(int ticksAgo) {
        // at least one: none would make it a noted place
        return new AreaMemo("", "", 0, Math.max(1, Math.round(ticksAgo / (float) SharedConstants.TICKS_PER_SECOND)));
    }

    static AreaMemo read(CompoundTag tag) {
        return new AreaMemo(tag.getString("name"), tag.getString("biome"), tag.getLong("day_ticks"), tag.getInt("seconds"));
    }

    CompoundTag write() {
        var tag = new CompoundTag();
        if (seconds > 0) {
            tag.putInt("seconds", seconds);
            return tag;
        }
        tag.putString("name", name);
        tag.putString("biome", biome);
        tag.putLong("day_ticks", dayTicks);
        return tag;
    }

    /** In the writer's own list: by the name they gave it, else by its biome. */
    Component shown() {
        if (seconds > 0) return Component.translatable(WORDS + "seconds", seconds);
        var land = ResourceLocation.tryParse(biome);
        if (name.isEmpty() && land == null) return choice().component();
        return Component.translatable(WORDS + "place", name.isEmpty()
                ? Component.translatable(Util.makeDescriptionId("biome", land)) : Component.literal(name), day(), hour());
    }

    /** Among the places to choose from. A label takes plain words only, so a place without a name goes by its day. */
    Label choice() {
        return name.isEmpty() ? new Label(WORDS + "place.unnamed", List.of(day(), hour()))
                : new Label(WORDS + "place", List.of(name, day(), hour()));
    }

    private String day() {
        return Long.toString(Math.max(0, Math.floorDiv(dayTicks, (long) SharedConstants.TICKS_PER_GAME_DAY)) + 1);
    }

    /** The day begins at six. */
    private String hour() {
        long minutes = (Math.floorMod(dayTicks, (long) SharedConstants.TICKS_PER_GAME_DAY) * 24 * 60
                / SharedConstants.TICKS_PER_GAME_DAY + 6 * 60) % (24 * 60);
        return String.format(Locale.ROOT, "%d:%02d", minutes / 60, minutes % 60);
    }
}
