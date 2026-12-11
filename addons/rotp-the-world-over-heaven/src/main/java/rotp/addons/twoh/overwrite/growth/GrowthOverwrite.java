package rotp.addons.twoh.overwrite.growth;

import java.util.ArrayList;

import javax.annotation.Nullable;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.frog.Tadpole;
import net.minecraft.world.entity.animal.horse.AbstractChestedHorse;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zoglin;
import net.minecraft.world.inventory.HorseInventoryMenu;
import net.minecraft.world.item.ItemStack;
import rotp.core.api.entity.BossLikeEntities;

public final class GrowthOverwrite {
    private static final String ADULT = "adult";
    private static final String BABY = "baby";
    private static final int CHEST_SLOT = AbstractHorse.INVENTORY_SLOT_OFFSET - 1;
    private static final String ZOGLIN_ADULT_ATTACK = "rotp_twoh:zoglin_adult_attack";

    // Mob itself has an empty setter. An inherited override also counts.
    private static final ClassValue<Boolean> HAS_BABY_SETTER = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("setBaby", boolean.class).getDeclaringClass() != Mob.class;
            } catch (NoSuchMethodException ignored) {
                return false;
            }
        }
    };

    private GrowthOverwrite() {}

    public static boolean canApply(LivingEntity target, String option) {
        if (!(target instanceof Mob mob) || !mob.isAlive() || BossLikeEntities.is(mob)
                || !(ADULT.equals(option) || BABY.equals(option))) {
            return false;
        }
        if (mob.getType() == EntityType.FROG && mob instanceof Frog) return BABY.equals(option);
        if (mob.getType() == EntityType.TADPOLE && mob instanceof Tadpole) return ADULT.equals(option);
        return (mob instanceof AgeableMob || HAS_BABY_SETTER.get(mob.getClass()))
                && mob.isBaby() != BABY.equals(option);
    }

    @Nullable
    public static LivingEntity apply(ServerPlayer author, LivingEntity target, String option) {
        if (!(target.level() instanceof ServerLevel level) || level.getServer() != author.getServer()
                || !canApply(target, option)) {
            return null;
        }
        if (target.getType() == EntityType.FROG && target instanceof Frog frog) {
            return FrogGrowthConversion.revert(level, frog);
        }
        if (target.getType() == EntityType.TADPOLE && target instanceof Tadpole tadpole) {
            return FrogGrowthConversion.mature(level, tadpole);
        }

        Mob mob = (Mob) target;
        boolean baby = BABY.equals(option);
        int previousAge = mob instanceof AgeableMob ageable ? ageable.getAge() : 0;
        var zoglinAttack = mob.getType() == EntityType.ZOGLIN && mob instanceof Zoglin
                ? mob.getAttribute(Attributes.ATTACK_DAMAGE) : null;
        double previousAttack = zoglinAttack == null ? 0 : zoglinAttack.getBaseValue();
        mob.setBaby(baby);
        if (mob.isBaby() != baby) {
            if (mob instanceof AgeableMob ageable && ageable.getAge() != previousAge) {
                ageable.setAge(previousAge);
            }
            return null;
        }
        if (baby && mob instanceof AbstractHorse horse && !releaseHorseGear(level, horse)) {
            horse.setAge(previousAge);
            return null;
        }
        if (zoglinAttack != null) {
            // The native setter lowers baby attack damage and leaves it lowered when maturing.
            var data = mob.getPersistentData();
            if (baby) {
                data.putDouble(ZOGLIN_ADULT_ATTACK, previousAttack);
            } else {
                if (zoglinAttack.getBaseValue() == 0.5) {
                    zoglinAttack.setBaseValue(data.contains(ZOGLIN_ADULT_ATTACK, Tag.TAG_DOUBLE)
                            ? data.getDouble(ZOGLIN_ADULT_ATTACK)
                            : DefaultAttributes.getSupplier(EntityType.ZOGLIN).getBaseValue(Attributes.ATTACK_DAMAGE));
                }
                data.remove(ZOGLIN_ADULT_ATTACK);
            }
        }
        return mob;
    }

    private static boolean releaseHorseGear(ServerLevel level, AbstractHorse horse) {
        var inventory = horse.getInventory();
        var gear = new ArrayList<ItemStack>();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty()) gear.add(stack);
        }
        var bodyArmor = horse.getBodyArmorItem();
        if (!bodyArmor.isEmpty()) gear.add(bodyArmor);
        var chest = horse instanceof AbstractChestedHorse ? horse.getSlot(CHEST_SLOT) : null;
        if (chest != null && !chest.get().isEmpty()) gear.add(chest.get());

        // Stage drops before clearing the source inventory. NeoForge may veto an item spawn.
        var placed = new ArrayList<ItemEntity>(gear.size());
        for (ItemStack stack : gear) {
            var drop = new ItemEntity(level, horse.getX(), horse.getY(), horse.getZ(), stack.copy());
            drop.setDefaultPickUpDelay();
            if (!level.addFreshEntity(drop)) {
                placed.forEach(ItemEntity::discard);
                return false;
            }
            placed.add(drop);
        }
        for (ServerPlayer player : level.players()) {
            if (player.containerMenu instanceof HorseInventoryMenu menu && menu.getSlot(0).container == inventory) {
                player.closeContainer();
            }
        }
        horse.ejectPassengers();
        inventory.clearContent();
        horse.setBodyArmorItem(ItemStack.EMPTY);
        if (chest != null) chest.set(ItemStack.EMPTY);
        return true;
    }
}
