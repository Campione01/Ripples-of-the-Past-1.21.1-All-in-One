package rotp.addons.emperor.state;

import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import rotp.addons.emperor.EmperorAddon;
import rotp.addons.emperor.action.EmperorShotAction;
import rotp.addons.emperor.entity.EmperorBulletEntity;
import rotp.addons.emperor.item.EmperorItem;
import rotp.core.api.item.LivingHandUseBlockers;
import rotp.core.powersystem.standpower.StandPower;

/** One transient sequence per player. Only the pilot receives the lead's entity id. */
public final class GuidedBulletEffect {
    private static final int WINDUP = 5;
    private static final int BURST = 11;
    private static final int BURST_RECOVERY = 2;
    private static final int SWITCH_RECOVERY = 5;

    private int cameraId;
    private float yaw;
    private float pitch;
    private boolean guided;
    private boolean switching;
    private boolean rapid;
    private int elapsed;
    // the client's copy of a running sequence; the server counts it in elapsed
    private boolean sequence;

    public int cameraId() {
        return cameraId;
    }

    public boolean guided() {
        return guided;
    }

    public void sync(boolean guided, int cameraId) {
        this.guided = guided;
        this.cameraId = cameraId;
    }

    public void sync(boolean guided, int cameraId, boolean sequence) {
        sync(guided, cameraId);
        this.sequence = sequence;
    }

    /** A guided sequence or a mode switch runs (on the server; see {@link #busy()} for both sides). */
    public boolean inSequence() {
        return elapsed != 0;
    }

    public EmperorBulletEntity camera(Player player) {
        return cameraId != 0 && player.level().getEntity(cameraId) instanceof EmperorBulletEntity bullet
                && bullet.isAlive() && bullet.getOwner() == player ? bullet : null;
    }

    public void input(Player player, int id, float yaw, float pitch, boolean exit) {
        if (id != cameraId || camera(player) == null) {
            return;
        }
        if (exit) {
            release(player, id);
        } else if (Float.isFinite(yaw) && Float.isFinite(pitch)) {
            this.yaw = Mth.wrapDegrees(yaw);
            this.pitch = Mth.clamp(pitch, -90, 90);
        }
    }

    public Vec3 aim() {
        return Vec3.directionFromRotation(pitch, yaw);
    }

    public void release(Player player, int id) {
        if (id != 0 && id == cameraId) {
            cameraId = 0;
            EmperorAddon.syncMode(player);
        }
    }

    public void reset(Player player) {
        boolean running = elapsed != 0;
        elapsed = 0;
        if (guided || cameraId != 0 || running) {
            sync(false, 0);
            EmperorAddon.syncMode(player);
        }
    }

    public boolean busy() {
        return elapsed != 0 || sequence || cameraId != 0;
    }

    public void begin(boolean switching, boolean rapid) {
        this.switching = switching;
        this.rapid = rapid;
        elapsed = 1;
    }

    public void tick(Player player) {
        if (!busy()) {
            return;
        }
        if (!player.isAlive() || EmperorAddon.controller(player) == null || !EmperorItem.isOwnedGunInHand(player)) {
            reset(player);
            return;
        }
        if (cameraId != 0 && camera(player) == null) {
            release(player, cameraId);
        }
        if (elapsed == 0) {
            return;
        }
        InteractionHand gunHand = player.getMainHandItem().is(EmperorAddon.EMPEROR_ITEM.get())
                ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        if (!LivingHandUseBlockers.canUseHand(player, gunHand)) {
            end(player);
            return;
        }

        int tick = elapsed++;
        if (switching) {
            if (tick == WINDUP) {
                guided = !guided;
                EmperorAddon.syncMode(player);
            }
            if (tick == WINDUP + 1 + SWITCH_RECOVERY) end(player);
            return;
        }

        int shotTick = tick - WINDUP;
        if (shotTick == 0 || rapid && shotTick > 0 && shotTick < BURST
                && EmperorFireRules.isShotTick(true, BURST - shotTick)) {
            if (!fire(player, shotTick == 0) && shotTick == 0) {
                // Without a lead there is nothing to pilot or follow.
                end(player);
                return;
            }
        }
        if (!rapid && shotTick == 0) {
            end(player);
        } else if (rapid && shotTick >= BURST) {
            // once, on the burst's last tick: the recovery tick after it would push the end a tick later
            if (shotTick == BURST) {
                player.getCooldowns().addCooldown(EmperorAddon.EMPEROR_ITEM.get(), EmperorFireRules.BURST_COOLDOWN);
            }
            if (shotTick == BURST + BURST_RECOVERY - 1) end(player);
        }
    }

    private void end(Player player) {
        elapsed = 0;
        EmperorAddon.syncMode(player);
    }

    private boolean fire(Player player, boolean lead) {
        StandPower power = StandPower.get(player);
        if (power == null || !EmperorItem.payForShot(player, power, rapid)) {
            return false;
        }
        EmperorBulletEntity bullet = new EmperorBulletEntity(player, player.level());
        bullet.guide(lead ? 0 : cameraId);
        bullet.shootFromRotation(player, 1.0F, 1.0F);
        if (!player.level().addFreshEntity(bullet)) {
            return false;
        }
        bullet.playSound(EmperorAddon.EMP_GUIDED_SHOT.get(), 1.0F, 1.0F);
        EmperorShotAction.play(player, rapid);
        if (lead) {
            yaw = player.getYRot();
            pitch = player.getXRot();
            cameraId = bullet.getId();
            EmperorAddon.syncMode(player);
        }
        if (rapid) {
            player.getCooldowns().addCooldown(EmperorAddon.EMPEROR_ITEM.get(), EmperorFireRules.NORMAL_COOLDOWN);
        }
        return true;
    }
}
