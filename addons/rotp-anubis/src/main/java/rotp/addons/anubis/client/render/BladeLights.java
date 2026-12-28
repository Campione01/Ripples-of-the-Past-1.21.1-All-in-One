package rotp.addons.anubis.client.render;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.api.WillPhase;
import rotp.addons.anubis.client.fx.LookSettings;
import rotp.addons.anubis.client.fx.Moment;
import rotp.addons.anubis.client.fx.Mood;
import rotp.addons.anubis.client.fx.SpiritLook;
import rotp.addons.anubis.host.Hosts;

/**
 * The light on a blade the spirit lives in: some of its own texels in another tone, or with a little light of their own. No glow
 * round it and nothing in the air. On our own sword the stone and the back of the blade show how it is; on anybody else's sword
 * there is no light at rest, only a cold one along the edge when it moves; {@link BladeShade} stands behind it.
 */
final class BladeLights {
    /**
     * @param livesHere whether it is more than steel
     * @param ours the sword it was made for, with its stone
     * @param whole not one of the halves of a broken one
     * @param bare whether there is steel to be seen
     * @param rusted whether rust has eaten so much of our own steel that nothing shines on its back any more
     * @param run how far a light has got along the edge, 0 to 1; anything else when none runs ({@link ColdLight})
     * @param stirsTicks how long ago the stone of one that nobody has began to beat for somebody who came near, or less than 0
     */
    record View(boolean livesHere, boolean ours, boolean whole, boolean bare, boolean rusted, float run, float stirsTicks, SpiritLook look) {
        static View of(ItemStack stack, boolean bare, float run) {
            return of(stack, bare, run, -1);
        }

        static View of(ItemStack stack, boolean bare, float run, float stirsTicks) {
            return new View(OurModels.livesIn(stack), OurModels.isOurs(stack), Hosts.partOf(stack) == SwordPart.WHOLE, bare,
                    OurModels.isRusted(stack), run, stirsTicks, LookSettings.spirit());
        }
    }

    /** Of the three tones of the back. */
    private static final int[] SHEEN_LIGHT = {14, 10, 7};
    private static final float SHEEN_FALLS_ROWS = 5;
    private static final int MOMENTUM_LIGHT = 12;
    private static final float LEARNT_TICKS = 5;
    private static final float LEARNT_LINE_BLOCKS = 2 / 16F;
    private static final int LEARNT_LIGHT = 13;
    private static final float PARRIED_WHITE_TICKS = 1;
    private static final float BROKEN_WHITE_TICKS = 1;
    private static final float MOVED_OVER_TICKS = 12;
    private static final int MOVED_OVER_LIGHT = 12;
    static final float TAMED_STONE_SHINES_AFTER_TICKS = 40;
    private static final int STONE_SHINES = 0xFFEDE4;
    /** Of our own steel: whatever is so much redder than blue is rust or gold and gives no light. */
    private static final int REDDER_THAN_STEEL = 20;
    /** When it goes over into another sword: the light on the back has run together where the blades cross, and the stone has gone out. */
    private static final float SHEEN_LEAVES_IN_TICKS = 24;
    private static final float[] STONE_LEAVES_AT_TICKS = {20, 24, 28};
    private static final int UNCHANGED = -1;

    private final BladeShape shape;
    private final View view;
    private final float stoneLit;
    private final int stoneLight;
    private final float stoneShines;
    private final float sheenRows;
    private final float sheenFromRow;
    private final float sheenToRow;
    private final int momentumLight;
    /** Of a light that sets out in the middle of the blade and runs to both ends: how far it has got, and from where. */
    private final float runBothWays;
    private final float bothWaysFromShare;
    private final float learntRow;
    private final boolean white;
    /** The rows on either side of this one are white, for that is where it breaks; {@link #UNCHANGED} when it does not. */
    private final float breaksAtRow;
    private final float movedOver;

    private int rgb;
    private int ownLight;

    private BladeLights(BladeShape shape, Mood mood, View view, float partialTick) {
        this.shape = shape;
        this.view = view;
        float ticks = mood.ticks(partialTick);
        float leaves = leaves(mood, partialTick);
        float tamed = mood.since(Moment.TAMED, partialTick);
        stoneShines = tamed >= TAMED_STONE_SHINES_AFTER_TICKS ? Mth.sin(Mth.PI
                * (tamed - TAMED_STONE_SHINES_AFTER_TICKS) / (Moment.TAMED.ticks() - TAMED_STONE_SHINES_AFTER_TICKS)) : 0;
        Stone stone = view.stirsTicks >= 0 ? Stone.stirring(view.stirsTicks) : Stone.of(mood, view.bare, partialTick);
        float stays = stoneStays(leaves);
        stoneLit = stone.lit * stays;
        stoneLight = Math.max(Math.round(stone.light * stays), Math.round(15 * stoneShines));

        float breath = mood.phase() == null || mood.phase() == WillPhase.OBEYING ? 0 : 0.8F * Mth.sin(ticks * Mth.TWO_PI / 60);
        float falls = mood.since(Moment.STRUGGLES, partialTick) >= 0 ? SHEEN_FALLS_ROWS : 0;
        sheenRows = view.livesHere && view.ours && view.bare && !view.rusted ? mood.sheen(partialTick) * shape.rows() + breath - falls : 0;
        float gone = Mth.clamp(leaves / SHEEN_LEAVES_IN_TICKS, 0, 1);
        float crossingRow = SwordForm.CROSSED_AT_SHARE * shape.rows();
        sheenFromRow = gone >= 1 ? Float.MAX_VALUE : Mth.lerp(gone, 0, Math.min(crossingRow, sheenRows));
        float mended = mood.since(Moment.MENDED, partialTick);
        float climbed = mended < 0 ? 1 : mended / Moment.MENDED.ticks();
        sheenToRow = climbed * Mth.lerp(gone, sheenRows, Math.min(crossingRow, sheenRows));

        momentumLight = Math.round(mood.momentum(partialTick) * MOMENTUM_LIGHT);
        float learnt = mood.since(Moment.LEARNT, partialTick);
        learntRow = learnt < 0 || learnt > LEARNT_TICKS ? UNCHANGED : learnt / LEARNT_TICKS * shape.rows();
        float parried = mood.since(Moment.PARRIED, partialTick);
        white = parried >= 0 && parried < PARRIED_WHITE_TICKS;
        float broken = mood.since(Moment.BROKEN, partialTick);
        // Everybody hears of it a little before their sword turns into the half that is left of it.
        breaksAtRow = broken < 0 || broken >= BROKEN_WHITE_TICKS ? UNCHANGED : shape.rows() * (view.whole ? SwordForm.BREAKS_AT_SHARE : 1);
        float moved = mood.since(Moment.MOVED_OVER, partialTick);
        movedOver = moved < 0 ? 0 : Math.max(0, 1 - moved / MOVED_OVER_TICKS) * (0.7F + 0.3F * Mth.sin(ticks * 5));
        runBothWays = (view.ours ? mended : moved) / ColdLight.TICKS;
        bothWaysFromShare = view.ours ? SwordForm.BREAKS_AT_SHARE : SwordForm.CROSSED_AT_SHARE;
    }

    /** How far it has left this sword, in the ticks of the crossing: 0 all there. Into a sword it comes the way it goes out of one. */
    private static float leaves(Mood mood, float partialTick) {
        float comes = mood.since(Moment.MOVED_OVER, partialTick);
        return comes >= 0 ? Moment.MOVED_OVER.ticks() - comes : Math.max(0, mood.since(Moment.CROSSING, partialTick));
    }

    private static float stoneStays(float leaves) {
        int steps = 0;
        for (float at : STONE_LEAVES_AT_TICKS) {
            steps += leaves >= at ? 1 : 0;
        }
        return 1 - (float) steps / STONE_LEAVES_AT_TICKS.length;
    }

    /** @param pose in the space of the model */
    static void draw(BladeShape shape, Mood mood, View view, PoseStack.Pose pose, MultiBufferSource buffers, int light, int overlay,
            float partialTick) {
        BladeLights lights = new BladeLights(shape, mood, view, partialTick);
        VertexConsumer texels = null;
        for (BladeCell cell : shape.cells()) {
            if (lights.falls(cell)) {
                texels = texels == null ? buffers.getBuffer(AnubisRenderTypes.TEXELS) : texels;
                draw(cell, Tones.argb(lights.rgb, 1), pose, texels, Tones.atLeast(light, lights.ownLight), overlay);
            }
        }
    }

    private static void draw(BladeCell cell, int argb, PoseStack.Pose pose, VertexConsumer texels, int light, int overlay) {
        for (Vector3f corner : cell.corners()) {
            texels.addVertex(pose, corner.x, corner.y, corner.z).setColor(argb).setUv(0.5F, 0.5F).setOverlay(overlay).setLight(light)
                    .setNormal(pose, cell.normal().x, cell.normal().y, cell.normal().z);
        }
    }

    /** Whether this texel looks other than on its picture now; how is in {@link #rgb} and {@link #ownLight} then. */
    private boolean falls(BladeCell cell) {
        rgb = cell.rgb();
        ownLight = UNCHANGED;
        if (view.livesHere && view.ours && cell.stone() != null) {
            shine(Tones.mix(StoneTones.tone(cell.stone(), stoneLit), STONE_SHINES, 0.6F * stoneShines), 1, stoneLight);
        } else if (view.bare && cell.steel() && !(view.ours && isRustOrGold(cell.rgb()))) {
            onSteel(cell);
        }
        return ownLight >= 0;
    }

    private static boolean isRustOrGold(int rgb) {
        return FastColor.ARGB32.red(rgb) - FastColor.ARGB32.blue(rgb) > REDDER_THAN_STEEL;
    }

    private void onSteel(BladeCell cell) {
        boolean edge = cell.fromEdge() == 0 || cell.fromEdge() == shape.brightRow() && cell.flat();
        if (!edge && cell.fromBack() == 0 && cell.row() < sheenToRow && cell.row() >= sheenFromRow) {
            int band = band(cell.row() / sheenRows);
            shine(view.look.sheen().get(band), 1, SHEEN_LIGHT[band]);
        }
        if (learntRow >= 0 && cell.flat() && cell.fromEdge() == shape.ridge() && cell.row() <= learntRow
                && cell.row() > learntRow - Math.max(1, LEARNT_LINE_BLOCKS / shape.texelBlocks())) {
            shine(view.look.gleam(), 0.9F, LEARNT_LIGHT);
        }
        if (breaksAtRow >= 0 && Math.abs(cell.row() - breaksAtRow + (cell.fromEdge() < cell.fromBack() ? 1 : 0)) < 1) {
            shine(Tones.WHITE, 1, 15);
        }
        if (edge) {
            onEdge(cell);
        }
        if (cell.fromEdge() == 0 && (cell.flat() || cell.normal().dot(shape.toEdge()) > 0)) {
            coldLight(cell.along(), view.run);
            float from = bothWaysFromShare;
            coldLight(cell.along() >= from ? (cell.along() - from) / (1 - from) : 1 - cell.along() / from, runBothWays);
        }
    }

    private void onEdge(BladeCell cell) {
        if (momentumLight > 0) {
            shine(rgb, 1, momentumLight);
        }
        if (movedOver > 0) {
            shine(view.look.gleam(), movedOver, Math.round(movedOver * MOVED_OVER_LIGHT));
        }
        if (white) {
            shine(Tones.WHITE, 1, 15);
        }
    }

    private void coldLight(float along, float run) {
        int step = ColdLight.step(along, run);
        if (step != ColdLight.NONE) {
            shine(ColdLight.tone(view.look.run(), step), ColdLight.share(step), ColdLight.light(step));
        }
    }

    private void shine(int tone, float share, int light) {
        rgb = Tones.mix(rgb, tone, share);
        ownLight = Math.max(ownLight, light);
    }

    private static int band(float share) {
        int band = 0;
        while (band < SHEEN_LIGHT.length - 1 && share >= SwordForm.TONES_END_AT_SHARE[band]) {
            band++;
        }
        return band;
    }

    /** How the stone in our guard is lit: 0 to 1 between its dull and its lit tones, and its own light. */
    private record Stone(float lit, int light) {
        private static final float LIT_IN_SLEEP = 0.8F;

        static Stone stirring(float ticks) {
            return beating(LIT_IN_SLEEP, beat(ticks, 0));
        }

        static Stone of(Mood mood, boolean bare, float partialTick) {
            float ticks = mood.ticks(partialTick);
            float stuck = mood.since(Moment.STUCK, partialTick);
            if (stuck >= 0) {
                return beating(0.65F, beat(stuck, 0));
            }
            float mended = mood.since(Moment.MENDED, partialTick);
            if (bare && mended >= 0) {
                return beating(0.65F, beat(mended, 0));
            }
            if (mood.since(Moment.FIT_COMING, partialTick) >= 0) {
                return beating(0.6F, beat(ticks % 8, 0));
            }
            float putAway = mood.since(Moment.SHEATHED_AGAINST_ITS_WILL, partialTick);
            if (putAway >= 0 && putAway < Moment.SHEATHED_AGAINST_ITS_WILL.ticks() - Moment.AFTER_THE_CLICK_TICKS) {
                return beating(0.65F, beat(putAway % 6, 0));
            }
            WillPhase phase = mood.phase();
            if (phase == null) {
                return beating(LIT_IN_SLEEP, 0);
            }
            return switch (phase) {
                case WHISPER -> {
                    float swell = 0.5F - 0.5F * Mth.cos(ticks * Mth.TWO_PI / 60);
                    yield new Stone(0.7F + 0.3F * swell, Math.round(9 + 4 * swell));
                }
                case PULL -> beating(0.65F, Math.max(beat(ticks % 30, 0), beat(ticks % 30, 7)));
                case FIT -> {
                    float flicker = flicker(Mth.floor(ticks));
                    yield new Stone(0.85F + 0.15F * flicker, Math.round(13 + 2 * flicker));
                }
                case REST -> new Stone(0.4F, 5);
                case OBEYING -> new Stone(0.9F, 11);
            };
        }

        private static Stone beating(float litAtRest, float beat) {
            return new Stone(litAtRest + (1 - litAtRest) * beat, Math.round(8 + 7 * beat));
        }

        /** One beat of a heart, up at once and slowly down again. */
        private static float beat(float ticks, float at) {
            float since = ticks - at;
            return since < 0 || since > 6 ? 0 : since < 1.5F ? since / 1.5F : 1 - (since - 1.5F) / 4.5F;
        }

        private static float flicker(int tick) {
            int hash = tick * 0x9E3779B9;
            return (hash >>> 24) / 255F;
        }
    }
}
