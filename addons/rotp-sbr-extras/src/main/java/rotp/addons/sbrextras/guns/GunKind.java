package rotp.addons.sbrextras.guns;

import java.util.List;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import static rotp.addons.sbrextras.guns.GunEnchantments.*;

public enum GunKind {
    REVOLVER(6, new Shot(6, 0, 12, 2.5F, 1), new Timing(.8F, .24F, .9F), GunSounds.REVOLVER,
            new Cost(Items.IRON_NUGGET, 6), new Cost(Items.GUNPOWDER, 1)),
    SHOTGUN(2, new Shot(1.5F, 5, 15, 6, 8), new Timing(.5F, .5F, .5F), GunSounds.SHOTGUN,
            new Cost(Items.IRON_NUGGET, 12), new Cost(Items.GUNPOWDER, 2), new Cost(Items.PAPER, 2)),
    WINCHESTER(10, new Shot(8, 0, 17, 3, 1), new Timing(.45F, .33F, .57F), GunSounds.WINCHESTER,
            new Cost(Items.IRON_NUGGET, 9), new Cost(Items.GUNPOWDER, 3));

    record Shot(float damage, float spread, int interval, float recoil, int count) {}
    record Cost(Item item, int full) {}
    record Timing(float intro, float round, float outro) {
        int ticks(int rounds) {
            return Math.round((intro + rounds * round + outro) * 20);
        }
    }

    static final Shot RAPID = new Shot(4, 4, 3, 3.5F, 1);
    static final Shot ASSISTED = new Shot(6, 0, 6, 1.5F, 1);
    final int capacity;
    final Shot normal;
    final Timing timing;
    final GunSounds.Set sounds;
    final List<Cost> cost;

    GunKind(int capacity, Shot normal, Timing timing, GunSounds.Set sounds, Cost... cost) {
        this.capacity = capacity;
        this.normal = normal;
        this.timing = timing;
        this.sounds = sounds;
        this.cost = List.of(cost);
    }

    Shot mode(ItemStack stack, Level level, boolean alternate) {
        if (this == REVOLVER && alternate) {
            return has(stack, level, DEADEYE) ? ASSISTED : RAPID;
        }
        return normal;
    }
}
