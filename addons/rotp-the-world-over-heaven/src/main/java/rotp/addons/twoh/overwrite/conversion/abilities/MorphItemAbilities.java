package rotp.addons.twoh.overwrite.conversion.abilities;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.neoforged.neoforge.common.EffectCures;
import net.neoforged.neoforge.event.EventHooks;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.worldrules.TwohWorldRuleHooks;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Denial;

final class MorphItemAbilities {
    private MorphItemAbilities() {}

    static boolean clearEffects(MorphAbilityContext context) {
        return context.player().removeEffectsCuredBy(EffectCures.MILK);
    }

    static boolean layItem(MorphAbilityContext context, MorphAbilitySpec spec) {
        var id = ResourceLocation.tryParse(spec.text("item", "minecraft:egg"));
        int count = spec.integer("count", 1);
        if (id == null || count < 1) {
            return false;
        }
        var item = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        if (item == null) {
            return false;
        }
        var stack = new ItemStack(item, count);
        if (stack.isEmpty() || StandProof.protects(stack) || count > stack.getMaxStackSize()
                || context.player().spawnAtLocation(stack) == null) {
            return false;
        }
        context.level().playSound(null, context.player(), SoundEvents.CHICKEN_EGG, SoundSource.PLAYERS, 1, 1);
        return true;
    }

    static boolean saturate(MorphAbilityContext context, MorphAbilitySpec spec) {
        int food = spec.integer("food", 6);
        float saturation = (float) spec.number("saturation", 0.6);
        if (food <= 0 || saturation < 0 || !Float.isFinite(saturation)) {
            return false;
        }
        var foodData = context.player().getFoodData();
        int previousFood = foodData.getFoodLevel();
        float previousSaturation = foodData.getSaturationLevel();
        foodData.eat(food, saturation);
        return foodData.getFoodLevel() > previousFood || foodData.getSaturationLevel() > previousSaturation;
    }

    static boolean graze(MorphAbilityContext context, MorphAbilitySpec spec) {
        var player = context.player();
        var level = context.level();
        var ground = player.blockPosition().below();
        float heal = (float) spec.number("heal", 2);
        if (!player.onGround() || !level.hasChunkAt(ground) || !Float.isFinite(heal) || heal <= 0) {
            return false;
        }
        var grass = level.getBlockState(ground);
        if (!grass.is(Blocks.GRASS_BLOCK)) {
            return false;
        }
        player.heal(heal);
        if (EventHooks.canEntityGrief(level, player)
                && !TwohWorldRuleHooks.deniesMobBlockChange(player, ground, Denial.BLOCK_BREAK)) {
            level.levelEvent(2001, ground, Block.getId(grass));
            level.setBlock(ground, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        return true;
    }

    static boolean dig(MorphAbilityContext context, MorphAbilitySpec spec) {
        var player = context.player();
        var level = context.level();
        var ground = player.blockPosition().below();
        if (!player.onGround() || player.isInWater() || player.isPassenger() || !level.hasChunkAt(ground)
                || !level.getBlockState(ground).is(BlockTags.SNIFFER_DIGGABLE_BLOCK)) {
            return false;
        }
        var id = ResourceLocation.tryParse(spec.text("loot", BuiltInLootTables.SNIFFER_DIGGING.location().toString()));
        if (id == null) {
            return false;
        }
        var loot = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, id));
        if (loot.getParamSet() != LootContextParamSets.GIFT) {
            return false;
        }
        var origin = player.position();
        var params = new LootParams.Builder(level)
                .withParameter(LootContextParams.ORIGIN, origin)
                .withParameter(LootContextParams.THIS_ENTITY, player)
                .create(LootContextParamSets.GIFT);
        boolean spawned = false;
        for (ItemStack stack : loot.getRandomItems(params)) {
            if (stack.isEmpty() || StandProof.protects(stack)) {
                continue;
            }
            var drop = new ItemEntity(level, origin.x, origin.y, origin.z, stack);
            drop.setDefaultPickUpDelay();
            spawned |= level.addFreshEntity(drop);
        }
        if (spawned) {
            level.playSound(null, player, SoundEvents.SNIFFER_DROP_SEED, SoundSource.PLAYERS, 1, 1);
        }
        return spawned;
    }
}
