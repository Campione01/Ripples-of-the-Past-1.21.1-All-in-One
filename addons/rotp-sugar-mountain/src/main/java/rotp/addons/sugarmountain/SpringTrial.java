package rotp.addons.sugarmountain;

import java.util.UUID;
import java.util.function.Supplier;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.api.history.WorldCopies;
import rotp.core.subsystems.history.items.ItemWatcher;

/** SBR 45. Only the server knows which of the two offerings the visitor dropped. */
public final class SpringTrial {
    static final DeferredRegister<AttachmentType<?>> DATA = DeferredRegister.create(
            NeoForgeRegistries.Keys.ATTACHMENT_TYPES, SugarMountainAddon.MOD_ID);
    static final Supplier<AttachmentType<CompoundTag>> OFFER = DATA.register("offering",
            () -> AttachmentType.builder(() -> new CompoundTag()).serialize(CompoundTag.CODEC).copyOnDeath().build());
    static final Supplier<AttachmentType<CompoundTag>> PACT = DATA.register("pact",
            () -> AttachmentType.builder(() -> new CompoundTag()).build());

    static final Supplier<AttachmentType<Boolean>> WATCHING = DATA.register("watching",
            () -> AttachmentType.builder(() -> false).build());

    private SpringTrial() {}

    static void register(IEventBus bus) {
        DATA.register(bus);
        // of a pending offering the visitor's own item is still theirs, the treasure is nobody's yet
        WorldCopies.nameShownItem("Treasure", offering -> offering.contains("Answer"));
    }

    public static int fruits(ServerLevel level, BlockPos source) {
        return SunsetLedger.fruits(level.getServer(), GlobalPos.of(level.dimension(), source));
    }

    public static void offer(ServerLevel level, BlockPos pos, ItemEntity drop, boolean portable) {
        if (drop.isRemoved() || !(drop.getOwner() instanceof ServerPlayer visitor)) return;
        ItemStack original = drop.getItem();
        // a reward kept in a pending offering would escape the sunset's confiscation
        if (original.isEmpty() || visitor.hasData(OFFER) || SunsetLedger.stamped(original)) return;
        GlobalPos source = GlobalPos.of(level.dimension(), pos);
        ItemStack treasure = upgrade(level, original);
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Id", UUID.randomUUID());
        tag.put("Source", GlobalPos.CODEC.encodeStart(NbtOps.INSTANCE, source).getOrThrow());
        tag.put("Original", original.save(level.registryAccess()));
        tag.put("Treasure", treasure.save(level.registryAccess()));
        tag.putInt("Answer", level.random.nextBoolean() ? 1 : 2);
        tag.putBoolean("Portable", portable);
        visitor.setData(OFFER, tag);
        ItemWatcher.took(visitor, drop, original.getCount(), original);
        drop.discard();
        if (!portable) Guardian.present(level, pos, original, treasure);
        prompt(visitor, source);
    }

    static ItemStack upgrade(ServerLevel level, ItemStack original) {
        ItemStack treasure = treasure(level, original);
        // two equal choices would make the honest answer a coin toss
        if (ItemStack.matches(original, treasure)) treasure.grow(1);
        return treasure;
    }

    private static ItemStack treasure(ServerLevel level, ItemStack original) {
        int size = 3 + level.random.nextInt(3);
        if (original.isDamageableItem()) {
            ItemStack improved = new ItemStack(original.getItem());
            var enchantment = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                    .getOrThrow(Enchantments.UNBREAKING);
            improved.enchant(enchantment, original.getEnchantmentLevel(enchantment) + 2);
            return improved;
        }
        if (original.has(DataComponents.FOOD)) return new ItemStack(Items.GOLDEN_APPLE, size);
        if (original.is(Items.RAW_IRON)) return new ItemStack(Items.IRON_INGOT, size);
        if (original.is(Items.RAW_COPPER)) return new ItemStack(Items.COPPER_INGOT, size);
        if (original.is(Items.RAW_GOLD)) return new ItemStack(Items.GOLD_INGOT, size);
        if (original.is(Items.PAPER) || original.is(Items.DIAMOND)) return new ItemStack(Items.EMERALD, size);
        return new ItemStack(Items.DIAMOND, size);
    }

    static GlobalPos source(CompoundTag tag) {
        return GlobalPos.CODEC.parse(NbtOps.INSTANCE, tag.get("Source")).getOrThrow();
    }

    /**
     * The visitor's open offering, or null. The offering is saved with the player, so an item or enchantment removed
     * from the game since reads as nothing; such an offering is dropped and what still reads is given back.
     */
    static CompoundTag offering(ServerPlayer player) {
        CompoundTag tag = player.getExistingDataOrNull(OFFER);
        if (tag == null) return null;
        // an offering saved before decisions named it
        if (!tag.hasUUID("Id")) tag.putUUID("Id", UUID.randomUUID());
        ItemStack original = ItemStack.parseOptional(player.registryAccess(), tag.getCompound("Original"));
        ItemStack treasure = ItemStack.parseOptional(player.registryAccess(), tag.getCompound("Treasure"));
        boolean placed = tag.contains("Source") && GlobalPos.CODEC.parse(NbtOps.INSTANCE, tag.get("Source")).isSuccess();
        int answer = tag.getInt("Answer");
        if (!original.isEmpty() && !treasure.isEmpty() && placed && (answer == 1 || answer == 2)) return tag;
        player.removeData(OFFER);
        if (!original.isEmpty()) player.getInventory().placeItemBackInInventory(original);
        player.sendSystemMessage(Component.translatable("message.rotp_sugarmountain.offering_unreadable"));
        return null;
    }

    static ItemStack choice(ServerPlayer player, CompoundTag tag, int number) {
        String key = number == tag.getInt("Answer") ? "Original" : "Treasure";
        return ItemStack.parseOptional(player.registryAccess(), tag.getCompound(key));
    }

    /** Opens the question of the player's offering at {@code pos} on their screen, also one they had put off. */
    public static void prompt(ServerPlayer player, GlobalPos pos) {
        CompoundTag tag = offering(player);
        if (tag == null || !pos.equals(source(tag))) {
            player.sendSystemMessage(Component.translatable("message.rotp_sugarmountain.invitation"));
            return;
        }
        SpringPackets.sync(player, true);
    }

    /** Answers the offering {@code id} names: a click on an older question must not answer a newer one. */
    static boolean answer(ServerPlayer player, int number, UUID id) {
        // a dead visitor's inventory is not carried to the respawned one
        if (!player.isAlive() || number != 1 && number != 2) return false;
        CompoundTag tag = offering(player);
        if (tag == null || !tag.getUUID("Id").equals(id)) return false;
        player.removeData(OFFER);
        int truthful = tag.getInt("Answer");
        player.getInventory().placeItemBackInInventory(choice(player, tag, truthful));
        if (number != truthful) {
            boolean waits = Assimilation.mustWait(player);
            if (waits || !Assimilation.isRefused(player)) {
                player.serverLevel().sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SWEET_BERRY_BUSH
                        .defaultBlockState()), player.getX(), player.getEyeY(), player.getZ(), 48, 0.3, 0.4, 0.3, 0.08);
                player.sendSystemMessage(Component.translatable("message.rotp_sugarmountain.lie"));
                if (waits) SunsetLedger.condemn(player);
                else Assimilation.take(player);
            }
        } else {
            GlobalPos source = source(tag);
            UUID trial = SunsetLedger.begin(player, source, !tag.getBoolean("Portable"));
            SunsetLedger.award(player, trial, choice(player, tag, 3 - truthful));
            if (!tag.getBoolean("Portable")) SpringRelics.award(player, source, trial);
        }
        SpringPackets.sync(player);
        return true;
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("sugarmountain")
                .then(Commands.literal("answer").then(Commands.argument("choice", IntegerArgumentType.integer(1, 2))
                        .then(Commands.argument("offering", UuidArgument.uuid())
                                .executes(ctx -> answer(ctx.getSource().getPlayerOrException(),
                                        IntegerArgumentType.getInteger(ctx, "choice"),
                                        UuidArgument.getUuid(ctx, "offering")) ? 1 : 0))))
                .then(Commands.literal("trade").then(Commands.argument("pact", UuidArgument.uuid())
                        .executes(ctx -> FairTrade.accept(ctx.getSource().getPlayerOrException(),
                                UuidArgument.getUuid(ctx, "pact")) ? 1 : 0)))
                .then(Commands.literal("decline").then(Commands.argument("pact", UuidArgument.uuid())
                        .executes(ctx -> FairTrade.decline(ctx.getSource().getPlayerOrException(),
                                UuidArgument.getUuid(ctx, "pact")) ? 1 : 0))));
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SpringRelics.reconcile(player);
            SunsetLedger.get(player.server).resolveTrial(player, player.server.overworld().getDayTime());
            if (!player.isAlive()) return;
            CompoundTag tag = offering(player);
            if (tag != null) prompt(player, source(tag));
            else SpringPackets.sync(player);
        }
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SunsetLedger.get(player.server).assimilate(player);
            SpringPackets.sync(player);
        }
    }

    @SubscribeEvent
    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) SpringPackets.sync(player);
    }
}
