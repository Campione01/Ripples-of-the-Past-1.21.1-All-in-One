package rotp.addons.twoh;

import rotp.addons.twoh.item.DioDiaryItem;
import rotp.core.api.sinner.SinnerSoulLedger;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Shared ascension conditions for item use, the diary, and progress cues. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class HeavenPlace {
    private static final int NEW_MOON = 4;
    private static final int MOON_CYCLE = 8;
    private static final int FOOTHOLD_APPROACH = 128;
    private static final int FOOTHOLD_HALF_WIDTH = 4;
    private static final String FOOTHOLD_DATA = "rotp_twoh_heaven_foothold";

    private HeavenPlace() {}

    public enum Missing {
        STAND, SOULS, STAR, PLACE, MOON, FRIEND, PASSWORDS, COURAGE, NONE
    }

    public static boolean atPlace(Player player) {
        return distance(player) <= radius();
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !TwohConfig.enabled() || !needsPlace()
                || distance(player) > FOOTHOLD_APPROACH) {
            return;
        }
        var level = player.serverLevel();
        var foothold = level.getServer().overworld().getDataStorage().computeIfAbsent(Foothold.FACTORY, FOOTHOLD_DATA);
        if (!foothold.checked && prepareFoothold(level)) {
            foothold.checked = true;
            foothold.setDirty();
        }
    }

    private static boolean prepareFoothold(ServerLevel level) {
        int seaLevel = level.getSeaLevel();
        BlockPos center = new BlockPos(x(), seaLevel, z());
        if (!level.isInWorldBounds(center)) {
            return false;
        }
        BlockPos from = center.offset(-FOOTHOLD_HALF_WIDTH, 0, -FOOTHOLD_HALF_WIDTH);
        BlockPos to = center.offset(FOOTHOLD_HALF_WIDTH, 0, FOOTHOLD_HALF_WIDTH);
        if (!level.isInWorldBounds(from) || !level.isInWorldBounds(to)) {
            return false;
        }
        for (int cx = from.getX() >> 4; cx <= to.getX() >> 4; cx++) {
            for (int cz = from.getZ() >> 4; cz <= to.getZ() >> 4; cz++) {
                if (level.getChunkSource().getChunkNow(cx, cz) == null) return false;
            }
        }

        int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, center.getX(), center.getZ()) - 1;
        for (int y = top; y >= seaLevel; y--) {
            BlockPos pos = center.atY(y);
            if (level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP)) {
                return true;
            }
        }
        for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
            var state = level.getBlockState(pos);
            if (state.isAir() || state.is(Blocks.WATER)) {
                level.setBlock(pos, Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
        return true;
    }

    private static final class Foothold extends SavedData {
        private static final Factory<Foothold> FACTORY = new Factory<>(Foothold::new, Foothold::load);
        private boolean checked;

        private static Foothold load(CompoundTag tag, HolderLookup.Provider registries) {
            var data = new Foothold();
            data.checked = tag.getBoolean("Checked");
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putBoolean("Checked", checked);
            return tag;
        }
    }

    public static double distance(Player player) {
        if (!player.level().dimension().equals(dimension())) {
            return Double.POSITIVE_INFINITY;
        }
        double dx = player.getX() - (x() + 0.5);
        double dz = player.getZ() - (z() + 0.5);
        return Math.hypot(dx, dz);
    }

    public static boolean isNewMoonNight(Player player) {
        Level level = player.level();
        return level.getMoonPhase() == NEW_MOON && isNight(level) && skyOpen(player);
    }

    public static int nightsUntilNewMoon(Level level) {
        return (NEW_MOON - level.getMoonPhase() + MOON_CYCLE) % MOON_CYCLE;
    }

    public static Missing firstMissing(Player player, ItemStack diary) {
        StandPower power = StandPower.get(player);
        if (!diary.is(TwohItems.DIO_DIARY.get()) || !player.isAlive() || power == null || !power.canUsePower()
                || power.getPowerType() != ModStands.THE_WORLD.get() || !power.isSummoned()) {
            return Missing.STAND;
        }
        if (!SinnerSoulLedger.isComplete(diary)) {
            return Missing.SOULS;
        }
        if (!DioDiaryItem.hasStar(diary)) {
            return Missing.STAR;
        }
        if (needsPlace() && !atPlace(player)) {
            return Missing.PLACE;
        }
        if (needsMoon() && !isNewMoonNight(player)) {
            return Missing.MOON;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            if (TwohAscensionRequirements.friend(serverPlayer).isEmpty()) {
                return Missing.FRIEND;
            }
            if (!TwohAscensionRequirements.allAdvancementsComplete(serverPlayer)) {
                return Missing.PASSWORDS;
            }
        }
        return Missing.NONE;
    }

    public static boolean needsPlace() {
        return TwohConfig.value(TwohConfig.ASCENSION_NEEDS_PLACE);
    }

    public static boolean needsMoon() {
        return TwohConfig.value(TwohConfig.ASCENSION_NEEDS_NEW_MOON);
    }

    public static int x() {
        return TwohConfig.value(TwohConfig.HEAVEN_PLACE_X);
    }

    public static int z() {
        return TwohConfig.value(TwohConfig.HEAVEN_PLACE_Z);
    }

    public static int radius() {
        return TwohConfig.value(TwohConfig.HEAVEN_PLACE_RADIUS);
    }

    public static ResourceKey<Level> dimension() {
        var id = ResourceLocation.parse(TwohConfig.value(TwohConfig.HEAVEN_PLACE_DIMENSION));
        return ResourceKey.create(Registries.DIMENSION, id);
    }

    public static boolean isNight(Level level) {
        long time = level.getDayTime() % 24000L;
        return time >= 13000L && time <= 23000L;
    }

    public static boolean skyOpen(Player player) {
        return player.level().canSeeSky(BlockPos.containing(player.getEyePosition()));
    }
}
