package rotp.addons.scarymonsters.skill;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.ScaryMonstersService.Made;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.kind.DinosaurKind.KindList;
import rotp.addons.scarymonsters.network.ChannelPayload;
import rotp.addons.scarymonsters.skill.ChannelRules.Form;
import rotp.core.mechanics.resolve.ResolveModeEffect;
import rotp.core.powersystem.standpower.StandPower;

/**
 * Make Dinosaur as a channel (owner 2026-11-25, design 0.6.4): the user holds the key on his target until the bar fills.
 * It breaks when he moves where he must stand still, the target leaves his crosshair or the reach, the carried item
 * leaves his hand, the target dies or changes or recovers above its gate, or he lets go; a broken channel costs nothing
 * but a short cooldown, so tapping the key cannot probe for free. Stamina by its classes is paid when the conversion
 * succeeds, within the caps (MakeDinosaurCosts).
 */
public final class MakeDinosaurChannel {
    public static final String ABILITY = "make_dinosaur";
    private static final String NOT_ENOUGH_STAMINA = "jojo.message.action_condition.not_enough_stamina";

    public enum Progress { NONE, RUNNING, DONE, BROKEN }

    public enum Broken {
        RELEASED, MOVED, LOST_SIGHT, TOO_FAR, LEFT_HAND, TARGET_GONE, RECOVERED, STAND, STAMINA;

        public String translationKey() {
            if (this == STAMINA) return NOT_ENOUGH_STAMINA;
            return "scary_monsters.make_dinosaur.broken." + name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * One user's channel; {@code carried} is a copy of the item in his off hand when it began; {@code classes} and
     * {@code cost} are what it counts against and costs (MakeDinosaurCosts).
     */
    public record Channel(MakeTarget target, Form form, ScaryDinosaurType size, int total, int elapsed, Vec3 start,
            ItemStack carried, Set<CostClass> classes, float cost) {
        Channel next() {
            return new Channel(target, form, size, total, elapsed + 1, start, carried, classes, cost);
        }
    }

    private static final Map<UUID, Channel> ACTIVE = new ConcurrentHashMap<>();

    private MakeDinosaurChannel() {}

    @Nullable
    public static Channel active(ServerPlayer user) {
        return ACTIVE.get(user.getUUID());
    }

    /** Starts a channel on what the user aims at; a refusal goes to him as its reason. */
    public static boolean start(ServerPlayer user) {
        MakeTarget target = ScaryMonstersService.aim(user, ScaryMonstersConfig.CHANNEL_REACH.get());
        if (ScaryMonstersService.refusal(user, target) != null) return false;
        Form form = target instanceof MakeTarget.Creature ? Form.CREATURE
                : target instanceof MakeTarget.Carried ? Form.CARRIED : Form.PLACED;
        ScaryDinosaurType size = ScaryMonstersService.size(user, target);
        float health = target instanceof MakeTarget.Creature creature ? creature.living().getHealth() : 0.0F;
        ItemStack carried = target instanceof MakeTarget.Carried held ? held.held().copy() : ItemStack.EMPTY;
        Set<CostClass> classes = ScaryMonstersService.costClasses(user, target);
        float cost = MakeDinosaurCosts.stamina(classes, form != Form.CREATURE && ScaryMonstersService.uncommon(target));
        if (!canAfford(user, StandPower.get(user), cost)) {
            user.displayClientMessage(Component.translatable(NOT_ENOUGH_STAMINA), true);
            return false;
        }
        ACTIVE.put(user.getUUID(), new Channel(target, form, size, ChannelRules.ticks(form, size, health), 0,
                user.position(), carried, classes, cost));
        ChannelPayload.send(user, status(user));
        return true;
    }

    /** One tick of the user's channel: it runs on, breaks, or ends in the conversion. */
    public static Progress tick(ServerPlayer user) {
        Channel channel = ACTIVE.get(user.getUUID());
        if (channel == null) return Progress.NONE;
        Broken broken = broken(user, channel);
        if (broken != null) {
            stop(user, broken);
            return Progress.BROKEN;
        }
        Channel next = channel.next();
        if (next.elapsed() < next.total()) {
            ACTIVE.put(user.getUUID(), next);
            return Progress.RUNNING;
        }
        StandPower power = StandPower.get(user);
        if (!canAfford(user, power, channel.cost())) {
            stop(user, Broken.STAMINA);
            return Progress.BROKEN;
        }
        ACTIVE.remove(user.getUUID());
        ChannelPayload.send(user, ChannelPayload.ENDED);
        // another conversion may have filled a class while this one ran
        Component full = MakeDinosaurCosts.capRefusal(user, channel.classes());
        if (full != null) {
            user.displayClientMessage(full, true);
            return Progress.BROKEN;
        }
        Made made = ScaryMonstersService.make(user, channel.target(), channel.classes());
        if (made == Made.CREATURE || made == Made.OBJECT) {
            power.consumeStamina(channel.cost());
        }
        return Progress.DONE;
    }

    private static boolean canAfford(ServerPlayer user, @Nullable StandPower power, float cost) {
        return power != null && (power.isStaminaInfinite() || power.getStamina() >= power.getStaminaCostShare(cost)
                || ResolveModeEffect.getResolveEffectLvl(user) >= 0);
    }

    /** Ends the user's channel for this reason, with its message and the short cooldown; nothing is paid. */
    public static void stop(ServerPlayer user, Broken reason) {
        if (ACTIVE.remove(user.getUUID()) == null) return;
        ChannelPayload.send(user, ChannelPayload.ENDED);
        user.displayClientMessage(Component.translatable(reason.translationKey()), true);
        int ticks = ScaryMonstersConfig.CHANNEL_BREAK_COOLDOWN_TICKS.get();
        StandPower power = StandPower.get(user);
        if (power != null && ticks > 0) power.restoreAbilityCooldown(ABILITY, ticks, ticks);
    }

    /**
     * What the user's screen shows of his channel: its length, and for the action bar the target's class, the cost and
     * the class's count against its cap.
     */
    public static ChannelPayload status(ServerPlayer user) {
        Channel channel = ACTIVE.get(user.getUUID());
        if (channel == null) return ChannelPayload.ENDED;
        CostClass base = CostClass.base(channel.form() == Form.CREATURE ? KindList.LIVING : KindList.OBJECT,
                channel.size());
        return new ChannelPayload(channel.total(), Component.translatable("scary_monsters.make_dinosaur.channel_line",
                Component.translatable(base.translationKey()), Math.round(channel.cost()),
                MakeDinosaurCosts.used(user, base), MakeDinosaurCosts.cap(base, MakeDinosaurCosts.resolve(user))));
    }

    /** Why the user's channel would break now; null when it runs on or there is none. */
    @Nullable
    public static Broken check(ServerPlayer user) {
        Channel channel = ACTIVE.get(user.getUUID());
        return channel == null ? null : broken(user, channel);
    }

    /** A user who leaves takes no channel with him. */
    public static void forget(ServerPlayer user) {
        ACTIVE.remove(user.getUUID());
    }

    @Nullable
    private static Broken broken(ServerPlayer user, Channel channel) {
        MakeTarget target = channel.target();
        if (target instanceof MakeTarget.Creature creature) {
            var living = creature.living();
            if (!living.isAlive() || living.isRemoved()) return Broken.TARGET_GONE;
            if (!ChannelRules.gateMet(channel.size(), living.getHealth(), living.getMaxHealth())) return Broken.RECOVERED;
        }
        else if (target instanceof MakeTarget.Thing thing) {
            if (!thing.entity().isAlive() || thing.entity().isRemoved()) return Broken.TARGET_GONE;
        }
        else if (target instanceof MakeTarget.Placed placed) {
            if (!user.level().getBlockState(placed.pos()).is(placed.state().getBlock())) return Broken.TARGET_GONE;
        }
        else if (!ItemStack.isSameItemSameComponents(user.getOffhandItem(), channel.carried())) {
            return Broken.LEFT_HAND;
        }
        if (ChannelRules.standStill(channel.form(), channel.size())
                && user.position().distanceTo(channel.start()) > ScaryMonstersConfig.CHANNEL_STILL_BLOCKS.get()) {
            return Broken.MOVED;
        }
        if (channel.form() == Form.CARRIED) return null;
        double reach = ScaryMonstersConfig.CHANNEL_REACH.get();
        if (Math.sqrt(box(target).distanceToSqr(user.getEyePosition())) > reach) return Broken.TOO_FAR;
        return MakeTarget.same(ScaryMonstersService.aim(user, reach), target) ? null : Broken.LOST_SIGHT;
    }

    private static AABB box(MakeTarget target) {
        if (target instanceof MakeTarget.Creature creature) return creature.living().getBoundingBox();
        if (target instanceof MakeTarget.Thing thing) return thing.entity().getBoundingBox();
        return new AABB(((MakeTarget.Placed) target).pos());
    }
}
