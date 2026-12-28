package rotp.addons.sexpistols.content.accessory;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import rotp.addons.sexpistols.registry.SexPistolsArmorMaterials;
import rotp.addons.sexpistols.registry.SexPistolsDataComponents;
import rotp.addons.sexpistols.registry.SexPistolsItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.neoforged.fml.loading.FMLEnvironment;

public final class MistaHatItem extends ArmorItem {
    public static final int MAX_STORED_AMMO = 256;
    private static final int AMMO_BAR_COLOR = 0x7088FF;
    private static final int SUIT_COLOR = 0xE75D2F;

    public MistaHatItem(Properties properties) {
        super(
                SexPistolsArmorMaterials.MISTA_HAT,
                ArmorItem.Type.HELMET,
                properties);
    }

    public static boolean isMistaHat(ItemStack stack) {
        return stack != null
                && stack.is(SexPistolsItems.MISTA_SUIT_HAT.get());
    }

    // Next Album 0.1.13 MistaSuitArmorItem.isSpeedloaderReady: the hat or the
    // rotp-next-album Mista shoes worn.
    public static final ResourceLocation MISTA_SUIT_BOOTS_ID =
            ResourceLocation.fromNamespaceAndPath(
                    "rotp_nextalbum", "mista_suit_boots");

    public static boolean isSpeedloaderReady(LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        if (isMistaHat(entity.getItemBySlot(EquipmentSlot.HEAD))) {
            return true;
        }
        ItemStack feet = entity.getItemBySlot(EquipmentSlot.FEET);
        return !feet.isEmpty()
                && MISTA_SUIT_BOOTS_ID.equals(
                        BuiltInRegistries.ITEM.getKey(feet.getItem()));
    }

    public static boolean isMistaShoes(ItemStack stack) {
        return stack != null
                && !stack.isEmpty()
                && MISTA_SUIT_BOOTS_ID.equals(
                        BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    // 0.1.13 MistaSuitArmorItem.isAmmoContainer: the hat and the shoes both
    // store rounds; the shoes keep them in this mod's MISTA_HAT_AMMO component.
    public static boolean isAmmoContainer(ItemStack stack) {
        return isMistaHat(stack) || isMistaShoes(stack);
    }

    // This hat and rotp-next-album's cloth, pants and shoes, told by id (no class link).
    private static int suitPieces(@Nullable LivingEntity wearer) {
        if (wearer == null) {
            return 0;
        }
        int pieces = 0;
        for (ItemStack worn : wearer.getArmorSlots()) {
            ResourceLocation id =
                    BuiltInRegistries.ITEM.getKey(worn.getItem());
            if (isMistaHat(worn)
                    || id.getNamespace().equals(
                                    MISTA_SUIT_BOOTS_ID.getNamespace())
                            && id.getPath().startsWith("mista_suit_")) {
                pieces++;
            }
        }
        return pieces;
    }

    public static boolean isAmmoItem(ItemStack stack) {
        return stack != null
                && stack.is(SexPistolsItems.REVOLVER_AMMO.get());
    }

    public static int storedAmmo(ItemStack stack) {
        if (!isAmmoContainer(stack)) {
            return 0;
        }
        return Mth.clamp(
                stack.getOrDefault(
                        SexPistolsDataComponents.MISTA_HAT_AMMO.get(),
                        0),
                0,
                MAX_STORED_AMMO);
    }

    /** 0.1.13's row with the rounds in the hat or the shoes, of 256. */
    public static Component ammoCount(ItemStack stack) {
        return Component.translatable(
                        "item.rotp_sex_pistols.mista_suit_hat.ammo",
                        storedAmmo(stack),
                        MAX_STORED_AMMO)
                .withStyle(ChatFormatting.BLUE);
    }

    public static int remainingCapacity(ItemStack stack) {
        return Math.max(0, MAX_STORED_AMMO - storedAmmo(stack));
    }

    public static int insertAmmo(
            ItemStack hatStack, ItemStack ammoStack) {
        if (!isAmmoContainer(hatStack) || !isAmmoItem(ammoStack)) {
            return 0;
        }
        int moved = Math.min(
                ammoStack.getCount(),
                remainingCapacity(hatStack));
        if (moved <= 0) {
            return 0;
        }
        setStoredAmmo(hatStack, storedAmmo(hatStack) + moved);
        ammoStack.shrink(moved);
        return moved;
    }

    public static boolean consumeOneAmmo(ItemStack hatStack) {
        int stored = storedAmmo(hatStack);
        if (stored <= 0) {
            return false;
        }
        setStoredAmmo(hatStack, stored - 1);
        return true;
    }

    public static ItemStack removeAmmoStack(ItemStack hatStack) {
        int stored = storedAmmo(hatStack);
        if (stored <= 0) {
            return ItemStack.EMPTY;
        }
        int removed = Math.min(
                stored,
                SexPistolsItems.REVOLVER_AMMO.get()
                        .getDefaultMaxStackSize());
        setStoredAmmo(hatStack, stored - removed);
        return new ItemStack(
                SexPistolsItems.REVOLVER_AMMO.get(),
                removed);
    }

    public static List<ItemStack> storedAmmoStacks(
            ItemStack hatStack) {
        int stored = storedAmmo(hatStack);
        if (stored <= 0) {
            return List.of();
        }
        List<ItemStack> stacks = new ArrayList<>(4);
        int maxStack = SexPistolsItems.REVOLVER_AMMO.get()
                .getDefaultMaxStackSize();
        while (stored > 0) {
            int count = Math.min(stored, maxStack);
            stacks.add(new ItemStack(
                    SexPistolsItems.REVOLVER_AMMO.get(),
                    count));
            stored -= count;
        }
        return List.copyOf(stacks);
    }

    public static void dropStoredAmmo(
            ItemStack hatStack,
            Level level,
            double x,
            double y,
            double z) {
        if (level.isClientSide()) {
            return;
        }
        List<ItemStack> stored = storedAmmoStacks(hatStack);
        setStoredAmmo(hatStack, 0);
        for (ItemStack ammo : stored) {
            level.addFreshEntity(new ItemEntity(
                    level, x, y, z, ammo));
        }
    }

    private static void setStoredAmmo(
            ItemStack hatStack, int stored) {
        if (isAmmoContainer(hatStack)) {
            hatStack.set(
                    SexPistolsDataComponents.MISTA_HAT_AMMO.get(),
                    Mth.clamp(stored, 0, MAX_STORED_AMMO));
        }
    }

    @Override
    public <T extends LivingEntity> int damageItem(
            ItemStack stack,
            int amount,
            @Nullable T entity,
            Consumer<Item> onBroken) {
        if (entity != null
                && amount > 0
                && stack.isDamageableItem()
                && stack.getDamageValue() + amount
                        >= stack.getMaxDamage()) {
            dropStoredAmmo(
                    stack,
                    entity.level(),
                    entity.getX(),
                    entity.getY() + 0.5D,
                    entity.getZ());
        }
        return amount;
    }

    @Override
    public void onDestroyed(
            ItemEntity itemEntity,
            DamageSource damageSource) {
        ItemStack stack = itemEntity.getItem();
        dropStoredAmmo(
                stack,
                itemEntity.level(),
                itemEntity.getX(),
                itemEntity.getY(),
                itemEntity.getZ());
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return storedAmmo(stack) > 0;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round(
                13.0F * storedAmmo(stack) / MAX_STORED_AMMO);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return AMMO_BAR_COLOR;
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            Item.TooltipContext context,
            List<Component> tooltip,
            TooltipFlag flag) {
        LivingEntity viewer = FMLEnvironment.dist.isClient()
                ? ClientViewer.player()
                : null;
        tooltip.add(Component.translatable(
                "item.rotp_sex_pistols.suit.effect.line",
                Component.translatable(
                                "item.rotp_sex_pistols.suit.effect.narrow_escape")
                        .withColor(SUIT_COLOR),
                Component.literal(String.valueOf(suitPieces(viewer)))
                        .withColor(SUIT_COLOR),
                Component.literal("4").withColor(SUIT_COLOR),
                Component.translatable(
                        "item.rotp_sex_pistols.suit.effect.narrow_escape.desc")));
        tooltip.add(Component.translatable(
                "item.rotp_sex_pistols.suit.effect.line.simple",
                Component.translatable(
                                "item.rotp_sex_pistols.suit.effect.bullet_storage")
                        .withColor(SUIT_COLOR),
                Component.translatable(
                        "item.rotp_sex_pistols.suit.effect.bullet_storage.desc")));
        tooltip.add(Component.translatable(
                "item.rotp_sex_pistols.suit.effect.line.simple",
                Component.translatable(
                                "item.rotp_sex_pistols.suit.effect.speedloader")
                        .withColor(SUIT_COLOR),
                Component.translatable(
                        "item.rotp_sex_pistols.suit.effect.speedloader.desc")));
        tooltip.add(ammoCount(stack));
        tooltip.add(Component.translatable(
                        "item.rotp_sex_pistols.mista_suit_hat.reference_quote")
                .withStyle(
                        ChatFormatting.GRAY,
                        ChatFormatting.ITALIC));
    }

    private static final class ClientViewer {
        private static LivingEntity player() {
            return net.minecraft.client.Minecraft.getInstance().player;
        }
    }
}
