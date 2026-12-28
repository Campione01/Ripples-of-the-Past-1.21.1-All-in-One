package rotp.addons.twoh.client.overwrite.placed;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.block.ChunkLooks;
import rotp.addons.twoh.overwrite.block.ChunkLooks.Look;
import rotp.addons.twoh.overwrite.conversion.WholeBlock;
import rotp.addons.twoh.overwrite.conversion.WholeBlock.Part;

/** Where the client draws a block of the world, and what it draws there if something else is to be seen. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class PlacedLooks {
    /** Whether anything in this level looks like something else. As long as nothing does, nothing is looked up. */
    private static boolean any;
    /** While a block entity works in a cell where something else is drawn. */
    private static boolean unseen;

    private PlacedLooks() {}

    public static boolean any() {
        return any;
    }

    /** A chunk looks different from now on: everything is drawn anew in which that is to be seen. */
    public static void changed(LevelChunk chunk, ChunkLooks before, ChunkLooks now) {
        if (!now.isEmpty()) any = true;
        var sections = new LongOpenHashSet();
        before.each(chunk.getPos(), (pos, look) -> {
            if (!look.equals(now.at(pos))) renew(sections, pos, look);
        });
        now.each(chunk.getPos(), (pos, look) -> {
            if (!look.equals(before.at(pos))) renew(sections, pos, look);
        });
        LevelRenderer renderer = Minecraft.getInstance().levelRenderer;
        sections.forEach(section -> renderer.setSectionDirty(SectionPos.x(section), SectionPos.y(section), SectionPos.z(section)));
    }

    private static void renew(LongSet sections, BlockPos pos, Look look) {
        renew(sections, pos);
        Part half = WholeBlock.other(pos, look.shown());
        if (half != null) renew(sections, half.pos());
    }

    private static void renew(LongSet sections, BlockPos pos) {
        SectionPos.aroundAndAtBlockPos(pos, sections::add);
        LookEntities.remove(pos);
    }

    /**
     * What is drawn in this cell while {@code real} is there.
     *
     * @param level only the client's own level has looks; a part of it that is drawn from has them already
     */
    public static BlockState shown(BlockAndTintGetter level, BlockPos pos, BlockState real) {
        return any && level instanceof ClientLevel world ? DrawnCells.shown(world, pos, real) : real;
    }

    /** Whether the other half of a door or a bed is drawn in a section in which nothing stands. */
    public static boolean isSeenIn(Level level, int x, int y, int z) {
        LevelChunk chunk = any ? level.getChunkSource().getChunkNow(x, z) : null;
        return chunk != null && !DrawnCells.in(chunk, SectionPos.sectionToBlockCoord(y), SectionPos.sectionToBlockCoord(y, 15)).isEmpty();
    }

    /** @param packed the light of the world in this cell, as {@link LightTexture} packs it */
    public static int light(BlockAndTintGetter level, BlockPos pos, int packed) {
        int light = level instanceof LitRegion region ? region.twoh$light(pos)
                : any && level instanceof ClientLevel world && Minecraft.getInstance().isSameThread() ? LookLight.at(world, pos) : LookLight.NONE;
        return light == LookLight.NONE ? packed : LightTexture.pack(Math.max(LightTexture.block(packed), LookLight.block(light)),
                Math.max(LightTexture.sky(packed), LookLight.sky(light)));
    }

    /** What this block lets be seen now and then for its own sake. */
    public static void animate(BlockState shown, Runnable sparks) {
        DrawnCells.ask(shown, null, () -> {
            sparks.run();
            return null;
        });
    }

    /** Whether something else is drawn in this cell than what stands and works there. */
    public static boolean isHidden(Level level, BlockPos pos, BlockState real) {
        return any && level.isClientSide && DrawnCells.look(level, pos, real) != null;
    }

    /** Its smoke and its flames are not to be seen. What it does goes on. */
    public static void workUnseen(Runnable work) {
        unseen = true;
        try {
            work.run();
        }
        finally {
            unseen = false;
        }
    }

    public static boolean isUnseen() {
        return unseen && Minecraft.getInstance().isSameThread();
    }

    @SubscribeEvent
    public static void onFrame(RenderFrameEvent.Pre event) {
        LookLight.forget();
    }

    @SubscribeEvent
    public static void onChunkLeft(ChunkEvent.Unload event) {
        if (event.getLevel().isClientSide()) LookEntities.removeIn(event.getChunk().getPos());
    }

    @SubscribeEvent
    public static void onLevelLeft(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) return;
        any = false;
        LookLight.forget();
        LookEntities.forget();
    }
}
