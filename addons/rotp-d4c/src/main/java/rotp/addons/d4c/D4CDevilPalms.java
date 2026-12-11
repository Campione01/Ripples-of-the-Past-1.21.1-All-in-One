package rotp.addons.d4c;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * A player's first entry into each Devil's Palm (R773 corpse design, section 3): natural Palms through the chunk's own
 * structure references (no search), Palms the Corpse Finder raised through the registry's short list. Checked in the
 * 20-tick part scan. The first entry rolls {@code devilPalmAwakenChance} to awaken a Stand in a Standless player; the
 * Palms entered are kept in the player's persisted data, so dying grants no new roll.
 */
final class D4CDevilPalms {
    static final ResourceKey<Structure> STRUCTURE = ResourceKey.create(Registries.STRUCTURE, D4CAddon.id("devil_palm"));
    static final String ENTERED = "rotp_d4c_palms_entered";
    private static final int ENTERED_LIMIT = 256;
    static final double FINDER_PALM_RADIUS = 24.0D;

    private D4CDevilPalms() {}

    static void checkEntry(ServerPlayer player) {
        if (player.isCreative() || player.isSpectator()) {
            return;
        }
        String key = palmAt(player.serverLevel(), player.blockPosition());
        if (key != null && enter(player, key)
                && player.getRandom().nextDouble() < D4CConfig.palmAwakenChance()) {
            D4CSaintCorpseAwakeningService.awakenRandomStand(player);
        }
    }

    /** The Palm the position stands in, as a key, or null. */
    static String palmAt(ServerLevel level, BlockPos pos) {
        Structure palm = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(STRUCTURE);
        if (palm != null) {
            StructureStart start = level.structureManager().getStructureWithPieceAt(pos, palm);
            if (start.isValid()) {
                return level.dimension().location() + "@" + start.getChunkPos().toLong();
            }
        }
        BlockPos finderPalm = D4CCorpseRegistry.get(level.getServer()).finderPalmNear(level, pos, FINDER_PALM_RADIUS);
        return finderPalm != null ? level.dimension().location() + "@" + finderPalm.asLong() : null;
    }

    /** Records the first entry into the Palm; false if he had entered it before. */
    static boolean enter(Player player, String key) {
        CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        ListTag entered = persisted.getList(ENTERED, Tag.TAG_STRING);
        for (int i = 0; i < entered.size(); i++) {
            if (entered.getString(i).equals(key)) {
                return false;
            }
        }
        if (entered.size() >= ENTERED_LIMIT) {
            entered.remove(0);
        }
        entered.add(StringTag.valueOf(key));
        persisted.put(ENTERED, entered);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        return true;
    }
}
