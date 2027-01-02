package rotp.addons.oasis.client;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.IItemDecorator;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import rotp.addons.oasis.OasisAddon;

/**
 * A liquefied thing in its slot: its own lowest pixels are drawn out downwards, each column at its own pace, until they let go.
 * Things the game draws by code of their own, a chest or a shield, have no pixels to be asked for and stay as they are.
 */
@EventBusSubscriber(modid = OasisAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class LiquefiedLook {
    private static final int PIXELS = 16;
    /** The slot with its frame: nothing runs into the next one. */
    private static final int LOWEST_ROW = 17;
    private static final int RUNS_MILLIS = 2400;
    private static final float LONGEST_PIXELS = 4.2F;
    private static final int KEPT = 64;
    private static final float DARKER_EACH_PIXEL = 0.1F;
    private static final int LAST_PIXEL_ALPHA = 0xBE;
    private static final int SOLID = 0x80;
    /** Above the thing itself, below the number on it. */
    private static final float IN_FRONT = 190;

    /** What a look follows from. Models are the same objects until the next reload of the resources. */
    private record Thing(BakedModel model, int tint, int secondTint) {}

    /** The lowest pixel of each column, its row and its colour, or -1 for a column without one. */
    private record Edge(int[] row, int[] color) {}

    private static final Map<Thing, Edge> EDGES = new LinkedHashMap<>(KEPT, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Thing, Edge> eldest) {
            return size() > KEPT;
        }
    };

    private static final IItemDecorator DRIPS = (graphics, font, stack, x, y) -> {
        if (!stack.has(OasisAddon.LIQUEFIED)) {
            return false;
        }
        Edge edge = edge(stack);
        double time = (double) (Util.getMillis() % RUNS_MILLIS) / RUNS_MILLIS;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, IN_FRONT);
        // Else each of its pixels is a draw call.
        graphics.drawManaged(() -> {
            for (int column = 0; column < PIXELS; column++) {
                int row = edge.row[column];
                if (row < 0) {
                    continue;
                }
                int length = (int) (LONGEST_PIXELS * Mth.frac(time + column * 7 % PIXELS / (double) PIXELS + column % 3 * 0.21));
                for (int i = 1; i <= length && row + i < LOWEST_ROW; i++) {
                    int color = shaded(edge.color[column], 1 - DARKER_EACH_PIXEL * i);
                    graphics.fill(x + column, y + row + i, x + column + 1, y + row + i + 1, (i < length ? 0xFF : LAST_PIXEL_ALPHA) << 24 | color);
                }
            }
        });
        graphics.pose().popPose();
        return false;
    };

    private LiquefiedLook() {}

    @SubscribeEvent
    public static void register(RegisterItemDecorationsEvent event) {
        BuiltInRegistries.ITEM.forEach(item -> event.register(item, DRIPS));
    }

    @SubscribeEvent
    public static void onModelsBaked(ModelEvent.BakingCompleted event) {
        EDGES.clear();
    }

    /** One of the colours along its lower edge, for a drop of it. */
    static int someColor(ItemStack stack, RandomSource random) {
        Edge edge = edge(stack);
        int from = random.nextInt(PIXELS);
        for (int i = 0; i < PIXELS; i++) {
            int column = (from + i) % PIXELS;
            if (edge.row[column] >= 0) {
                return edge.color[column];
            }
        }
        return MudDrips.mud(random);
    }

    private static Edge edge(ItemStack stack) {
        Minecraft minecraft = Minecraft.getInstance();
        BakedModel model = minecraft.getItemRenderer().getModel(stack, minecraft.level, null, 0);
        Thing thing = new Thing(model, minecraft.getItemColors().getColor(stack, 0), minecraft.getItemColors().getColor(stack, 1));
        return EDGES.computeIfAbsent(thing, LiquefiedLook::edge);
    }

    private static Edge edge(Thing thing) {
        Edge edge = new Edge(new int[PIXELS], new int[PIXELS]);
        Arrays.fill(edge.row, -1);
        // Nobody asks a model that draws itself for quads: what it answers is not what one sees.
        if (thing.model.isCustomRenderer()) {
            return edge;
        }
        RandomSource random = RandomSource.create(42);
        for (Direction side : Direction.values()) {
            thing.model.getQuads(null, side, random).forEach(quad -> lower(edge, thing, quad));
        }
        thing.model.getQuads(null, null, random).forEach(quad -> lower(edge, thing, quad));
        return edge;
    }

    private static void lower(Edge edge, Thing thing, BakedQuad quad) {
        int tint = quad.getTintIndex() == 0 ? thing.tint : quad.getTintIndex() == 1 ? thing.secondTint : -1;
        if (thing.model.isGui3d()) {
            lowerOfSolid(edge, thing.model, quad, tint);
        }
        else if (quad.getDirection() == Direction.SOUTH) {
            lowerOfFlat(edge, quad.getSprite(), tint);
        }
    }

    // A flat thing is its picture, and the lowest pixel in it that is not clear is the edge.
    private static void lowerOfFlat(Edge edge, TextureAtlasSprite sprite, int tint) {
        for (int column = 0; column < PIXELS; column++) {
            // The next picture of a thing lies over the last.
            for (int row = PIXELS - 1; row >= Math.max(edge.row[column], 0); row--) {
                int color = pixel(sprite, (column + 0.5F) / PIXELS, (row + 0.5F) / PIXELS);
                if (color >>> 24 >= SOLID) {
                    edge.row[column] = row;
                    edge.color[column] = tinted(color, tint);
                    break;
                }
            }
        }
    }

    // A solid one is turned as it is in a slot, and each side of each face may be the lowest of it in a column.
    private static void lowerOfSolid(Edge edge, BakedModel model, BakedQuad quad, int tint) {
        PoseStack pose = new PoseStack();
        pose.translate(PIXELS / 2.0, PIXELS / 2.0, 0);
        pose.scale(PIXELS, -PIXELS, PIXELS);
        model.applyTransform(ItemDisplayContext.GUI, pose, false);
        pose.translate(-0.5F, -0.5F, -0.5F);
        int[] data = quad.getVertices();
        int stride = data.length / 4;
        Vector3f[] at = new Vector3f[4];
        for (int i = 0; i < 4; i++) {
            at[i] = pose.last().pose().transformPosition(new Vector3f(Float.intBitsToFloat(data[i * stride]),
                    Float.intBitsToFloat(data[i * stride + 1]), Float.intBitsToFloat(data[i * stride + 2])));
        }
        float shade = switch (quad.getDirection().getAxis()) {
            case X -> 0.6F;
            case Y -> 1;
            case Z -> 0.8F;
        };
        for (int i = 0; i < 4; i++) {
            int next = (i + 1) % 4;
            for (int column = 0; column < PIXELS; column++) {
                float share = (column + 0.5F - at[i].x) / (at[next].x - at[i].x);
                if (!(share >= 0 && share <= 1)) {
                    continue;
                }
                int row = Mth.floor(Mth.lerp(share, at[i].y, at[next].y) - 0.5F);
                if (row <= edge.row[column] || row >= PIXELS) {
                    continue;
                }
                TextureAtlasSprite sprite = quad.getSprite();
                float u = Mth.lerp(share, Float.intBitsToFloat(data[i * stride + 4]), Float.intBitsToFloat(data[next * stride + 4]));
                float v = Mth.lerp(share, Float.intBitsToFloat(data[i * stride + 5]), Float.intBitsToFloat(data[next * stride + 5]));
                int color = pixel(sprite, sprite.getUOffset(u), sprite.getVOffset(v));
                if (color >>> 24 >= SOLID) {
                    edge.row[column] = row;
                    edge.color[column] = shaded(tinted(color, tint), shade);
                }
            }
        }
    }

    /** @return alpha, red, green and blue, from the first picture of one that moves */
    private static int pixel(TextureAtlasSprite sprite, float acrossShare, float downShare) {
        int wide = sprite.contents().width(), high = sprite.contents().height();
        int abgr = sprite.getPixelRGBA(0, Mth.clamp(Mth.floor(acrossShare * wide), 0, wide - 1), Mth.clamp(Mth.floor(downShare * high), 0, high - 1));
        return abgr & 0xFF00FF00 | (abgr & 255) << 16 | abgr >> 16 & 255;
    }

    private static int tinted(int color, int tint) {
        return (color >> 16 & 255) * (tint >> 16 & 255) / 255 << 16 | (color >> 8 & 255) * (tint >> 8 & 255) / 255 << 8
                | (color & 255) * (tint & 255) / 255;
    }

    private static int shaded(int color, float by) {
        return Math.round((color >> 16 & 255) * by) << 16 | Math.round((color >> 8 & 255) * by) << 8 | Math.round((color & 255) * by);
    }
}
