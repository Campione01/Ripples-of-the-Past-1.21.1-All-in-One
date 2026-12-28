package rotp.addons.twoh.overwrite.conversion.body;

import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/** Mining a walking block, as fast and with the same tools as the block in the world, and with the same drops. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class BodyMining {
    /** How often the game lets a block that is being mined sound. */
    public static final int SOUND_EVERY_TICKS = 4;
    private static final int CRACKS = 10;
    /** As far beyond his reach as the game lets a player go on with a block. */
    private static final double REACH_SLACK_BLOCKS = 1;
    /** Seen by everybody near it, and gone with the world. */
    private static final AttachmentType<Integer> CRACK = AttachmentType.<Integer>builder(() -> -1).sync(ByteBufCodecs.VAR_INT).build();

    private BodyMining() {}

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.id("walking_block_cracks"), () -> CRACK);
    }

    /** How far the cracks in this being have come, 0 to 9; -1 without any. Both sides. */
    public static int cracks(Entity being) {
        Integer stage = being.getExistingDataOrNull(CRACK);
        return stage == null ? -1 : stage;
    }

    /** Whether a hand gets hold of this at all: a fluid runs through the fingers. Both sides. */
    public static boolean isMinable(BlockState block) {
        return !(block.getBlock() instanceof LiquidBlock);
    }

    /** Whether he reaches this body as he reaches a block of the world that he is already at. Both sides. */
    public static boolean isInReach(Player player, WalkingBody body) {
        return body.box().distanceToSqr(player.getEyePosition()) < Mth.square(player.blockInteractionRange() + REACH_SLACK_BLOCKS);
    }

    static void press(ServerPlayer player, BodyDigPayload press) {
        Entity target = player.level().getEntity(press.body());
        WalkingBody body = target == null ? null : Walkers.bodyOf(target);
        if (body == null) return;
        if (!press.digging()) {
            body.miners.remove(player);
            showCracks(body);
        }
        else if (!body.miners.containsKey(player) && reaches(player, body) && CommonHooks.onPlayerAttackTarget(player, body.being)) {
            body.miners.put(player, 0F);
            dig(player, body);
            showCracks(body);
        }
    }

    /** One tick of everybody who is at it. */
    static void goOn(WalkingBody body) {
        if (body.miners.isEmpty()) return;
        for (ServerPlayer miner : body.miners.keySet().toArray(ServerPlayer[]::new)) {
            if (reaches(miner, body)) dig(miner, body);
            else body.miners.remove(miner);
        }
        showCracks(body);
    }

    private static boolean reaches(ServerPlayer player, WalkingBody body) {
        return body.isThere() && !body.isInWorld() && body.being != player
                && player.isAlive() && !player.isRemoved() && player.level() == body.being.level()
                && player.getAbilities().mayBuild && !(body.being instanceof Player other && !player.canHarmPlayer(other))
                && isMinable(body.block()) && isInReach(player, body)
                && player.getMainHandItem().getItem().canAttackBlock(body.block(), player.level(), body.cell(), player);
    }

    private static void dig(ServerPlayer player, WalkingBody body) {
        ServerLevel level = player.serverLevel();
        BlockPos cell = body.cell();
        BlockState block = body.block();
        float done = player.getAbilities().instabuild ? 1 : body.miners.get(player) + block.getDestroyProgress(player, level, cell);
        if (done >= 1) {
            body.miners.clear();
            breakBy(player, body, level, cell);
            return;
        }
        body.miners.put(player, done);
        // His own client lets him hear it at once.
        if ((level.getGameTime() + body.being.getId()) % SOUND_EVERY_TICKS == 0) {
            SoundType sound = block.getSoundType(level, cell, player);
            level.playSound(player, body.being.getX(), body.being.getY(), body.being.getZ(), sound.getHitSound(), SoundSource.BLOCKS,
                    (sound.getVolume() + 1) / 8, sound.getPitch() * 0.5F);
        }
    }

    /** As ServerPlayerGameMode.destroyBlock does with a block of the world. */
    private static void breakBy(ServerPlayer player, WalkingBody body, ServerLevel level, BlockPos cell) {
        ItemStack tool = player.getMainHandItem();
        ItemStack before = tool.copy();
        BodyCell.act(body, cell, player.damageSources().playerAttack(player), () -> {
            BlockState block = body.block().getBlock().playerWillDestroy(level, cell, body.block(), player);
            // The game tells everybody but him, whose client breaks the blocks of the world by itself.
            player.connection.send(new ClientboundLevelEventPacket(LevelEvent.PARTICLES_DESTROY_BLOCK, cell, Block.getId(block), false));
            boolean creative = player.getAbilities().instabuild;
            boolean harvests = !creative && block.canHarvestBlock(level, cell, player);
            if (!creative) tool.mineBlock(level, block, cell, player);
            body.brokenAloud = block.onDestroyedByPlayer(level, cell, player, harvests, level.getFluidState(cell));
            if (body.brokenAloud) {
                block.getBlock().destroy(level, cell, block);
                if (harvests) {
                    block.getBlock().playerDestroy(level, player, cell, block, null, before);
                    // It is the head that gives a bed.
                    body.parts().stream().skip(1)
                            .forEach(half -> Block.dropResources(half.state(), level, cell, null, player, before));
                }
            }
            if (tool.isEmpty() && !before.isEmpty()) EventHooks.onPlayerDestroyItem(player, before, InteractionHand.MAIN_HAND);
        });
    }

    private static void showCracks(WalkingBody body) {
        float most = 0;
        for (Map.Entry<ServerPlayer, Float> miner : body.miners.entrySet()) most = Math.max(most, miner.getValue());
        int stage = body.miners.isEmpty() ? -1 : Math.min(CRACKS - 1, (int) (most * CRACKS));
        if (stage == cracks(body.being)) return;
        if (stage < 0) body.being.removeData(CRACK);
        else body.being.setData(CRACK, stage);
    }
}
