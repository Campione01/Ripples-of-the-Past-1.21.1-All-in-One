package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector2f;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.hit.TrueHitFx;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;

/**
 * The star of a write on what the viewer holds, in their own view: on the item itself, wherever the game has drawn that in this
 * frame ({@link FxPlaces#onScreen}). It is to be drawn after the hands, which would cover it. The game takes an item that has
 * changed down and brings it up again: the star waits until it is up. An item that is not drawn in a hand has none. Render
 * thread.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class HeldItemStar {
    /** How far before the eye it is drawn, in blocks, and its scale there as {@link TrueHitFx} counts it. */
    public static final float AHEAD = 0.54F;
    public static final float SIZE = 0.18F;
    /** The part of its way that may be left to an item that counts as up. */
    private static final float NEARLY_UP = 0.1F;
    /** How long a star waits for its item. After an axe has come into the hand anew, the game takes 25 to bring it up. */
    private static final int PATIENCE_TICKS = 40;

    /**
     * One that is running, in one frame.
     *
     * @param x   from the middle of the picture to the right, in halves of its width; {@code y}: up, in halves of its height
     * @param age ticks since it began, with the partial tick, less than {@link TrueHitFx#TICKS}
     */
    public record Star(float x, float y, float age, long seed) {}

    /**
     * @param asked the game time in ticks at which the write was shown
     * @param slot  the slot of the hotbar that was chosen then
     * @param begun the game time in ticks, with the partial tick, at which its item was up; null while it waits for that
     */
    private record Run(long asked, int slot, @Nullable Double begun) {
        boolean over(long now) {
            return now < asked || (begun != null ? now - begun >= TrueHitFx.TICKS : now - asked >= PATIENCE_TICKS);
        }
    }

    /** That of the last write on what each hand holds. */
    private static final Map<InteractionHand, Run> RUNS = new EnumMap<>(InteractionHand.class);
    /** Where what each hand holds is on the screen in this frame, once it is up. */
    private static final Map<InteractionHand, Vector2f> SEEN = new EnumMap<>(InteractionHand.class);

    /** The hand that is being drawn, the pose before its arm, and how far down that is. */
    @Nullable
    private static InteractionHand hand;
    private static final Matrix4f ARMS = new Matrix4f();
    private static float lowered;

    private HeldItemStar() {}

    static void start(LocalPlayer holder, InteractionHand hand) {
        RUNS.put(hand, new Run(holder.level().getGameTime(), holder.getInventory().selected, null));
    }

    /** Whether one is running; one that still waits for its item is not. */
    public static boolean any() {
        return RUNS.values().stream().anyMatch(run -> run.begun() != null);
    }

    /** What is to be drawn in this frame, once the hands are drawn. */
    public static List<Star> stars(float partialTick) {
        List<Star> out = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return out;
        }
        RUNS.forEach((hand, run) -> {
            Vector2f at = SEEN.get(hand);
            if (at == null || run.begun() == null) {
                return;
            }
            float age = (float) (time(partialTick) - run.begun());
            if (age >= 0F && age < TrueHitFx.TICKS) {
                out.add(new Star(at.x, at.y, age, run.asked() * 31 + hand.ordinal()));
            }
        });
        return out;
    }

    /** Another slot of the hotbar holds another item. */
    static void tick(LocalPlayer player, long now) {
        RUNS.entrySet().removeIf(entry -> entry.getValue().over(now)
                || entry.getKey() == InteractionHand.MAIN_HAND && entry.getValue().slot() != player.getInventory().selected);
    }

    static void clear() {
        RUNS.clear();
        SEEN.clear();
        hand = null;
    }

    @SubscribeEvent
    public static void onFrame(RenderFrameEvent.Pre event) {
        SEEN.clear();
        hand = null;
    }

    /** HIGHEST: whoever cancels it may draw the hand's item itself. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onHand(RenderHandEvent event) {
        if (!RUNS.isEmpty()) {
            hand = event.getHand();
            lowered = event.getEquipProgress();
            ARMS.set(event.getPoseStack().last().pose());
        }
    }

    /** From HeldItemMixin: an item is about to be drawn, in the pose that the arm has given it. */
    public static void drawn(LivingEntity holder, ItemStack stack, ItemDisplayContext context, boolean left, PoseStack pose) {
        if (hand == null || !context.firstPerson() || stack.isEmpty()) {
            return;
        }
        Run run = RUNS.get(hand);
        if (run == null || onItsWay(stack, holder.getItemInHand(hand))) {
            return;
        }
        if (run.begun() == null) {
            float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
            RUNS.put(hand, new Run(run.asked(), run.slot(), time(partialTick)));
        }
        var model = Minecraft.getInstance().getItemRenderer().getModel(stack, holder.level(), holder, holder.getId() + context.ordinal());
        PoseStack item = new PoseStack();
        item.mulPose(pose.last().pose());
        model.applyTransform(context, item, left);
        Vector2f at = FxPlaces.onScreen(new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()), ARMS,
                item.last().pose(), lowered);
        if (at != null) {
            SEEN.put(hand, at);
        }
    }

    /**
     * The old item goes down and the changed one comes up. One that is gone never comes up: the star is on the old one while that
     * goes down.
     */
    private static boolean onItsWay(ItemStack drawn, ItemStack held) {
        return !held.isEmpty() && (lowered > NEARLY_UP || !ItemStack.matches(drawn, held));
    }

    private static double time(float partialTick) {
        return Minecraft.getInstance().level.getGameTime() + (double) partialTick;
    }
}
