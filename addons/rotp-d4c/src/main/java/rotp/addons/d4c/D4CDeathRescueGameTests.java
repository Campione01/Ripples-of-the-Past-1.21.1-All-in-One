package rotp.addons.d4c;

import static rotp.addons.d4c.D4CCorpseUniquenessGameTests.enforced;
import static rotp.addons.d4c.D4CWholeCorpseGameTests.strike;

import java.util.List;
import java.util.Set;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.D4CCorpseRegistry.HolderKind;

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
                    player.getInventory().setItem(BAG_SLOT, issued(helper, registry, player, D4CAddon.SAINT_CORPSE_LEGS.get()));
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
                for (Item part : List.of(D4CAddon.SAINT_CORPSE_LEGS.get(), D4CAddon.SAINT_CORPSE_THORAX.get(),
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
                Item legs = D4CAddon.SAINT_CORPSE_LEGS.get();
                ItemStack original = issued(helper, registry, owner, legs);
                owner.getInventory().setItem(BAG_SLOT, original);
                player.getInventory().setItem(BAG_SLOT, new ItemStack(legs));
                strike(player, player.damageSources().generic());
                helper.assertTrue(player.isDeadOrDying(), "a replica paid for a death");
                helper.assertTrue(registry.instances(legs).size() == 1 && registry.activeStack(original),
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
                player.getInventory().setItem(BAG_SLOT, issued(helper, registry, player, D4CAddon.SAINT_CORPSE_LEGS.get()));
                strike(player, player.damageSources().generic());
                helper.assertTrue(player.isAlive(), "setup: the legs did not save them");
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
    private static void onTheGround(GameTestHelper helper, LivingEntity body, int parts) {
        var registry = D4CCorpseRegistry.get(helper.getLevel().getServer());
        List<ItemEntity> fallen = fallen(body);
        helper.assertTrue(fallen.size() == parts, parts + " parts should lie there, but " + fallen);
        for (ItemEntity drop : fallen) {
            var entries = registry.instances(drop.getItem().getItem());
            helper.assertTrue(entries.size() == 1 && entries.getFirst().holderKind() == HolderKind.ITEM_ENTITY
                    && drop.getUUID().equals(entries.getFirst().holder()), "the registry has it elsewhere: " + drop);
        }
    }

    private static List<ItemEntity> fallen(LivingEntity body) {
        return body.level().getEntitiesOfClass(ItemEntity.class, body.getBoundingBox().inflate(3.0D),
                drop -> D4CSaintCorpse.isCorpse(drop.getItem()));
    }

    private static void clear(LivingEntity body) {
        fallen(body).forEach(Entity::discard);
        D4CSaintCorpse.setAbsorbed(body, Set.of());
    }
}
