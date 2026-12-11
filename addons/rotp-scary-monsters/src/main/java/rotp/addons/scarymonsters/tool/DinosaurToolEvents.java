package rotp.addons.scarymonsters.tool;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.ChestBlock;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import net.neoforged.neoforge.event.GrindstoneEvent;
import net.neoforged.neoforge.event.enchanting.EnchantmentLevelSetEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.furnace.FurnaceFuelBurnTimeEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.kind.DinosaurRelations;
import rotp.addons.scarymonsters.state.DinosaurToolData;
import rotp.addons.scarymonsters.state.DinosaurToolData.Location;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.Relation;
import rotp.core.powersystem.standpower.StandUtil;

@EventBusSubscriber(modid = ScaryMonstersAddon.MOD_ID)
public final class DinosaurToolEvents {
    private record ChestClick(Location location, long tick) {}
    private record OpenChest(AbstractContainerMenu menu, Location location) {}

    private static final Map<UUID, ChestClick> CHEST_CLICKS = new HashMap<>();
    private static final Map<UUID, OpenChest> OPEN_CHESTS = new HashMap<>();

    private DinosaurToolEvents() {}

    @SubscribeEvent
    public static void onEquipment(LivingEquipmentChangeEvent event) {
        var wearer = event.getEntity();
        if (wearer.level() instanceof ServerLevel level) {
            DinosaurToolTracking.equipment(level, wearer, event.getSlot(), event.getTo());
        }
    }

    @SubscribeEvent
    public static void onPickup(ItemEntityPickupEvent.Post event) {
        if (event.getPlayer() instanceof ServerPlayer player) DinosaurToolTracking.pickup(player, event.getOriginalStack());
    }

    @SubscribeEvent
    public static void onDropJoin(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof ItemEntity drop && event.getLevel() instanceof ServerLevel level) {
            DinosaurToolTracking.ground(level, drop);
        }
    }

    @SubscribeEvent
    public static void onDropLeave(EntityLeaveLevelEvent event) {
        if (!(event.getEntity() instanceof ItemEntity item) || !(event.getLevel() instanceof ServerLevel level)) return;
        var reason = item.getRemovalReason();
        if ((reason == Entity.RemovalReason.KILLED || reason == Entity.RemovalReason.DISCARDED) && !item.getItem().isEmpty()) {
            DinosaurTools.destroyed(level, item.getItem());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onChestClick(PlayerInteractEvent.RightClickBlock event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getLevel() instanceof ServerLevel level
                && level.hasChunkAt(event.getPos()) && level.getBlockState(event.getPos()).getBlock() instanceof ChestBlock) {
            CHEST_CLICKS.put(player.getUUID(), new ChestClick(Location.block(level, event.getPos()), level.getGameTime()));
        }
    }

    @SubscribeEvent
    public static void onContainerOpen(PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var click = CHEST_CLICKS.remove(player.getUUID());
        if (click == null || !(event.getContainer() instanceof ChestMenu menu)
                || !(menu.getContainer() instanceof CompoundContainer doubleChest)) return;
        var level = player.serverLevel();
        var location = click.location();
        if (level.getGameTime() == click.tick() && level.dimension().equals(location.dimension())
                && level.getBlockEntity(location.pos()) instanceof Container half && doubleChest.contains(half)) {
            OPEN_CHESTS.put(player.getUUID(), new OpenChest(menu, location));
        }
    }

    @SubscribeEvent
    public static void onContainerClose(PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var chest = OPEN_CHESTS.remove(player.getUUID());
            var menu = event.getContainer();
            DinosaurToolTracking.close(player, menu, chest != null && chest.menu() == menu ? chest.location() : null);
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) DinosaurToolManagement.tick(player);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        DinosaurToolManagement.forget(player);
        CHEST_CLICKS.remove(player.getUUID());
        OPEN_CHESTS.remove(player.getUUID());
        var data = DinosaurToolData.get(player.serverLevel());
        if (ScaryMonstersAddon.isUser(player)) data.recordResolve(player.getUUID(), DinosaurTools.resolve(player));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onKill(LivingDeathEvent event) {
        var victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel) || !(victim instanceof Mob || victim instanceof Player)) return;
        if (!(event.getSource().getEntity() instanceof LivingEntity source)
                || !(StandUtil.getStandUser(source) instanceof ServerPlayer killer) || isFriendly(killer, victim)) return;
        int repair = DinosaurToolRules.repairAmount(victim.getMaxHealth(), ScaryMonstersConfig.TOOL_REPAIR_PER_HEALTH.get(),
                ScaryMonstersConfig.TOOL_REPAIR_MIN.get(), ScaryMonstersConfig.TOOL_REPAIR_MAX.get());
        for (var slot : DinosaurToolTracking.EQUIPMENT) {
            DinosaurToolTracking.repair(killer, slot, repair);
        }
    }

    private static boolean isFriendly(ServerPlayer killer, LivingEntity victim) {
        if (victim == killer || killer.isAlliedTo(victim)
                || victim instanceof OwnableEntity pet && killer.getUUID().equals(pet.getOwnerUUID())) return true;
        if (victim instanceof ScaryDinosaurEntity dinosaur && DinosaurRelations.isFriend(dinosaur, killer)) return true;
        if (victim instanceof Mob mob && CreatureBonds.isBonded(mob)) {
            Relation relation = CreatureBonds.relation(mob, killer);
            return relation == Relation.SELF || relation.isFriendly();
        }
        return false;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onEnchanting(EnchantmentLevelSetEvent event) {
        if (DinosaurTools.isDinosaurized(event.getItem())) event.setEnchantLevel(0);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onAnvil(AnvilUpdateEvent event) {
        var right = event.getRight();
        if (DinosaurTools.isDinosaurized(right) || DinosaurTools.isDinosaurized(event.getLeft())
                && (right.is(Items.ENCHANTED_BOOK) || DinosaurToolRules.enchanted(right))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onFuel(FurnaceFuelBurnTimeEvent event) {
        if (DinosaurTools.isDinosaurized(event.getItemStack())) event.setBurnTime(0);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGrindstone(GrindstoneEvent.OnPlaceItem event) {
        var top = event.getTopItem();
        var bottom = event.getBottomItem();
        if (!DinosaurTools.isDinosaurized(top) && !DinosaurTools.isDinosaurized(bottom)) return;
        if ((!top.isEmpty() && !bottom.isEmpty()) || !ScaryMonstersConfig.TOOL_GRINDSTONE_REVERTS.get()) {
            event.setCanceled(true);
            return;
        }
        event.setOutput(DinosaurTools.grindstoneRestore(top.isEmpty() ? bottom : top));
        event.setXp(0);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGrindstoneTake(GrindstoneEvent.OnTakeItem event) {
        if (DinosaurTools.clientView() || !ScaryMonstersConfig.TOOL_GRINDSTONE_REVERTS.get()) return;
        var top = event.getTopItem();
        var bottom = event.getBottomItem();
        if (top.isEmpty() == bottom.isEmpty()) return;
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) DinosaurTools.destroyed(server.overworld(), top.isEmpty() ? bottom : top);
    }

    @SubscribeEvent
    public static void onCrafted(PlayerEvent.ItemCraftedEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var output = event.getCrafting();
        var retained = DinosaurTools.get(output);
        Container inputs = event.getInventory();
        for (int i = 0; i < inputs.getContainerSize(); i++) {
            var input = inputs.getItem(i);
            var mark = DinosaurTools.get(input);
            if (mark != null && (retained == null || !mark.id().equals(retained.id()))) {
                DinosaurTools.destroyed(player.serverLevel(), input);
            }
        }
    }
}
