package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.UUID;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.INBTSerializable;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.d4c.network.D4CPayloads;
import rotp.core.api.stand.StandSlots;
import rotp.core.init.SimpleTagKey;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.timestop.TimeStopState;
import top.theillusivec4.curios.api.CuriosApi;

/** Server actions for the absorbed-parts figure. The figure owns no item stacks. */
public final class D4CCorpseSlots {
    private static final String MESSAGE = "message.rotp_d4c.corpse.companion.";
    /** Every Requiem. A list for packs and add-ons: data/rotp_d4c/ripples_tags/stands/requiems.json. */
    private static final SimpleTagKey<StandType> REQUIEMS = SimpleTagKey.create(StandType.class, D4CAddon.id("requiems"));

    private D4CCorpseSlots() {}

    public static boolean extractToInventory(ServerPlayer player, ResourceLocation partId) {
        var part = D4CSaintCorpse.part(partId);
        if (part == null || !player.isAlive() || player.isSpectator() || TimeStopState.shouldFreezeOnServer(player)
                || protectedByTrain(player) || !D4CSaintCorpse.hasAbsorbed(player, part)) return false;
        ItemStack stack = D4CCorpseEvents.takeOut(player.serverLevel(), player.getUUID(), player,
                part, player, player.blockPosition());
        if (stack.isEmpty()) return false;
        giveOrDrop(player, stack);
        D4CCorpseEvents.refreshHeld(player);
        return true;
    }

    public static boolean protectedByTrain(LivingEntity holder) {
        return holder.hasEffect(D4CAddon.LOVE_TRAIN) || D4CLoveTrainManga.isCarrying(holder)
                || holder instanceof ServerPlayer player && D4CPhase2BService.ownsLoveTrainCorpse(player);
    }

    /** The owner, R776: D4C draws nothing out of whoever has a Requiem or The World Over Heaven. */
    public static boolean keptByStand(LivingEntity holder) {
        return D4CWholeCorpse.holdsTheWorldOverHeaven(holder) || StandSlots.powers(holder).stream().anyMatch(power ->
                power.getStandInstance().map(StandInstance::getStandId).filter(id -> REQUIEMS.contains(id)).isPresent());
    }

    /** D4C draws from the same body as the figure. Equipment and the creature's pack stay out of the draw. */
    public static ItemStack extractRandom(ServerPlayer user, LivingEntity target) {
        if (target == user || !target.isAlive() || user.serverLevel().getEntity(target.getUUID()) != target
                || protectedByTrain(target) || keptByStand(target)) return ItemStack.EMPTY;
        var registry = D4CCorpseRegistry.get(user.server);
        var parts = new ArrayList<Item>();
        for (var id : D4CSaintCorpse.absorbed(target)) {
            Item part = D4CSaintCorpse.part(id);
            if (part != null && (target instanceof ServerPlayer
                    || D4CNpcCustody.canDraw(target, part, registry.body(part, target.getUUID())))) {
                parts.add(part);
            }
        }
        if (parts.isEmpty()) return ItemStack.EMPTY;
        Item part = parts.get(user.getRandom().nextInt(parts.size()));
        ItemStack stack = target instanceof ServerPlayer player
                ? D4CCorpseEvents.takeOut(user.serverLevel(), player.getUUID(), player, part, user, user.blockPosition())
                : D4CNpcCustody.takeOut(user, target, part);
        if (stack.isEmpty()) return ItemStack.EMPTY;
        giveOrDrop(user, stack);
        D4CCorpseEvents.refreshHeld(user);
        if (target instanceof OwnableEntity owned && owned.getOwner() instanceof ServerPlayer owner) {
            D4CPayloads.refreshCompanionCorpse(owner, target);
        }
        return stack;
    }

    public static void requestPanel(ServerPlayer owner, int targetId) {
        if (targetId == -1) {
            if (owner.isAlive() && !owner.isSpectator() && !protectedByTrain(owner)
                    && !TimeStopState.shouldFreezeOnServer(owner)) D4CPayloads.openOwnCorpse(owner);
        } else if (owner.serverLevel().getEntity(targetId) instanceof LivingEntity pet) {
            openCompanion(owner, pet);
        }
    }

    public static boolean absorbCompanion(ServerPlayer owner, UUID petId, int slot, ResourceLocation itemId) {
        if (!(owner.serverLevel().getEntity(petId) instanceof LivingEntity pet) || !accessible(owner, pet)) return false;
        var inventory = owner.getInventory();
        if (slot < 0 || slot >= inventory.items.size()
                || !D4CSaintCorpse.id(inventory.getItem(slot).getItem()).equals(itemId)
                || !D4CCompanions.absorbInventory(owner, pet, slot)) {
            owner.displayClientMessage(Component.translatable(MESSAGE + "unavailable"), true);
            return false;
        }
        owner.containerMenu.broadcastChanges();
        D4CPayloads.refreshCompanionCorpse(owner, pet);
        return true;
    }

    public static boolean openCompanion(ServerPlayer owner, LivingEntity pet) {
        if (!accessible(owner, pet) || !D4CPayloads.canOpenCompanionCorpse(owner)) return false;
        if (owner.containerMenu != owner.inventoryMenu) owner.closeContainer();
        return D4CPayloads.openCompanionCorpse(owner, pet);
    }

    public static boolean extractCompanion(ServerPlayer owner, UUID petId, ResourceLocation partId) {
        if (!(owner.serverLevel().getEntity(petId) instanceof LivingEntity pet) || !accessible(owner, pet)) return false;
        var part = D4CSaintCorpse.part(partId);
        if (part == null || !D4CCompanions.extract(owner, pet, part)) return false;
        D4CPayloads.refreshCompanionCorpse(owner, pet);
        return true;
    }

    public static boolean allowVessel(ServerPlayer owner, UUID petId, boolean allowed) {
        if (!(owner.serverLevel().getEntity(petId) instanceof LivingEntity pet) || !accessible(owner, pet)
                || !D4CCompanions.setVesselAllowed(owner, pet, allowed)) return false;
        D4CPayloads.refreshCompanionCorpse(owner, pet);
        return true;
    }

    static boolean accessible(ServerPlayer owner, LivingEntity pet) {
        String reason;
        if (!owner.isAlive() || owner.isSpectator() || !pet.isAlive() || pet.level() != owner.level()) reason = "unavailable";
        else if (!D4CCompanions.owns(owner, pet)) reason = "not_owner";
        else if (owner.distanceToSqr(pet) > 16.0D) reason = "too_far";
        else if (protectedByTrain(pet) || protectedByTrain(owner)) reason = "serving";
        else if (TimeStopState.shouldFreezeOnServer(owner) || TimeStopState.shouldFreezeOnServer(pet)) reason = "frozen";
        else return true;
        owner.displayClientMessage(Component.translatable(MESSAGE + reason), true);
        return false;
    }

    static void giveOrDrop(ServerPlayer player, ItemStack stack) {
        int free = player.getInventory().getFreeSlot();
        if (free >= 0) {
            player.getInventory().setItem(free, stack);
            return;
        }
        ItemEntity drop = new ItemEntity(player.serverLevel(), player.getX(), player.getY(), player.getZ(), stack);
        drop.setDeltaMovement(Vec3.ZERO);
        drop.setDefaultPickUpDelay();
        if (!player.serverLevel().addFreshEntity(drop)) D4CCorpseEvents.keepUntilInventorySpace(player, stack);
    }

    @SuppressWarnings("unchecked")
    private static void returnUnloadedCurios(ServerPlayer player) {
        var type = NeoForgeRegistries.ATTACHMENT_TYPES.get(ResourceLocation.parse("curios:inventory"));
        if (type == null || !(player.getExistingDataOrNull(type) instanceof INBTSerializable<?> saved)
                || !(saved.serializeNBT(player.registryAccess()) instanceof CompoundTag root)) return;
        var groups = root.getList("Curios", Tag.TAG_COMPOUND);
        for (int i = groups.size() - 1; i >= 0; i--) {
            var group = groups.getCompound(i);
            if (!"saint_corpse".equals(group.getString("Identifier"))) continue;
            var contents = group.getCompound("StacksHandler");
            var items = new java.util.ArrayList<ItemStack>();
            for (String key : java.util.List.of("Stacks", "Cosmetics")) {
                var handler = new ItemStackHandler();
                handler.deserializeNBT(player.registryAccess(), contents.getCompound(key));
                for (int index = 0; index < handler.getSlots(); index++) {
                    var stack = handler.getStackInSlot(index);
                    if (!stack.isEmpty()) items.add(stack);
                }
            }
            groups.remove(i);
            ((INBTSerializable<CompoundTag>) saved).deserializeNBT(player.registryAccess(), root);
            items.forEach(stack -> giveOrDrop(player, stack));
        }
    }

    static void returnLegacyItems(ServerPlayer player) {
        // Curios drains removed slots on deserialization, unless it has no player slots left and exposes no handler.
        CuriosApi.getCuriosInventory(player).ifPresentOrElse(handler -> handler.handleInvalidStacks(),
                () -> returnUnloadedCurios(player));
        var old = player.getExistingDataOrNull(D4CSaintCorpse.LEGACY_SLOTS);
        if (old == null) return;
        player.removeData(D4CSaintCorpse.LEGACY_SLOTS);
        for (ItemStack stack : old.values()) {
            if (!stack.isEmpty()) giveOrDrop(player, stack);
        }
    }
}
