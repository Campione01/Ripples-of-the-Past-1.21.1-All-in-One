package rotp.addons.twoh;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.CorpsePowerPayload;
import rotp.addons.twoh.net.StandFullPowerPayload;

public final class CorpsePower {
    private static final ResourceLocation HELD = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "held_saint_corpse");
    private static final ResourceLocation ABSORBED = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "absorbed_saint_corpse");
    private static final ResourceLocation COMPLETE = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "complete_saint_corpse");
    private static final TagKey<Item> PARTS = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_parts"));
    public static final ResourceLocation LEFT_EYE = d4cPart("left_eye");
    public static final ResourceLocation RIGHT_EYE = d4cPart("right_eye");
    // In wire bit order. The left eye inherits bit 1; the right eye uses the next free bit.
    public static final List<ResourceLocation> PART_IDS = List.of(
            d4cPart("ears"), LEFT_EYE, d4cPart("head"), d4cPart("heart"), d4cPart("left_arm"),
            d4cPart("right_arm"), d4cPart("legs"), d4cPart("thorax"), d4cPart("spine"), RIGHT_EYE);
    public static final int PART_COUNT = PART_IDS.size();
    private static final Set<ResourceLocation> ALL_PARTS = Set.copyOf(PART_IDS);
    private static final Snapshot EMPTY = new Snapshot(Set.of(), 0, false);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.MOD_ID);
    private static final Supplier<AttachmentType<Snapshot>> POWER =
            ATTACHMENTS.register("corpse_power", () -> AttachmentType.builder(() -> EMPTY).build());

    private CorpsePower() {}

    static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        // D4C publishes its held set at normal priority on this same tick.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, CorpsePower::tick);
        NeoForge.EVENT_BUS.addListener(CorpsePower::startTracking);
    }

    private static ResourceLocation d4cPart(String name) {
        return ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_" + name);
    }

    /** The server's last held-part snapshot, independent of the damage-bonus setting. */
    public static Set<ResourceLocation> partIds(LivingEntity holder) {
        return snapshot(holder).partIds();
    }

    public static Set<ResourceLocation> allPartIds() {
        return ALL_PARTS;
    }

    public static boolean hasAll(LivingEntity holder) {
        return partIds(holder).containsAll(ALL_PARTS);
    }

    /** Absorbed originals only. Carried and worn parts use the separate held snapshot. */
    public static int absorbedParts(LivingEntity holder) {
        var attachment = NeoForgeRegistries.ATTACHMENT_TYPES.get(ABSORBED);
        var ids = attachmentParts(attachment == null ? null : holder.getExistingDataOrNull(attachment));
        return (int) ids.stream().filter(ALL_PARTS::contains).count();
    }

    public static boolean hasAbsorbedPublication() {
        return NeoForgeRegistries.ATTACHMENT_TYPES.get(ABSORBED) != null;
    }

    public static int parts(LivingEntity holder) {
        return snapshot(holder).parts();
    }

    public static boolean fullPower(LivingEntity holder) {
        return snapshot(holder).fullPower();
    }

    static double scaled(LivingEntity holder, double base, double perPart) {
        return base + perPart * parts(holder) * TwohConfig.value(TwohConfig.CORPSE_POWER_SCALE);
    }

    static boolean hasD4cPublication() {
        return NeoForgeRegistries.ATTACHMENT_TYPES.get(HELD) != null;
    }

    private static Snapshot snapshot(LivingEntity holder) {
        return holder.getExistingData(POWER).orElse(EMPTY);
    }

    private static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer holder && holder.tickCount % 20 == 0) {
            refresh(holder);
        }
    }

    static void refresh(ServerPlayer holder) {
        var told = holder.getExistingData(POWER);
        Snapshot previous = told.orElse(EMPTY);
        boolean twoh = TheWorldOverHeavenAddon.isTwoh(holder);
        var ids = twoh ? readHeldParts(holder) : Set.<ResourceLocation>of();
        int parts = twoh && TwohConfig.value(TwohConfig.CORPSE_EMPOWERMENT) ? ids.size() : 0;
        var next = new Snapshot(ids, parts, parts >= TwohConfig.value(TwohConfig.FULL_POWER_PARTS));
        boolean linked = hasLiveChannel(holder);
        if (next.equals(previous)) {
            if (told.isEmpty()) {
                // The client keeps quiet about the first value after login (the parts he came in with). Coming in
                // with none, he hears that too, or the first part he gains would pass for one he came in with.
                holder.setData(POWER, next);
                if (linked && holder.connection.hasChannel(CorpsePowerPayload.TYPE)) {
                    TwohPayloads.send(holder, new CorpsePowerPayload(0, false, 0));
                }
            }
            return;
        }
        holder.setData(POWER, next);
        if (!linked) {
            return;
        }
        if (twoh || !previous.partIds().isEmpty() || previous.parts() != next.parts()) {
            TwohPayloads.send(holder, new CorpsePowerPayload(parts, next.fullPower(),
                    CorpsePowerPayload.maskOf(next.partIds())));
            TwohPayloads.send(holder, rotp.addons.twoh.overwrite.limits.CorpseLimitsPayload.forPlayer(holder));
        }
        if (previous.fullPower() != next.fullPower()) {
            TwohPayloads.broadcast(holder, new StandFullPowerPayload(holder.getId(), next.fullPower()));
        }
    }

    /** A fake player's connection has no channel behind it: hasChannel throws there and nobody is listening. */
    private static boolean hasLiveChannel(ServerPlayer player) {
        return player.connection != null && player.connection.getConnection().isConnected();
    }

    private static void startTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer tracker && event.getTarget() instanceof ServerPlayer holder
                && TheWorldOverHeavenAddon.isTwoh(holder)) {
            TwohPayloads.send(tracker, new StandFullPowerPayload(holder.getId(), fullPower(holder)));
        }
    }

    private static Set<ResourceLocation> readHeldParts(ServerPlayer holder) {
        var publication = NeoForgeRegistries.ATTACHMENT_TYPES.get(HELD);
        if (publication != null) {
            // D4C omits the attachment when the published set is empty.
            return normalize(attachmentParts(holder.getExistingDataOrNull(publication)));
        }

        var absorbed = NeoForgeRegistries.ATTACHMENT_TYPES.get(ABSORBED);
        var ids = new HashSet<>(attachmentParts(absorbed == null ? null : holder.getExistingDataOrNull(absorbed)));
        var inventory = holder.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (COMPLETE.equals(id)) {
                return ALL_PARTS;
            }
            if (stack.is(PARTS)) {
                ids.add(id);
            }
        }
        return normalize(ids);
    }

    private static Set<ResourceLocation> normalize(Set<ResourceLocation> ids) {
        return ids.contains(COMPLETE) ? ALL_PARTS
                : ids.stream().filter(ALL_PARTS::contains).collect(Collectors.toUnmodifiableSet());
    }

    private static Set<ResourceLocation> attachmentParts(Object value) {
        if (!(value instanceof Set<?> parts) || parts.isEmpty()) {
            return Set.of();
        }
        Set<ResourceLocation> ids = new HashSet<>();
        for (Object part : parts) {
            if (part instanceof ResourceLocation id) {
                ids.add(id);
            }
        }
        return ids;
    }

    private record Snapshot(Set<ResourceLocation> partIds, int parts, boolean fullPower) {}
}
