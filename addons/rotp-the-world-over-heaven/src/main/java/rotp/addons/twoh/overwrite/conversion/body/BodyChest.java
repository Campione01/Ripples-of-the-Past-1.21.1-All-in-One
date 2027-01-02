package rotp.addons.twoh.overwrite.conversion.body;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * Looking into a being that walks about as a chest or another box of that size. What lies in it is in its {@link BodyContents};
 * while the block is settled it is opened there like any other.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class BodyChest implements Container {
    private static final int CELLS = 27;
    private static final double REACH_SLACK_BLOCKS = 4;
    /** Whether somebody looks into it: then its lid is up for everybody. */
    private static final AttachmentType<Boolean> OPEN = AttachmentType.<Boolean>builder(() -> false).sync(ByteBufCodecs.BOOL).build();

    private final LivingEntity being;
    private int lookingIn;

    BodyChest(LivingEntity being) {
        this.being = being;
    }

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.id("walking_chest_open"), () -> OPEN);
    }

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.EntityInteractSpecific event) {
        if (Walkers.bodyOf(event.getTarget()) == null) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.PASS);
    }

    /** Whether this being walks about as a box that opens for a click of this player. Asked for a Stand's arms' mode too, on either side. */
    public static boolean opensFor(Player player, Entity being) {
        WalkingBody body = Walkers.bodyOf(being);
        return body != null && body.isBox() && !body.isInWorld() && !player.isSpectator()
                && !(player.isSecondaryUseActive() && !(player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty()));
    }

    /** A block is no creature to be led, fed or traded with. A box opens, and else the thing in his hand is used. */
    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.EntityInteract event) {
        WalkingBody body = Walkers.bodyOf(event.getTarget());
        if (body == null) return;
        Player player = event.getEntity();
        boolean opens = opensFor(player, event.getTarget());
        // One with a lock says so itself.
        if (opens && !player.level().isClientSide && BodyContents.open(body.being, body.block()) instanceof BaseContainerBlockEntity box
                && box.canOpen(player)) {
            player.openMenu(new SimpleMenuProvider((id, inventory, opener) -> body.chest.menu(id, inventory, body.block()), box.getDisplayName()));
        }
        event.setCanceled(true);
        event.setCancellationResult(opens ? InteractionResult.sidedSuccess(player.level().isClientSide) : InteractionResult.PASS);
    }

    /** A shulker box takes no other one in. */
    private AbstractContainerMenu menu(int id, Inventory inventory, BlockState block) {
        return block.getBlock() instanceof ShulkerBoxBlock ? new ShulkerBoxMenu(id, inventory, this) : ChestMenu.threeRows(id, inventory, this);
    }

    /** Both sides. */
    public static boolean isOpen(Entity being) {
        return Boolean.TRUE.equals(being.getExistingDataOrNull(OPEN));
    }

    /** Server side. */
    static void close(LivingEntity being) {
        being.removeData(OPEN);
    }

    /** Whether this block is a box of that size. It asks the block for its box, so not for every tick. Both sides. */
    public static boolean holds(BlockState block) {
        return block.getBlock() instanceof EntityBlock made && isBox(made.newBlockEntity(BlockPos.ZERO, block));
    }

    private static boolean isBox(@Nullable BlockEntity store) {
        return store instanceof BaseContainerBlockEntity box && box.getContainerSize() == CELLS;
    }

    /** The cells themselves; null when they are not with the being, or it is no such box by now. */
    @Nullable
    private Container cells() {
        BlockEntity store = BodyContents.of(being);
        return isBox(store) ? (Container) store : null;
    }

    @Override
    public int getContainerSize() {
        return CELLS;
    }

    @Override
    public boolean isEmpty() {
        Container cells = cells();
        return cells == null || cells.isEmpty();
    }

    @Override
    public ItemStack getItem(int slot) {
        Container cells = cells();
        return cells == null ? ItemStack.EMPTY : cells.getItem(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        Container cells = cells();
        return cells == null ? ItemStack.EMPTY : cells.removeItem(slot, amount);
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        Container cells = cells();
        return cells == null ? ItemStack.EMPTY : cells.removeItemNoUpdate(slot);
    }

    /** What no block of the world may take away with it does not stay in one that comes and goes. */
    @Override
    public void setItem(int slot, ItemStack stack) {
        Container cells = cells();
        boolean stays = cells != null && !StandProof.protects(stack);
        if (cells != null) cells.setItem(slot, stays ? stack : ItemStack.EMPTY);
        if (!stays) being.spawnAtLocation(stack);
    }

    @Override
    public void setChanged() {}

    @Override
    public void clearContent() {
        Container cells = cells();
        if (cells != null) cells.clearContent();
    }

    @Override
    public boolean stillValid(Player player) {
        WalkingBody body = Walkers.bodyOf(being);
        return body != null && body.chest == this && body.isThere() && cells() != null && being.level() == player.level()
                && being.getBoundingBox().distanceToSqr(player.getEyePosition())
                        < Mth.square(player.blockInteractionRange() + REACH_SLACK_BLOCKS);
    }

    @Override
    public void startOpen(Player player) {
        if (!player.isSpectator() && lookingIn++ == 0) lid(true);
    }

    @Override
    public void stopOpen(Player player) {
        if (!player.isSpectator() && --lookingIn == 0) lid(false);
    }

    private void lid(boolean up) {
        WalkingForm form = WalkingForms.of(being);
        if (form == null) return;
        being.setData(OPEN, up);
        if (being.isRemoved()) return;
        Block block = form.block().getBlock();
        SoundEvent sound = block instanceof ShulkerBoxBlock ? up ? SoundEvents.SHULKER_BOX_OPEN : SoundEvents.SHULKER_BOX_CLOSE
                : block instanceof BarrelBlock ? up ? SoundEvents.BARREL_OPEN : SoundEvents.BARREL_CLOSE
                : up ? SoundEvents.CHEST_OPEN : SoundEvents.CHEST_CLOSE;
        // As loud as the boxes of the game themselves.
        being.level().playSound(null, being.getX(), being.getY(), being.getZ(), sound, SoundSource.BLOCKS, 0.5F,
                being.getRandom().nextFloat() * 0.1F + 0.9F);
    }
}
