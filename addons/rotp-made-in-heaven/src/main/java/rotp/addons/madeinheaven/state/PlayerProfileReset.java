package rotp.addons.madeinheaven.state;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.ServerStatsCounter;
import net.minecraft.stats.Stat;
import net.minecraft.stats.StatType;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * A reborn dead player as a brand-new person (owner, round 5: 「相當於新加入伺服器的玩家」). Run on the player instance
 * PlayerList.respawn just made, which held only what survives a death: every saved attachment of every mod but this
 * one, NeoForge's persistent data and the scoreboard tags go, and the vanilla parts a new player would not have
 * (ordinary ender chest contents, experience, recipes, advancements, statistics, changed attributes,
 * the spawn point) start over.
 * Scores the scoreboard keeps by name, and what other mods keep by UUID in their own world data, are not reached.
 */
final class PlayerProfileReset {
    private PlayerProfileReset() {}

    static void reset(ServerPlayer player, boolean keepItems) {
        MinecraftServer server = player.getServer();
        CompoundTag saved = player.serializeAttachments(player.registryAccess());
        if (saved != null) {
            AttachmentType<?> own = MadeInHeavenAddon.UNIVERSE_PLAYER.get();
            for (String key : saved.getAllKeys()) {
                ResourceLocation id = ResourceLocation.tryParse(key);
                AttachmentType<?> type = id != null ? NeoForgeRegistries.ATTACHMENT_TYPES.get(id) : null;
                if (type != null && type != own) {
                    player.removeData(type);
                }
            }
        }
        CompoundTag persistent = player.getPersistentData();
        for (String key : List.copyOf(persistent.getAllKeys())) {
            persistent.remove(key);
        }
        for (String tag : List.copyOf(player.getTags())) {
            player.removeTag(tag);
        }
        if (!keepItems) {
            clearOrdinaryItems(player.getInventory());
        }
        clearOrdinaryItems(player.getEnderChestInventory());
        player.setExperienceLevels(0);
        player.setExperiencePoints(0);
        player.totalExperience = 0;
        player.setScore(0);
        player.removeAllEffects();
        resetAttributes(player);
        player.setHealth(player.getMaxHealth());
        player.getFoodData().setFoodLevel(20);
        player.getFoodData().setSaturation(5.0F);
        player.getFoodData().setExhaustion(0.0F);
        player.setRemainingFireTicks(0);
        player.setAirSupply(player.getMaxAirSupply());
        player.setRespawnPosition(Level.OVERWORLD, null, 0.0F, false, false);
        player.setLastDeathLocation(Optional.empty());
        player.seenCredits = false;
        player.resetRecipes(server.getRecipeManager().getRecipes());
        revokeAdvancements(server, player);
        zeroStatistics(player);
        player.inventoryMenu.broadcastChanges();
    }

    private static void clearOrdinaryItems(Container container) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (!stack.isEmpty() && !stack.is(MadeInHeavenAddon.STAND_PROOF)) {
                container.setItem(slot, ItemStack.EMPTY);
            }
        }
    }

    // Base values back to a player's own; permanent modifiers (the saved ones) removed, those of the
    // equipment and effects come and go by themselves.
    private static void resetAttributes(ServerPlayer player) {
        AttributeSupplier defaults = DefaultAttributes.getSupplier(EntityType.PLAYER);
        for (Tag element : player.getAttributes().save()) {
            if (!(element instanceof CompoundTag attribute)) {
                continue;
            }
            ResourceLocation id = ResourceLocation.tryParse(attribute.getString("id"));
            Optional<Holder.Reference<Attribute>> holder =
                    id != null ? BuiltInRegistries.ATTRIBUTE.getHolder(id) : Optional.empty();
            if (holder.isEmpty()) {
                continue;
            }
            AttributeInstance instance = player.getAttribute(holder.get());
            if (instance == null) {
                continue;
            }
            if (defaults.hasAttribute(holder.get())) {
                instance.setBaseValue(defaults.getBaseValue(holder.get()));
            }
            ListTag modifiers = attribute.getList("modifiers", Tag.TAG_COMPOUND);
            for (int index = 0; index < modifiers.size(); index++) {
                ResourceLocation modifier = ResourceLocation.tryParse(modifiers.getCompound(index).getString("id"));
                if (modifier != null) {
                    instance.removeModifier(modifier);
                }
            }
        }
    }

    private static void revokeAdvancements(MinecraftServer server, ServerPlayer player) {
        PlayerAdvancements advancements = player.getAdvancements();
        for (AdvancementHolder advancement : server.getAdvancements().getAllAdvancements()) {
            AdvancementProgress progress = advancements.getOrStartProgress(advancement);
            if (!progress.hasProgress()) {
                continue;
            }
            List<String> criteria = new ArrayList<>();
            progress.getCompletedCriteria().forEach(criteria::add);
            for (String criterion : criteria) {
                advancements.revoke(advancement, criterion);
            }
        }
    }

    private static void zeroStatistics(ServerPlayer player) {
        ServerStatsCounter stats = player.getStats();
        for (StatType<?> type : BuiltInRegistries.STAT_TYPE) {
            zero(stats, player, type);
        }
    }

    private static <T> void zero(ServerStatsCounter stats, ServerPlayer player, StatType<T> type) {
        for (T value : type.getRegistry()) {
            if (type.contains(value)) {
                Stat<T> stat = type.get(value);
                if (stats.getValue(stat) != 0) {
                    stats.setValue(player, stat, 0);
                }
            }
        }
    }
}
