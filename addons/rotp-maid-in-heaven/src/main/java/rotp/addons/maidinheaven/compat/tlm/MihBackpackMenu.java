package rotp.addons.maidinheaven.compat.tlm;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.inventory.container.AbstractMaidContainer;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.network.MihBackpackFilterPayload;
import rotp.addons.maidinheaven.ops.MihDiscStands;
import rotp.addons.maidinheaven.ops.MihMaids;
import rotp.addons.maidinheaven.ops.MihOperations;
import rotp.addons.maidinheaven.ops.MihOperations.Refusal;
import rotp.addons.maidinheaven.ops.MihVessel;
import rotp.core.powersystem.standpower.StandInstance;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Her disc backpack page: Stand discs only, no cap. The page shows {@link #ROWS} discs of a view of her backpack, all of
 * it or only the discs of the Stands the owner searched for, from a first row the owner scrolls to. The shown discs sit
 * in read-only slots that vanilla menu sync sends only while the page is open (the screen draws them itself); a disc goes
 * in through the deposit slot or by shift-clicking it in the player's inventory; row buttons swap a disc into the owner
 * (換碟), take it out or move it to the front, each only if the row still shows the disc the owner saw.
 */
public final class MihBackpackMenu extends AbstractMaidContainer {
    public static final int ROWS = 6;
    public static final int SWAP = 100;
    public static final int TAKE_OUT = 200;
    public static final int PRIORITIZE = 300;
    /** A click on {@code SCROLL_TO + n} shows the view from its n-th disc on (clamped to the view). */
    public static final int SCROLL_TO = 1_000_000;

    public static final int DATA_FIRST = 0;
    public static final int DATA_VIEW = 1;
    public static final int DATA_TOTAL = 2;
    public static final int DATA_ROW_LOCKS = 3;
    public static final int DATA_USE_REFUSAL = 4;
    public static final int DATA_ROW_EQUIP = 5;
    public static final int DATA_ROW_PRIORITY = 6;
    public static final int DATA_COUNT = 7;

    /** Slot geometry inside TLM's content card (leftPos + 80, topPos + 28). */
    public static final int CONTENT_X = 80;
    public static final int CONTENT_Y = 28;
    public static final int ROW_X = CONTENT_X + 7;
    public static final int ROW_Y = CONTENT_Y + 25;
    public static final int ROW_HEIGHT = 18;
    public static final int DEPOSIT_X = CONTENT_X + 7;
    public static final int DEPOSIT_Y = CONTENT_Y + 5;

    private static final int PLAYER_SLOTS = 36;

    private final SimpleContainer page = new SimpleContainer(ROWS);
    private final SimpleContainer depositBox = new SimpleContainer(1);
    private final ContainerData data;
    private final List<Integer> view = new ArrayList<>();
    private final UUID[] rowIds = new UUID[ROWS];
    private final int[] rowIndexes = new int[ROWS];
    @Nullable
    private Set<ResourceLocation> filter;
    private int first;
    private int shownSize = -1;
    private int rowLocks;
    private int rowEquip;
    private int rowPriority;

    public MihBackpackMenu(int id, Inventory inventory, int entityId) {
        super(MihMenuTypes.backpack(), id, inventory, entityId);
        boolean server = inventory.player instanceof ServerPlayer && maid != null;
        for (int row = 0; row < ROWS; row++) {
            addSlot(new ShownDisc(page, row, ROW_X, ROW_Y + row * ROW_HEIGHT));
        }
        addSlot(new Deposit(depositBox, 0, DEPOSIT_X, DEPOSIT_Y, inventory.player));
        this.data = server ? new State() : new SimpleContainerData(DATA_COUNT);
        addDataSlots(data);
        if (server) {
            MihDiscStands.pageOpened(maid, (ServerPlayer) inventory.player);
            refresh();
        }
    }

    static AbstractContainerMenu create(int id, Inventory inventory, int maidId) {
        return new MihBackpackMenu(id, inventory, maidId);
    }

    static void open(ServerPlayer player, int maidId) {
        Entity entity = player.level().getEntity(maidId);
        if (entity instanceof EntityMaid maid && maid.isAlive() && MihMaids.isOwner(maid, player)
                && TlmCompat.inMenuRange(player, maid)) {
            player.openMenu(provider(maid), buffer -> buffer.writeInt(maid.getId()));
        }
    }

    static void filter(ServerPlayer player, MihBackpackFilterPayload payload) {
        if (player.containerMenu instanceof MihBackpackMenu page && page.containerId == payload.containerId()
                && page.stillValid(player)) {
            page.setFilter(payload.active() ? payload.standIds() : null);
            page.broadcastChanges();
        }
    }

    public static MenuProvider provider(EntityMaid maid) {
        return new SimpleMenuProvider((id, inventory, player) -> new MihBackpackMenu(id, inventory, maid.getId()),
                Component.translatable(MaidInHeavenAddon.MOD_ID + ".backpack.title"));
    }

    /** The view position of the first shown row (client and server). */
    public int first() {
        return data.get(DATA_FIRST);
    }

    /** How many discs the view holds: all of hers, or those of the searched Stands. */
    public int viewSize() {
        return data.get(DATA_VIEW);
    }

    public int total() {
        return data.get(DATA_TOTAL);
    }

    /** The disc shown on this row (client and server). */
    public ItemStack shown(int row) {
        return row >= 0 && row < ROWS ? page.getItem(row) : ItemStack.EMPTY;
    }

    public boolean rowLocked(int row) {
        return row >= 0 && row < ROWS && (data.get(DATA_ROW_LOCKS) & (1 << row)) != 0;
    }

    @Nullable
    public Component useRefusal() {
        return Refusal.menuMessage(data.get(DATA_USE_REFUSAL));
    }

    public boolean rowWillEquip(int row) {
        return row >= 0 && row < ROWS && (data.get(DATA_ROW_EQUIP) & (1 << row)) != 0;
    }

    public boolean rowCanPrioritize(int row) {
        return row >= 0 && row < ROWS && (data.get(DATA_ROW_PRIORITY) & (1 << row)) != 0;
    }

    /** Server: keep only the discs of these Stands in the view (null: all of them), from its top. */
    public void setFilter(@Nullable Collection<ResourceLocation> standIds) {
        filter = standIds != null ? Set.copyOf(standIds) : null;
        first = 0;
        if (maid != null && !maid.level().isClientSide()) {
            refresh();
        }
    }

    @Override
    public void broadcastChanges() {
        if (maid != null && !maid.level().isClientSide()) {
            if (DiscBackpack.size(maid) != shownSize) {
                refresh();
            }
            else {
                refreshRowRules();
            }
        }
        super.broadcastChanges();
    }

    private void refresh() {
        shownSize = DiscBackpack.size(maid);
        view.clear();
        for (int index = 0; index < shownSize; index++) {
            if (filter == null) {
                view.add(index);
                continue;
            }
            // a disc without a Stand on it never matches a search
            ResourceLocation id = standId(index);
            if (id != null && filter.contains(id)) {
                view.add(index);
            }
        }
        first = Math.max(0, Math.min(first, view.size() - ROWS));
        for (int row = 0; row < ROWS; row++) {
            int at = first + row;
            Optional<DiscBackpack.Entry> entry = at < view.size()
                    ? DiscBackpack.get(maid, view.get(at)) : Optional.empty();
            page.setItem(row, entry.map(shown -> shown.disc().copy()).orElse(ItemStack.EMPTY));
            rowIds[row] = entry.map(DiscBackpack.Entry::id).orElse(null);
            rowIndexes[row] = entry.isPresent() ? view.get(at) : -1;
        }
        refreshRowRules();
    }

    private void refreshRowRules() {
        UUID backing = MihVessel.backingDisc(maid);
        Set<UUID> equipped = MihDiscStands.equippedOnClose(maid);
        rowLocks = 0;
        rowEquip = 0;
        rowPriority = 0;
        for (int row = 0; row < ROWS; row++) {
            UUID id = rowIds[row];
            if (id == null) {
                continue;
            }
            if (id.equals(backing)) {
                rowLocks |= 1 << row;
            }
            if (equipped.contains(id)) {
                rowEquip |= 1 << row;
            }
            if (MihOperations.canPrioritizeDisc(maid, rowIndexes[row], id, shown(row), backing)) {
                rowPriority |= 1 << row;
            }
        }
    }

    @Nullable
    private ResourceLocation standId(int index) {
        StandInstance stand = DiscBackpack.get(maid, index).map(entry -> DiscBackpack.standOf(entry.disc()))
                .orElse(null);
        return stand != null ? stand.getStandId() : null;
    }

    /** The row still shows the disc it showed at the last refresh, at the same place in her backpack. */
    private boolean rowCurrent(int row) {
        UUID id = rowIds[row];
        return id != null && DiscBackpack.get(maid, rowIndexes[row]).map(entry -> entry.id().equals(id)).orElse(false);
    }

    @Override
    public boolean stillValid(Player player) {
        return super.stillValid(player) && maid != null && TlmCompat.inMenuRange(player, maid);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (!(player instanceof ServerPlayer owner) || maid == null) {
            return false;
        }
        if (id >= SCROLL_TO) {
            first = id - SCROLL_TO;
        }
        else if (id >= SWAP && id < SWAP + ROWS) {
            if (rowCurrent(id - SWAP)) {
                Component refusal = useRefusal();
                if (refusal == null) {
                    MihOperations.swapIn(owner, maid, rowIndexes[id - SWAP]);
                }
                else {
                    owner.displayClientMessage(refusal, true);
                }
            }
        }
        else if (id >= TAKE_OUT && id < TAKE_OUT + ROWS) {
            if (rowCurrent(id - TAKE_OUT)) {
                MihOperations.takeOut(owner, maid, rowIndexes[id - TAKE_OUT]);
            }
        }
        else if (id >= PRIORITIZE && id < PRIORITIZE + ROWS) {
            if (rowCurrent(id - PRIORITIZE)) {
                MihOperations.prioritizeDisc(owner, maid, rowIndexes[id - PRIORITIZE]);
            }
        }
        else {
            return false;
        }
        refresh();
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= PLAYER_SLOTS || maid == null) {
            return ItemStack.EMPTY;
        }
        Slot slot = slots.get(index);
        ItemStack stack = slot.getItem();
        if (!DiscBackpack.isStandDisc(stack) || player.level().isClientSide()) {
            return ItemStack.EMPTY;
        }
        if (MihOperations.deposit(player, maid, stack)) {
            slot.setChanged();
            refresh();
        }
        return ItemStack.EMPTY;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!player.level().isClientSide()) {
            clearContainer(player, depositBox);
            if (maid != null && player instanceof ServerPlayer owner) {
                MihDiscStands.pageClosed(maid, owner);
            }
        }
    }

    private final class State implements ContainerData {
        @Override
        public int get(int index) {
            return switch (index) {
                case DATA_FIRST -> Math.min(Short.MAX_VALUE, first);
                case DATA_VIEW -> Math.min(Short.MAX_VALUE, view.size());
                case DATA_TOTAL -> Math.min(Short.MAX_VALUE, DiscBackpack.size(maid));
                case DATA_ROW_LOCKS -> rowLocks;
                case DATA_USE_REFUSAL -> {
                    Refusal refusal = MihOperations.useRefusal(maid);
                    yield refusal == null ? 0 : refusal.menuCode();
                }
                case DATA_ROW_EQUIP -> rowEquip;
                case DATA_ROW_PRIORITY -> rowPriority;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return DATA_COUNT;
        }
    }

    /** A disc of the page: shown by the screen in its own row, never picked up, replaced or drawn as a slot. */
    private static final class ShownDisc extends Slot {
        ShownDisc(Container container, int index, int x, int y) {
            super(container, index, x, y);
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean isActive() {
            return false;
        }
    }

    /** Takes a Stand disc put in it straight into her backpack (server); anything else is refused. */
    private final class Deposit extends Slot {
        private final Player player;

        Deposit(Container container, int index, int x, int y, Player player) {
            super(container, index, x, y);
            this.player = player;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return DiscBackpack.isStandDisc(stack) && MihMaids.isOwner(maid, player);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public void set(ItemStack stack) {
            if (!player.level().isClientSide() && maid != null && DiscBackpack.isStandDisc(stack)
                    && MihOperations.deposit(player, maid, stack)) {
                super.set(ItemStack.EMPTY);
                refresh();
                return;
            }
            super.set(stack);
        }
    }
}
