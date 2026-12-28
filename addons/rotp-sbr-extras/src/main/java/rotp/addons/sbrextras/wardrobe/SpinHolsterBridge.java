package rotp.addons.sbrextras.wardrobe;

import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.core.init.ModItemDataComponents;
import rotp.core.mechanics.clothes.EntityClothesInventory;
import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;

/** A read-only view of Spin equipment. Spin retains all storage and use of the balls. */
public record SpinHolsterBridge(Item holster, Item steel, Item wrecking, Item stone,
        Function<Player, ItemStack> wornHolster) {
    private static final ResourceLocation GYRO = ExtrasAddon.id("gyro_zeppeli");
    private static final EquipmentSlot[] VISIBLE_SLOTS = {
            EquipmentSlot.MAINHAND, EquipmentSlot.FEET, EquipmentSlot.LEGS,
            EquipmentSlot.CHEST, EquipmentSlot.HEAD, EquipmentSlot.OFFHAND
    };
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, ExtrasAddon.MOD_ID);
    // NeoForge supplies the initial snapshot on tracking and clears it with the entity.
    // The owner already has the entire inventory. No serializer or copy on death.
    private static final Supplier<AttachmentType<Balls>> DISPLAY = ATTACHMENTS.register("holster_balls",
            () -> AttachmentType.builder(() -> Balls.EMPTY)
                    .sync((holder, viewer) -> holder != viewer, Balls.CODEC).build());

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        if (ModList.get().isLoaded("rotp_spin")) {
            NeoForge.EVENT_BUS.addListener(SpinHolsterBridge::onPlayerTick);
        }
    }

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) Active.BRIDGE.refresh(player);
    }

    public static View forRender(Player player) {
        return Active.BRIDGE.view(player, player.isLocalPlayer());
    }

    public static ItemStack steelForRender(Ball ball) {
        return ball.steelStack(Active.BRIDGE.steel);
    }

    // Resolve only after item registration. An absent item never matches an empty slot.
    private static final class Active {
        private static final Item BAG = item("gyros_holster");
        private static final boolean CURIOS = BAG != Items.AIR && ModList.get().isLoaded("curios");
        private static final SpinHolsterBridge BRIDGE = new SpinHolsterBridge(BAG, item("steel_ball"),
                item("wrecking_ball"), item("stone_sphere"),
                player -> CURIOS ? CuriosHolster.find(player, BAG) : ItemStack.EMPTY);

        private static Item item(String path) {
            return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("rotp_spin", path))
                    .orElse(Items.AIR);
        }
    }

    public void refresh(ServerPlayer player) {
        Optional<Balls> next = Optional.empty();
        if (wearsShirt(player) && !hasWornHolster(player)) {
            Balls actual = contents(player.getInventory());
            if (!actual.equals(equippedBalls(player))) next = Optional.of(actual);
        }
        if (next.equals(override(player))) return;
        if (next.isEmpty()) player.removeData(DISPLAY);
        else player.setData(DISPLAY, next.get());
    }

    /** An empty pair overrides a visible hand when an earlier, empty inventory holster wins. */
    public static Optional<Balls> override(Player player) {
        return player.getExistingData(DISPLAY);
    }

    public View view(Player player, boolean hasInventory) {
        if (!wearsShirt(player)) return View.NONE;
        // Spin's Curios layer owns the belt, both pockets and their contents, even when empty.
        if (hasWornHolster(player)) return View.WORN;
        Balls balls = hasInventory ? contents(player.getInventory())
                : override(player).orElseGet(() -> equippedBalls(player));
        return balls.equals(Balls.EMPTY) ? View.NONE : new View(false, balls);
    }

    private boolean hasWornHolster(Player player) {
        ItemStack worn = wornHolster.apply(player);
        return !worn.isEmpty() && worn.is(holster);
    }

    private Balls equippedBalls(Player player) {
        for (EquipmentSlot slot : VISIBLE_SLOTS) {
            ItemStack stack = player.getItemBySlot(slot);
            if (!stack.isEmpty() && stack.is(holster)) return inBag(stack);
        }
        return Balls.EMPTY;
    }

    private static boolean wearsShirt(Player player) {
        ItemStack visible = AppearanceLayers.humanView(player).get(ClothesSlotType.CHEST);
        if (visible == null) {
            var clothes = EntityClothesInventory.getExisting(player);
            if (clothes == null) return false;
            visible = clothes.getClothingPiece(ClothesSlotType.CHEST);
        }
        var shirt = visible.get(ModItemDataComponents.CLOTHES_PIECE.get());
        return shirt != null && shirt.getSlot() == ClothesSlotType.CHEST && shirt.getClothesSet().is(GYRO)
                && shirt.getPiece() != null && shirt.getPiece().modelId.location().equals(GYRO);
    }

    private Balls contents(Inventory inventory) {
        // SpinEquipment searches the whole inventory after the worn slot.
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && stack.is(holster)) return inBag(stack);
        }
        Ball right = Ball.EMPTY;
        for (int i = 0; i < Inventory.getSelectionSize(); i++) {
            if (i == inventory.selected) continue;
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty() || !stack.is(steel)) continue;
            Ball ball = steelBall(stack);
            if (right != Ball.EMPTY) return new Balls(right, ball);
            if (stack.getCount() > 1) return new Balls(ball, ball);
            right = ball;
        }
        return right == Ball.EMPTY ? Balls.EMPTY : new Balls(right, Ball.EMPTY);
    }

    private Balls inBag(ItemStack bag) {
        // Match SpinWearableRenderer's first two nonempty entries, not the throw order.
        var slots = bag.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItems().iterator();
        Ball right = slots.hasNext() ? storedBall(slots.next()) : Ball.EMPTY;
        Ball left = slots.hasNext() ? storedBall(slots.next()) : Ball.EMPTY;
        return new Balls(right, left);
    }

    private Ball storedBall(ItemStack stack) {
        if (stack.is(steel)) return steelBall(stack);
        if (stack.is(wrecking)) return Ball.WRECKING;
        if (stack.is(stone)) return Ball.STONE;
        return Ball.EMPTY;
    }

    private static Ball steelBall(ItemStack stack) {
        var dye = stack.get(DataComponents.DYED_COLOR);
        return dye == null ? Ball.STEEL : new Ball(Kind.DYED_STEEL, dye.rgb() & 0xFFFFFF);
    }

    public record View(boolean worn, Balls balls) {
        private static final View WORN = new View(true, Balls.EMPTY);
        private static final View NONE = new View(false, Balls.EMPTY);
    }

    public enum Kind { EMPTY, STEEL, WRECKING, STONE, DYED_STEEL }

    public record Ball(Kind kind, int rgb) {
        public static final Ball EMPTY = new Ball(Kind.EMPTY, 0xFFFFFF);
        public static final Ball STEEL = new Ball(Kind.STEEL, 0xFFFFFF);
        public static final Ball WRECKING = new Ball(Kind.WRECKING, 0xFFFFFF);
        public static final Ball STONE = new Ball(Kind.STONE, 0xFFFFFF);

        // Spin selects the metal texture by absence of dye. White dye is a distinct finish.
        public ItemStack steelStack(Item steel) {
            var display = new ItemStack(steel);
            if (kind == Kind.DYED_STEEL) display.set(DataComponents.DYED_COLOR, new DyedItemColor(rgb, true));
            return display;
        }

        private void encode(FriendlyByteBuf buffer) {
            buffer.writeEnum(kind);
            if (kind == Kind.DYED_STEEL) buffer.writeMedium(rgb);
        }

        private static Ball decode(FriendlyByteBuf buffer) {
            Kind kind = buffer.readEnum(Kind.class);
            return new Ball(kind, kind == Kind.DYED_STEEL ? buffer.readUnsignedMedium() : 0xFFFFFF);
        }
    }

    public record Balls(Ball right, Ball left) {
        public static final Balls EMPTY = new Balls(Ball.EMPTY, Ball.EMPTY);
        public static final StreamCodec<FriendlyByteBuf, Balls> CODEC = StreamCodec.ofMember(
                Balls::encode, buffer -> new Balls(Ball.decode(buffer), Ball.decode(buffer)));

        private void encode(FriendlyByteBuf buffer) {
            right.encode(buffer);
            left.encode(buffer);
        }
    }
}
