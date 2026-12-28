package rotp.addons.maidinheaven.compat.tlm;

import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.inventory.container.task.TaskConfigContainer;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;
import rotp.addons.maidinheaven.ops.MihDiscStands;
import rotp.addons.maidinheaven.ops.MihOperations;
import rotp.addons.maidinheaven.ops.MihOperations.Refusal;
import rotp.addons.maidinheaven.ops.MihScheduler;
import rotp.addons.maidinheaven.ops.MihVessel;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.AbstractContainerMenu;

/**
 * The job's panel (her tab 1 while she does the Maid in Heaven job): extract my Stand, her disc backpack, the Stand-fight
 * switch, return Whitesnake. Its state reaches the client as menu data slots, only while it is open; its buttons are
 * vanilla menu button clicks, checked by the menu's stillValid (owner, alive, awake, within 4 blocks) before they arrive
 * here.
 */
public final class MihPanelMenu extends TaskConfigContainer {
    public static final int EXTRACT = 0;
    public static final int OPEN_BACKPACK = 1;
    public static final int TOGGLE_FIGHT = 2;
    public static final int RETURN_STAND = 3;
    public static final int TOGGLE_VESSEL = 4;
    public static final int OPEN_CORPSE = 5;

    public static final int DATA_FIGHT = 0;
    public static final int DATA_DISCS = 1;
    public static final int DATA_BUSY = 2;
    public static final int DATA_MWP = 3;
    public static final int DATA_VESSEL_AVAILABLE = 4;
    public static final int DATA_VESSEL_ALLOWED = 5;
    public static final int DATA_VESSEL_STAGE = 6;
    public static final int DATA_REFUSAL = 7;
    public static final int DATA_COUNT = 8;

    private final ContainerData data;
    private int refusal;

    public MihPanelMenu(int id, Inventory inventory, int entityId) {
        super(MihMenuTypes.panel(), id, inventory, entityId);
        this.data = inventory.player.level().isClientSide() || maid == null
                ? new SimpleContainerData(DATA_COUNT) : new State();
        addDataSlots(data);
    }

    static AbstractContainerMenu create(int id, Inventory inventory, int maidId) {
        return new MihPanelMenu(id, inventory, maidId);
    }

    private boolean isMihJob() {
        return TlmHooks.ready("maid-task") && MihTask.isMihJob(maid);
    }

    public boolean fight() {
        return data.get(DATA_FIGHT) != 0;
    }

    public int discs() {
        return data.get(DATA_DISCS);
    }

    public boolean busy() {
        return data.get(DATA_BUSY) != 0;
    }

    public boolean mwpPresent() {
        return data.get(DATA_MWP) != 0;
    }

    public boolean vesselAvailable() {
        return data.get(DATA_VESSEL_AVAILABLE) != 0;
    }

    public boolean vesselAllowed() {
        return data.get(DATA_VESSEL_ALLOWED) != 0;
    }

    public int vesselStage() {
        return data.get(DATA_VESSEL_STAGE);
    }

    @Nullable
    public Component refusal() {
        return Refusal.menuMessage(data.get(DATA_REFUSAL));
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
        switch (id) {
            case EXTRACT, RETURN_STAND -> startDiscOperation(owner, id);
            case OPEN_BACKPACK -> {
                EntityMaid target = maid;
                // after the click is handled: the click's own sync still goes to this menu
                MihScheduler.later(0, () -> TlmCompat.openBackpack(owner, target.getId()));
            }
            case TOGGLE_FIGHT -> {
                return mwpPresent() && MihOperations.toggleFight(owner, maid);
            }
            case TOGGLE_VESSEL -> {
                return isMihJob() && MihVessel.toggle(owner, maid);
            }
            case OPEN_CORPSE -> {
                if (owner.containerMenu != this || !stillValid(owner) || !MihVessel.supportsCorpsePanel(owner)) {
                    return false;
                }
                refusal = 0;
                // Finish this click's slot sync before D4C closes the panel and opens the figure.
                MihScheduler.later(0, () -> {
                    if (owner.containerMenu != this || !stillValid(owner)) {
                        return;
                    }
                    if (!isMihJob()) {
                        refusal = Refusal.NOT_JOB.menuCode();
                        return;
                    }
                    MihVessel.openCorpsePanel(owner, maid);
                });
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private void startDiscOperation(ServerPlayer owner, int id) {
        refusal = 0;
        Consumer<Refusal> report = reason -> {
            if (owner.containerMenu == this) {
                refusal = reason.menuCode();
            }
            else {
                owner.displayClientMessage(reason.message(), true);
            }
        };
        if (!isMihJob()) {
            report.accept(Refusal.NOT_JOB);
            return;
        }
        boolean accepted = id == EXTRACT ? MihOperations.extract(owner, maid, report)
                : MihOperations.returnStand(owner, maid, report);
        if (accepted && MihOperations.isBusy(maid)) {
            // The click's vanilla slot sync finishes before the exact panel that started the show closes.
            MihScheduler.later(0, () -> {
                if (owner.containerMenu == this) {
                    owner.closeContainer();
                }
            });
        }
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (player instanceof ServerPlayer owner && maid != null) {
            MihDiscStands.panelClosed(maid, owner);
        }
    }

    /** The server's view: read when the menu syncs (each tick while it is open), from her data. */
    private final class State implements ContainerData {
        @Override
        public int get(int index) {
            return switch (index) {
                case DATA_FIGHT -> DiscBackpack.fight(maid) ? 1 : 0;
                case DATA_DISCS -> Math.min(Short.MAX_VALUE, DiscBackpack.size(maid));
                case DATA_BUSY -> MihOperations.isBusy(maid) ? 1 : 0;
                case DATA_MWP -> MaidInHeavenAddon.isMwpLoaded() ? 1 : 0;
                case DATA_VESSEL_AVAILABLE -> MihVessel.canToggle() ? 1 : 0;
                case DATA_VESSEL_ALLOWED -> MihVessel.isAllowed(maid) ? 1 : 0;
                case DATA_VESSEL_STAGE -> MihVessel.stage(maid);
                case DATA_REFUSAL -> refusal;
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
}
