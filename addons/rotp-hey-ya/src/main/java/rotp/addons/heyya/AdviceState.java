package rotp.addons.heyya;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.core.api.creature.CreatureBonds;

/** The recipient owns each channel. Store durable identities, never tracking IDs or a reference to the sender. */
final class AdviceState {
    static final String MARK = "AdviceMark";
    static final String WHISPER = "AdviceWhisper";
    static final String CHEER = "AdviceCheer";

    private AdviceState() {}

    static CompoundTag current(LivingEntity recipient, String slot) {
        CompoundTag value = HeyYaWrite.peek(recipient).getCompound(slot);
        return value.getLong("Until") > recipient.level().getGameTime() ? value : new CompoundTag();
    }

    static CompoundTag identity(LivingEntity recipient, @Nullable LivingEntity source) {
        CompoundTag value = new CompoundTag();
        value.putString("World", recipient.level().dimension().location().toString());
        if (source != null) {
            value.putUUID("Source", source.getUUID());
            var bond = CreatureBonds.bondOf(source);
            if (bond != null) {
                value.putUUID("Owner", bond.owner());
                value.putString("Bond", bond.source().toString());
            }
        }
        return value;
    }

    static boolean related(LivingEntity recipient, CompoundTag value) {
        if (!value.hasUUID("Source") || !value.hasUUID("Owner")
                || !(((ServerLevel) recipient.level()).getEntity(value.getUUID("Source")) instanceof Mob mob)
                || !mob.isAlive()) return false;
        var bond = CreatureBonds.bondOf(mob);
        return bond != null && bond.owner().equals(value.getUUID("Owner"))
                && bond.source().toString().equals(value.getString("Bond"))
                && (recipient == mob || CreatureBonds.relationUnder(bond, mob, recipient).isFriendly());
    }

    private static void remember(LivingEntity recipient, String slot, CompoundTag value, int ticks) {
        long now = recipient.level().getGameTime();
        value.putUUID("Generation", UUID.randomUUID());
        value.putLong("Start", now);
        value.putLong("Until", now + ticks);
        HeyYaWrite.data(recipient).put(slot, value);
    }

    static void cheered(LivingEntity source, LivingEntity recipient, long now) {
        if (source == recipient && !CreatureBonds.isBonded(source)) return;
        recipient.setData(HeyYaMod.ALLY_CHEER_UNTIL, now + 160);
        remember(recipient, CHEER, identity(recipient, source), 160);
    }

    static void whispered(ServerPlayer recipient, String key) {
        var value = identity(recipient, null);
        value.putString("Key", key);
        remember(recipient, WHISPER, value, 60);
        publish(recipient, WHISPER, value);
    }

    static void marked(ServerPlayer recipient, @Nullable BlockPos block, @Nullable Entity entity,
            @Nullable LivingEntity source) {
        CompoundTag value = mark(recipient, block, entity, source);
        if (value.isEmpty()) HeyYaWrite.peek(recipient).remove(MARK);
        else remember(recipient, MARK, value, 120);
        publish(recipient, MARK, value);
    }

    static CompoundTag mark(ServerPlayer recipient, @Nullable BlockPos block, @Nullable Entity entity,
            @Nullable LivingEntity source) {
        if (block == null && entity == null) return new CompoundTag();
        CompoundTag value = identity(recipient, source);
        if (entity != null) value.putUUID("Contact", entity.getUUID());
        else {
            var chunk = recipient.serverLevel().getChunkSource().getChunkNow(block.getX() >> 4, block.getZ() >> 4);
            if (chunk == null) return new CompoundTag();
            value.putLong("Block", block.asLong());
            value.putString("Kind", BuiltInRegistries.BLOCK.getKey(chunk.getBlockState(block).getBlock()).toString());
        }
        return value;
    }

    static boolean validMark(ServerPlayer recipient, CompoundTag value) {
        int range = Foresight.radius(recipient) * Foresight.radius(recipient);
        if (value.hasUUID("Contact")) {
            Entity contact = recipient.serverLevel().getEntity(value.getUUID("Contact"));
            return contact != null && Foresight.validContact(contact) && recipient.distanceToSqr(contact) <= range
                    && !recipient.isAlliedTo(contact);
        }
        if (!value.contains("Block")) return false;
        BlockPos pos = BlockPos.of(value.getLong("Block"));
        if (recipient.blockPosition().distSqr(pos) > range) return false;
        var chunk = recipient.serverLevel().getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return false;
        var state = chunk.getBlockState(pos);
        if (!value.getString("Kind").equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString())) return false;
        return Foresight.rareOre(state)
                || chunk.getBlockEntity(pos) instanceof ChestBlockEntity chest && chest.getLootTable() != null;
    }

    static boolean publish(LivingEntity target, String slot, CompoundTag value) {
        boolean visible = !value.isEmpty() && !value.getBoolean("Cleared");
        long until = visible ? value.getLong("Until") : 0;
        if (slot.equals(CHEER)) {
            if (!WindowEffects.borrowed(target, until)) return false;
            if (visible) target.setData(HeyYaMod.ALLY_CHEER_UNTIL, until);
            else target.removeData(HeyYaMod.ALLY_CHEER_UNTIL);
            return true;
        }
        ServerPlayer player = (ServerPlayer) target;
        if (slot.equals(WHISPER)) {
            if (player.connection != null) PacketDistributor.sendToPlayer(player, new WhisperPayload(player.getUUID(),
                    player.level().dimension().location(), visible ? value.getUUID("Generation") : Util.NIL_UUID,
                    visible ? value.getString("Key") : "", until));
            return true;
        }
        BlockPos block = visible && value.contains("Block") ? BlockPos.of(value.getLong("Block")) : null;
        Entity contact = visible && value.hasUUID("Contact")
                ? player.serverLevel().getEntity(value.getUUID("Contact")) : null;
        ForesightPayload.publish(player, block, contact, value.hasUUID("Source"), value.getLong("Start"),
                until, value.getBoolean("Written"));
        return true;
    }
}
