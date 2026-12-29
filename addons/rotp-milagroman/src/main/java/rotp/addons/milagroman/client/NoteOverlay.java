package rotp.addons.milagroman.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import rotp.addons.milagroman.MilagromanAddon;

/**
 * His bank notes push in from the four edges of the screen, corner first, and stop short of the middle; with them the sign of
 * menace. By the clock, so it lasts equally long on every computer.
 */
final class NoteOverlay {
    private static final ResourceLocation NOTES = MilagromanAddon.id("textures/gui/milagro_notes.png");
    private static final ResourceLocation MENACE = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "textures/particle/katakana_go.png");
    private static final float NOTES_SECONDS = 2.5F;
    private static final float MENACE_SECONDS = 4.0F;
    private static final float MENACE_FADES_SECONDS = 2.0F;

    // The sheet: one row for each quarter turn, one column for each tilt.
    private static final int CELL = 60;
    private static final int TURNS = 4;
    private static final int TILTS = 7;
    private static final int MENACE_SIZE = 32;
    /** Where the signs stand, in parts of the screen. */
    private static final float[][] MENACE_AT = {{0.2F, 0.24F}, {0.27F, 0.31F}, {0.34F, 0.24F}, {0.66F, 0.24F}, {0.73F, 0.31F}, {0.8F, 0.24F}};

    /** Rings of notes from the innermost out: how far from the edge, how far apart, how likely each is there. */
    private record Ring(int depth, int step, float chance) {}

    private static final Ring[] RINGS = {new Ring(34, 38, 0.55F), new Ring(16, 30, 0.95F), new Ring(-2, 27, 1.0F)};
    private static final int OUTSIDE = 74;
    private static final long SEED = 13;

    /** @param dx which way out of the screen it is, with dy */
    private record Note(int x, int y, int dx, int dy, int turn, int tilt, float late) {}

    private static long startedMillis = Long.MIN_VALUE;
    private static int width;
    private static int height;
    private static List<Note> notes = List.of();

    private NoteOverlay() {}

    static void show() {
        startedMillis = Util.getMillis();
        var minecraft = Minecraft.getInstance();
        if (minecraft.level != null && minecraft.player != null) {
            var player = minecraft.player;
            minecraft.level.playLocalSound(player.getX(), player.getY(), player.getZ(), SoundEvents.AMBIENT_CAVE.value(), SoundSource.AMBIENT,
                    0.9F, 0.6F + player.getRandom().nextFloat() * 0.3F, false);
        }
    }

    static void forget() {
        startedMillis = Long.MIN_VALUE;
    }

    static void render(GuiGraphics graphics, DeltaTracker delta) {
        if (startedMillis == Long.MIN_VALUE || Minecraft.getInstance().options.hideGui) return;
        float seconds = (Util.getMillis() - startedMillis) / 1000.0F;
        if (seconds >= Math.max(NOTES_SECONDS, MENACE_SECONDS)) {
            forget();
            return;
        }
        if (seconds < NOTES_SECONDS) renderNotes(graphics, seconds);
        renderMenace(graphics, seconds);
    }

    private static void renderNotes(GuiGraphics graphics, float seconds) {
        if (width != graphics.guiWidth() || height != graphics.guiHeight()) {
            width = graphics.guiWidth();
            height = graphics.guiHeight();
            notes = lay(width, height);
        }
        for (Note note : notes) {
            float in = Mth.clamp((seconds - note.late * 0.3F) / 0.4F, 0.0F, 1.0F);
            float out = Mth.clamp((seconds - (NOTES_SECONDS - 0.4F) - note.late * 0.15F) / 0.25F, 0.0F, 1.0F);
            float there = (1.0F - (1.0F - in) * (1.0F - in)) * (1.0F - out * out);
            float away = (1.0F - there) * OUTSIDE;
            int x = Math.round(note.x + note.dx * away) - CELL / 2;
            int y = Math.round(note.y + note.dy * away) - CELL / 2;
            graphics.blit(NOTES, x, y, note.tilt * CELL, note.turn * CELL, CELL, CELL, CELL * TILTS, CELL * TURNS);
        }
    }

    // The same for the same window every time, so that nothing jumps.
    private static List<Note> lay(int width, int height) {
        var random = new Random(SEED);
        var laid = new ArrayList<Note>();
        for (Ring ring : RINGS) {
            var places = new ArrayList<int[]>();
            for (int x = -6; x < width + ring.step; x += ring.step) {
                places.add(new int[] {x, ring.depth, 0, -1});
                places.add(new int[] {x, height - ring.depth, 0, 1});
            }
            int side = Math.round(ring.depth * 1.25F);
            for (int y = ring.step; y < height - ring.step / 2; y += ring.step) {
                places.add(new int[] {side, y, -1, 0});
                places.add(new int[] {width - side, y, 1, 0});
            }
            Collections.shuffle(places, random);
            for (int[] place : places) {
                if (random.nextFloat() > ring.chance) continue;
                laid.add(new Note(place[0] + random.nextInt(-6, 7), place[1] + random.nextInt(-5, 6), place[2], place[3],
                        random.nextInt(TURNS), random.nextInt(TILTS), random.nextFloat()));
            }
        }
        return laid;
    }

    private static void renderMenace(GuiGraphics graphics, float seconds) {
        float shown = Mth.clamp((MENACE_SECONDS - seconds) / MENACE_FADES_SECONDS, 0.0F, 1.0F);
        RenderSystem.enableBlend();
        graphics.setColor(1.0F, 1.0F, 1.0F, shown);
        for (int i = 0; i < MENACE_AT.length; i++) {
            // The original's sway, which it counted in ticks of 1/20 second.
            float x = graphics.guiWidth() * MENACE_AT[i][0] + Mth.sin((seconds * 20.0F + i * 10) * 0.15F) * 4.0F;
            float y = graphics.guiHeight() * MENACE_AT[i][1] + Mth.cos((seconds * 20.0F + i * 7) * 0.12F) * 3.0F;
            graphics.blit(MENACE, Math.round(x) - MENACE_SIZE / 2, Math.round(y) - MENACE_SIZE / 2, 0, 0, MENACE_SIZE, MENACE_SIZE,
                    MENACE_SIZE, MENACE_SIZE);
        }
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();
    }
}
