package rotp.addons.d4c;

import static rotp.addons.d4c.D4CCorpseUniquenessGameTests.enforced;
import static rotp.addons.d4c.D4CWholeCorpseGameTests.strike;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.D4CCorpseRegistry.HolderKind;
import rotp.core.api.simulation.EntitySimulations;

/**
 * Any part of the Saint's Corpse pays for one death, then for none until the cooldown is over (owner, R776). The spine's own
 * rescue comes first and costs nothing. The whole corpse and The World Over Heaven: {@link D4CWholeCorpseGameTests}.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CDeathRescueGameTests {
    private static final Vec3 HOLDER = new Vec3(1.5D, 2.0D, 1.5D);
    private static final Vec3 BESIDE = new Vec3(5.5D, 2.0D, 1.5D);
    private static final int BAG_SLOT = 20;
    static final BlockPos NOT_LOADED = new BlockPos(20_000_000, 0, 20_000_000);

    private D4CDeathRescueGameTests() {}

    // The longest cooldown the setting takes is longer than this world is old: a first time is no time ago.
    @GameTest(template = "empty", batch = "d4c_death_rescue_player")
    public static void onePartSavesAPlayerOnceInTheCooldown(GameTestHelper helper) {
        int before = D4CConfig.rescueCooldownTicks();
        D4CConfig.CORPSE_RESCUE_COOLDOWN_TICKS.set(720000);
        try {
            enforced(helper, registry -> {
                ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-rescue-one", HOLDER);
                try {
                    helper.assertTrue(player.server.overworld().getGameTime() < D4CConfig.rescueCooldownTicks(),
                            "setup: the world is older than the cooldown");
                    player.getInventory().setItem(BAG_SLOT, issued(helper, registry, player, D4CAddon.SAINT_CORPSE_LEFT_LEG.get()));
                    player.setHealth(7.0F);
                    strike(player, player.damageSources().generic());
                    helper.assertTrue(player.isAlive() && player.getHealth() == 7.0F,
                            "one part did not pay for the death: health " + player.getHealth());
                    onTheGround(helper, player, 1);

                    ItemStack thorax = issued(helper, registry, player, D4CAddon.SAINT_CORPSE_THORAX.get());
                    helper.assertTrue(D4CCorpseEvents.absorb(player, thorax).isEmpty(), "setup: the thorax was not taken in");
                    strike(player, player.damageSources().generic());
                    helper.assertTrue(player.isDeadOrDying(), "a second part paid within the cooldown");
                }
                finally {
                    clear(player);
                }
            });
        }
        finally {
            D4CConfig.CORPSE_RESCUE_COOLDOWN_TICKS.set(before);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_death_rescue_creature")
    public static void aCreatureIsSavedAgainOnlyOnceTheCooldownIsOver(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer giver = D4CCorpseTestPlayers.silent(helper, "d4c-rescue-giver", BESIDE);
            var husk = helper.spawnWithNoFreeWill(EntityType.HUSK, HOLDER);
            try {
                for (Item part : List.of(D4CAddon.SAINT_CORPSE_LEFT_LEG.get(), D4CAddon.SAINT_CORPSE_THORAX.get(),
                        D4CAddon.SAINT_CORPSE_RIGHT_ARM.get())) {
                    ItemStack stack = issued(helper, registry, giver, part);
                    registry.moveOriginal(registry.instance(part, stack.get(D4CSaintCorpse.TOKEN.get())), husk, stack);
                    husk.setItemInHand(InteractionHand.MAIN_HAND, stack);
                    helper.assertTrue(D4CNpcCustody.absorb(husk, husk.getMainHandItem()), "setup: not taken in: " + part);
                }
                helper.assertTrue(D4CNpcCustody.countParts(husk) == 3, "setup: the husk does not have three parts");
                strike(husk, husk.damageSources().generic());
                helper.assertTrue(husk.isAlive() && D4CNpcCustody.countParts(husk) == 2, "three parts did not save the husk");
                onTheGround(helper, husk, 1);

                savedAgo(husk, D4CConfig.rescueCooldownTicks());
                strike(husk, husk.damageSources().generic());
                helper.assertTrue(husk.isAlive() && D4CNpcCustody.countParts(husk) == 1,
                        "once the cooldown was over the husk was not saved again");
                onTheGround(helper, husk, 2);

                savedAgo(husk, D4CConfig.rescueCooldownTicks() - 1);
                strike(husk, husk.damageSources().generic());
                helper.assertTrue(husk.isDeadOrDying(), "the husk was saved a tick before the cooldown was over");
            }
            finally {
                clear(husk);
                husk.discard();
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_death_rescue_spine")
    public static void theSpineSavesBeforeAPartHasToFall(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-rescue-spine", HOLDER);
            try {
                player.getInventory().setItem(BAG_SLOT, issued(helper, registry, player, D4CAddon.SAINT_CORPSE_SPINE.get()));
                strike(player, player.damageSources().generic());
                helper.assertTrue(player.isAlive() && player.getHealth() == 1.0F && fallen(player).isEmpty(),
                        "the spine did not come first: health " + player.getHealth() + ", fallen " + fallen(player));
                strike(player, player.damageSources().generic());
                helper.assertTrue(player.isAlive(), "the spent spine did not pay for the next death");
                onTheGround(helper, player, 1);
            }
            finally {
                clear(player);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_death_rescue_replica")
    public static void aReplicaPaysForNothing(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer owner = D4CCorpseTestPlayers.silent(helper, "d4c-rescue-owner", BESIDE);
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-rescue-fake", HOLDER);
            try {
                Item leg = D4CAddon.SAINT_CORPSE_LEFT_LEG.get();
                ItemStack original = issued(helper, registry, owner, leg);
                owner.getInventory().setItem(BAG_SLOT, original);
                player.getInventory().setItem(BAG_SLOT, new ItemStack(leg));
                strike(player, player.damageSources().generic());
                helper.assertTrue(player.isDeadOrDying(), "a replica paid for a death");
                helper.assertTrue(registry.instances(leg).size() == 1 && registry.activeStack(original),
                        "the original is not its owner's any more");
            }
            finally {
                clear(player);
                clear(owner);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_death_rescue_respawn")
    public static void theCooldownOutlivesAPlayersDeath(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-rescue-again", HOLDER);
            try {
                player.getInventory().setItem(BAG_SLOT, issued(helper, registry, player, D4CAddon.SAINT_CORPSE_LEFT_LEG.get()));
                strike(player, player.damageSources().generic());
                helper.assertTrue(player.isAlive(), "setup: the leg did not save them");
                strike(player, player.damageSources().generic());
                helper.assertTrue(player.isDeadOrDying(), "setup: they did not die");
                player.discard();

                ServerPlayer respawned = D4CCorpseTestPlayers.silent(helper, player.getGameProfile(), HOLDER);
                respawned.restoreFrom(player, false);
                respawned.getInventory().setItem(BAG_SLOT,
                        issued(helper, registry, respawned, D4CAddon.SAINT_CORPSE_THORAX.get()));
                strike(respawned, respawned.damageSources().generic());
                helper.assertTrue(respawned.isDeadOrDying(), "the respawn gave them another rescue at once");
            }
            finally {
                clear(player);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_death_rescue_turned")
    public static void aSavedZombieIsNotSavedAgainAsADrowned(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer giver = D4CCorpseTestPlayers.silent(helper, "d4c-rescue-hands", BESIDE);
            Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, HOLDER);
            Mob drowned = zombie;
            try {
                intoHand(helper, registry, giver, zombie, InteractionHand.MAIN_HAND, D4CAddon.SAINT_CORPSE_LEFT_LEG.get());
                intoHand(helper, registry, giver, zombie, InteractionHand.OFF_HAND, D4CAddon.SAINT_CORPSE_THORAX.get());
                strike(zombie, zombie.damageSources().generic());
                helper.assertTrue(zombie.isAlive() && D4CNpcCustody.countParts(zombie) == 1, "setup: no part saved the zombie");
                onTheGround(helper, zombie, 1);

                drowned = drown(helper, zombie);
                helper.assertTrue(D4CNpcCustody.countParts(drowned) == 1, "setup: the other part is not in the drowned's hand");
                strike(drowned, drowned.damageSources().generic());
                helper.assertTrue(drowned.isDeadOrDying(), "a new body was a new rescue within the cooldown");
            }
            finally {
                clear(drowned);
                drowned.discard();
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_death_rescue_turned_body")
    public static void aPartTakenInGoesOnInTheBodyTheCreatureTurnsInto(GameTestHelper helper) {
        staysTakenIn(helper, EntityType.ZOMBIE, zombie -> drown(helper, zombie));
        staysTakenIn(helper, EntityType.PIG, pig -> {
            pig.thunderHit(helper.getLevel(), EntityType.LIGHTNING_BOLT.create(helper.getLevel()));
            return turned(helper, pig, ZombifiedPiglin.class);
        });

        // Outside enforced() uniqueness is off here, and no registry entry stands for the part.
        Item leg = D4CAddon.SAINT_CORPSE_LEFT_LEG.get();
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, HOLDER);
        Mob drowned = zombie;
        try {
            zombie.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(leg));
            zombie.getMainHandItem().set(DataComponents.CUSTOM_NAME, Component.literal("Named leg"));
            helper.assertTrue(D4CNpcCustody.absorb(zombie, zombie.getMainHandItem()), "setup: the plain part was not taken in");
            drowned = drown(helper, zombie);
            helper.assertTrue(D4CNpcCustody.countParts(drowned) == 1 && D4CNpcCustody.plain(drowned, leg)
                            && D4CNpcCustody.fromBody(drowned, leg).has(DataComponents.CUSTOM_NAME) && fallen(drowned).isEmpty(),
                    "with uniqueness off the part did not go on as it was: " + D4CSaintCorpse.absorbed(drowned));
        }
        finally {
            clear(drowned);
            drowned.discard();
        }
        helper.succeed();
    }

    private static <T extends Mob> void staysTakenIn(GameTestHelper helper, EntityType<T> kind, Function<T, Mob> turn) {
        enforced(helper, registry -> {
            ServerPlayer giver = D4CCorpseTestPlayers.silent(helper, "d4c-rescue-body", BESIDE);
            T before = helper.spawnWithNoFreeWill(kind, HOLDER);
            Mob after = before;
            try {
                Item leg = D4CAddon.SAINT_CORPSE_LEFT_LEG.get();
                Component name = Component.literal("Named leg");
                intoHand(helper, registry, giver, before, InteractionHand.MAIN_HAND, leg);
                before.getMainHandItem().set(DataComponents.CUSTOM_NAME, name);
                helper.assertTrue(D4CNpcCustody.absorb(before, before.getMainHandItem()), "setup: not taken in by " + before);

                after = turn.apply(before);
                var entry = registry.body(leg, after.getUUID());
                helper.assertTrue(entry != null && registry.instances(leg).size() == 1 && fallen(after).isEmpty()
                                && D4CNpcCustody.countParts(after) == 1 && D4CSaintCorpse.absorbed(before).isEmpty(),
                        "the part of " + before + " is not in " + after + ": " + registry.instances(leg).getFirst().holderKind()
                                + ", fallen " + fallen(after));
                helper.assertTrue(name.equals(D4CNpcCustody.fromBody(after, leg).get(DataComponents.CUSTOM_NAME)),
                        "the part lost its name on the way");
                strike(after, after.damageSources().generic());
                helper.assertTrue(after.isAlive(), "the part did not pay for the death of " + after);
                onTheGround(helper, after, 1);
            }
            finally {
                clear(after);
                after.discard();
            }
        });
    }

    @GameTest(template = "empty", batch = "d4c_death_rescue_found")
    public static void aFoundOriginalPaysFarFromWhereItLay(GameTestHelper helper) {
        paysFarAway(helper, zombie -> zombie);
        paysFarAway(helper, zombie -> {
            Mob drowned = drown(helper, zombie);
            drowned.tick();
            return drowned;
        });
        helper.succeed();
    }

    private static void paysFarAway(GameTestHelper helper, Function<Zombie, Mob> turn) {
        enforced(helper, registry -> {
            Item leg = D4CAddon.SAINT_CORPSE_LEFT_LEG.get();
            Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, HOLDER);
            Mob holder = zombie;
            try {
                zombie.setNoGravity(true);
                zombie.setCanPickUpLoot(true);
                layDown(helper, zombie, leg);
                UUID token = registry.entry(leg).token();
                zombie.tick();
                helper.assertTrue(zombie.getMainHandItem().is(leg) && fallen(zombie).isEmpty(), "setup: the zombie did not pick it up");
                zombie.tick();

                holder = turn.apply(zombie);
                registry.entry(leg).pos = NOT_LOADED;
                strike(holder, holder.damageSources().generic());
                helper.assertTrue(holder.isAlive(), "the original in its hand did not pay for the death of " + holder);
                onTheGround(helper, holder, 1);
                helper.assertTrue(token.equals(registry.entry(leg).token()), "another original fell than the one it had found");
                strike(holder, holder.damageSources().generic());
                helper.assertTrue(holder.isDeadOrDying(), holder + " was saved twice");
            }
            finally {
                clear(holder);
                holder.discard();
            }
        });
    }

    @GameTest(template = "empty", batch = "d4c_death_rescue_booked")
    public static void theRegistryJudgesWhatACreatureCarries(GameTestHelper helper) {
        enforced(helper, registry -> {
            Item leg = D4CAddon.SAINT_CORPSE_LEFT_LEG.get();
            Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, HOLDER);
            Zombie other = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, HOLDER);
            Allay allay = helper.spawnWithNoFreeWill(EntityType.ALLAY, HOLDER);
            var rule = D4CAddon.id("gametest_foreseen");
            try {
                ItemEntity drop = layDown(helper, zombie, leg);
                ItemStack original = drop.getItem();
                drop.discard();
                var entry = registry.entry(leg);

                EntitySimulations.register(rule, entity -> entity == zombie);
                changeHand(zombie, original);
                EntitySimulations.unregister(rule);
                helper.assertTrue(entry.holderKind() == HolderKind.ITEM_ENTITY, "a foreseen body booked the part to itself");

                BlockPos lay = entry.pos();
                entry.pos = NOT_LOADED;
                changeHand(zombie, original);
                helper.assertTrue(zombie.getMainHandItem() == original && entry.holderKind() == HolderKind.ITEM_ENTITY,
                        "judged before its old place could be asked: " + zombie.getMainHandItem());
                entry.pos = lay;
                atAScan(zombie);
                helper.assertTrue(isBookedTo(entry, zombie), "not booked once its old place was loaded");

                changeHand(other, original.copy());
                helper.assertTrue(other.getMainHandItem().is(D4CAddon.SAINT_CORPSE_REPLICA.get()) && isBookedTo(entry, zombie)
                        && registry.activeStack(original), "a copy is no replica: " + other.getMainHandItem());

                changeHand(zombie, ItemStack.EMPTY);
                allay.getInventory().addItem(original);
                atAScan(allay);
                helper.assertTrue(isBookedTo(entry, allay), "what lies in a pack is not booked");
            }
            finally {
                EntitySimulations.unregister(rule);
                for (Mob body : List.of(zombie, other, allay)) {
                    body.discard();
                    clear(body);
                }
            }
        });
        helper.succeed();
    }

    private static boolean isBookedTo(D4CCorpseRegistry.Entry entry, Mob body) {
        return entry.holderKind() == HolderKind.NPC && body.getUUID().equals(entry.holder());
    }

    private static void changeHand(Mob body, ItemStack stack) {
        body.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        body.tick();
        body.setItemInHand(InteractionHand.MAIN_HAND, stack);
        body.tick();
    }

    static void atAScan(Entity body) {
        body.tickCount = D4CCorpseEvents.SCAN_INTERVAL_TICKS;
        NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(body));
    }

    static ItemEntity layDown(GameTestHelper helper, Entity beside, Item part) {
        ItemEntity drop = new ItemEntity(helper.getLevel(), beside.getX(), beside.getY(), beside.getZ(), new ItemStack(part), 0, 0, 0);
        helper.assertTrue(helper.getLevel().addFreshEntity(drop) && D4CSaintCorpse.isCorpse(drop.getItem()),
                "setup: no original lies there: " + drop.getItem());
        return drop;
    }

    // As the game drowns one, at the last tick of its countdown.
    private static Mob drown(GameTestHelper helper, Zombie zombie) {
        CompoundTag data = new CompoundTag();
        zombie.addAdditionalSaveData(data);
        data.putInt("DrownedConversionTime", 0);
        zombie.readAdditionalSaveData(data);
        zombie.tick();
        return turned(helper, zombie, Drowned.class);
    }

    private static Mob turned(GameTestHelper helper, Mob before, Class<? extends Mob> kind) {
        var found = before.level().getEntitiesOfClass(kind, before.getBoundingBox().inflate(1.0D));
        helper.assertTrue(before.isRemoved() && found.size() == 1, "setup: " + before + " did not turn into one " + kind + ": " + found);
        return found.getFirst();
    }

    private static void intoHand(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer giver, Mob body,
            InteractionHand hand, Item part) {
        ItemStack stack = issued(helper, registry, giver, part);
        registry.moveOriginal(registry.instance(part, stack.get(D4CSaintCorpse.TOKEN.get())), body, stack);
        body.setItemInHand(hand, stack);
    }

    private static ItemStack issued(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer player, Item part) {
        ItemStack stack = new ItemStack(part);
        helper.assertTrue(registry.allocateFromExternal(stack, player), "setup: no original was issued: " + part);
        return stack;
    }

    /** Puts the last rescue so many ticks back; 0 makes the next deadly blow a real death. */
    static void savedAgo(LivingEntity body, int ticks) {
        CompoundTag data = body.getPersistentData();
        CompoundTag clock = body instanceof Player ? data.getCompound(Player.PERSISTED_NBT_TAG) : data;
        clock.putLong(D4CWholeCorpse.SAVED_AT, body.getServer().overworld().getGameTime() - ticks);
        if (body instanceof Player) data.put(Player.PERSISTED_NBT_TAG, clock);
    }

    /** So many parts lie there, and the registry knows each as lying there. */
    static void onTheGround(GameTestHelper helper, Entity body, int parts) {
        var registry = D4CCorpseRegistry.get(helper.getLevel().getServer());
        List<ItemEntity> fallen = fallen(body);
        helper.assertTrue(fallen.size() == parts, parts + " parts should lie there, but " + fallen);
        for (ItemEntity drop : fallen) {
            var entries = registry.instances(drop.getItem().getItem());
            helper.assertTrue(entries.size() == 1 && entries.getFirst().holderKind() == HolderKind.ITEM_ENTITY
                    && drop.getUUID().equals(entries.getFirst().holder()), "the registry has it elsewhere: " + drop);
        }
    }

    static List<ItemEntity> fallen(Entity body) {
        return body.level().getEntitiesOfClass(ItemEntity.class, body.getBoundingBox().inflate(3.0D),
                drop -> D4CSaintCorpse.isCorpse(drop.getItem()));
    }

    private static void clear(LivingEntity body) {
        fallen(body).forEach(Entity::discard);
        D4CSaintCorpse.setAbsorbed(body, Set.of());
    }
}
