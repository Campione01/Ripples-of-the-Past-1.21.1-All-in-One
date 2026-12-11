package rotp.addons.kingcrimson.epitaph.human;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import rotp.addons.kingcrimson.epitaph.EpitaphTargeting;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Which other players are hostile to the one who presses (revision 3, §11.11 P2), decided once, at the press, from the
 * real players. Only one who can harm him and whom he can harm, and then only by what he did: blows traded with him
 * lately, a drawn bow, a trident or a charged crossbow aimed at him, or his Stand on him. A friend who walks up with a
 * sword is none of these (the coordinator's ruling 8).
 */
public final class PlayerHostility {
    /** Blows traded this recently make a foe. */
    public static final int RECENT_TICKS = 200;
    /** A weapon is on him when its holder looks this near his eyes, and sees him, this near. */
    public static final double AIM_CONE_DEGREES = 10.0D;
    public static final double AIM_RANGE = 64.0D;
    /** How far a Stand's aim is followed for whom it is on. */
    private static final double STAND_AIM = 16.0D;

    private PlayerHostility() {}

    /** The players within the radius who are hostile to him now. */
    public static List<ServerPlayer> hostileTo(ServerPlayer user, double radius) {
        List<ServerPlayer> hostile = new ArrayList<>();
        for (ServerPlayer other : user.serverLevel().players()) {
            if (other != user && !(other instanceof FakePlayer) && other.distanceToSqr(user) <= radius * radius && hostile(other, user)) {
                hostile.add(other);
            }
        }
        return hostile;
    }

    public static boolean hostile(Player other, Player user) {
        if (other == user || !other.isAlive() || other.isSpectator() || !user.canHarmPlayer(other) || !other.canHarmPlayer(user)) {
            return false;
        }
        return tradedBlows(other, user) || tradedBlows(user, other) || weaponOn(other, user) || standOn(other, user);
    }

    // One of them struck the other lately.
    private static boolean tradedBlows(LivingEntity struck, LivingEntity by) {
        return struck.getLastHurtByMob() == by && struck.tickCount - struck.getLastHurtByMobTimestamp() <= RECENT_TICKS;
    }

    private static boolean weaponOn(Player other, Player user) {
        ItemStack using = other.isUsingItem() ? other.getUseItem() : ItemStack.EMPTY;
        boolean drawn = using.getItem() instanceof BowItem || using.getItem() instanceof TridentItem
                || using.getItem() instanceof CrossbowItem;
        boolean charged = charged(other.getMainHandItem()) || charged(other.getOffhandItem());
        if (!drawn && !charged) {
            return false;
        }
        Vec3 eye = other.getEyePosition();
        Vec3 toward = user.getEyePosition().subtract(eye);
        double distance = toward.length();
        if (distance > AIM_RANGE || distance < 1.0E-3D) {
            return false;
        }
        double cos = other.getViewVector(1.0F).dot(toward.scale(1.0D / distance));
        return cos >= Math.cos(Math.toRadians(AIM_CONE_DEGREES)) && other.hasLineOfSight(user);
    }

    // His look, from his eyes, meets that entity within a Stand's reach, with nothing solid between.
    static boolean aimsAt(Player other, Entity target) {
        Vec3 eye = other.getEyePosition();
        Vec3 end = eye.add(other.getViewVector(1.0F).scale(STAND_AIM));
        var box = target.getBoundingBox().inflate(Math.max(0.3D, target.getPickRadius()));
        var met = box.contains(eye) ? java.util.Optional.of(eye) : box.clip(eye, end);
        return met.isPresent() && met.get().distanceTo(eye) <= STAND_AIM && other.hasLineOfSight(target);
    }

    private static boolean charged(ItemStack stack) {
        return stack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(stack);
    }

    private static boolean standOn(Player other, Player user) {
        StandPower power = StandPower.get(other);
        if (power == null || !power.hasPower() || power.getSummonedStandEntity() == null) {
            return false;
        }
        // judged here, now, from where he stands and looks: no aim his client sent earlier is taken (EP3-19)
        StandEntity his = StandPower.get(user) != null ? StandPower.get(user).getSummonedStandEntity() : null;
        return aimsAt(other, user) || his != null && aimsAt(other, his);
    }
}
