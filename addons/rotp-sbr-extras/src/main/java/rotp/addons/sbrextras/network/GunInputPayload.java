package rotp.addons.sbrextras.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.guns.GunItem;
import rotp.addons.sbrextras.guns.GunKind;
import rotp.core.api.item.LivingHandUseBlockers;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;

/** Only a trigger request. Normal use and reload already travel over vanilla use-item. */
public record GunInputPayload(InteractionHand hand, boolean alternate) implements CustomPacketPayload {
    public static final Type<GunInputPayload> TYPE = new Type<>(ExtrasAddon.id("gun_fire"));
    public static final StreamCodec<FriendlyByteBuf, GunInputPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeEnum(p.hand);
                buf.writeBoolean(p.alternate);
            }, buf -> new GunInputPayload(buf.readEnum(InteractionHand.class), buf.readBoolean()));

    @Override
    public Type<GunInputPayload> type() {
        return TYPE;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, CODEC, (packet, context) -> packet.apply(context.player()));
    }

    public void apply(Player player) {
        var stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof GunItem gun) || !player.isAlive() || player.isSpectator()
                || player.getCooldowns().isOnCooldown(gun)) {
            return;
        }
        if (player.isUsingItem() && !(player.getUseItem().getItem() instanceof GunItem)) {
            return;
        }
        // Vanilla's right click is refused by events. A trigger of its own packet gets none.
        if (!LivingHandUseBlockers.canUseHand(player, hand)) {
            return;
        }
        // Vanilla asks this before each tick of an item in use. A jammed gun answers no.
        if (EventHooks.onItemUseTick(player, stack, stack.getUseDuration(player)) <= 0) {
            return;
        }
        boolean fan = alternate && gun.kind() == GunKind.REVOLVER;
        if (hand == InteractionHand.OFF_HAND && GunItem.dual(player)) {
            if (StandManualInput.isShiftHeld(player) && !fan) {
                gun.use(player.level(), player, hand);
            } else {
                gun.fire(player, stack, alternate);
            }
        } else if (fan && hand == GunItem.primary(player)) {
            gun.fire(player, stack, true);
        }
    }
}
