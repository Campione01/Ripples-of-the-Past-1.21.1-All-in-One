package rotp.addons.d4c;

import org.jetbrains.annotations.Nullable;

import rotp.addons.d4c.world.DevilPalmPiece;
import rotp.core.api.loot.SuspiciousBlockLootEvent;
import rotp.core.init.ModParticles;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * A player's first entry into each Devil's Palm (R773 corpse design, section 3): natural Palms through the chunk's own
 * structure references (no search), Palms the Corpse Finder raised through the registry's short list. Checked in the
 * 20-tick part scan. The first entry rolls {@code devilPalmAwakenChance} to awaken a Stand in a Standless player; the
 * Palms entered are kept in the player's persisted data, so dying grants no new roll.
 */
@EventBusSubscriber(modid = D4CAddon.MOD_ID)
public final class D4CDevilPalms {
    static final ResourceKey<Structure> STRUCTURE = ResourceKey.create(Registries.STRUCTURE, D4CAddon.id("devil_palm"));
    static final ResourceKey<LootTable> ARCHAEOLOGY =
            ResourceKey.create(Registries.LOOT_TABLE, D4CAddon.id("archaeology/devil_palm"));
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
        StructureStart start = naturalPalmAt(level, pos);
        if (start.isValid()) {
            return level.dimension().location() + "@" + start.getChunkPos().toLong();
        }
        BlockPos finderPalm = D4CCorpseRegistry.get(level.getServer()).finderPalmNear(level, pos, FINDER_PALM_RADIUS);
        return finderPalm != null ? level.dimension().location() + "@" + finderPalm.asLong() : null;
    }

    @SubscribeEvent
    public static void onArchaeologyLoot(SuspiciousBlockLootEvent event) {
        ServerLevel level = event.getLevel();
        Item arm = D4CAddon.SAINT_CORPSE_LEFT_ARM.get();
        D4CCorpseRegistry registry = D4CCorpseRegistry.get(level.getServer());
        boolean mayIssue = event.getLoot().isEmpty() && D4CCorpseRegistry.enforced(level.getServer())
                && registry.mayIssue(arm, false, level.getServer()) && registry.ordinaryUsed(arm) == 0;
        boolean beforeArrow = event.getStage() == SuspiciousBlockLootEvent.Stage.BEFORE_STAND_ARROW;
        boolean authoredLoot = ARCHAEOLOGY.equals(event.getLootTable());
        if (!mayIssue && !(authoredLoot && beforeArrow)) {
            return;
        }
        BlockPos pos = event.getBlock().getBlockPos();
        StructureTemplate template = level.getStructureManager().getOrCreate(DevilPalmPiece.TEMPLATE);
        BlockPos palm = archaeologyPalmOrigin(level, pos, registry, template.getSize());
        boolean palmLoot = palm != null || authoredLoot;
        if (palmLoot != beforeArrow) {
            return;
        }
        boolean lastUnbrushed = authoredLoot && palm != null && recordAuthoredBrush(level, template, palm, pos);
        if (!mayIssue) {
            return;
        }
        ServerPlayer player = event.getPlayer();
        if (!palmLoot && D4CSaintCorpse.hasPart(player, D4CSaintCorpse.id(arm))) {
            return;
        }
        double chance = palmLoot ? D4CConfig.get(D4CConfig.DEVIL_PALM_LEFT_ARM_CHANCE, 0.35D)
                : D4CConfig.get(D4CConfig.SUS_BLOCK_LEFT_ARM_CHANCE, 0.20D);
        if (player.getRandom().nextDouble() >= chance
                && !(lastUnbrushed && D4CConfig.get(D4CConfig.DEVIL_PALM_LEFT_ARM_PITY, true))) {
            return;
        }
        ItemStack part = registry.issueArchaeology(arm, level, pos);
        if (!part.isEmpty()) {
            event.offerLoot(part);
            level.sendParticles(ModParticles.MENACING.get(), pos.getX() + 0.5D, pos.getY() + 0.8D,
                    pos.getZ() + 0.5D, 5, 0.35D, 0.25D, 0.35D, 0.0D);
        }
    }

    private static StructureStart naturalPalmAt(ServerLevel level, BlockPos pos) {
        Structure palm = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(STRUCTURE);
        return palm == null ? StructureStart.INVALID_START : level.structureManager().getStructureWithPieceAt(pos, palm);
    }

    @Nullable
    private static BlockPos archaeologyPalmOrigin(ServerLevel level, BlockPos pos, D4CCorpseRegistry registry, Vec3i size) {
        StructureStart start = naturalPalmAt(level, pos);
        if (start.isValid()) {
            // Devil's Palm has one unrotated template piece and its minimum corner is the placement origin.
            BoundingBox piece = start.getPieces().getFirst().getBoundingBox();
            return new BlockPos(piece.minX(), piece.minY(), piece.minZ());
        }
        if (size.getX() == 0) {
            return null;
        }
        return registry.findFinderPalm(level,
                corner -> finderBounds(corner, size).isInside(pos));
    }

    private static BoundingBox finderBounds(BlockPos origin, Vec3i size) {
        return BoundingBox.fromCorners(origin, origin.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1));
    }

    private static boolean recordAuthoredBrush(ServerLevel level, StructureTemplate template, BlockPos palm, BlockPos pos) {
        var sites = template.filterBlocks(palm, new StructurePlaceSettings(), Blocks.SUSPICIOUS_SAND).stream()
                .filter(site -> site.nbt() != null && ARCHAEOLOGY.location().toString().equals(site.nbt().getString("LootTable")))
                .map(StructureTemplate.StructureBlockInfo::pos)
                .toList();
        return D4CPalmArchaeologyData.get(level).recordBrush(level, palm, sites, pos);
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
