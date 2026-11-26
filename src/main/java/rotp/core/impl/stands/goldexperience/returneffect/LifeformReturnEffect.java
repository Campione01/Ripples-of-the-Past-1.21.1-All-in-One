package rotp.core.impl.stands.goldexperience.returneffect;

import java.util.Locale;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.JojoModConfig;
import rotp.core.core.JojoMod;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.DispensibleContainerItem;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.FireworkRocketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.item.SpawnEggItem;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.fluids.FluidUtil;

public final class LifeformReturnEffect {
    public enum CastProgress { RUNNING, USED, FAILED }

    public interface Cast {
        CastProgress tick();
        void cancel();
        boolean consumed();
    }

    public record Result(ItemStack leftover, @Nullable Cast cast) {}

    enum Category {
        FLUIDS, EXPLOSIVES, IGNITERS, POTIONS, FIREWORKS, SPAWN_EGGS, PROJECTILES, SPELLS;

        final String path = name().toLowerCase(Locale.ROOT);
        final TagKey<Item> tag = TagKey.create(Registries.ITEM, JojoMod.resLoc("lifeform_return/" + path));
    }

    private LifeformReturnEffect() {}

    public static Result use(Mob lifeform, UUID creatorId, @Nullable Entity target, boolean touched, ItemStack source) {
        if (!(lifeform.level() instanceof ServerLevel level) || source.isEmpty()) {
            return new Result(source, null);
        }
        ServerPlayer creator = level.getPlayerByUUID(creatorId) instanceof ServerPlayer player && player.isAlive() ? player : null;
        ReturnContext context = new ReturnContext(level, lifeform, creator, target, touched);
        ItemStack stack = source.copyWithCount(1);
        Category category = category(stack);
        var config = JojoModConfig.getCommonConfigInstance(false).lifeformReturn;
        if (category == null || !config.enabled(category)) {
            return new Result(source, null);
        }
        if (category == Category.SPELLS) {
            return new Result(source, target != null ? SpellReturn.begin(context, stack) : null);
        }
        ItemStack leftover = switch (category) {
            case FLUIDS -> FluidReturn.pour(context, stack);
            case EXPLOSIVES -> ExplosiveReturn.detonate(context, stack);
            case IGNITERS -> IgniterReturn.light(context, stack);
            case POTIONS -> PotionReturn.apply(context, stack);
            case FIREWORKS -> FireworkReturn.launch(context, stack);
            case SPAWN_EGGS -> SpawnEggReturn.hatch(context, stack);
            case PROJECTILES -> ProjectileReturn.launch(context, stack);
            case SPELLS -> throw new IllegalStateException("Spell handled before item effects");
        };
        return new Result(leftover != null ? leftover : source, null);
    }

    @Nullable
    private static Category category(ItemStack stack) {
        Item item = stack.getItem();
        if (item instanceof DispensibleContainerItem) {
            return Category.FLUIDS;
        }
        if (ExplosiveReturn.matches(stack)) {
            return Category.EXPLOSIVES;
        }
        if (item instanceof FireChargeItem || stack.canPerformAction(ItemAbilities.FIRESTARTER_LIGHT)) {
            return Category.IGNITERS;
        }
        if (item instanceof PotionItem) {
            return Category.POTIONS;
        }
        if (item instanceof FireworkRocketItem) {
            return Category.FIREWORKS;
        }
        if (item instanceof SpawnEggItem) {
            return Category.SPAWN_EGGS;
        }
        if (item instanceof ProjectileItem || stack.is(Items.ENDER_PEARL)) {
            return Category.PROJECTILES;
        }
        if (SpellReturn.matches(stack)) {
            return Category.SPELLS;
        }
        if (FluidUtil.getFluidContained(stack).isPresent()) {
            return Category.FLUIDS;
        }
        for (Category category : Category.values()) {
            if (stack.is(category.tag)) {
                return category;
            }
        }
        return null;
    }
}
