package rotp.addons.twoh.client.overwrite.timeflow;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.TwohStands;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.page.SearchQuery;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * The beings the exemption list offers by name, resolved on this client: the caster, what he looked at when the page
 * opened, his marked beings, the players on the server, and any being the table names that none of these is (by a name
 * remembered this session, a loaded entity's, or a short id). A row's UUID is what the server matches. Stands have no
 * rows: a Stand follows its user's rate and exemption (the server's rule), so a Stand looked at or marked offers its
 * user instead.
 */
final class TimeFlowBeings {
    enum Origin { YOU, SIGHT, MARK, PLAYER, LISTED }

    /** {@code stand}: the Stand type when the being is a Stand, drawn with its own head (owner, 2026-11-26). */
    record Being(UUID id, Component name, ResourceLocation type, boolean player, @Nullable PlayerSkin skin,
            @Nullable ResourceLocation stand, Origin origin) {}

    /** Names and kinds seen this session, so a row keeps its name after its being walks out of range. */
    private static final Map<UUID, Being> SEEN = new HashMap<>();
    @Nullable
    private static Being sight;

    private TimeFlowBeings() {}

    /** A new page session: forget the old crosshair and look again. */
    static void newSession() {
        sight = null;
        Minecraft minecraft = Minecraft.getInstance();
        Entity looked = being(minecraft.crosshairPickEntity);
        if (looked != null && !TwohStands.isSelfOrOwnStand(looked)) {
            sight = of(looked, Origin.SIGHT);
            SEEN.put(sight.id(), sight);
        }
    }

    static void forget() {
        SEEN.clear();
        sight = null;
    }

    private static Being of(Entity entity, Origin origin) {
        PlayerSkin skin = null;
        if (entity instanceof Player p) {
            ClientPacketListener connection = Minecraft.getInstance().getConnection();
            PlayerInfo info = connection != null ? connection.getPlayerInfo(p.getUUID()) : null;
            skin = info != null ? info.getSkin() : null;
        }
        ResourceLocation stand = entity instanceof StandEntity s ? s.getStandType() : null;
        return new Being(entity.getUUID(), entity.getDisplayName(), BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()),
                entity instanceof Player, skin, stand, origin);
    }

    /** The rows in their order, each being once, the first place it is found winning; filtered by the search. */
    static List<Being> rows(Set<UUID> listed, SearchQuery query) {
        Minecraft minecraft = Minecraft.getInstance();
        LinkedHashMap<UUID, Being> out = new LinkedHashMap<>();
        if (minecraft.player != null) {
            add(out, of(minecraft.player, Origin.YOU));
        }
        if (sight != null) {
            add(out, sight);
        }
        OwModel.Page page = OwState.page();
        if (page != null && minecraft.level != null) {
            for (OwModel.MarkRow mark : page.marks()) {
                Entity e = being(mark.entityId() >= 0 ? minecraft.level.getEntity(mark.entityId()) : null);
                if (e != null) {
                    add(out, of(e, Origin.MARK));
                }
            }
        }
        ClientPacketListener connection = minecraft.getConnection();
        if (connection != null) {
            List<PlayerInfo> players = new ArrayList<>(connection.getOnlinePlayers());
            players.sort(Comparator.comparing(i -> i.getProfile().getName().toLowerCase(Locale.ROOT)));
            for (PlayerInfo info : players) {
                add(out, new Being(info.getProfile().getId(), Component.literal(info.getProfile().getName()),
                        TimeFlowDraft.PLAYER, true, info.getSkin(), null, Origin.PLAYER));
            }
        }
        for (UUID id : listed) {
            if (!out.containsKey(id)) {
                out.put(id, resolve(id));
            }
        }
        List<Being> shown = new ArrayList<>();
        for (Being b : out.values()) {
            SEEN.putIfAbsent(b.id(), b);
            if (query.isEmpty() || query.matches(b.name().getString(), b.type().toString(),
                    TimeFlowKinds.modName(b.type().getNamespace()))) {
                shown.add(b);
            }
        }
        return shown;
    }

    private static void add(Map<UUID, Being> out, Being b) {
        out.putIfAbsent(b.id(), b);
    }

    /** A Stand stands for its user, whose rate and exemption it follows; any other entity for itself. */
    @Nullable
    private static Entity being(@Nullable Entity entity) {
        return entity instanceof StandEntity stand ? stand.getUser() : entity;
    }

    /** A being the table names: as last seen, a loaded entity, an online player, or its short id. */
    static Being resolve(UUID id) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null) {
            for (Entity e : minecraft.level.entitiesForRendering()) {
                if (e.getUUID().equals(id)) {
                    return of(e, Origin.LISTED);
                }
            }
        }
        ClientPacketListener connection = minecraft.getConnection();
        PlayerInfo info = connection != null ? connection.getPlayerInfo(id) : null;
        if (info != null) {
            return new Being(id, Component.literal(info.getProfile().getName()), TimeFlowDraft.PLAYER, true,
                    info.getSkin(), null, Origin.LISTED);
        }
        Being seen = SEEN.get(id);
        if (seen != null) {
            return new Being(id, seen.name(), seen.type(), seen.player(), seen.skin(), seen.stand(), Origin.LISTED);
        }
        return new Being(id, Component.translatable("gui.rotp_twoh.timeflow.being.unknown",
                id.toString().substring(0, 8)), ResourceLocation.withDefaultNamespace("marker"), false, null, null,
                Origin.LISTED);
    }
}
