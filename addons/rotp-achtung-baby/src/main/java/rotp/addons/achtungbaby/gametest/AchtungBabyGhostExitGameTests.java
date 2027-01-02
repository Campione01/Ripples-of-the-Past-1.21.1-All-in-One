package rotp.addons.achtungbaby.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.UUID;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.achtungbaby.AchtungBabyAddon;
import rotp.addons.achtungbaby.AchtungBabyGameEvents;
import rotp.addons.achtungbaby.AchtungBabyService;
import rotp.addons.achtungbaby.entity.InvisibilityRuneEntity;
import rotp.addons.achtungbaby.state.AchtungBabyState;
import rotp.core.api.world.FinishedChunks;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.resolve.ResolveModeEffect;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandTuning;

/**
 * Ghost mode ends when its move is pressed again, by the packet a client sends. 1.16 let no spectator press anything, so
 * whoever wanted through one wall lost all stamina, was locked out for 20 seconds and could end up inside the wall.
 */
@GameTestHolder(AchtungBabyPerfectInvisibilityGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class AchtungBabyGhostExitGameTests {
    private static final String NAMESPACE = AchtungBabyPerfectInvisibilityGameTests.NAMESPACE;
    private static final short KEY = 9;

    private AchtungBabyGhostExitGameTests() {}

    @GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 60)
    public static void theSameMoveEndsGhostModeAndLeavesTheWall(GameTestHelper helper) {
        Vec3 start = start(helper);
        FakePlayer player = summoner(helper, "ABGhostExit", start);
        StandPower power = StandPower.get(player);
        AchtungBabyState state = AchtungBabyAddon.state(player);
        BlockPos centre = BlockPos.containing(start).above(5);
        long[] generation = {0L};
        press(player, power, AchtungBabyAddon.GHOST_MODE_NAME, InputEventType.PRESS_HOLD, ++generation[0]);
        helper.runAfterDelay(5, () -> {
            try {
                helper.assertTrue(state.ghostMode() && player.isSpectator(), "Setup: Ghost mode did not start");
                send(player, ClAbilityInputPacket.releaseHold(KEY, generation[0]));
                power.tick();
                AchtungBabyGameEvents.onPlayerTick(new PlayerTickEvent.Post(player));
                helper.assertTrue(!power.isSummoned() && state.ghostMode(), "Setup: the ghost's Stand is still out");

                power.recomputeAvailableMoves();
                press(player, power, AchtungBabyAddon.PERFECT_INVISIBILITY_NAME, InputEventType.PRESS_CLICK, ++generation[0]);
                helper.assertTrue(state.ghostMode() && !power.isSummoned() && !state.perfectInvisible(),
                        "A ghost could use another move");

                // A block too thick for any room within reach: back to the last room the ghost passed.
                fill(helper, centre, 3, Blocks.STONE);
                player.setPos(Vec3.atBottomCenterOf(centre));
                float stamina = power.getStamina();
                power.recomputeAvailableMoves();
                press(player, power, AchtungBabyAddon.GHOST_MODE_NAME, InputEventType.PRESS_HOLD, ++generation[0]);
                helper.assertTrue(!state.ghostMode() && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL,
                        "The same move did not end Ghost mode");
                helper.assertTrue(power.getStamina() == stamina && state.ghostPenaltyUntil() == 0L && !power.isSummoned(),
                        "Leaving Ghost mode cost " + (stamina - power.getStamina()) + " stamina, a lockout until "
                                + state.ghostPenaltyUntil() + ", or called the Stand out");
                helper.assertTrue(player.position().distanceTo(start) < 1.0E-3D,
                        "The body was left in the wall, " + player.position().subtract(start) + " from the last room");
                send(player, ClAbilityInputPacket.releaseHold(KEY, generation[0]));

                // A wall one block thick: out on the nearest side of it.
                fill(helper, centre, 3, Blocks.AIR);
                fill(helper, centre, 0, Blocks.STONE);
                helper.assertTrue(AchtungBabyService.toggleGhost(player), "Setup: Ghost mode did not start again");
                player.setPos(Vec3.atBottomCenterOf(centre));
                AchtungBabyService.endGhost(player);
                double moved = player.position().distanceTo(Vec3.atBottomCenterOf(centre));
                helper.assertTrue(helper.getLevel().noCollision(player) && moved > 0.5D && moved <= 2.0D,
                        "Out of a thin wall the body went " + moved + " blocks");

                overLandInTheMaking(helper, player);
            }
            finally {
                close(helper, player, centre);
            }
            helper.succeed();
        });
    }

    // At twice the price a quarter of the bar is asked. An eighth used to pass, and the payment then emptied the bar for nothing.
    @GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 60, batch = "achtung_baby_ghost_price")
    public static void theGhostsPriceIsAskedAsItIsPaid(GameTestHelper helper) {
        Vec3 start = start(helper);
        FakePlayer player = summoner(helper, "ABGhostPrice", start);
        StandPower power = StandPower.get(player);
        AchtungBabyState state = AchtungBabyAddon.state(player);
        BlockPos centre = BlockPos.containing(start).above(5);
        StandTuning tuning = AchtungBabyAddon.ACHTUNG_BABY.get().getTuning();
        JsonObject twice = new JsonObject();
        twice.addProperty(StandTuning.Percent.STAMINA_COSTS.nameInJson, 200);
        tuning.applyConfig(twice);
        float price = power.getMaxStamina() * 0.25F;
        boolean pressed = false;
        try {
            refusedBelow(helper, player, AchtungBabyAddon.GHOST_MODE_NAME, InputEventType.PRESS_HOLD, price);
            helper.assertTrue(!state.ghostMode(), "Ghost mode began with less than the price");

            power.setStamina(price);
            power.recomputeAvailableMoves();
            press(player, power, AchtungBabyAddon.GHOST_MODE_NAME, InputEventType.PRESS_HOLD, 3L);
            pressed = true;
        }
        finally {
            if (!pressed) {
                tuning.restoreDefaults();
                close(helper, player, centre);
            }
        }
        helper.runAfterDelay(5, () -> {
            boolean again = false;
            try {
                helper.assertTrue(state.ghostMode() && power.getStamina() < price * 0.2F,
                        "With the whole price ghost mode " + (state.ghostMode() ? "left " : "did not start, with ")
                                + power.getStamina() + " of " + price);
                send(player, ClAbilityInputPacket.releaseHold(KEY, 3L));
                power.setStamina(0.0F);
                power.recomputeAvailableMoves();
                press(player, power, AchtungBabyAddon.GHOST_MODE_NAME, InputEventType.PRESS_HOLD, 4L);
                helper.assertTrue(!state.ghostMode() && state.ghostPenaltyUntil() == 0L, "Leaving with an empty bar was refused");
                send(player, ClAbilityInputPacket.releaseHold(KEY, 4L));

                power.setStamina(price);
                helper.assertTrue(AchtungBabyService.toggleGhost(player), "Setup: Ghost mode did not start again");
                player.addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE, 600, 1));
                again = true;
            }
            finally {
                if (!again) {
                    tuning.restoreDefaults();
                    close(helper, player, centre);
                }
            }
            upkeep(helper, player, 25, price * 0.8F, () -> {
                try {
                    helper.assertTrue(!state.ghostMode() && state.ghostPenaltyUntil() > 0L && power.getStamina() >= price * 0.8F,
                            "In Resolve with less than the second's price ghost mode " + (state.ghostMode() ? "went on" : "ended")
                                    + ", with " + power.getStamina() + " of " + price + " left");
                }
                finally {
                    tuning.restoreDefaults();
                    close(helper, player, centre);
                }
                helper.succeed();
            });
        });
    }

    // The game does not tick a FakePlayer, but its bar fills up: it is held at this height until the second is asked for.
    private static void upkeep(GameTestHelper helper, FakePlayer player, int ticks, float stamina, Runnable then) {
        if (ticks == 0) {
            then.run();
            return;
        }
        helper.runAfterDelay(1, () -> {
            if (AchtungBabyService.isGhost(player)) {
                StandPower.get(player).setStamina(stamina);
            }
            AchtungBabyGameEvents.onPlayerTick(new PlayerTickEvent.Post(player));
            upkeep(helper, player, ticks - 1, stamina, then);
        });
    }

    @GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 60, batch = "achtung_baby_active_price")
    public static void activeInvisibilitysPriceIsAskedAsItIsPaid(GameTestHelper helper) {
        runePrice(helper, AchtungBabyAddon.ACTIVE_INVISIBILITY_NAME, AchtungBabyService.ACTIVE_STAMINA_FRACTION);
    }

    @GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 60, batch = "achtung_baby_grant_price")
    public static void grantInvisibilitysPriceIsAskedAsItIsPaid(GameTestHelper helper) {
        runePrice(helper, AchtungBabyAddon.GRANT_INVISIBILITY_NAME, AchtungBabyService.GRANT_STAMINA_FRACTION);
    }

    // At twice the price. The plain share used to pass, and the rune then flew for whatever was left in the bar.
    private static void runePrice(GameTestHelper helper, String move, float fraction) {
        Vec3 start = start(helper);
        FakePlayer player = summoner(helper, "ABRunePrice", start);
        StandPower power = StandPower.get(player);
        StandTuning tuning = AchtungBabyAddon.ACHTUNG_BABY.get().getTuning();
        JsonObject twice = new JsonObject();
        twice.addProperty(StandTuning.Percent.STAMINA_COSTS.nameInJson, 200);
        tuning.applyConfig(twice);
        float price = power.getMaxStamina() * fraction * 2.0F;
        Runnable close = () -> {
            tuning.restoreDefaults();
            runes(player).forEach(Entity::discard);
            close(helper, player, BlockPos.containing(start).above(5));
        };
        boolean pressed = false;
        try {
            refusedBelow(helper, player, move, InputEventType.PRESS_CLICK, price);
            power.setStamina(price);
            power.recomputeAvailableMoves();
            press(player, power, move, InputEventType.PRESS_CLICK, 3L);
            pressed = true;
        }
        finally {
            if (!pressed) {
                close.run();
            }
        }
        helper.runAfterDelay(5, () -> {
            try {
                helper.assertTrue(runes(player).size() == 1 && power.getStamina() < price * 0.2F,
                        "With the whole price " + move + " threw " + runes(player).size() + " runes and left "
                                + power.getStamina() + " of " + price);
            }
            finally {
                close.run();
            }
            helper.succeed();
        });
    }

    // At twice the price a tenth of the bar an item. The plain twentieth used to count, and hid twice as many as were paid for.
    @GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 80, batch = "achtung_baby_item_price")
    public static void itemInvisibilityHidesOnlyWhatTheBarPaysFor(GameTestHelper helper) {
        String move = AchtungBabyAddon.ITEM_INVISIBILITY_NAME;
        Vec3 start = start(helper);
        FakePlayer player = summoner(helper, "ABItemPrice", start);
        StandPower power = StandPower.get(player);
        StandTuning tuning = AchtungBabyAddon.ACHTUNG_BABY.get().getTuning();
        JsonObject twice = new JsonObject();
        twice.addProperty(StandTuning.Percent.STAMINA_COSTS.nameInJson, 200);
        tuning.applyConfig(twice);
        float price = power.getMaxStamina() * 0.1F;
        Runnable close = () -> {
            tuning.restoreDefaults();
            close(helper, player, BlockPos.containing(start).above(5));
        };
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND, 10));
        // The bar fills by itself, by far less than the half item left over in each case.
        power.setStamina(price * 0.5F);
        power.recomputeAvailableMoves();
        press(player, power, move, InputEventType.PRESS_CLICK, 1L);
        helper.runAfterDelay(5, () -> {
            boolean passed = false;
            try {
                helper.assertTrue(hidden(player) == 0 && player.getMainHandItem().getCount() == 10
                                && power.getStamina() >= price * 0.5F && !power.isAbilityOnCooldown(move),
                        "With half an item's price " + hidden(player) + " were hidden, " + power.getStamina() + " left and "
                                + power.getAbilityCooldown(move) + " ticks of cooldown begun");
                send(player, ClAbilityInputPacket.releaseHold(KEY, 1L));
                passed = true;
            }
            finally {
                if (!passed) {
                    close.run();
                }
            }
        });
        helper.runAfterDelay(35, () -> {
            power.setStamina(price * 3.5F);
            power.recomputeAvailableMoves();
            press(player, power, move, InputEventType.PRESS_CLICK, 2L);
        });
        helper.runAfterDelay(40, () -> {
            try {
                helper.assertTrue(hidden(player) == 3 && player.getMainHandItem().getCount() == 7
                                && !AchtungBabyService.isInvisible(player.getMainHandItem()) && power.getStamina() < price,
                        "The price of three and a half items hid " + hidden(player) + " and left " + power.getStamina()
                                + ", an item costs " + price);
                helper.assertTrue(power.getAbilityCooldown(move) > 50, "Items were hidden, and the cooldown of 60 ticks stands at "
                        + power.getAbilityCooldown(move));
            }
            finally {
                close.run();
            }
            helper.succeed();
        });
    }

    private static int hidden(FakePlayer player) {
        return player.getInventory().items.stream().filter(AchtungBabyService::isInvisible).mapToInt(ItemStack::getCount).sum();
    }

    private static List<InvisibilityRuneEntity> runes(FakePlayer owner) {
        return owner.serverLevel().getEntitiesOfClass(InvisibilityRuneEntity.class,
                owner.getBoundingBox().inflate(48.0D), rune -> rune.getOwner() == owner);
    }

    // Four fifths of the price, enough for the plain share: refused without Resolve and, as in 1.16, in it.
    private static void refusedBelow(GameTestHelper helper, FakePlayer player, String move, InputEventType type, float price) {
        StandPower power = StandPower.get(player);
        float tooLittle = price * 0.8F;
        for (long generation = 1L; generation <= 2L; generation++) {
            boolean resolve = generation == 2L;
            if (resolve) {
                player.addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE, 600, 1));
                helper.assertTrue(ResolveModeEffect.getResolveEffectLvl(player) >= 0, "Setup: the player is not in Resolve");
            }
            power.setStamina(tooLittle);
            power.recomputeAvailableMoves();
            press(player, power, move, type, generation);
            helper.assertTrue(LivingComponentAction.getCurEntityAction(player, PowerClass.STAND) == null
                            && power.getStamina() == tooLittle && !power.isAbilityOnCooldown(move),
                    "With less than the price, in Resolve: " + resolve + ", " + move + " started, took "
                            + (tooLittle - power.getStamina()) + " or began its cooldown");
            send(player, ClAbilityInputPacket.releaseHold(KEY, generation));
        }
        player.removeEffect(ModStatusEffects.RESOLVE);
    }

    @GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 60)
    public static void aGhostInAWallIsNotGivenBackInLava(GameTestHelper helper) {
        Vec3 start = start(helper);
        FakePlayer player = summoner(helper, "ABGhostLava", start);
        StandPower power = StandPower.get(player);
        AchtungBabyState state = AchtungBabyAddon.state(player);
        BlockPos centre = BlockPos.containing(start).above(5);
        Vec3 inTheWall = Vec3.atBottomCenterOf(centre);
        BlockPos alcove = centre.west(2);
        press(player, power, AchtungBabyAddon.GHOST_MODE_NAME, InputEventType.PRESS_HOLD, 1L);
        helper.runAfterDelay(5, () -> {
            try {
                helper.assertTrue(state.ghostMode(), "Setup: Ghost mode did not start");
                send(player, ClAbilityInputPacket.releaseHold(KEY, 1L));
                fill(helper, centre, 3, Blocks.STONE);
                twoHigh(helper, centre.east(), Blocks.LAVA);
                twoHigh(helper, alcove, Blocks.AIR);
                player.setPos(inTheWall);
                power.recomputeAvailableMoves();
                press(player, power, AchtungBabyAddon.GHOST_MODE_NAME, InputEventType.PRESS_HOLD, 2L);
                helper.assertTrue(!state.ghostMode() && player.position().distanceTo(Vec3.atBottomCenterOf(alcove)) < 1.0E-3D,
                        "Beside lava one block off and a dry alcove two blocks off the body went "
                                + player.position().subtract(inTheWall));
                send(player, ClAbilityInputPacket.releaseHold(KEY, 2L));

                // The last room the ghost passed has filled with lava since.
                power.setStamina(power.getMaxStamina());
                helper.assertTrue(AchtungBabyService.toggleGhost(player), "Setup: Ghost mode did not start again");
                twoHigh(helper, alcove, Blocks.LAVA);
                player.setPos(inTheWall);
                AchtungBabyService.endGhost(player);
                helper.assertTrue(player.position().distanceTo(inTheWall) < 1.0E-3D,
                        "With lava in every room the body went " + player.position().subtract(inTheWall));
            }
            finally {
                close(helper, player, centre);
            }
            helper.succeed();
        });
    }

    private static Vec3 start(GameTestHelper helper) {
        return Vec3.atBottomCenterOf(BlockPos.containing(
                AchtungBabyPerfectInvisibilityGameTests.insideOriginChunk(helper, new Vec3(0.5D, 6.0D, 0.5D), 4.0D)));
    }

    private static FakePlayer summoner(GameTestHelper helper, String name, Vec3 at) {
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
        player.setPos(at);
        player.setNoGravity(true);
        helper.getLevel().addNewPlayer(player);
        player.setGameMode(GameType.SURVIVAL);
        StandPower power = PowerClass.STAND.attachGet(player);
        power.setStand(AchtungBabyAddon.ACHTUNG_BABY.get());
        power.setStamina(power.getMaxStamina());
        helper.assertTrue(AchtungBabyAddon.ACHTUNG_BABY.get().summon(player, power), "Setup: the Stand was not summoned");
        power.getSummonedStandEntity().summonLockTicks = 0;
        return player;
    }

    private static void close(GameTestHelper helper, FakePlayer player, BlockPos centre) {
        fill(helper, centre, 3, Blocks.AIR);
        AchtungBabyService.endGhost(player);
        StandPower power = StandPower.get(player);
        if (power.isSummoned()) {
            AchtungBabyAddon.ACHTUNG_BABY.get().forceUnsummon(player, power);
        }
        helper.getLevel().removePlayerImmediately(player, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
    }

    private static void twoHigh(GameTestHelper helper, BlockPos feet, Block block) {
        fill(helper, feet, 0, block);
        fill(helper, feet.above(), 0, block);
    }

    // A ghost is faster than the land. Its own chunk is loaded by whatever moves it (Entity.setPosRaw), so what the server
    // could wait for is the chunk beside it, which its body reaches into here.
    private static void overLandInTheMaking(GameTestHelper helper, FakePlayer player) {
        ServerLevel level = helper.getLevel();
        Vec3 room = player.position();
        BlockPos edge = new BlockPos(3_000_015, player.getBlockY(), 3_000_008);
        BlockPos next = edge.east();
        ChunkPos beside = new ChunkPos(next);
        helper.assertTrue(AchtungBabyService.toggleGhost(player), "Setup: Ghost mode did not start over new land");
        player.setPos(edge.getX() + 0.9D, edge.getY(), edge.getZ() + 0.5D);
        // Not setChunkForced, which waits for the finished chunk itself.
        level.getChunkSource().addRegionTicket(TicketType.FORCED, beside, 0, beside);
        try {
            // Asks for the land of a new ticket, as the next tick would.
            level.getChunkSource().pollTask();
            helper.assertTrue(FinishedChunks.isReady(level, edge) && level.isLoaded(next) && !FinishedChunks.isReady(level, next),
                    "Setup: the ghost's own land is finished " + FinishedChunks.isReady(level, edge) + ", that beside it asked for "
                            + level.isLoaded(next) + " and finished " + FinishedChunks.isReady(level, next));
            AchtungBabyGameEvents.onPlayerTick(new PlayerTickEvent.Post(player));
            helper.assertTrue(!FinishedChunks.isReady(level, next), "The ghost's tick waited until the land was made");
            helper.assertTrue(room.equals(AchtungBabyAddon.state(player).ghostRoom(level.dimension())),
                    "A place that reaches into land in the making passes for known room");
            AchtungBabyService.endGhost(player);
            helper.assertTrue(!FinishedChunks.isReady(level, next), "The end of Ghost mode waited until the land was made");
            helper.assertTrue(player.getBoundingBox().maxX < next.getX() && level.noCollision(player),
                    "The body was not put on finished land, but at " + player.position());
        }
        finally {
            player.setPos(room);
            level.getChunkSource().removeRegionTicket(TicketType.FORCED, beside, 0, beside);
        }
    }

    private static void fill(GameTestHelper helper, BlockPos centre, int radius, Block block) {
        BlockPos.betweenClosed(centre.offset(-radius, -radius, -radius), centre.offset(radius, radius, radius))
                .forEach(pos -> helper.getLevel().setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS));
    }

    private static void press(FakePlayer player, StandPower power, String move, InputEventType type, long generation) {
        send(player, ClAbilityInputPacket.keyPress(KEY, generation, player, power.getAbility(move), type, 0.0F));
    }

    private static void send(FakePlayer player, ClAbilityInputPacket packet) {
        IPayloadContext context = (IPayloadContext) Proxy.newProxyInstance(
                IPayloadContext.class.getClassLoader(), new Class<?>[] {IPayloadContext.class}, (proxy, method, args) -> {
                    if (method.getName().equals("player")) {
                        return player;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess());
        try {
            // The handler's constructor assigns the packet's static type; the registered one is put back.
            Field typeField = ClAbilityInputPacket.class.getDeclaredField("type");
            typeField.setAccessible(true);
            Object registered = typeField.get(null);
            try {
                var handler = new ClAbilityInputPacket.Handler(packet.type().id());
                handler.encode(packet, buffer);
                handler.handle(handler.decode(buffer), context);
            }
            finally {
                typeField.set(null, registered);
            }
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException("The ability packet's type cannot be kept", e);
        }
        finally {
            buffer.release();
        }
    }
}
