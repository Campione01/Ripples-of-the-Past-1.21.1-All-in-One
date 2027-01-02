package rotp.addons.kingcrimson.epitaph.human.goal;

import java.util.EnumSet;

import javax.annotation.Nullable;

import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.Vec3;
import rotp.addons.kingcrimson.epitaph.human.EpitaphPlayerPhantom;
import rotp.addons.kingcrimson.epitaph.human.HumanAwareness;
import rotp.addons.kingcrimson.epitaph.human.PhantomBrain;
import rotp.addons.kingcrimson.epitaph.sandbox.SandboxRoom;

/**
 * A human phantom of the manga form shoots as a player (revision 3, H4 and H5): with a bow, a crossbow or a trident it
 * carries in its hotbar, at a foe it knows and sees, from far enough that a blow would not do; it draws as long as the
 * item needs, leads its foe, and misses as a person may, the more the farther and the faster the foe moves across its
 * aim. The item's own code makes the shot.
 */
public final class PhantomRangedGoal extends Goal {
    /** It shoots at a foe at least this far, or at any distance with no melee weapon at hand. */
    private static final double SHOOT_FROM = 8.0D;
    private static final double TRIDENT_FROM = 8.0D;
    private static final double TRIDENT_TO = 30.0D;
    private static final double CROSSBOW_FROM = 6.0D;
    private static final int FULL_DRAW = 20;
    private static final int TRIDENT_DRAW = 10;
    /** The speed of an arrow from a full draw, of a crossbow bolt, of a trident; what pulls them down and what slows them. */
    private static final double BOW_SPEED = 3.0D;
    private static final double CROSSBOW_SPEED = 3.15D;
    private static final double TRIDENT_SPEED = 2.5D;
    private static final double ARROW_GRAVITY = 0.05D;
    private static final double DRAG = 0.99D;
    /** Aim error, degrees: a base, per block of distance, per block a tick the foe moves across the aim. */
    public static final double SIGMA_BASE = 0.5D;
    public static final double SIGMA_PER_BLOCK = 0.12D;
    public static final double SIGMA_PER_SPEED = 6.0D;

    private final PhantomBrain mind;
    private final SandboxRoom room;
    private final HumanAwareness awareness;
    private int drawFor;
    private int switchedAt = -1;
    private boolean onlyHeld;

    public PhantomRangedGoal(PhantomBrain mind, SandboxRoom room, HumanAwareness awareness) {
        this.mind = mind;
        this.room = room;
        this.awareness = awareness;
        setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    /** It shoots with what is in its hand and takes nothing out of its hotbar (PhantomBrain.showsNoMoreThanIsSeen). */
    public void onlyWithWhatIsHeld() {
        onlyHeld = true;
    }

    /** It shoots only at a foe it sees now, and has seen for a person's reaction time (EP3-13). */
    public boolean mayShootAt(LivingEntity target) {
        return awareness.actsOn(target);
    }

    /** It holds a draw only on a foe it still sees. */
    public boolean keepsAimAt(LivingEntity target) {
        return awareness.seesNow(target);
    }

    @Override
    public boolean canUse() {
        LivingEntity target = mind.getTarget();
        EpitaphPlayerPhantom body = mind.body();
        // it shoots at a foe it sees now, and has seen for a person's reaction time (EP3-13)
        return target != null && body != null && target.isAlive() && weaponSlot(body, body.distanceTo(target)) >= 0
                && mayShootAt(target);
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity target = mind.getTarget();
        EpitaphPlayerPhantom body = mind.body();
        return target != null && body != null && target.isAlive() && ranged(body.getMainHandItem()) && keepsAimAt(target)
                && (body.isUsingItem() || weaponSlot(body, body.distanceTo(target)) >= 0);
    }

    @Override
    public void start() {
        mind.getNavigation().stop();
        drawFor = 0;
    }

    @Override
    public void stop() {
        EpitaphPlayerPhantom body = mind.body();
        if (body != null && body.isUsingItem() && ranged(body.getUseItem())) {
            body.stopUsingItem();
        }
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        LivingEntity target = mind.getTarget();
        EpitaphPlayerPhantom body = mind.body();
        if (target == null || body == null) {
            return;
        }
        mind.getLookControl().setLookAt(target, 30.0F, 30.0F);
        double distance = body.distanceTo(target);
        int slot = weaponSlot(body, distance);
        if (slot >= 0 && slot != body.getInventory().selected && !body.isUsingItem()) {
            // a press of a hotbar key: it holds the weapon from the next tick
            body.getInventory().selected = slot;
            switchedAt = room.workingTick();
            return;
        }
        if (switchedAt == room.workingTick()) {
            return;
        }
        ItemStack held = body.getMainHandItem();
        boolean sees = mayShootAt(target);
        if (held.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(held)) {
            if (sees) {
                aim(body, target, CROSSBOW_SPEED, ARROW_GRAVITY);
                held.use(body.level(), body, InteractionHand.MAIN_HAND);
            }
            return;
        }
        if (!body.isUsingItem()) {
            body.startUsingItem(InteractionHand.MAIN_HAND);
            drawFor = held.getItem() instanceof BowItem ? (distance < 12.0D ? 12 + mind.getRandom().nextInt(9) : FULL_DRAW)
                    : held.getItem() instanceof TridentItem ? TRIDENT_DRAW + mind.getRandom().nextInt(6)
                    : CrossbowItem.getChargeDuration(held, body);
            return;
        }
        if (body.getTicksUsingItem() < drawFor || !sees) {
            return;
        }
        if (held.getItem() instanceof CrossbowItem) {
            // a charged crossbow is held loaded until it has sight and its aim
            body.releaseUsingItem();
            return;
        }
        double speed = held.getItem() instanceof BowItem ? BOW_SPEED * BowItem.getPowerForTime(body.getTicksUsingItem()) : TRIDENT_SPEED;
        aim(body, target, speed, ARROW_GRAVITY);
        body.releaseUsingItem();
    }

    // Its look at the release: where the foe will be when the shot gets there, raised for the fall, and off by a
    // person's error.
    private void aim(EpitaphPlayerPhantom body, LivingEntity target, double speed, double gravity) {
        Vec3 eye = body.getEyePosition();
        Vec3 aimAt = target.position().add(0.0D, target.getBbHeight() * 0.6D, 0.0D);
        // how it saw him move, not how he moves
        HumanAwareness.Seen seen = awareness.lastSeen(target);
        Vec3 motion = seen != null ? seen.motion() : Vec3.ZERO;
        double flight = Math.max(1.0D, aimAt.distanceTo(eye) / Math.max(0.1D, speed));
        aimAt = aimAt.add(motion.x * flight, 0.0D, motion.z * flight);
        Vec3 toward = aimAt.subtract(eye);
        double flat = Math.sqrt(toward.x * toward.x + toward.z * toward.z);
        double drop = 0.5D * gravity * flight * flight / Math.pow(DRAG, flight);
        float yaw = (float) (Mth.atan2(toward.z, toward.x) * Mth.RAD_TO_DEG) - 90.0F;
        float pitch = (float) -(Mth.atan2(toward.y + drop, flat) * Mth.RAD_TO_DEG);
        Vec3 across = new Vec3(-toward.z, 0.0D, toward.x);
        double lateral = across.lengthSqr() > 1.0E-6D ? Math.abs(motion.dot(across.normalize())) : 0.0D;
        double sigma = sigmaDegrees(toward.length(), lateral);
        RandomSource random = mind.getRandom();
        body.setYRot(yaw + (float) (random.nextGaussian() * sigma));
        body.setXRot(Mth.clamp(pitch + (float) (random.nextGaussian() * sigma), -90.0F, 90.0F));
        body.setYHeadRot(body.getYRot());
    }

    /** How far off a person aims, one standard deviation in degrees, at this distance and this speed across his aim. */
    public static double sigmaDegrees(double distance, double lateralSpeed) {
        return SIGMA_BASE + SIGMA_PER_BLOCK * distance + SIGMA_PER_SPEED * lateralSpeed;
    }

    // The hotbar slot of the weapon it would shoot with at this distance, -1 for none; a melee weapon at hand keeps a near
    // foe for blows.
    private int weaponSlot(EpitaphPlayerPhantom body, double distance) {
        boolean melee = !body.getMainHandItem().isEmpty() && !ranged(body.getMainHandItem());
        for (int slot = 0; slot < 9; slot++) {
            if (onlyHeld && slot != body.getInventory().selected) {
                continue;
            }
            ItemStack stack = body.getInventory().getItem(slot);
            if (stack.getItem() instanceof BowItem && distance >= (melee ? SHOOT_FROM : 0.0D) && has(body, stack)) {
                return slot;
            }
            if (stack.getItem() instanceof CrossbowItem && distance > CROSSBOW_FROM && (CrossbowItem.isCharged(stack) || has(body, stack))) {
                return slot;
            }
            if (stack.getItem() instanceof TridentItem && distance >= TRIDENT_FROM && distance <= TRIDENT_TO
                    && EnchantmentHelper.getTridentSpinAttackStrength(stack, body) <= 0.0F) {
                return slot;
            }
        }
        return -1;
    }

    private static boolean has(EpitaphPlayerPhantom body, ItemStack weapon) {
        return !body.getProjectile(weapon).isEmpty();
    }

    private static boolean ranged(ItemStack stack) {
        return stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem || stack.getItem() instanceof TridentItem;
    }
}
