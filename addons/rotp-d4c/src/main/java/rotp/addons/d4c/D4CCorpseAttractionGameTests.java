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
    private static final ResourceLocation PARTS = D4CAddon.id("chests/corpse_parts");
    private static final ResourceLocation PALM = D4CAddon.id("chests/devil_palm");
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
            List<Item> parts = D4CSaintCorpse.parts();
            Set<Item> ownedOrIssued = new HashSet<>();
            for (int slot = 0; slot < 4; slot++) {
                Item part = parts.get(slot);
                ItemStack stack = new ItemStack(part);
                registry.sight(stack, D4CCorpseRegistry.HolderKind.PLAYER, opener.getUUID(),
                        opener.serverLevel(), opener.blockPosition());
                opener.getInventory().setItem(slot, stack);
                ownedOrIssued.add(part);
            }

            for (int roll = 0; roll < parts.size() - 4; roll++) {
                // This roll only passes because the four held parts boost 9% to 27%.
                List<ItemStack> loot = roll(helper, PARTS, opener, 0.20D);
                helper.assertTrue(loot.size() == 1, "ATTRACTION_UNIQUE_ISSUE: expected one part, got " + loot);
                ItemStack stack = loot.getFirst();
                helper.assertTrue(ownedOrIssued.add(stack.getItem()) && stack.has(D4CSaintCorpse.TOKEN.get())
                                && stack.get(D4CSaintCorpse.TOKEN.get()).equals(registry.entry(stack.getItem()).token()),
                        "ATTRACTION_UNIQUE_TOKEN: part was duplicated or bypassed the registry: " + stack);
            }
            helper.assertTrue(roll(helper, PARTS, opener, 0.0D).isEmpty(),
                    "ATTRACTION_UNIQUE_EXHAUSTED: issued a part with every registry entry taken");
        }));
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void corpseAttractionReachesTheLoadedChestLootSources(GameTestHelper helper) {
        withDefaults(() -> {
            ServerPlayer opener = completeHolder(helper, "AttractChest");
            for (String path : List.of("chests/simple_dungeon", "chests/village/village_weaponsmith")) {
                var id = ResourceLocation.withDefaultNamespace(path);
                helper.assertTrue(roll(helper, id, opener, 0.20D).size() == 1
                                && roll(helper, id, null, 0.20D).isEmpty(),
                        "ATTRACTION_CHEST_SOURCE: " + id + " did not apply the opener's bonus through its modifier");
            }
            helper.assertTrue(roll(helper, PALM, opener, 0.999D).size() == 1
                            && roll(helper, PALM, null, 0.999D).size() == 1,
                    "ATTRACTION_PALM_SOURCE: the guaranteed natural Palm roll changed");
        });
        helper.succeed();
    }

    // the owner: how often something is found can be set
    @GameTest(template = "empty", batch = BATCH)
    public static void theChestPartChanceIsASetting(GameTestHelper helper) {
        withDefaults(() -> {
            var setting = chanceSetting(helper, "saintCorpse.chestPartChance", BASE_CHANCE);
            ServerPlayer holder = completeHolder(helper, "AttractSetting");
            try {
                for (double chance : new double[] {0.02D, 0.15D}) {
                    setting.set(chance);
                    assertChance(helper, null, chance, "CHEST_CHANCE_SETTING");
                    assertChance(helper, holder, chance * 5.0D, "CHEST_CHANCE_SETTING_ATTRACTION");
                    for (String path : List.of("chests/simple_dungeon", "chests/village/village_weaponsmith")) {
                        var id = ResourceLocation.withDefaultNamespace(path);
                        helper.assertTrue(roll(helper, id, null, Math.nextDown(chance)).size() == 1
                                && roll(helper, id, null, chance).isEmpty(), "CHEST_CHANCE_SETTING_SOURCE: " + id);
                    }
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

    private static List<ItemStack> roll(GameTestHelper helper, ResourceLocation id, @Nullable ServerPlayer opener,
            double chanceRoll) {
        var level = helper.getLevel();
        var table = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, id));
        var context = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, helper.absoluteVec(CHEST))
                .withOptionalParameter(LootContextParams.THIS_ENTITY, opener).create(LootContextParamSets.CHEST);
        return table.getRandomItems(context, new LegacyRandomSource(1L) {
            @Override public double nextDouble() { return chanceRoll; }
        }).stream().filter(D4CSaintCorpse::isCorpse).toList();
    }
}
