package rotp.addons.shadowtheworld.item;

import java.util.List;

import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

abstract class AbstractDioNoteItem extends Item {
    private final boolean complete;

    AbstractDioNoteItem(
            Properties properties, boolean complete) {
        super(properties);
        this.complete = complete;
    }

    @Override
    public void inventoryTick(
            ItemStack stack,
            Level level,
            Entity entity,
            int itemSlot,
            boolean isSelected) {
        super.inventoryTick(
                stack, level, entity, itemSlot, isSelected);
        if (!(entity instanceof Player player)) {
            return;
        }
        if (!level.isClientSide()) {
            // 1.16's hidden effects at their levels, the carrier's by nature now; the complete note's sight follows the
            // player's one switch for night vision
            lend(player, NativeGift.HASTE, complete ? 2 : 1);
            lend(player, NativeGift.SPEED, complete ? 3 : 2);
            lend(player, NativeGift.STRENGTH, complete ? 2 : 1);
            lend(player, NativeGift.RESISTANCE, complete ? 3 : 1);
            if (complete) {
                lend(player, NativeGift.NIGHT_VISION, 1);
                lend(player, NativeGift.HEALING, 1);
                lend(player, NativeGift.FIRE_PROOF, 1);
            }
            return;
        }
        if ((player.getMainHandItem() == stack
                || player.getOffhandItem() == stack)
                && player.getRandom().nextInt(4) == 0) {
            Vec3 center = player.position().add(
                    0.0D, player.getBbHeight() * 0.5D, 0.0D);
            for (int i = 0; i < 5; i++) {
                Vec3 start = center.add(
                        randomSigned(player, 5.0D),
                        randomSigned(player, 5.0D),
                        randomSigned(player, 5.0D));
                Vec3 velocity =
                        center.subtract(start).scale(0.8D);
                level.addParticle(
                        ParticleTypes.PORTAL,
                        start.x,
                        start.y,
                        start.z,
                        velocity.x,
                        velocity.y,
                        velocity.z);
            }
        }
    }

    private static double randomSigned(
            Player player, double radius) {
        return (player.getRandom().nextDouble() * 2.0D - 1.0D)
                * radius;
    }

    // the two seconds the effects had left once the note was out of the bag
    private void lend(Player player, NativeGift gift, int level) {
        NativeGifts.lend(player, BuiltInRegistries.ITEM.getKey(this), gift, level, 40);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            Item.TooltipContext context,
            List<Component> tooltip,
            TooltipFlag flag) {
        tooltip.add(Component.translatable(
                        complete
                                ? "item.rotp_shadowtheworld"
                                        + ".dio_note.desc"
                                : "item.rotp_shadowtheworld"
                                        + ".dio_note_page.desc")
                .withStyle(ChatFormatting.GRAY));
    }
}
