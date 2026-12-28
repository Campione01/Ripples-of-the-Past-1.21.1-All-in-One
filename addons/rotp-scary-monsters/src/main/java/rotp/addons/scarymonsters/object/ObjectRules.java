package rotp.addons.scarymonsters.object;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.OminousItemSpawner;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.EyeOfEnder;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import rotp.addons.scarymonsters.ScaryBosses;
import rotp.addons.scarymonsters.ScaryInfections;
import rotp.addons.scarymonsters.tool.DinosaurTools;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.core.api.entity.TargetContacts;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Which non-living things Make Dinosaur may take (owner, 2026-11-25): never a rare one - unbreakable, of a blast
 * resistance like obsidian's or more, of rare or epic rarity, tagged never_dinosaurify, named in the config - and never a
 * Saint's Corpse part, a technical entity, a boss, a block the user could not break, or one part of a multi-block.
 */
public final class ObjectRules {
    public static final TagKey<Block> NEVER_BLOCKS = TagKey.create(Registries.BLOCK, DinosaurKinds.id("never_dinosaurify"));
    public static final TagKey<EntityType<?>> NEVER_ENTITIES =
            TagKey.create(Registries.ENTITY_TYPE, DinosaurKinds.id("never_dinosaurify"));
    public static final TagKey<Item> NEVER_ITEMS = TagKey.create(Registries.ITEM, DinosaurKinds.id("never_dinosaurify"));
    private static final TagKey<Item> STAND_PROOF = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
    /** Plain blocks (no block entity) that may become dinosaurs all the same, e.g. modded furniture. */
    public static final TagKey<Block> MORE_BLOCKS = TagKey.create(Registries.BLOCK, DinosaurKinds.id("dinosaurifiable_blocks"));
    /** Obsidian's blast resistance: this or more is "high" (owner: 爆炸抗性高). */
    public static final float RARE_BLAST_RESISTANCE = 1200.0F;

    public enum Refusal {
        NONE, NOT_AN_OBJECT, RARE, CORPSE, TECHNICAL, BOSS, PROTECTED, MULTIPART, RIDDEN,
        UNBREAKABLE, HIGH_BLAST_RESISTANCE, FORBIDDEN_TAG, RARITY, CONFIG_BLACKLIST;

        public String translationKey() {
            return "scary_monsters.make_dinosaur.refused." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    private ObjectRules() {}

    public static Refusal block(ServerLevel level, BlockPos pos, BlockState state, @Nullable ServerPlayer user) {
        if (state.isAir() || state.getBlock() == state.getFluidState().createLegacyBlock().getBlock()) {
            return Refusal.NOT_AN_OBJECT;
        }
        if (isCorpse(state.getBlock().asItem())) return Refusal.CORPSE;
        if (state.getDestroySpeed(level, pos) < 0.0F) return Refusal.UNBREAKABLE;
        Refusal refused = materialRefusal(state);
        if (refused != Refusal.NONE) return refused;
        if (!state.hasBlockEntity() && !state.is(MORE_BLOCKS)) return Refusal.NOT_AN_OBJECT;
        // a bed goes whole (ObjectSources takes and gives back both halves; maiasaura's source)
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                || state.is(Blocks.PISTON_HEAD) || state.is(Blocks.MOVING_PISTON)
                || state.hasProperty(BlockStateProperties.CHEST_TYPE)
                && state.getValue(BlockStateProperties.CHEST_TYPE) != ChestType.SINGLE) {
            return Refusal.MULTIPART;
        }
        if (user != null && !mayTake(level, pos, state, user)) return Refusal.PROTECTED;
        BlockPos other = ObjectSources.otherHalf(pos, state);
        if (user != null && other != null && level.getBlockState(other).is(state.getBlock())
                && !mayTake(level, other, level.getBlockState(other), user)) {
            return Refusal.PROTECTED;
        }
        return Refusal.NONE;
    }

    private static boolean mayTake(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer user) {
        return level.mayInteract(user, pos) && !user.blockActionRestricted(level, pos, user.gameMode.getGameModeForPlayer())
                && !NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, state, user)).isCanceled();
    }

    /** The block's own nature, wherever it stands: blast resistance, rarity, the tag and the config. */
    private static Refusal materialRefusal(BlockState state) {
        Block block = state.getBlock();
        if (block.getExplosionResistance() >= RARE_BLAST_RESISTANCE) return Refusal.HIGH_BLAST_RESISTANCE;
        ItemStack stack = new ItemStack(block.asItem());
        if (state.is(NEVER_BLOCKS) || stack.is(STAND_PROOF)) return Refusal.FORBIDDEN_TAG;
        if (rare(stack)) return Refusal.RARITY;
        return configured(BuiltInRegistries.BLOCK.getKey(block), tag -> state.is(TagKey.create(Registries.BLOCK, tag)))
                ? Refusal.CONFIG_BLACKLIST : Refusal.NONE;
    }

    public static Refusal entity(Entity entity) {
        if (TargetContacts.owner(entity) != entity) return Refusal.TECHNICAL;
        if (entity instanceof LivingEntity && !(entity instanceof ArmorStand)) return Refusal.NOT_AN_OBJECT;
        if (entity instanceof ScaryDinosaurEntity) return Refusal.NOT_AN_OBJECT;
        if (entity instanceof Player || entity instanceof StandEntity || entity instanceof Marker
                || entity instanceof Display || entity instanceof Interaction || entity instanceof Projectile
                || entity instanceof ItemEntity || entity instanceof ExperienceOrb || entity instanceof AreaEffectCloud
                || entity instanceof FallingBlockEntity || entity instanceof LeashFenceKnotEntity
                || entity instanceof PrimedTnt || entity instanceof EyeOfEnder || entity instanceof LightningBolt
                || entity instanceof OminousItemSpawner || entity.isMultipartEntity()) {
            return Refusal.TECHNICAL;
        }
        if (ScaryBosses.isBoss(entity)) return Refusal.BOSS;
        if (entity.isInvulnerable() || entity.getType().is(NEVER_ENTITIES)
                || configured(EntityType.getKey(entity.getType()), tag -> entity.getType().is(TagKey.create(
                        Registries.ENTITY_TYPE, tag)))) {
            return Refusal.RARE;
        }
        ItemStack picked = entity.getPickResult();
        if (picked != null && !picked.isEmpty()) {
            if (isCorpse(picked.getItem())) return Refusal.CORPSE;
            if (rareOrStandProof(picked)) return Refusal.RARE;
        }
        if (entity.getPassengers().stream().anyMatch(passenger -> passenger instanceof Player)) return Refusal.RIDDEN;
        return Refusal.NONE;
    }

    /** A carried block-entity item (owner: 玩家自身攜帶的方塊實體). */
    public static Refusal item(ItemStack stack) {
        if (stack.isEmpty()) return Refusal.NOT_AN_OBJECT;
        if (DinosaurTools.isDinosaurized(stack)) return Refusal.RARE;
        Item item = stack.getItem();
        if (isCorpse(item)) return Refusal.CORPSE;
        if (!(item instanceof BlockItem blockItem)) return Refusal.NOT_AN_OBJECT;
        BlockState state = blockItem.getBlock().defaultBlockState();
        if (!(blockItem.getBlock() instanceof EntityBlock) && !state.is(MORE_BLOCKS)) return Refusal.NOT_AN_OBJECT;
        if (rareOrStandProof(stack) || stack.is(NEVER_ITEMS) || state.getBlock().defaultDestroyTime() < 0.0F
                || materialRefusal(state) != Refusal.NONE || configured(BuiltInRegistries.ITEM.getKey(item), tag -> stack.is(TagKey.create(Registries.ITEM, tag)))) {
            return Refusal.RARE;
        }
        return Refusal.NONE;
    }

    public static boolean neverDinosaurify(ItemStack stack) {
        return stack.is(STAND_PROOF) || stack.is(NEVER_ITEMS) || ScaryMonstersConfig.SPEC.isLoaded()
                && configured(BuiltInRegistries.ITEM.getKey(stack.getItem()), tag -> stack.is(TagKey.create(Registries.ITEM, tag)));
    }

    public static boolean rare(ItemStack stack) {
        Rarity rarity = stack.getRarity();
        return rarity == Rarity.RARE || rarity == Rarity.EPIC;
    }

    private static boolean rareOrStandProof(ItemStack stack) {
        return stack.is(STAND_PROOF) || rare(stack);
    }

    static boolean isCorpse(Item item) {
        return ScaryInfections.isCorpsePart(item.getDefaultInstance());
    }

    private static boolean configured(ResourceLocation id, java.util.function.Predicate<ResourceLocation> inTag) {
        List<? extends String> entries = ScaryMonstersConfig.NEVER_DINOSAURIFY.get();
        for (String entry : entries) {
            if (entry.startsWith("#")) {
                ResourceLocation tag = ResourceLocation.tryParse(entry.substring(1));
                if (tag != null && inTag.test(tag)) return true;
            } else if (id.toString().equals(entry)) {
                return true;
            }
        }
        return false;
    }
}
