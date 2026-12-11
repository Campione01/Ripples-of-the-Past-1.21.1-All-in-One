package rotp.addons.scarymonsters.tool;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.entity.ScaryMonstersStandEntity;
import rotp.addons.scarymonsters.network.ChannelPayload;
import rotp.addons.scarymonsters.skill.MakeDinosaurChannel;
import rotp.core.powersystem.standpower.StandPower;

public final class DinosaurToolChannel {
    public static final String ABILITY = "dinosaurize_tool";
    private static final Map<UUID, Channel> ACTIVE = new HashMap<>();

    public enum Progress { NONE, RUNNING, DONE, BROKEN }

    private record Channel(InteractionHand hand, int slot, ItemStack stack, ScaryMonstersStandEntity stand,
            int totalTicks, int elapsed, float cost) {
        Channel next() {
            return new Channel(hand, slot, stack, stand, totalTicks, elapsed + 1, cost);
        }
    }

    private DinosaurToolChannel() {}

    public static boolean start(ServerPlayer user) {
        InteractionHand hand = DinosaurTools.hand(user);
        ItemStack stack = user.getItemInHand(hand);
        var refused = DinosaurTools.refusal(user, stack);
        if (refused.isPresent()) {
            user.displayClientMessage(DinosaurTools.message(user, refused.get()), true);
            return false;
        }
        var stand = ScaryMonstersService.activeStand(user);
        if (stand == null) return false;
        int ticks = ScaryMonstersConfig.TOOL_CHANNEL_TICKS.get();
        float cost = ScaryMonstersConfig.TOOL_STAMINA.get().floatValue();
        if (ticks == 0) {
            finish(user, stack, cost);
            return false;
        }
        ACTIVE.put(user.getUUID(), new Channel(hand, user.getInventory().selected, stack, stand, ticks, 0, cost));
        ChannelPayload.send(user, new ChannelPayload(ticks, line(user, stack, cost)));
        return true;
    }

    public static Progress tick(ServerPlayer user) {
        Channel channel = ACTIVE.get(user.getUUID());
        if (channel == null) return Progress.NONE;
        if (ScaryMonstersService.activeStand(user) != channel.stand()) {
            stop(user, MakeDinosaurChannel.Broken.STAND);
            return Progress.BROKEN;
        }
        if (user.getInventory().selected != channel.slot() || user.getItemInHand(channel.hand()) != channel.stack()) {
            stop(user, MakeDinosaurChannel.Broken.LEFT_HAND);
            return Progress.BROKEN;
        }
        Channel next = channel.next();
        if (next.elapsed() < next.totalTicks()) {
            ACTIVE.put(user.getUUID(), next);
            return Progress.RUNNING;
        }
        ACTIVE.remove(user.getUUID());
        ChannelPayload.send(user, ChannelPayload.ENDED);
        return finish(user, channel.stack(), channel.cost());
    }

    private static Progress finish(ServerPlayer user, ItemStack stack, float cost) {
        StandPower power = StandPower.get(user);
        if (power == null) return Progress.BROKEN;
        var refused = DinosaurTools.apply(user, stack);
        if (refused.isPresent()) {
            user.displayClientMessage(DinosaurTools.message(user, refused.get()), true);
            return Progress.BROKEN;
        }
        power.consumeStamina(cost);
        return Progress.DONE;
    }

    public static void stop(ServerPlayer user, MakeDinosaurChannel.Broken reason) {
        if (ACTIVE.remove(user.getUUID()) == null) return;
        ChannelPayload.send(user, ChannelPayload.ENDED);
        user.displayClientMessage(Component.translatable(reason.translationKey()), true);
        int cooldown = ScaryMonstersConfig.CHANNEL_BREAK_COOLDOWN_TICKS.get();
        StandPower power = StandPower.get(user);
        if (power != null && cooldown > 0) power.restoreAbilityCooldown(ABILITY, cooldown, cooldown);
    }

    public static void forget(ServerPlayer user) {
        ACTIVE.remove(user.getUUID());
    }

    private static Component line(ServerPlayer user, ItemStack stack, float cost) {
        String displayedCost = cost == (int) cost ? Integer.toString((int) cost) : Float.toString(cost);
        return Component.translatable("scary_monsters.dinosaurize_tool.channel", stack.getHoverName(), displayedCost,
                DinosaurTools.used(user), DinosaurTools.cap(DinosaurTools.resolve(user), DinosaurTools.serverTuning()));
    }
}
