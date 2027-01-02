package rotp.addons.heyya;

import java.util.Collection;
import java.util.function.Consumer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import rotp.core.api.stand.HitAnswerExemptions;

/** Pocoloco's streak. A prepared escape precedes mitigation and the miracle only sees the final hit. */
@EventBusSubscriber(modid = HeyYaMod.MOD_ID)
public final class HeyYaFortune {
    @SubscribeEvent
    public static void incoming(LivingIncomingDamageEvent event) {
        LivingEntity user = event.getEntity();
        if (user.level().isClientSide() || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || HitAnswerExemptions.isExempt(user, event.getSource())) return;
        HeyYaState state = HeyYaState.view(user);
        long now = user.level().getGameTime();
        if (now < state.protectedUntil()) {
            event.setCanceled(true);
        }
        else if (now < state.breakUntil() && event.getAmount() > 0 && !FortuneWrites.misfortune(user)) {
            event.setCanceled(true);
            WindowWrites.escape(user, now);
            HeyYaAbility.sparks(user, user.getY(.35));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void miracle(LivingDamageEvent.Pre event) {
        LivingEntity user = event.getEntity();
        if (!(user.level() instanceof ServerLevel level)
                || event.getNewDamage() < user.getHealth() + user.getAbsorptionAmount()
                || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        String rescue = MobLuckWrite.rescue(user);
        if (rescue.equals("save")) {
            if (user.getHealth() < 1) user.setHealth(1);
            event.setNewDamage(user.getHealth() - 1);
            return;
        }
        if (rescue.equals("strip_save") || FortuneWrites.suppressed(user) || !HeyYaState.summoned(user)
                || HitAnswerExemptions.isExempt(user, event.getSource())) return;
        long now = level.getGameTime();
        if (user.getData(HeyYaMod.SAVE_READY) > now) return;
        float savedHealth = user.getMaxHealth() * HeyYaConfig.HEALTH_PERCENT.get() / 100.0F;
        if (user.getHealth() < savedHealth) user.setHealth(savedHealth);
        event.setNewDamage(Math.max(0, user.getHealth() - savedHealth));
        user.setData(HeyYaMod.SAVE_READY, now + HeyYaConfig.COOLDOWN_TICKS.get());
        HeyYaState.view(user).trigger(user, now, HeyYaConfig.INVULNERABILITY_TICKS.get());
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, user.getX(), user.getY(.5), user.getZ(),
                30, .3, .4, .3, .35);
        HeyYaAbility.sparks(user, user.getY(.5));
        HeyYaAbility.message(user, "save");
    }

    @SubscribeEvent
    public static void mobXp(LivingExperienceDropEvent event) {
        Player player = event.getAttackingPlayer();
        // A player's own death keeps its experience as it was, like its items.
        if (player != null && !(event.getEntity() instanceof Player)) {
            event.setDroppedExperience(boostXp(player, event.getDroppedExperience(),
                    chance(player, event.getEntity().position(), false)));
        }
    }

    @SubscribeEvent
    public static void ore(BlockDropsEvent event) {
        if (event.getBreaker() instanceof Player player && event.getState().is(Tags.Blocks.ORES)) {
            Vec3 pos = event.getPos().getCenter();
            boostDrops(player, event.getDrops(), true, chance(player, pos, true));
            event.setDroppedExperience(boostXp(player, event.getDroppedExperience(), chance(player, pos, false)));
        }
    }

    static float chance(Player player, Vec3 pos, boolean ore) {
        if (!(player.level() instanceof ServerLevel level) || FortuneWrites.suppressed(player)) return 0;
        int field = FortuneField.bonus(level, pos);
        if (field < 0) return 0;
        float base = field > 0 || HeyYaState.summoned(player) ? (ore ? .7F : .6F) : 0;
        return Math.min(1, base + FortuneWrites.chance(player) / 100F);
    }

    public static int rolls(LootTable table, LootContext context) {
        return table.getParamSet() == LootContextParamSets.ENTITY
                && context.getParamOrNull(LootContextParams.THIS_ENTITY) instanceof Mob mob
                && MobLuckWrite.extraRolls(mob) ? 3 : 1;
    }

    public static Consumer<ItemStack> fieldRewards(LootTable table, LootContext ctx, Consumer<ItemStack> output) {
        if (table.getParamSet() == LootContextParamSets.ENTITY) return deathRewards(ctx, output);
        boolean fishing = table.getParamSet() == LootContextParamSets.FISHING;
        if (!fishing && table.getParamSet() != LootContextParamSets.CHEST) return output;
        var owner = ctx.getParamOrNull(fishing ? LootContextParams.ATTACKING_ENTITY : LootContextParams.THIS_ENTITY);
        Vec3 at = ctx.getParamOrNull(LootContextParams.ORIGIN);
        if (at == null || !(owner instanceof Player player) || FortuneField.bonus(ctx.getLevel(), at) != 1
                || FortuneWrites.suppressed(player)) return output;
        float chance = chance(player, at, false);
        return stack -> {
            if (!stack.isEmpty() && stack.getCount() < stack.getMaxStackSize() && ctx.getRandom().nextFloat() < chance) {
                stack.grow(Math.min(stack.getMaxStackSize() - stack.getCount(), 1 + ctx.getRandom().nextInt(2)));
            }
            output.accept(stack);
        };
    }

    // Only the death table's own loot grows. Equipment and picked-up items join the drops afterwards as they were.
    private static Consumer<ItemStack> deathRewards(LootContext ctx, Consumer<ItemStack> output) {
        if (!(ctx.getParamOrNull(LootContextParams.THIS_ENTITY) instanceof LivingEntity dead) || dead instanceof Player
                || MobLuckWrite.noBonus(dead)
                || !(ctx.getParamOrNull(LootContextParams.ATTACKING_ENTITY) instanceof Player player)) return output;
        float chance = chance(player, dead.position(), false);
        if (chance <= 0) return output;
        return stack -> {
            if (grow(stack, player.getRandom(), chance) && HeyYaState.view(player).active()) {
                HeyYaState.view(player).trigger(player, player.level().getGameTime(), 0);
            }
            output.accept(stack);
        };
    }

    private static void boostDrops(Player player, Collection<ItemEntity> drops, boolean ore, float chance) {
        if (chance <= 0) return;
        RandomSource random = player.getRandom();
        boolean changed = false;
        for (ItemEntity drop : drops) {
            var stack = drop.getItem();
            if (ore && stack.getItem() instanceof BlockItem) continue;
            changed |= grow(stack, random, chance);
        }
        if (changed && HeyYaState.view(player).active()) HeyYaState.view(player).trigger(player, player.level().getGameTime(), 0);
    }

    private static boolean grow(ItemStack stack, RandomSource random, float chance) {
        if (stack.isEmpty() || random.nextFloat() >= chance) return false;
        int room = stack.getMaxStackSize() - stack.getCount();
        if (room <= 0) return false;
        stack.grow(Math.min(room, 1 + random.nextInt(2)));
        return true;
    }

    private static int boostXp(Player player, int xp, float chance) {
        RandomSource random = player.getRandom();
        if (xp <= 0 || chance <= 0 || random.nextFloat() >= chance) return xp;
        int boosted = xp * (2 + random.nextInt(2));
        if (HeyYaState.view(player).active()) HeyYaState.view(player).trigger(player, player.level().getGameTime(), 0);
        return boosted;
    }
}
