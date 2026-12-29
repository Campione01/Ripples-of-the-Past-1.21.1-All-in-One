package rotp.addons.d4c;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.config.editor.AddonConfigCatalog;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseAttractionGameTests {
    private static final String BATCH = "d4c_corpse_attraction";
    private static final double BASE_CHANCE = 0.09D;
    private static final ResourceLocation PARTS = BuiltInLootTables.JUNGLE_TEMPLE.location();
    private static final ResourceLocation PALM = D4CAddon.id("chests/devil_palm");
    private static final ResourceLocation RARE = BuiltInLootTables.TRIAL_CHAMBERS_REWARD_RARE.location();
    private static final ResourceLocation VAULT = BuiltInLootTables.TRIAL_CHAMBERS_REWARD.location();
    private static final List<ResourceLocation> CHESTS = List.of(BuiltInLootTables.RUINED_PORTAL.location(),
            BuiltInLootTables.ANCIENT_CITY.location(), BuiltInLootTables.BASTION_TREASURE.location(),
            BuiltInLootTables.PILLAGER_OUTPOST.location(), BuiltInLootTables.DESERT_PYRAMID.location(),
            BuiltInLootTables.JUNGLE_TEMPLE.location(), BuiltInLootTables.ABANDONED_MINESHAFT.location());
    private static final Vec3 CHEST = new Vec3(1.5D, 2.0D, 1.5D);

    private D4CCorpseAttractionGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void corpseAttractionCountsZeroOneAndFourDistinctParts(GameTestHelper helper) {
        withDefaults(() -> {
            ServerPlayer opener = D4CCorpseTestPlayers.silent(helper, "AttractFormula", CHEST);
            opener.getInventory().setItem(0, new ItemStack(D4CAddon.SAINT_CORPSE_REPLICA.get()));
            assertChance(helper, opener, BASE_CHANCE, "ATTRACTION_FORMULA_0");

            Item heart = D4CAddon.SAINT_CORPSE_HEART.get();
            opener.getInventory().setItem(0, new ItemStack(heart));
            assertChance(helper, opener, BASE_CHANCE * 1.5D, "ATTRACTION_FORMULA_1");

            opener.getInventory().setItem(1, new ItemStack(D4CAddon.SAINT_CORPSE_SPINE.get()));
            opener.getInventory().setItem(2, new ItemStack(heart));
            opener.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(D4CAddon.SAINT_CORPSE_EARS.get()));
            opener.getInventory().setItem(3, new ItemStack(D4CAddon.SAINT_CORPSE_THORAX.get()));
            helper.assertTrue(D4CCorpseEvents.absorb(opener, opener.getInventory().getItem(3)).isEmpty()
                            && D4CSaintCorpse.hasAbsorbed(opener, D4CAddon.SAINT_CORPSE_THORAX.get()),
                    "ATTRACTION_ABSORBED_THORAX_CONTROL");
            assertChance(helper, opener, BASE_CHANCE * 3.0D, "ATTRACTION_FORMULA_4");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void corpseAttractionCapsAndReadsBothSettings(GameTestHelper helper) {
        withDefaults(() -> {
            ServerPlayer opener = completeHolder(helper, "AttractCap");
            assertChance(helper, opener, BASE_CHANCE * 5.0D, "ATTRACTION_CAP_5");

            D4CConfig.CORPSE_ATTRACTION_BONUS_PER_PART.set(0.25D);
            assertChance(helper, opener, BASE_CHANCE * 3.5D, "ATTRACTION_CONFIG_BONUS");
            D4CConfig.CORPSE_ATTRACTION_MAX_MULTIPLIER.set(1.4D);
            assertChance(helper, opener, BASE_CHANCE * 1.4D, "ATTRACTION_CONFIG_CAP");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void corpseAttractionOffKeepsTheBaseChance(GameTestHelper helper) {
        withDefaults(() -> {
            ServerPlayer opener = completeHolder(helper, "AttractOff");
            D4CConfig.CORPSE_ATTRACTION.set(false);
            assertChance(helper, opener, BASE_CHANCE, "ATTRACTION_DISABLED");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void corpseAttractionWithoutAnOpenerKeepsTheBaseChance(GameTestHelper helper) {
        withDefaults(() -> {
            completeHolder(helper, "AttractNearby");
            assertChance(helper, null, BASE_CHANCE, "ATTRACTION_NO_OPENER");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void corpseAttractionIssuesOnlyRemainingUniqueParts(GameTestHelper helper) {
        withDefaults(() -> D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer opener = D4CCorpseTestPlayers.silent(helper, "AttractUnique", CHEST);
            List<Item> held = List.of(D4CAddon.SAINT_CORPSE_EARS.get(), D4CAddon.SAINT_CORPSE_LEFT_EYE.get(),
                    D4CAddon.SAINT_CORPSE_RIGHT_EYE.get(), D4CAddon.SAINT_CORPSE_LEFT_ARM.get());
            Set<Item> ownedOrIssued = new HashSet<>();
            for (int slot = 0; slot < held.size(); slot++) {
                Item part = held.get(slot);
                ItemStack stack = new ItemStack(part);
                registry.sight(stack, D4CCorpseRegistry.HolderKind.PLAYER, opener.getUUID(),
                        opener.serverLevel(), opener.blockPosition());
                opener.getInventory().setItem(slot, stack);
                ownedOrIssued.add(part);
            }

            for (var source : List.of(BuiltInLootTables.ANCIENT_CITY, BuiltInLootTables.DESERT_PYRAMID,
                    BuiltInLootTables.TRIAL_CHAMBERS_REWARD_RARE, BuiltInLootTables.JUNGLE_TEMPLE,
                    BuiltInLootTables.BASTION_TREASURE, BuiltInLootTables.PILLAGER_OUTPOST)) {
                // This roll only passes because the four held parts boost 9% to 27%.
                List<ItemStack> loot = roll(helper, source.location(), opener, 0.20D);
                helper.assertTrue(loot.size() == 1, "ATTRACTION_UNIQUE_ISSUE: expected one part, got " + loot);
                ItemStack stack = loot.getFirst();
                helper.assertTrue(ownedOrIssued.add(stack.getItem()) && stack.has(D4CSaintCorpse.TOKEN.get())
                                && stack.get(D4CSaintCorpse.TOKEN.get()).equals(registry.entry(stack.getItem()).token()),
                        "ATTRACTION_UNIQUE_TOKEN: part was duplicated or bypassed the registry: " + stack);
            }
            helper.assertTrue(ownedOrIssued.size() == 10 && registry.unassigned(helper.getLevel().getGameTime()).isEmpty()
                            && roll(helper, PARTS, opener, 0.0D).isEmpty(),
                    "ATTRACTION_UNIQUE_EXHAUSTED: issued a part with every registry entry taken");
        }));
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void corpseAttractionReachesTheLoadedChestLootSources(GameTestHelper helper) {
        withDefaults(() -> {
            ServerPlayer opener = completeHolder(helper, "AttractChest");
            for (var id : CHESTS) {
                helper.assertTrue(roll(helper, id, opener, 0.20D).size() == 1
                                && roll(helper, id, null, 0.20D).isEmpty(),
                        "ATTRACTION_CHEST_SOURCE: " + id + " did not apply the opener's bonus through its modifier");
            }
            for (var old : List.of(BuiltInLootTables.SIMPLE_DUNGEON, BuiltInLootTables.VILLAGE_WEAPONSMITH)) {
                helper.assertTrue(roll(helper, old.location(), opener, 0.0D).isEmpty()
                                && roll(helper, old.location(), null, 0.0D).isEmpty(),
                        "ATTRACTION_OLD_SOURCE: " + old.location() + " still issues a part");
            }
            var empty = D4CCorpseTestPlayers.silent(helper, "AttractVault", CHEST);
            helper.assertTrue(roll(helper, RARE, opener, 0.20D).size() == 1
                            && roll(helper, RARE, empty, 0.20D).isEmpty(),
                    "ATTRACTION_RARE_SOURCE: the rare reward ignored the opener's bonus");
            var arm = D4CAddon.SAINT_CORPSE_LEFT_ARM.get();
            helper.assertTrue(roll(helper, PALM, opener, 0.999D).stream().map(ItemStack::getItem).toList().equals(List.of(arm))
                            && roll(helper, PALM, null, 0.999D).stream().map(ItemStack::getItem).toList().equals(List.of(arm)),
                    "ATTRACTION_PALM_SOURCE: the guaranteed natural Palm roll changed");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void eachPlaceIssuesOnlyItsOwnPartOnce(GameTestHelper helper) {
        withDefaults(() -> D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var opener = D4CCorpseTestPlayers.silent(helper, "CorpsePlaces", CHEST);
            var portal = BuiltInLootTables.RUINED_PORTAL.location();
            var city = BuiltInLootTables.ANCIENT_CITY.location();
            var shaft = BuiltInLootTables.ABANDONED_MINESHAFT.location();
            var legs = D4CAddon.SAINT_CORPSE_LEGS.get();
            expectOnly(helper, opener, registry, portal, 0, D4CAddon.SAINT_CORPSE_LEFT_EYE.get());
            expectOnly(helper, opener, registry, portal, 1, D4CAddon.SAINT_CORPSE_RIGHT_EYE.get());
            expectOnly(helper, opener, registry, city, 0, D4CAddon.SAINT_CORPSE_HEAD.get());
            expectOnly(helper, opener, registry, city, 1, D4CAddon.SAINT_CORPSE_EARS.get());
            expectOnly(helper, opener, registry, BuiltInLootTables.BASTION_TREASURE.location(), 0,
                    D4CAddon.SAINT_CORPSE_THORAX.get());
            expectOnly(helper, opener, registry, BuiltInLootTables.PILLAGER_OUTPOST.location(), 0,
                    D4CAddon.SAINT_CORPSE_SPINE.get());
            expectOnly(helper, opener, registry, BuiltInLootTables.DESERT_PYRAMID.location(), 0,
                    D4CAddon.SAINT_CORPSE_HEART.get());
            expectOnly(helper, opener, registry, PALM, 0, D4CAddon.SAINT_CORPSE_LEFT_ARM.get());
            expectOnly(helper, opener, registry, PARTS, 0, legs);
            helper.assertTrue(roll(helper, shaft, opener, 0.0D).isEmpty()
                            && registry.release(legs, registry.entry(legs).token()),
                    "The mineshaft replaced or duplicated the jungle temple's legs");
            expectOnly(helper, opener, registry, shaft, 0, legs);
            helper.assertTrue(roll(helper, PARTS, opener, 0.0D).isEmpty(),
                    "The jungle temple duplicated the mineshaft's legs");

            var arm = D4CAddon.SAINT_CORPSE_RIGHT_ARM.get();
            helper.assertTrue(roll(helper, VAULT, null, 0.0D, 0).isEmpty()
                            && roll(helper, VAULT, opener, 0.0D, 8).isEmpty() && registry.instances(arm).isEmpty(),
                    "A preview or a common vault reward took the right arm");
            expectOnly(helper, opener, registry, VAULT, 0, arm);
            helper.assertTrue(roll(helper, RARE, opener, 0.0D).isEmpty()
                            && registry.unassigned(helper.getLevel().getGameTime()).isEmpty(),
                    "The rare table did not share the vault's issuance");
        }));
        helper.succeed();
    }

    private static void expectOnly(GameTestHelper helper, ServerPlayer opener, D4CCorpseRegistry registry,
            ResourceLocation id, int choice, Item expected) {
        var loot = roll(helper, id, opener, 0.0D, choice);
        helper.assertTrue(loot.size() == 1 && loot.getFirst().is(expected) && registry.activeStack(loot.getFirst()),
                id + " did not give exactly one genuine " + expected + ": " + loot);
        helper.assertTrue(roll(helper, id, opener, 0.0D, choice).isEmpty() && registry.activeStack(loot.getFirst()),
                id + " repeated or substituted an issued " + expected);
    }

    // the owner: how often something is found can be set
    @GameTest(template = "empty", batch = BATCH)
    public static void theChestPartChanceIsASetting(GameTestHelper helper) {
        withDefaults(() -> {
            var setting = chanceSetting(helper, "saintCorpse.chestPartChance", BASE_CHANCE);
            ServerPlayer holder = completeHolder(helper, "AttractSetting");
            ServerPlayer empty = D4CCorpseTestPlayers.silent(helper, "VaultSetting", CHEST);
            try {
                for (double chance : new double[] {0.02D, 0.15D}) {
                    setting.set(chance);
                    assertChance(helper, null, chance, "CHEST_CHANCE_SETTING");
                    assertChance(helper, holder, chance * 5.0D, "CHEST_CHANCE_SETTING_ATTRACTION");
                    for (var id : CHESTS) {
                        helper.assertTrue(roll(helper, id, null, Math.nextDown(chance)).size() == 1
                                && roll(helper, id, null, chance).isEmpty(), "CHEST_CHANCE_SETTING_SOURCE: " + id);
                    }
                    helper.assertTrue(roll(helper, RARE, empty, Math.nextDown(chance)).size() == 1
                                    && roll(helper, RARE, empty, chance).isEmpty(), "CHEST_CHANCE_SETTING_RARE");
                }
                setting.set(0.0D);
                helper.assertTrue(roll(helper, PARTS, holder, 0.0D).isEmpty(), "CHEST_CHANCE_NEVER");
                helper.assertTrue(roll(helper, PALM, null, 0.999D).size() == 1, "CHEST_CHANCE_LEAVES_THE_PALM");
                setting.set(1.0D);
                helper.assertTrue(roll(helper, PARTS, null, Math.nextDown(1.0D)).size() == 1, "CHEST_CHANCE_ALWAYS");
            }
            finally {
                setting.set(BASE_CHANCE);
            }
        });
        helper.succeed();
    }

    /** A chance the player finds on the settings screen and that counts at once. */
    @SuppressWarnings("unchecked")
    static ModConfigSpec.ConfigValue<Double> chanceSetting(GameTestHelper helper, String key, double today) {
        var row = AddonConfigCatalog.server().get(D4CAddon.MOD_ID + "/" + key);
        helper.assertTrue(row != null, "the settings screen has no row " + key);
        var setting = (ModConfigSpec.ConfigValue<Double>) row.value();
        helper.assertTrue(setting.getDefault() == today && setting.get() == today, key + " is not today's " + today);
        helper.assertTrue(setting.getSpec().restartType() == ModConfigSpec.RestartType.NONE, key + " waits for a restart");
        return setting;
    }

    private static void withDefaults(Runnable test) {
        var enabled = D4CConfig.CORPSE_ATTRACTION;
        var bonus = D4CConfig.CORPSE_ATTRACTION_BONUS_PER_PART;
        var cap = D4CConfig.CORPSE_ATTRACTION_MAX_MULTIPLIER;
        boolean previousEnabled = enabled.get();
        double previousBonus = bonus.get();
        double previousCap = cap.get();
        try {
            enabled.set(enabled.getDefault());
            bonus.set(bonus.getDefault());
            cap.set(cap.getDefault());
            test.run();
        }
        finally {
            enabled.set(previousEnabled);
            bonus.set(previousBonus);
            cap.set(previousCap);
            D4CCorpseTestPlayers.discardCreated();
        }
    }

    private static ServerPlayer completeHolder(GameTestHelper helper, String name) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, name, CHEST);
        player.getInventory().setItem(0, new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get()));
        return player;
    }

    private static void assertChance(GameTestHelper helper, @Nullable ServerPlayer opener, double chance, String caseId) {
        helper.assertTrue(roll(helper, PARTS, opener, Math.nextDown(chance)).size() == 1,
                caseId + ": a roll just below " + chance + " did not issue a part");
        helper.assertTrue(roll(helper, PARTS, opener, chance).isEmpty(),
                caseId + ": a roll at " + chance + " issued a part");
    }

    static List<ItemStack> roll(GameTestHelper helper, ResourceLocation id, @Nullable ServerPlayer opener,
            double chanceRoll) {
        return roll(helper, id, opener, chanceRoll, 0);
    }

    private static List<ItemStack> roll(GameTestHelper helper, ResourceLocation id, @Nullable ServerPlayer opener,
            double chanceRoll, int choice) {
        var level = helper.getLevel();
        var table = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, id));
        boolean vault = id.equals(VAULT) || id.equals(RARE);
        boolean pair = id.equals(BuiltInLootTables.RUINED_PORTAL.location())
                || id.equals(BuiltInLootTables.ANCIENT_CITY.location());
        var context = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, helper.absoluteVec(CHEST))
                .withOptionalParameter(LootContextParams.THIS_ENTITY, opener)
                .create(vault ? LootContextParamSets.VAULT : LootContextParamSets.CHEST);
        var items = table.getRandomItems(context, new LegacyRandomSource(1L) {
            private boolean choseReward;

            @Override public double nextDouble() { return chanceRoll; }
            @Override public int nextInt(int bound) {
                if (id.equals(VAULT) && bound == 10 && !choseReward) {
                    choseReward = true;
                    return choice;
                }
                if (pair && bound == 2) return choice;
                return super.nextInt(bound);
            }
        });
        if (vault) helper.assertTrue(items.stream().noneMatch(ItemStack::isEmpty), "Empty vault ejection: " + id);
        return items.stream().filter(stack -> D4CCorpseUniquenessGameTests.isPartLoot(table, stack)).toList();
    }
}
