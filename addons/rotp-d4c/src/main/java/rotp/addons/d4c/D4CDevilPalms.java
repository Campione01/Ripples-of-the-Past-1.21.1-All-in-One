package rotp.addons.d4c;

import org.jetbrains.annotations.Nullable;

import rotp.addons.d4c.world.DevilPalmPiece;
import rotp.core.api.loot.SuspiciousBlockLootEvent;
import rotp.core.api.stand.StandAwakeningRolls;
import rotp.core.api.world.FinishedChunks;
import rotp.core.init.ModParticles;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * A player's first entry into any Devil's Palm (R773 corpse design, section 3): natural Palms through the chunk's own
 * structure references (no search), Palms the Corpse Finder raised through the registry's short list. Checked in the
 * 20-tick part scan until the player's one lifetime attempt.
 */
@EventBusSubscriber(modid = D4CAddon.MOD_ID)
public final class D4CDevilPalms {
    static final ResourceKey<Structure> STRUCTURE = ResourceKey.create(Registries.STRUCTURE, D4CAddon.id("devil_palm"));
    static final ResourceKey<LootTable> ARCHAEOLOGY =
            ResourceKey.create(Registries.LOOT_TABLE, D4CAddon.id("archaeology/devil_palm"));
    static final String ENTERED = "rotp_d4c_palms_entered";
    static final ResourceLocation AWAKENING = D4CAddon.id("devil_palm");

    private D4CDevilPalms() {}

    static void checkEntry(ServerPlayer player) {
        if (player.isCreative() || player.isSpectator() || StandAwakeningRolls.hasRolled(player, AWAKENING)) {
            return;
        }
        CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (!persisted.getList(ENTERED, Tag.TAG_STRING).isEmpty()) {
            StandAwakeningRolls.tryFirstRoll(player, AWAKENING);
            return;
        }
        if (palmAt(player.serverLevel(), player.blockPosition()) != null
                && StandAwakeningRolls.tryFirstRoll(player, AWAKENING)
                && player.getRandom().nextDouble() < D4CConfig.palmAwakenChance()) {
            D4CSaintCorpseAwakeningService.awakenRandomStand(player);
        }
    }

    /** The Palm the position stands in, as a key, or null; asked of every player each second, so it waits for no land. */
    static String palmAt(ServerLevel level, BlockPos pos) {
        StructureStart start = palmsAreMade(level, pos) ? naturalPalmAt(level, pos) : StructureStart.INVALID_START;
        if (start.isValid()) {
            return level.dimension().location() + "@" + start.getChunkPos().toLong();
        }
        Vec3i size = level.getStructureManager().getOrCreate(DevilPalmPiece.TEMPLATE).getSize();
        BlockPos finderPalm = finderPalmOrigin(level, pos, D4CCorpseRegistry.get(level.getServer()), size);
        return finderPalm != null ? level.dimension().location() + "@" + finderPalm.asLong() : null;
    }

    @SubscribeEvent
    public static void onArchaeologyLoot(SuspiciousBlockLootEvent event) {
        ServerLevel level = event.getLevel();
        Item arm = D4CAddon.SAINT_CORPSE_LEFT_ARM.get();
        boolean unique = D4CCorpseRegistry.enforced(level.getServer());
        D4CCorpseRegistry registry = unique ? D4CCorpseRegistry.get(level.getServer()) : null;
        boolean mayIssue = event.getLoot().isEmpty() && (!unique
                || registry.mayIssue(arm, false, level.getServer()) && registry.ordinaryUsed(arm) == 0);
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
        if (unique && !palmLoot && D4CSaintCorpse.hasPart(player, D4CSaintCorpse.id(arm))) {
            return;
        }
        double chance = palmLoot ? D4CConfig.get(D4CConfig.DEVIL_PALM_LEFT_ARM_CHANCE, 0.35D)
                : D4CConfig.get(D4CConfig.SUS_BLOCK_LEFT_ARM_CHANCE, 0.20D);
        if (player.getRandom().nextDouble() >= chance
                && !(lastUnbrushed && D4CConfig.get(D4CConfig.DEVIL_PALM_LEFT_ARM_PITY, true))) {
            return;
        }
        ItemStack part = unique ? registry.issueArchaeology(arm, level, pos) : new ItemStack(arm);
        if (!part.isEmpty()) {
            event.offerLoot(part);
            level.sendParticles(ModParticles.MENACING.get(), pos.getX() + 0.5D, pos.getY() + 0.8D,
                    pos.getZ() + 0.5D, 5, 0.35D, 0.25D, 0.35D, 0.0D);
        }
    }

    // This chunk and those in which the Palms that reach into it begin. Not getChunk without loading: it waits for a chunk
    // that has a ticket already, as all those ahead of a fast flier have.
    private static boolean palmsAreMade(ServerLevel level, BlockPos pos) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(
                SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        Structure palm = palm(level);
        return chunk != null && palm != null && chunk.getReferencesForStructure(palm).longStream()
                .allMatch(begin -> FinishedChunks.isReady(level, ChunkPos.getX(begin), ChunkPos.getZ(begin)));
    }

    // Loads what it needs: a brushed block is rolled once, a Palm missed here would lose its part for good.
    private static StructureStart naturalPalmAt(ServerLevel level, BlockPos pos) {
        Structure palm = palm(level);
        return palm == null ? StructureStart.INVALID_START : level.structureManager().getStructureWithPieceAt(pos, palm);
    }

    @Nullable
    private static Structure palm(ServerLevel level) {
        return level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(STRUCTURE);
    }

    @Nullable
    private static BlockPos archaeologyPalmOrigin(ServerLevel level, BlockPos pos, @Nullable D4CCorpseRegistry registry, Vec3i size) {
        StructureStart start = naturalPalmAt(level, pos);
        if (start.isValid()) {
            // Devil's Palm has one unrotated template piece and its minimum corner is the placement origin.
            BoundingBox piece = start.getPieces().getFirst().getBoundingBox();
            return new BlockPos(piece.minX(), piece.minY(), piece.minZ());
        }
        // Finder geometry is saved independently of item uniqueness.
        if (registry == null) registry = D4CCorpseRegistry.existing(level.getServer());
        return registry == null ? null : finderPalmOrigin(level, pos, registry, size);
    }

    @Nullable
    private static BlockPos finderPalmOrigin(ServerLevel level, BlockPos pos, D4CCorpseRegistry registry, Vec3i size) {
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
}
