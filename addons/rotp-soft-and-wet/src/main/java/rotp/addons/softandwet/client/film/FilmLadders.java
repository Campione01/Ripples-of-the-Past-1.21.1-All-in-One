package rotp.addons.softandwet.client.film;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import rotp.addons.softandwet.SoftAndWetAddon;

/**
 * The bubble ladder's steps as clusters of real films (the owner's realistic look): every second the loaded sections
 * near the camera are asked, through their palettes, whether they hold a step (only those that do are searched), and
 * the nearest steps found are drawn as a few clinging bubbles of their own sizes, for every player, as the block was.
 * Its block keeps only a faint wet sheen; while the films cannot be drawn, LadderFallbackRenderer brings back the step's
 * pixel picture.
 */
@EventBusSubscriber(modid = SoftAndWetAddon.MOD_ID, value = Dist.CLIENT)
public final class FilmLadders {
    private static final int RANGE_CHUNKS = 2;
    private static final int RANGE_BLOCKS = 40;
    // one player's whole allowance (LADDER_CAP ladders of LADDER_STEPS steps), the nearest kept
    private static final int MAX_STEPS = 200;
    private static final int MAX_FOUND = 1024;
    private static final int BUBBLES_PER_STEP = 4;

    private record Step(BlockPos pos, float light) {}

    private static final List<Step> STEPS = new ArrayList<>();
    private static final List<BlockPos> FOUND = new ArrayList<>();
    private static int sinceScan;

    private FilmLadders() {}

    public static boolean any() {
        return !STEPS.isEmpty();
    }

    public static void clear() {
        STEPS.clear();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || !FilmPass.active()) {
            STEPS.clear();
            return;
        }
        if (++sinceScan < 20) {
            return;
        }
        sinceScan = 0;
        scan(level, mc.gameRenderer.getMainCamera().getPosition());
    }

    private static void scan(ClientLevel level, Vec3 camera) {
        STEPS.clear();
        FOUND.clear();
        search(level, camera);
        FOUND.sort(Comparator.comparingDouble(pos -> pos.getCenter().distanceToSqr(camera)));
        for (int i = 0; i < FOUND.size() && i < MAX_STEPS; i++) {
            BlockPos pos = FOUND.get(i);
            STEPS.add(new Step(pos, FilmPass.light(LevelRenderer.getLightColor(level, pos))));
        }
        FOUND.clear();
    }

    private static void search(ClientLevel level, Vec3 camera) {
        BlockState step = SoftAndWetAddon.BUBBLE_SCAFFOLD.get().defaultBlockState();
        int cx = SectionPos.blockToSectionCoord(camera.x);
        int cy = SectionPos.blockToSectionCoord(camera.y);
        int cz = SectionPos.blockToSectionCoord(camera.z);
        for (int x = cx - RANGE_CHUNKS; x <= cx + RANGE_CHUNKS; x++) {
            for (int z = cz - RANGE_CHUNKS; z <= cz + RANGE_CHUNKS; z++) {
                LevelChunk chunk = level.getChunkSource().getChunk(x, z, false);
                if (chunk == null) {
                    continue;
                }
                LevelChunkSection[] sections = chunk.getSections();
                for (int s = 0; s < sections.length; s++) {
                    int sy = level.getSectionYFromSectionIndex(s);
                    LevelChunkSection section = sections[s];
                    if (Math.abs(sy - cy) > RANGE_CHUNKS || section.hasOnlyAir()
                            || !section.maybeHas(state -> state.is(step.getBlock()))) {
                        continue;
                    }
                    collect(section, x, sy, z, camera);
                    if (FOUND.size() >= MAX_FOUND) {
                        return;
                    }
                }
            }
        }
    }

    private static void collect(LevelChunkSection section, int sx, int sy, int sz, Vec3 camera) {
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    if (!section.getBlockState(x, y, z).is(SoftAndWetAddon.BUBBLE_SCAFFOLD.get())) {
                        continue;
                    }
                    BlockPos pos = new BlockPos(SectionPos.sectionToBlockCoord(sx) + x,
                            SectionPos.sectionToBlockCoord(sy) + y, SectionPos.sectionToBlockCoord(sz) + z);
                    if (pos.getCenter().distanceToSqr(camera) > RANGE_BLOCKS * RANGE_BLOCKS) {
                        continue;
                    }
                    FOUND.add(pos);
                    if (FOUND.size() >= MAX_FOUND) {
                        return;
                    }
                }
            }
        }
    }

    /** Each step's bubbles into the frame's queue. */
    static void emit(FilmQueue queue, Vec3 camera) {
        for (Step s : STEPS) {
            long h = s.pos().asLong() * 0x9E3779B97F4A7C15L;
            for (int i = 0; i < BUBBLES_PER_STEP; i++) {
                h = h * 6364136223846793005L + 1442695040888963407L;
                float u = (h >>> 40 & 0xFFFF) / 65535F;
                float v = (h >>> 24 & 0xFFFF) / 65535F;
                float w = (h >>> 8 & 0xFFFF) / 65535F;
                float radius = 0.13F + 0.1F * ((u + v) * 0.5F);
                double x = s.pos().getX() + 0.2 + 0.6 * u;
                double y = s.pos().getY() + 0.2 + 0.6 * w;
                double z = s.pos().getZ() + 0.2 + 0.6 * v;
                queue.add(0, x - camera.x, y - camera.y, z - camera.z, radius, FilmQueue.SOAP, 1F, s.light(), u * 9F + i,
                        0, 0F, 0, FilmQueue.NONE, 0, 0.03F, 360F, 0F);
            }
        }
    }
}
