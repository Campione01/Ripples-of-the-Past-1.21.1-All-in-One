package rotp.addons.sbrextras.guns;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.core.customobjects.entity_projectile.TommyGunBulletEntity;

/** Stand modules own all ability decisions. The same core projectile reaches join and impact listeners. */
public final class GunAbilityHooks {
    public static final String SOURCE = ExtrasAddon.MOD_ID + ":gun";

    private GunAbilityHooks() {}

    public static class Fired extends Event {
        public final Player shooter;
        public final InteractionHand hand;
        public final ItemStack stack;
        public final TommyGunBulletEntity projectile;

        private Fired(Player shooter, InteractionHand hand, ItemStack stack, TommyGunBulletEntity projectile) {
            this.shooter = shooter;
            this.hand = hand;
            this.stack = stack;
            this.projectile = projectile;
        }
    }

    static void launch(Player player, InteractionHand hand, ItemStack stack, TommyGunBulletEntity projectile) {
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        projectile.getPersistentData().putString(SOURCE, id.toString());
        if (player.level().addFreshEntity(projectile)) {
            NeoForge.EVENT_BUS.post(new Fired(player, hand, stack, projectile));
        }
    }
}
