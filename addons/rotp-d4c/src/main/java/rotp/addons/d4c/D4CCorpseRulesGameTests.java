package rotp.addons.d4c;

import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.d4c.network.AbsorbCompanionCorpsePayload;
import rotp.addons.d4c.network.OpenCorpsePanelRequestPayload;
import rotp.addons.d4c.network.OpenOwnCorpsePayload;
import rotp.addons.d4c.network.ExtractCorpsePartPayload;
import rotp.addons.d4c.network.ExtractCompanionCorpsePartPayload;
import rotp.addons.d4c.network.OpenCompanionCorpsePayload;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.addons.d4c.entity.D4CCorpseRemainsEntity;
import top.theillusivec4.curios.api.CuriosApi;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseRulesGameTests {
    private static final String BATCH = "d4c_corpse_r774_rules";
    private static final Vec3 OWNER = new Vec3(1.5D, 2.0D, 1.5D);
    private static final Vec3 CLAIMANT = new Vec3(6.5D, 2.0D, 1.5D);

    private D4CCorpseRulesGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void keepInventoryRetainsCarriedAndAbsorbed(GameTestHelper helper) {
        withKeepInventory(helper, true, registry -> {
            try (var owner = recording(helper, "CorpseKeep", OWNER);
                    var claimant = recording(helper, "CorpseClaim", CLAIMANT)) {
                ServerPlayer player = owner.player;
                Item heart = D4CAddon.SAINT_CORPSE_HEART.get();
                Item ears = D4CAddon.SAINT_CORPSE_EARS.get();
                Item spine = D4CAddon.SAINT_CORPSE_SPINE.get();
                Item leftEye = D4CAddon.SAINT_CORPSE_LEFT_EYE.get();
                Item arm = D4CAddon.SAINT_CORPSE_RIGHT_ARM.get();
                ItemStack carried = new ItemStack(heart);
                ItemStack cursor = new ItemStack(arm);
                player.containerMenu.setCarried(cursor);
                player.getInventory().setItem(0, carried);
                player.getInventory().setItem(1, new ItemStack(spine));
                player.getInventory().setItem(2, new ItemStack(ears));
                helper.assertTrue(D4CCorpseEvents.absorb(player, new ItemStack(leftEye)).isEmpty(),
                        "The eye must start absorbed");
                D4CCorpseEvents.scan(player);
                UUID cursorToken = cursor.get(D4CSaintCorpse.TOKEN.get());
                writeClaim(player, claimant.player);

                die(player);
                helper.assertTrue(player.getInventory().getItem(0).is(heart) && player.getInventory().getItem(2).is(ears)
                                && player.getInventory().getItem(1).is(spine)
                                && D4CSaintCorpse.hasAbsorbed(player, leftEye),
                        "keepInventory must retain every corpse position");
                helper.assertTrue(claimant.player.getInventory().items.stream().noneMatch(D4CSaintCorpse::isCorpse)
                                && corpseDrops(player).isEmpty()
                                && remains(player).isEmpty(),
                        "keepInventory must resolve before the valid erosion claim and drops");
                var restored = D4CCorpseTestPlayers.silent(helper, "CorpseRespawn", OWNER);
                restored.restoreFrom(player, false);
                D4CCorpseEvents.onRespawn(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerRespawnEvent(
                        restored, false));
                helper.assertTrue(cursorToken != null && restored.getInventory().contains(stack -> stack.is(arm)
                                && cursorToken.equals(stack.get(D4CSaintCorpse.TOKEN.get()))),
                        "The extracted cursor part must keep its UUID at respawn");
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void deathDropsAnAbsorbedUuidOnceAndProtectsIt(GameTestHelper helper) {
        withKeepInventory(helper, false, registry -> {
            try (var owner = recording(helper, "CorpseDrop", OWNER)) {
                ServerPlayer player = owner.player;
                Item part = D4CAddon.SAINT_CORPSE_THORAX.get();
                double before = player.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
                D4CCorpseEvents.absorb(player, new ItemStack(part));
                UUID token = registry.body(part, player.getUUID()).token();
                try {
                    D4CCorpseService.tickPlayer(player);
                    helper.assertTrue(player.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) == before + 0.25,
                            "The absorbed thorax gave no resistance");
                    die(player);
                    helper.assertTrue(player.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) == before,
                            "Death left the thorax modifier on the former holder");
                    NeoForge.EVENT_BUS.post(new LivingDeathEvent(player, player.damageSources().generic()));
                    var drops = corpseDrops(player);
                    helper.assertTrue(drops.size() == 1 && drops.getFirst().getItem().is(part)
                                    && token.equals(drops.getFirst().getItem().get(D4CSaintCorpse.TOKEN.get())),
                            "Death must move the exact absorbed UUID to one item");
                    ItemEntity drop = drops.getFirst();
                    var entry = registry.entry(part);
                    helper.assertTrue(drop.getUUID().equals(entry.holder())
                                    && entry.holderKind() == D4CCorpseRegistry.HolderKind.ITEM_ENTITY
                                    && D4CSaintCorpse.absorbed(player).isEmpty() && remains(player).isEmpty(),
                            "There must be one registered destination after repeated death resolution");
                    helper.assertTrue(drop.getAge() == Short.MIN_VALUE && drop.isInvulnerable()
                                    && !drop.hurt(player.damageSources().lava(), 10.0F),
                            "Authentic death drops must be non-despawning and fireproof");
                } finally {
                    corpseDrops(player).forEach(Entity::discard);
                }
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void fullInventoryDropsTheChosenPartAtFeet(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var player = D4CCorpseTestPlayers.silent(helper, "FullPack", OWNER);
            Item part = D4CAddon.SAINT_CORPSE_SPINE.get();
            D4CCorpseEvents.absorb(player, new ItemStack(part));
            UUID token = registry.body(part, player.getUUID()).token();
            for (int i = 0; i < player.getInventory().items.size(); i++) {
                player.getInventory().setItem(i, new ItemStack(Items.COBBLESTONE, 64));
            }
            try {
                helper.assertTrue(D4CCorpseSlots.extractToInventory(player, D4CSaintCorpse.id(part)), "Peel refused");
                var drops = corpseDrops(player);
                helper.assertTrue(drops.size() == 1 && drops.getFirst().position().equals(player.position())
                                && token.equals(drops.getFirst().getItem().get(D4CSaintCorpse.TOKEN.get()))
                                && registry.activeStack(drops.getFirst().getItem()) && D4CSaintCorpse.absorbed(player).isEmpty(),
                        "The original did not land at the player's feet");
            } finally {
                corpseDrops(player).forEach(Entity::discard);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void figureWithdrawsOnlyTheSelectedOriginal(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            try (var scene = recording(helper, "BodyFigure", OWNER)) {
                var player = scene.player;
                var heart = D4CAddon.SAINT_CORPSE_HEART;
                int parts = D4CSaintCorpse.parts().size();
                UUID token = D4CCorpseTestPlayers.issueWhole(helper, registry, player, 0).get(heart.get());
                helper.assertTrue(D4CCorpseEvents.absorbAllSilently(player), "Could not absorb the originals");
                helper.assertTrue(D4CSaintCorpse.absorbedMask(player) == (1 << parts) - 1 && D4CCorpseLoan.canLend(player),
                        "Every part absorbed must qualify for Love Train");
                var packet = new ServerboundCustomPayloadPacket(new ExtractCorpsePartPayload(heart.getId()));
                NetworkRegistry.handleModdedPayload(player.connection, packet);
                NetworkRegistry.handleModdedPayload(player.connection, packet);
                helper.assertTrue(D4CSaintCorpse.absorbed(player).size() == parts - 1
                                && !D4CSaintCorpse.hasAbsorbed(player, heart.get()) && D4CCorpseLoan.canLend(player)
                                && player.getInventory().countItem(heart.get()) == 1
                                && player.getInventory().items.stream().anyMatch(stack -> stack.is(heart.get())
                                        && token.equals(stack.get(D4CSaintCorpse.TOKEN.get())))
                                && player.getData(D4CSaintCorpse.HELD).size() == parts,
                        "A withdrawal must move exactly the chosen identity and keep every part held");
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void reabsorbingTheSamePartDoesNotRollAgain(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var player = D4CCorpseTestPlayers.silent(helper, "RepeatPart", OWNER);
            var part = D4CAddon.SAINT_CORPSE_EARS;
            double chance = D4CConfig.partAwakenChance();
            try {
                D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(0.0D);
                D4CCorpseEvents.absorb(player, new ItemStack(part.get()));
                helper.assertTrue(D4CCorpseSlots.extractToInventory(player, part.getId()), "Missing part");
                D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(1.0D);
                D4CCorpseEvents.absorb(player, player.getInventory().getItem(0));
                helper.assertTrue(D4CSaintCorpse.hasAbsorbed(player, part.get()) && !D4CCorpseAwakenings.hasStand(player),
                        "Reabsorption rerolled the first receipt");
            } finally {
                D4CConfig.CORPSE_PART_AWAKEN_CHANCE.set(chance);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_peel_frozen")
    public static void frozenProtectedAndDeadCannotWithdraw(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var player = D4CCorpseTestPlayers.silent(helper, "FrozenPart", OWNER);
            var part = D4CAddon.SAINT_CORPSE_SPINE;
            D4CCorpseEvents.absorb(player, new ItemStack(part.get()));
            var state = player.serverLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
            var stop = new TimeStopState.Instance(77510, 40, 40, player.chunkPosition(), 2, -1, "the_world");
            try {
                helper.assertTrue(state.tryPutInstanceHeldWithoutUser(stop) && TimeStopState.shouldFreezeOnServer(player),
                        "Time stop fixture did not freeze the holder");
                helper.assertTrue(!D4CCorpseSlots.extractToInventory(player, part.getId()), "Frozen withdrawal");
            } finally {
                state.removeInstance(stop.id());
            }
            player.addEffect(new MobEffectInstance(D4CAddon.LOVE_TRAIN, 200));
            helper.assertTrue(!D4CCorpseSlots.extractToInventory(player, part.getId()), "Love Train withdrawal");
            player.removeEffect(D4CAddon.LOVE_TRAIN);
            player.setHealth(0);
            helper.assertTrue(!D4CCorpseSlots.extractToInventory(player, part.getId())
                    && D4CSaintCorpse.hasAbsorbed(player, part.get()), "A dead player withdrew the part");
        });
        helper.succeed();
    }

    @SuppressWarnings("unchecked")
    @GameTest(template = "empty", batch = "d4c_old_slots")
    public static void retiredSlotsReturnOnceOnLogin(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var player = D4CCorpseTestPlayers.silent(helper, "OldSlots", OWNER);
            var ears = D4CAddon.SAINT_CORPSE_EARS;
            var heart = D4CAddon.SAINT_CORPSE_HEART;
            var panel = new ItemStack(ears.get());
            var worn = new ItemStack(heart.get());
            helper.assertTrue(registry.allocateForIssue(panel, false, player) && registry.allocateForIssue(worn, false, player),
                    "Could not prepare old originals");
            player.setData(D4CSaintCorpse.LEGACY_SLOTS, Map.of(ears.getId(), panel));
            var old = new ItemStackHandler(1);
            old.setStackInSlot(0, worn);
            var group = new CompoundTag();
            group.putInt("SavedBaseSize", 1);
            group.put("Stacks", old.serializeNBT(player.registryAccess()));
            var slot = new CompoundTag();
            slot.putString("Identifier", "saint_corpse");
            slot.put("StacksHandler", group);
            var list = new ListTag();
            list.add(slot);
            var tag = new CompoundTag();
            tag.put("Curios", list);
            var type = net.neoforged.neoforge.registries.NeoForgeRegistries.ATTACHMENT_TYPES
                    .get(ResourceLocation.parse("curios:inventory"));
            var data = (net.neoforged.neoforge.common.util.INBTSerializable<CompoundTag>) player.getData(type);
            data.deserializeNBT(player.registryAccess(), tag);
            var login = new PlayerEvent.PlayerLoggedInEvent(player);
            D4CCorpseEvents.onLoggedIn(login);
            D4CCorpseEvents.onLoggedIn(login);
            helper.assertTrue(!CuriosApi.getEntitySlots(player).containsKey("saint_corpse")
                            && !player.hasData(D4CSaintCorpse.LEGACY_SLOTS)
                            && player.getInventory().countItem(ears.get()) == 1 && player.getInventory().countItem(heart.get()) == 1
                            && player.getInventory().items.stream().filter(registry::activeStack).count() == 2,
                    "Both removed slots must return the original once");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_companion_open")
    public static void panelKeyOpensOnlyTheOwnersFigure(GameTestHelper helper) {
        try (var scene = recording(helper, "PanelOwner", OWNER);
                var other = recording(helper, "PanelGuest", OWNER)) {
            var owner = scene.player;
            var pet = helper.spawnWithNoFreeWill(EntityType.WOLF, 2, 2, 1);
            pet.tame(owner);
            NetworkRegistry.handleModdedPayload(owner.connection,
                    new ServerboundCustomPayloadPacket(new OpenCorpsePanelRequestPayload(-1)));
            helper.assertTrue(scene.payloads(OpenOwnCorpsePayload.class).size() == 1, "Self panel not opened");
            var open = new ServerboundCustomPayloadPacket(new OpenCorpsePanelRequestPayload(pet.getId()));
            NetworkRegistry.handleModdedPayload(owner.connection, open);
            NetworkRegistry.handleModdedPayload(other.player.connection, open);
            helper.assertTrue(scene.payloads(OpenCompanionCorpsePayload.class).size() == 1
                    && other.payloads(OpenCompanionCorpsePayload.class).isEmpty(), "Owner-only panel access");
            pet.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_companion_figure")
    public static void companionSelectionRechecksTheOwnerAndRange(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            try (var scene = recording(helper, "FigureOwner", OWNER);
                    var other = recording(helper, "Stranger", OWNER)) {
                var owner = scene.player;
                var pet = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.WOLF, 2, 2, 1);
                pet.tame(owner);
                int parts = D4CSaintCorpse.parts().size();
                D4CCorpseTestPlayers.issueWhole(helper, registry, owner, 12);
                helper.assertFalse(D4CCorpseSlots.absorbCompanion(owner, pet.getUUID(), 12, D4CAddon.SAINT_CORPSE_SPINE.getId()),
                        "A changed selection must not consume another item");
                for (int i = 0; i < parts; i++) {
                    NetworkRegistry.handleModdedPayload(owner.connection, new ServerboundCustomPayloadPacket(
                            new AbsorbCompanionCorpsePayload(pet.getUUID(), 12 + i, D4CSaintCorpse.id(D4CSaintCorpse.parts().get(i)))));
                    helper.assertTrue(owner.getInventory().getItem(12 + i).isEmpty()
                                    && D4CSaintCorpse.absorbed(pet).size() == i + 1
                                    && scene.payloads(OpenCompanionCorpsePayload.class).getLast().mask() == (1 << i + 1) - 1,
                            "The companion figure did not show its " + (i + 1) + " parts");
                }
                var id = D4CAddon.SAINT_CORPSE_LEFT_ARM.getId();
                var packet = new ServerboundCustomPayloadPacket(new ExtractCompanionCorpsePartPayload(pet.getUUID(), id));
                NetworkRegistry.handleModdedPayload(other.player.connection, packet);
                helper.assertTrue(!D4CCorpseSlots.openCompanion(other.player, pet) && D4CSaintCorpse.absorbedAll(pet),
                        "A stranger opened or changed the companion");
                var at = pet.position();
                pet.setPos(owner.position().add(4.1, 0, 0));
                helper.assertTrue(!D4CCorpseSlots.openCompanion(owner, pet)
                        && !D4CCorpseSlots.extractCompanion(owner, pet.getUUID(), id), "Distance was ignored");
                pet.setPos(at);
                NetworkRegistry.handleModdedPayload(owner.connection, packet);
                helper.assertTrue(owner.getInventory().countItem(D4CAddon.SAINT_CORPSE_LEFT_ARM.get()) == 1
                                && !D4CSaintCorpse.absorbed(pet).contains(id) && D4CSaintCorpse.absorbed(pet).size() == parts - 1,
                        "The selected arm did not reach the owner");
                pet.discard();
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_companion_protection")
    public static void servingOrFrozenCompanionCannotOpen(GameTestHelper helper) {
        try (var scene = recording(helper, "ServingPet", OWNER)) {
            var owner = scene.player;
            var pet = helper.spawnWithNoFreeWill(EntityType.WOLF, 2, 2, 1);
            pet.tame(owner);
            owner.addEffect(new MobEffectInstance(D4CAddon.LOVE_TRAIN, 200));
            owner.getPersistentData().putUUID(D4CLoveTrainManga.VESSEL, pet.getUUID());
            pet.getPersistentData().putUUID(D4CLoveTrainManga.SERVING, owner.getUUID());
            helper.assertTrue(D4CLoveTrainManga.isCarrying(pet) && !D4CCorpseSlots.openCompanion(owner, pet),
                    "Serving companion opened");
            owner.removeEffect(D4CAddon.LOVE_TRAIN);
            var state = owner.serverLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
            var stop = new TimeStopState.Instance(77511, 40, 40, owner.chunkPosition(), 2, -1, "the_world");
            try {
                helper.assertTrue(state.tryPutInstanceHeldWithoutUser(stop) && TimeStopState.shouldFreezeOnServer(pet)
                        && !D4CCorpseSlots.openCompanion(owner, pet), "Frozen companion opened");
            } finally {
                state.removeInstance(stop.id());
            }
            pet.setHealth(0);
            helper.assertTrue(!D4CCorpseSlots.openCompanion(owner, pet), "Dead companion opened");
            pet.discard();
        }
        helper.succeed();
    }

    private static D4CRecordingServerPlayer recording(GameTestHelper helper, String name, Vec3 pos) {
        return new D4CRecordingServerPlayer(helper, name, helper.absoluteVec(pos));
    }

    private static void withKeepInventory(GameTestHelper helper, boolean keep,
            java.util.function.Consumer<D4CCorpseRegistry> test) {
        var level = helper.getLevel();
        var rule = level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
        boolean old = rule.get();
        rule.set(keep, level.getServer());
        try {
            D4CCorpseUniquenessGameTests.enforced(helper, test);
        } finally {
            rule.set(old, level.getServer());
        }
    }

    private static void writeClaim(ServerPlayer player, ServerPlayer claimant) {
        CompoundTag claim = new CompoundTag();
        claim.putUUID("claimant", claimant.getUUID());
        claim.putLong("until", player.serverLevel().getGameTime() + 20);
        player.getPersistentData().put(D4CSaintCorpse.CLAIM_KEY, claim);
    }

    // A death no part pays for: the last one did a moment ago.
    private static void die(ServerPlayer player) {
        D4CDeathRescueGameTests.savedAgo(player, 0);
        player.setHealth(0.0F);
        player.die(player.damageSources().generic());
    }

    private static List<ItemEntity> corpseDrops(ServerPlayer player) {
        return player.serverLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(2),
                drop -> D4CSaintCorpse.isCorpse(drop.getItem()));
    }

    private static List<D4CCorpseRemainsEntity> remains(ServerPlayer player) {
        return player.serverLevel().getEntitiesOfClass(D4CCorpseRemainsEntity.class, player.getBoundingBox().inflate(2),
                remains -> player.getUUID().equals(remains.owner()));
    }
}
