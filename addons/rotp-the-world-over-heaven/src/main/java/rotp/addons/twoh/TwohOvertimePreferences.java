package rotp.addons.twoh;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.fml.common.EventBusSubscriber;
import rotp.addons.twoh.net.OverwritePrefsStatePayload;
import rotp.addons.twoh.net.OverwriteWire.HoldDomain;
import rotp.addons.twoh.net.OverwriteWire.HoldKey;
import rotp.addons.twoh.net.OverwriteWire.RuleForm;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.worldrules.WorldRuleViews;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public record TwohOvertimePreferences(boolean autoOvertime, boolean autoRealmOvertime,
        CompoundTag loadout, boolean marksEnabled, Set<UUID> favorites) {
    private static final TwohOvertimePreferences DEFAULT = new TwohOvertimePreferences(true, true);
    private static final Codec<Set<UUID>> FAVORITES_CODEC = UUIDUtil.CODEC.listOf()
            .xmap(Set::copyOf, List::copyOf);
    private static final Codec<TwohOvertimePreferences> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("autoOvertime", true).forGetter(TwohOvertimePreferences::autoOvertime),
            Codec.BOOL.optionalFieldOf("autoRealmOvertime", true).forGetter(TwohOvertimePreferences::autoRealmOvertime),

            CompoundTag.CODEC.optionalFieldOf("loadout", new CompoundTag()).forGetter(TwohOvertimePreferences::loadout),
            Codec.BOOL.optionalFieldOf("marksEnabled", true).forGetter(TwohOvertimePreferences::marksEnabled),
            FAVORITES_CODEC.optionalFieldOf("favorites", Set.of()).forGetter(TwohOvertimePreferences::favorites)
    ).apply(instance, TwohOvertimePreferences::new));
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.MOD_ID);
    private static final Supplier<AttachmentType<TwohOvertimePreferences>> PREFERENCES =
            ATTACHMENTS.register("overwrite_prefs",
                    () -> AttachmentType.builder(() -> DEFAULT).serialize(CODEC).copyOnDeath().build());

    public TwohOvertimePreferences {
        loadout = loadout.copy();
        favorites = Set.copyOf(favorites);
    }

    public TwohOvertimePreferences(boolean autoOvertime, boolean autoRealmOvertime, CompoundTag loadout) {
        this(autoOvertime, autoRealmOvertime, loadout, true, Set.of());
    }

    public TwohOvertimePreferences(boolean autoOvertime, boolean autoRealmOvertime) {
        this(autoOvertime, autoRealmOvertime, new CompoundTag());
    }

    @Override
    public CompoundTag loadout() {
        return loadout.copy();
    }

    static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    public static TwohOvertimePreferences get(ServerPlayer owner) {
        return owner.getExistingData(PREFERENCES).orElse(DEFAULT);
    }

    public static void update(ServerPlayer owner, boolean autoOvertime, boolean autoRealmOvertime) {
        if (canEdit(owner)) {
            var old = get(owner);
            owner.setData(PREFERENCES, new TwohOvertimePreferences(autoOvertime, autoRealmOvertime,
                    old.loadout, old.marksEnabled, old.favorites));
            syncCurrent(owner);
        }
    }

    public static void setMarksEnabled(ServerPlayer owner, boolean enabled) {
        if (canEdit(owner)) {
            var old = get(owner);
            owner.setData(PREFERENCES, new TwohOvertimePreferences(old.autoOvertime, old.autoRealmOvertime,
                    old.loadout, enabled, old.favorites));
        }
    }

    private static boolean canEdit(ServerPlayer owner) {
        return TwohConfig.enabled() && TheWorldOverHeavenAddon.isTwoh(owner);
    }

    private static final String HOLD_SECONDS = "hold_seconds";

    static boolean supportsHold(HoldKey key) {
        return switch (key.domain()) {
            case OPERATION -> {
                var operation = OverwriteDefinitions.current().operation(key.id());
                yield operation != null && operation.timed();
            }
            case RULE -> {
                var rule = WorldRuleViews.definition(key.id());
                yield rule != null && rule.forms().contains(RuleForm.MAINTAINED);
            }
        };
    }

    int holdSeconds(HoldKey key) {
        return loadout.getCompound(HOLD_SECONDS).getCompound(key.domain().name()).getInt(key.id().toString());
    }

    private Map<HoldKey, Integer> holds() {
        var stored = loadout.getCompound(HOLD_SECONDS);
        var result = new HashMap<HoldKey, Integer>();
        for (var domain : HoldDomain.values()) {
            var group = stored.getCompound(domain.name());
            for (var name : group.getAllKeys()) {
                var id = ResourceLocation.tryParse(name);
                int seconds = group.getInt(name);
                if (id != null && seconds > 0) {
                    var key = new HoldKey(domain, id);
                    if (supportsHold(key)) result.put(key, seconds);
                }
            }
        }
        return result;
    }

    static void setHold(ServerPlayer owner, HoldKey key, int seconds) {
        var loadout = get(owner).loadout();
        var stored = loadout.getCompound(HOLD_SECONDS);
        var group = stored.getCompound(key.domain().name());
        if (seconds == 0) group.remove(key.id().toString());
        else group.putInt(key.id().toString(), seconds);
        if (group.isEmpty()) stored.remove(key.domain().name());
        else stored.put(key.domain().name(), group);
        if (stored.isEmpty()) loadout.remove(HOLD_SECONDS);
        else loadout.put(HOLD_SECONDS, stored);
        setLoadout(owner, loadout);
        syncCurrent(owner);
    }

    static void syncCurrent(ServerPlayer owner) {
        if (TheWorldOverHeavenAddon.isTwoh(owner) && owner.connection != null
                && owner.connection.getConnection().isConnected()
                && owner.connection.hasChannel(OverwritePrefsStatePayload.TYPE)) {
            var prefs = get(owner);
            TwohPayloads.send(owner, new OverwritePrefsStatePayload(
                    prefs.autoOvertime(), prefs.autoRealmOvertime(), prefs.holds()));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) syncCurrent(player);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) syncCurrent(player);
    }

    public static boolean setFavorite(ServerPlayer owner, UUID target, boolean favorite) {
        var old = get(owner);
        if (old.favorites.contains(target) == favorite) {
            return true;
        }
        var favorites = new HashSet<>(old.favorites);
        if (favorite) {
            favorites.add(target);
        }
        else {
            favorites.remove(target);
        }
        owner.setData(PREFERENCES, new TwohOvertimePreferences(old.autoOvertime, old.autoRealmOvertime,
                old.loadout, old.marksEnabled, favorites));
        return true;
    }

    public static void setLoadout(ServerPlayer owner, CompoundTag loadout) {
        var old = get(owner);
        owner.setData(PREFERENCES, new TwohOvertimePreferences(old.autoOvertime, old.autoRealmOvertime,
                loadout, old.marksEnabled, old.favorites));
    }
}
