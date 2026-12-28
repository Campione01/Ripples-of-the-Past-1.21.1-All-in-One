package rotp.addons.chocolatedisco.bracer;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.addons.chocolatedisco.DiscoGrid;
import rotp.addons.chocolatedisco.DiscoView;
import rotp.core.api.client.animation.AddonPlayerAnimations.PlayerAnimationState;
import rotp.core.client.ClientGlobals;

/** The mesh, hand and engraved scales share one coordinate system in half model units. */
record BracerPose(float lift, float pressAge, int cell, int width, int rows) {
    static final int COLUMNS = 5;
    static final int ROWS = 5;
    static final float LEFT = -4.0F;
    static final float TOP = -3.5F;
    static final float PITCH = 2.0F;
    static final float CAP_Z = -4.6F;
    static final float SLIM_WIDTH = 0.72F;
    private static final float RAISE_TICKS = 10;
    private static final float PRESS_TICKS = 7;

    @Nullable
    static BracerPose sample(LivingEntity user, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode == null || mc.level == null || mc.player == null
                || user.level() != mc.level || !ClientGlobals.canSeeStands
                || user.isSpectator() || user.isInvisible()) {
            return null;
        }
        DiscoGrid grid = DiscoView.grid(user);
        if (grid == null || grid.suppressed()) return null;
        long now = mc.level.getGameTime();
        float age = Math.max(0, now - grid.selectionTime() + partialTick);
        float lift = Math.min(1, age / (grid.selecting() ? PRESS_TICKS * 0.5F : RAISE_TICKS));
        return new BracerPose(grid.selecting() ? lift : 1 - lift,
                now - grid.pressTime() + partialTick, grid.selectedCell(), grid.width(), grid.rows());
    }

    boolean hasCell() {
        return cell >= 0 && cell < width * rows;
    }

    int keyIndex() {
        if (!hasCell()) return -1;
        // Map cell centers onto the same five-by-five keypad at every board size.
        int column = (cell % width * COLUMNS + COLUMNS / 2) / width;
        int row = (cell / width * ROWS + ROWS / 2) / rows;
        return row * COLUMNS + column;
    }

    static float keyX(int index) {
        return LEFT + (index % COLUMNS + 0.5F) * PITCH;
    }

    static float keyY(int index) {
        return TOP + (index / COLUMNS + 0.5F) * PITCH;
    }

    float keyZ() {
        return CAP_Z + 0.35F * tap();
    }

    boolean pressing() {
        return pressAge >= 0 && pressAge < PRESS_TICKS;
    }

    float tap() {
        return pressing() ? Mth.sin(Mth.PI * pressAge / PRESS_TICKS) : 0;
    }

    @Nullable
    static PlayerAnimationState playerAnimation(Player player, float partialTick) {
        BracerPose pose = sample(player, partialTick);
        if (pose == null || pose.lift <= 0 || player.isUsingItem()) return null;
        String hand = player.getMainArm() == HumanoidArm.LEFT ? "_l" : "";
        String clip = pose.pressing() ? "cs_bracer_press" : "cs_bracer_hold";
        float tick = pose.pressing() ? pose.pressAge : pose.lift * RAISE_TICKS;
        return new PlayerAnimationState(BracerClient.ANIMATIONS, clip + hand, tick);
    }
}
