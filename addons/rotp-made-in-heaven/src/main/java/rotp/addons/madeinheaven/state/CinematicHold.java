package rotp.addons.madeinheaven.state;

import rotp.core.api.entity.MobAiPause;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.NeoForgeMod;

/**
 * The world held quiet while the cinematic plays (DESIGN A.1 step 2): every loaded mob's thinking paused, players
 * unhurt and unable to walk, swim or jump, until the arrival's dawn. The 1.16 burst is not run. Spectators and
 * creative players are free to look around.
 */
final class CinematicHold {
    private static final ResourceLocation MOVEMENT = MadeInHeavenAddon.id("universe_hold_movement");
    private static final ResourceLocation SWIM = MadeInHeavenAddon.id("universe_hold_swim");
    private static final ResourceLocation JUMP = MadeInHeavenAddon.id("universe_hold_jump");
    private static final int PAUSE_REFRESH_TICKS = 10;

    private CinematicHold() {}

    static void hold(MinecraftServer server, UniverseSavedData data, long elapsed) {
        data.holdingWorld = true;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isSpectator() || player.isCreative() || data.exemptFromCinematic(player)) {
                release(player);
            }
            else {
                lock(player);
            }
        }
        if (elapsed % PAUSE_REFRESH_TICKS == 0L) {
            for (ServerLevel level : server.getAllLevels()) {
                for (Entity entity : level.getAllEntities()) {
                    if (entity instanceof Mob mob && !data.exemptFromCinematic(mob)) {
                        MobAiPause.pause(mob, PAUSE_REFRESH_TICKS * 2);
                    }
                }
            }
        }
    }

    static void release(MinecraftServer server, UniverseSavedData data) {
        if (!data.holdingWorld) {
            return;
        }
        data.holdingWorld = false;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            release(player);
        }
    }

    static boolean holds(MinecraftServer server) {
        return UniverseSavedData.get(server).holdingWorld;
    }

    static void lock(ServerPlayer player) {
        add(player, Attributes.MOVEMENT_SPEED, MOVEMENT);
        add(player, NeoForgeMod.SWIM_SPEED, SWIM);
        add(player, Attributes.JUMP_STRENGTH, JUMP);
    }

    static void release(ServerPlayer player) {
        remove(player, Attributes.MOVEMENT_SPEED, MOVEMENT);
        remove(player, NeoForgeMod.SWIM_SPEED, SWIM);
        remove(player, Attributes.JUMP_STRENGTH, JUMP);
    }

    static boolean isLocked(ServerPlayer player) {
        AttributeInstance movement = player.getAttribute(Attributes.MOVEMENT_SPEED);
        return movement != null && movement.hasModifier(MOVEMENT);
    }

    private static void add(ServerPlayer player, Holder<Attribute> attribute, ResourceLocation id) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance != null && !instance.hasModifier(id)) {
            instance.addTransientModifier(new AttributeModifier(id, -1.0D,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    private static void remove(ServerPlayer player, Holder<Attribute> attribute, ResourceLocation id) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance != null) {
            instance.removeModifier(id);
        }
    }
}
