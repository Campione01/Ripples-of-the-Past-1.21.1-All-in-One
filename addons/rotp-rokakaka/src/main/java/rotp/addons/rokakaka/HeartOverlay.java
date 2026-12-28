package rotp.addons.rokakaka;

import java.util.Arrays;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * Stone over the vanilla health hearts, called from GuiHeartsMixin around Gui.renderHearts. Each heart's container
 * call gives its place, including the low-health shake and the regeneration bump, and the stone goes on after the
 * whole row so it lies over the red fill. The core's bleeding hearts sit one step nearer and stay on top.
 */
public final class HeartOverlay {
    private HeartOverlay() {}

    private static final ResourceLocation RIM = gui("stone_heart_1");
    private static final ResourceLocation RIM_MOVING = gui("stone_heart_1_moving");
    private static final ResourceLocation FULL = gui("stone_heart_2");
    private static final ResourceLocation HALF = gui("stone_heart_2_half");
    private static final ResourceLocation FLAKE = gui("heart_flake");
    private static final ResourceLocation FLASH = gui("heart_flash");

    private static boolean active;
    private static int healthHearts;
    private static int next;
    private static int health;
    private static int stage;
    private static boolean moving;
    private static boolean flakes;
    private static boolean flash;
    private static int[] xs = new int[32];
    private static int[] ys = new int[32];

    private static ResourceLocation gui(String name) {
        return RokakakaAddon.id("textures/gui/" + name + ".png");
    }

    public static void begin(Player player, float maxHealth, int currentHealth, int absorption) {
        active = false;
        var state = RokakakaState.peek(player);
        boolean local = player == Minecraft.getInstance().player;
        flash = local && Presentation.fusionHeartLit(RokakakaMoments.now - RokakakaMoments.fusionAt);
        stage = state == null ? 0 : state.effective(6);
        flakes = state != null && state.diseaseStage() >= 4;
        if (stage == 0 && !flakes && !flash) return;
        moving = state != null && state.heartMoving();
        health = currentHealth;
        healthHearts = Mth.ceil(maxHealth / 2.0);
        int total = healthHearts + Mth.ceil(absorption / 2.0);
        if (total > xs.length) {
            xs = new int[total];
            ys = new int[total];
        }
        Arrays.fill(xs, 0, total, Integer.MIN_VALUE);
        // the vanilla loop draws the containers from the last heart down to the first
        next = total - 1;
        active = true;
    }

    public static void container(int x, int y) {
        if (!active || next < 0) return;
        xs[next] = x;
        ys[next] = y;
        next--;
    }

    public static void end(GuiGraphics graphics) {
        if (!active) return;
        active = false;
        RenderSystem.enableBlend();
        for (int heart = 0; heart < healthHearts; heart++) {
            int x = xs[heart];
            int y = ys[heart];
            if (x == Integer.MIN_VALUE) continue;
            var fill = Presentation.fill(heart, health);
            switch (Presentation.heartMark(stage, moving, RokakakaMoments.now, fill)) {
                case RIM -> blit(graphics, RIM, x, y);
                case RIM_MOVING -> blit(graphics, RIM_MOVING, x, y);
                case STONE_FULL -> blit(graphics, FULL, x, y);
                case STONE_HALF -> blit(graphics, HALF, x, y);
                case NONE -> { }
            }
            if (flakes) blit(graphics, FLAKE, x, y);
            if (flash && Presentation.fusionHeart(heart, healthHearts)) blit(graphics, FLASH, x, y);
        }
        RenderSystem.disableBlend();
    }

    private static void blit(GuiGraphics graphics, ResourceLocation texture, int x, int y) {
        graphics.blit(texture, x, y, 0, 0, 9, 9, 9, 9);
    }
}
