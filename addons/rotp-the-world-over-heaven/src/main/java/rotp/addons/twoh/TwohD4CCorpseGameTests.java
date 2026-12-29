package rotp.addons.twoh;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohD4CCorpseGameTests {
    private static final String D4C = "rotp_d4c";
    private static final ResourceLocation HELD_ID = d4cId("held_saint_corpse");
    private static final ResourceLocation TOKEN_ID = d4cId("corpse_token");
    private static final String CLAIM_KEY = "rotp_d4c:corpse_claim";
    private static final int BASE_EROSION_TICKS = 200;
    private static final String CLAIMED_PART_NAME = "TWOH fog transfer witness";
    private static final String CLEARED_PART_NAME = "TWOH removed erosion witness";

    private TwohD4CCorpseGameTests() {}

    @GameTest(template = "empty", batch = "twohD4CCorpse")
    public static void readsTheD4CPublicationBetweenScans(GameTestHelper helper) {
        boolean d4c = ModList.get().isLoaded(D4C);
        AttachmentType<?> held = NeoForgeRegistries.ATTACHMENT_TYPES.get(HELD_ID);
        helper.assertTrue((held != null) == d4c, "D4C presence did not match its held-corpse publication");
        try (OnlinePlayer online = new OnlinePlayer(helper)) {
            ServerPlayer player = online.player;
            PowerClass.STAND.attachGet(player).setStand(TheWorldOverHeavenAddon.TWOH.get());
            var inventory = player.getInventory();
            if (d4c) {
                var heartId = d4cId("saint_corpse_heart");
                inventory.setItem(0, new ItemStack(corpseItem(helper, heartId)));
                postPlayerTick(player, 19);
                helper.assertTrue(player.getExistingDataOrNull(held) == null,
                        "D4C published before its 20-tick boundary");
                assertPower(helper, player, 0, false);

                postPlayerTick(player, 20);
                helper.assertValueEqual(player.getExistingDataOrNull(held), Set.of(heartId), "D4C's first publication");
                assertPower(helper, player, 1, false);

                var leftEye = d4cId("saint_corpse_left_eye");
                var rightEye = d4cId("saint_corpse_right_eye");
                var ears = d4cId("saint_corpse_ears");
                inventory.setItem(1, new ItemStack(corpseItem(helper, leftEye)));
                postPlayerTick(player, 40);
                helper.assertValueEqual(CorpsePower.partIds(player), Set.of(heartId, leftEye), "D4C's one-eye publication");
                assertPower(helper, player, 2, false);
                var armId = d4cId("saint_corpse_left_arm");
                @SuppressWarnings("unchecked")
                var absorbed = (AttachmentType<Set<ResourceLocation>>) NeoForgeRegistries.ATTACHMENT_TYPES.get(
                        d4cId("absorbed_saint_corpse"));
                player.setData(absorbed, Set.of(leftEye));
                postPlayerTick(player, 60);
                helper.assertTrue(player.getExistingDataOrNull(held) instanceof Set<?> sameSide
                                && sameSide.equals(Set.of(heartId, leftEye)),
                        "D4C counted the same eye twice across inventory and absorption");
                assertPower(helper, player, 2, false);
                inventory.setItem(2, new ItemStack(corpseItem(helper, rightEye)));
                inventory.setItem(3, new ItemStack(corpseItem(helper, ears)));
                postPlayerTick(player, 80);
                helper.assertValueEqual(CorpsePower.partIds(player), Set.of(heartId, leftEye, rightEye, ears),
                        "D4C published both independent eye identities");
                assertPower(helper, player, 4, false);
                player.setData(absorbed, Set.of(armId));
                postPlayerTick(player, 100);
                helper.assertTrue(player.getExistingDataOrNull(held) instanceof Set<?> parts && parts.contains(armId)
                                && inventory.items.stream().noneMatch(stack -> stack.is(BuiltInRegistries.ITEM.get(armId))),
                        "D4C did not publish the absorbed arm alongside the carried parts");
                assertPower(helper, player, 5, true);

                boolean enabled = TwohConfig.value(TwohConfig.CORPSE_EMPOWERMENT);
                try {
                    TwohConfig.CORPSE_EMPOWERMENT.set(false);
                    CorpsePower.refresh(player);
                    assertPower(helper, player, 0, false);
                } finally {
                    TwohConfig.CORPSE_EMPOWERMENT.set(enabled);
                }
                player.removeData(absorbed);
                inventory.clearContent();
                verifyCompleteCorpsePublication(helper, player, held);
                inventory.setItem(0, new ItemStack(corpseItem(helper, d4cId("saint_corpse_eye_bundle"))));
                postPlayerTick(player, 160);
                helper.assertValueEqual(CorpsePower.partIds(player), Set.of(leftEye, rightEye),
                        "D4C did not publish both eyes from the eye bundle");
                assertPower(helper, player, 2, false);
                inventory.setItem(0, new ItemStack(corpseItem(helper, d4cId("saint_corpse_eyes"))));
                postPlayerTick(player, 180);
                helper.assertTrue(CorpsePower.partIds(player).isEmpty(), "Inert legacy eyes were published as a part");
                assertPower(helper, player, 0, false);
            }
            else {
                inventory.setItem(0, new ItemStack(Items.BONE));
                postPlayerTick(player, 20);
                assertPower(helper, player, 0, false);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohD4CCorpse")
    public static void splitEyesAndTheirWrappersKeepProtectionTags(GameTestHelper helper) {
        if (ModList.get().isLoaded(D4C)) {
            var parts = TagKey.create(Registries.ITEM, d4cId("saint_corpse_parts"));
            var standProof = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
            var neverGivenLife = TagKey.create(Registries.ITEM,
                    ResourceLocation.fromNamespaceAndPath("jojo_ripples", "never_given_life"));
            var notCreatable = TagKey.create(Registries.ITEM, TheWorldOverHeavenAddon.id("overwrite/not_creatable"));
            for (var name : List.of("saint_corpse_left_eye", "saint_corpse_right_eye", "saint_corpse_eye_bundle",
                    "complete_saint_corpse")) {
                var stack = new ItemStack(corpseItem(helper, d4cId(name)));
                helper.assertTrue(stack.is(parts) && stack.is(standProof) && stack.is(neverGivenLife)
                                && stack.is(notCreatable), "Missing cross-module corpse protection for " + name);
            }
            var obsolete = new ItemStack(corpseItem(helper, d4cId("saint_corpse_eyes")));
            helper.assertFalse(obsolete.is(parts) || obsolete.is(standProof), "Legacy eyes cannot be valid corpse parts");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohD4CCorpse")
    public static void darkEnergyClaimsTheExactPartAndCreditsOneSoulAward(GameTestHelper helper) {
        boolean d4c = ModList.get().isLoaded(D4C);
        var level = helper.getLevel();
        try (OnlinePlayer online = new OnlinePlayer(helper)) {
            ServerPlayer player = online.player;
            helper.assertTrue(level.getServer().getPlayerList().getPlayer(player.getUUID()) == player,
                    "D4C cannot resolve the fixture claimant as an online player");
            StandPower power = PowerClass.STAND.attachGet(player);
            var type = TheWorldOverHeavenAddon.TWOH.get();
            power.setStand(type);
            helper.assertTrue(type.summon(player, power), "Could not summon TWOH for the cast");
            StandEntity stand = power.getSummonedStandEntity();
            helper.assertTrue(stand != null, "TWOH has no summoned entity");
            power.setStamina(power.getMaxStamina());
            assertPower(helper, player, 0, false);

            var press = BufferingState.clickOnly();
            power.getAbility("dark_energy").onKeyPress(level, player, null, InputMethod.CLICK, 0.0F, press);
            var cast = stand.getCurStandAction();
            helper.assertTrue(press.isActionSuccess && cast != null && cast.getPhase() == ActionPhase.WINDUP,
                    "Dark Energy did not enter its windup through the actual ability");

            Item claimedPart = d4c ? corpseItem(helper, d4cId("saint_corpse_spine")) : Items.BONE;
            Item clearedPart = d4c ? corpseItem(helper, d4cId("saint_corpse_ears")) : Items.BONE;
            Zombie claimed = EntityType.ZOMBIE.create(level);
            Zombie cleared = EntityType.ZOMBIE.create(level);
            helper.assertTrue(claimed != null && cleared != null, "Could not create the fog witnesses");
            try {
                Vec3 fieldOrigin = stand.position().add(0, 0.45, 0);
                placeWitness(helper, claimed, fieldOrigin.add(0.6, 0, 0), claimedPart, CLAIMED_PART_NAME);
                placeWitness(helper, cleared, fieldOrigin.add(-0.6, 0, 0), clearedPart, CLEARED_PART_NAME);
                helper.assertTrue(!claimed.getPersistentData().contains(CLAIM_KEY)
                                && !cleared.getPersistentData().contains(CLAIM_KEY),
                        "A fog witness already had a corpse claim before the cast");
                long before = TwohSoulEnergy.get(player);
                long expectedGain = TwohSoulEnergy.killValue(claimed, false);
                helper.assertTrue(expectedGain > 0L, "The fog witness must be worth at least one soul");

                cast.setPhaseStart(ActionPhase.PERFORM);
                cast._tickAction();
                assertTouched(helper, claimed, player, d4c);
                assertTouched(helper, cleared, player, d4c);
                helper.assertValueEqual(TwohSoulEnergy.get(player), before, "Souls immediately after the fog touched");

                var attacker = new TwohMockPlayer(helper);
                PowerClass.STAND.attachGet(attacker).setStand(type);
                Zombie ordinary = EntityType.ZOMBIE.create(level);
                helper.assertTrue(ordinary != null, "Could not create the ordinary kill control");
                try {
                    ordinary.setPos(fieldOrigin.add(0, 0, 4.5));
                    helper.assertTrue(level.addFreshEntity(ordinary), "Could not add the ordinary kill control");
                    long start = TwohSoulEnergy.get(attacker);
                    long ordinaryGain = TwohSoulEnergy.killValue(ordinary, false);
                    helper.assertTrue(ordinaryGain > 0, "Ordinary kill control must pay souls");
                    helper.assertTrue(ordinary.hurt(ordinary.damageSources().playerAttack(attacker), 1000.0F),
                            "The ordinary kill control did not take damage");
                    helper.assertValueEqual(TwohSoulEnergy.get(attacker), start + ordinaryGain,
                            "Finishing player can earn souls from a normal kill");
                } finally {
                    ordinary.discard();
                }
                long otherBefore = TwohSoulEnergy.get(attacker);
                var cause = claimed.damageSources().playerAttack(attacker);
                helper.assertTrue(claimed.hurt(cause, 1000.0F) && claimed.isDeadOrDying(),
                        "The touched holder did not die through native damage");
                helper.assertValueEqual(TwohSoulEnergy.get(player), before + expectedGain, "Soul award on native death");
                assertTransfer(helper, player, claimed, claimedPart, d4c);

                NeoForge.EVENT_BUS.post(new LivingDeathEvent(claimed, cause));
                helper.assertValueEqual(TwohSoulEnergy.get(player), before + expectedGain, "Soul award after death replay");
                helper.assertValueEqual(TwohSoulEnergy.get(attacker), otherBefore, "Finishing player's souls");
                assertTransfer(helper, player, claimed, claimedPart, d4c);

                helper.assertTrue(cleared.removeEffect(TwohErosion.ERODED) && !cleared.hasEffect(TwohErosion.ERODED),
                        "The second witness did not lose its erosion effect");
                helper.assertTrue(!cleared.getPersistentData().contains(CLAIM_KEY),
                        "Native effect removal left an active D4C claim");
                helper.assertTrue(cleared.hurt(cleared.damageSources().generic(), 1000.0F) && cleared.isDeadOrDying(),
                        "The cleared holder did not die through native damage");
                helper.assertValueEqual(TwohSoulEnergy.get(player), before + expectedGain, "Souls after cleared victim died");
                helper.assertTrue(inventoryStacks(player, CLEARED_PART_NAME).isEmpty(),
                        "The cleared victim still transferred its equipment to the claimant");
            }
            finally {
                for (var stack : inventoryStacks(player, CLAIMED_PART_NAME)) {
                    releaseIssuedCorpse(player, stack);
                }
                var nearby = claimed.getBoundingBox().minmax(cleared.getBoundingBox()).inflate(3);
                level.getEntitiesOfClass(ItemEntity.class, nearby, drop -> {
                    String name = drop.getItem().getHoverName().getString();
                    return CLAIMED_PART_NAME.equals(name) || CLEARED_PART_NAME.equals(name);
                }).forEach(ItemEntity::discard);
                claimed.discard();
                cleared.discard();
            }
        }
        helper.succeed();
    }

    private static void verifyCompleteCorpsePublication(GameTestHelper helper, ServerPlayer player, AttachmentType<?> held) {
        var inventory = player.getInventory();
        inventory.setItem(0, new ItemStack(corpseItem(helper, d4cId("complete_saint_corpse"))));
        postPlayerTick(player, 120);
        Object published = player.getExistingDataOrNull(held);
        helper.assertValueEqual(published, TwohCorpsePartIdsGameTests.FULL_CORPSE,
                "D4C did not publish the ten identities of the complete corpse");
        assertPower(helper, player, 10, true);

        inventory.clearContent();
        helper.assertTrue(inventory.isEmpty(), "The publication fixture still has a carried corpse");
        CorpsePower.refresh(player);
        assertPower(helper, player, 10, true);
        helper.assertTrue(player.getExistingDataOrNull(held) == published,
                "TWOH changed the D4C publication while reading it");

        postPlayerTick(player, 140);
        helper.assertTrue(player.getExistingDataOrNull(held) == null,
                "D4C did not remove the empty publication at the next scan");
        assertPower(helper, player, 0, false);
    }

    static void releaseIssuedCorpse(ServerPlayer holder, ItemStack stack) {
        var token = corpseToken(stack);
        if (token == null) return;
        try {
            var type = Class.forName("rotp.addons.d4c.D4CCorpseRegistry");
            var registry = type.getMethod("get", MinecraftServer.class).invoke(null, holder.serverLevel().getServer());
            if (!(boolean) type.getMethod("release", Item.class, UUID.class).invoke(registry, stack.getItem(), token)) {
                throw new IllegalStateException("Could not retire D4C test instance " + token);
            }
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not retire D4C test instance " + token, failure);
        }
    }

    private static UUID corpseToken(ItemStack stack) {
        var component = BuiltInRegistries.DATA_COMPONENT_TYPE.get(TOKEN_ID);
        return component != null && stack.get(component) instanceof UUID token ? token : null;
    }

    private static void postPlayerTick(ServerPlayer player, int tick) {
        player.tickCount = tick;
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
    }

    private static void assertPower(GameTestHelper helper, ServerPlayer player, int parts, boolean full) {
        helper.assertValueEqual(CorpsePower.parts(player), parts, "TWOH corpse part count");
        helper.assertValueEqual(CorpsePower.fullPower(player), full, "TWOH full corpse power");
    }

    private static void placeWitness(GameTestHelper helper, Zombie mob, Vec3 position, Item item, String name) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        mob.moveTo(position.x, position.y, position.z);
        mob.setNoGravity(true);
        mob.setItemSlot(EquipmentSlot.MAINHAND, stack);
        mob.setDropChance(EquipmentSlot.MAINHAND, 2.0F);
        helper.assertTrue(helper.getLevel().addFreshEntity(mob), "Could not place a fog witness");
        mob.removeFreeWill();
        justSaved(mob);
    }

    /** As if a part of the Corpse had just saved this creature: the next deadly blow is a real death. */
    static void justSaved(Mob mob) {
        mob.getPersistentData().putLong("rotp_d4c:corpse_saved_at", mob.getServer().overworld().getGameTime());
    }

    private static void assertTouched(GameTestHelper helper, Zombie mob, ServerPlayer player, boolean d4c) {
        var effect = mob.getEffect(TwohErosion.ERODED);
        helper.assertTrue(effect != null && effect.getDuration() == BASE_EROSION_TICKS,
                "Dark Energy did not touch the witness with zero-part erosion");
        var data = mob.getPersistentData();
        if (d4c) {
            var claim = data.getCompound(CLAIM_KEY);
            helper.assertTrue(data.contains(CLAIM_KEY, Tag.TAG_COMPOUND)
                            && claim.hasUUID("claimant") && player.getUUID().equals(claim.getUUID("claimant"))
                            && claim.contains("until", Tag.TAG_LONG)
                            && claim.getLong("until") == helper.getLevel().getGameTime() + BASE_EROSION_TICKS,
                    "The fog did not publish a live D4C claim for the casting player");
        }
        else {
            helper.assertTrue(!data.contains(CLAIM_KEY), "Dark Energy wrote a D4C claim without D4C loaded");
        }
    }

    private static void assertTransfer(GameTestHelper helper, ServerPlayer player, Zombie holder, Item part, boolean d4c) {
        if (d4c) {
            var delivered = player.getInventory().items.stream().filter(stack -> stack.is(part)).toList();
            var tokenType = BuiltInRegistries.DATA_COMPONENT_TYPE.get(TOKEN_ID);
            helper.assertTrue(delivered.size() == 1 && delivered.getFirst().getCount() == 1
                            && CLAIMED_PART_NAME.equals(delivered.getFirst().getHoverName().getString())
                            && tokenType != null
                            && delivered.getFirst().get(tokenType) instanceof UUID,
                    "D4C did not deliver exactly one named, tokened copy of the holder's part");
            helper.assertTrue(holder.getMainHandItem().isEmpty(), "D4C left the claimed part with the holder");
            var aroundBoth = holder.getBoundingBox().minmax(player.getBoundingBox()).inflate(3);
            helper.assertTrue(helper.getLevel().getEntitiesOfClass(ItemEntity.class, aroundBoth,
                            drop -> drop.getItem().is(part)).isEmpty(),
                    "D4C also dropped a copy of the claimed part");
        }
        else {
            helper.assertTrue(inventoryStacks(player, CLAIMED_PART_NAME).isEmpty(),
                    "A claimant got the mob's equipment without D4C loaded");
        }
    }

    private static List<ItemStack> inventoryStacks(ServerPlayer player, String name) {
        return player.getInventory().items.stream().filter(stack -> !stack.isEmpty()
                && name.equals(stack.getHoverName().getString())).toList();
    }

    private static ResourceLocation d4cId(String path) {
        return ResourceLocation.fromNamespaceAndPath(D4C, path);
    }

    private static Item corpseItem(GameTestHelper helper, ResourceLocation id) {
        helper.assertTrue(BuiltInRegistries.ITEM.containsKey(id), "The installed D4C did not register " + id);
        return BuiltInRegistries.ITEM.get(id);
    }

    static final class OnlinePlayer implements AutoCloseable {
        final ServerPlayer player;
        private final EmbeddedChannel channel;

        OnlinePlayer(GameTestHelper helper) {
            var profile = new GameProfile(UUID.randomUUID(), "TwohFog" + UUID.randomUUID().toString().substring(0, 8));
            var cookie = CommonListenerCookie.createInitial(profile, false);
            var level = helper.getLevel();
            player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            NetworkRegistry.configureMockConnection(connection);
            level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
            player.setGameMode(GameType.SURVIVAL);
            TwohTestIsolation.of(helper).guard(player);
            player.setNoGravity(true);
            BlockPos anchor = helper.absolutePos(BlockPos.ZERO);
            var chunk = new ChunkPos(anchor);
            player.setPos(new Vec3(chunk.getMinBlockX() + 3.5, anchor.getY() + 9, chunk.getMinBlockZ() + 8.5));
        }

        /** What the server sent him, as packets, oldest first. */
        java.util.Queue<Object> sent() {
            return channel.outboundMessages();
        }

        @Override
        public void close() {
            try {
                player.getInventory().clearContent();
                StandPower power = StandPower.get(player);
                if (power != null) {
                    if (power.isSummoned()) {
                        power.getPowerType().forceUnsummon(player, power);
                    }
                    power.setStand(null);
                }
                player.connection.disconnect(Component.literal("TWOH corpse test complete"));
            }
            finally {
                channel.finishAndReleaseAll();
            }
        }
    }
}
