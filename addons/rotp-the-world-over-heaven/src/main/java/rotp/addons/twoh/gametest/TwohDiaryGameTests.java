package rotp.addons.twoh.gametest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;

import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.HeavenPlace;
import rotp.addons.twoh.HeavenPlace.Missing;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohAscension;
import rotp.addons.twoh.TwohAscensionRequirements;
import rotp.addons.twoh.TwohAscensionRite;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohItems;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.TwohRealmGameTests;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.item.DioDiaryItem;
import rotp.addons.twoh.item.DioDiaryItem.DiaryOwner;
import rotp.addons.twoh.item.DioDiaryItem.DiaryStar;
import rotp.addons.twoh.net.AscensionFxPayload;
import rotp.addons.twoh.net.MayAbsorbPayload;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.JojoModConfig;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.sinner.SinnerQuotas;
import rotp.core.api.sinner.SinnerSoulLedger;
import rotp.core.api.sinner.SinnerVessels;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.api.stand.SaintCorpseHolders;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.stand.StandUniquenessApi.Identity;
import rotp.core.api.world.DimensionNames;
import rotp.core.gametest.GameTestStandUsers;
import rotp.core.init.power.ModStands;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.network.s2c.PlayVoiceLinePacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohDiaryGameTests {
    private static final InteractionHand DIARY_HAND = InteractionHand.OFF_HAND;
    private static final TagKey<Item> DIARY_PAGES = TagKey.create(Registries.ITEM, TheWorldOverHeavenAddon.id("diary_pages"));
    private static final int FALLBACK_SLOT = 6;
    private static final ResourceLocation PHRASE_10 = ResourceLocation.parse("jojo_ripples:jojo/stand_kill_stand");
    private static final ResourceLocation PHRASE_14 = ResourceLocation.parse("jojo_ripples:jojo/soul");
    private static final ResourceLocation STAND_MAX = ResourceLocation.parse("jojo_ripples:jojo/stand_max");
    private static boolean testVesselRegistered;

    private TwohDiaryGameTests() {}

    @GameTest(template = "empty")
    public static void diaryStarInventoryAndComponentRoundTrips(GameTestHelper helper) {
        try (var player = new TestPlayer(helper)) {
            ItemStack diary = new ItemStack(TwohItems.DIO_DIARY.get());
            ItemStack stars = new ItemStack(Items.NETHER_STAR, 3);
            stars.set(DataComponents.CUSTOM_NAME, Component.literal("Ascension star"));
            var owner = new DiaryOwner(player.getUUID(), player.getGameProfile().getName());
            diary.set(TwohItems.DIARY_OWNER.get(), owner);
            var slots = new SimpleContainer(3);
            var diarySlot = new Slot(slots, 0, 0, 0);
            var sourceSlot = new Slot(slots, 1, 0, 0);
            var cursor = SlotAccess.forContainer(slots, 2);
            diarySlot.set(diary);

            diary.overrideOtherStackedOnMe(stars, diarySlot, ClickAction.SECONDARY, player, cursor);
            helper.assertTrue(stars.getCount() == 2 && DioDiaryItem.star(diary).getCount() == 1,
                    "One nether star should move into the diary");
            diary.overrideOtherStackedOnMe(stars, diarySlot, ClickAction.SECONDARY, player, cursor);
            helper.assertTrue(stars.getCount() == 2, "A filled diary accepted another star");

            ItemStack source = stars.copyWithCount(1);
            DiaryStar snapshot = new DiaryStar(source);
            int hash = snapshot.hashCode();
            source.set(DataComponents.CUSTOM_NAME, Component.literal("Changed source"));
            DioDiaryItem.star(diary).setCount(0);
            var stored = diary.get(TwohItems.DIARY_STAR.get());
            helper.assertTrue(snapshot.equals(stored) && hash == snapshot.hashCode() && hash == stored.hashCode()
                    && !snapshot.equals(new DiaryStar(source)) && DioDiaryItem.hasStar(diary),
                    "Star snapshots must have immutable item-and-components value equality");

            ItemStack diskCopy = ItemStack.parseOptional(player.registryAccess(), (CompoundTag) diary.save(player.registryAccess()));
            assertContents(helper, diskCopy, owner, stars);

            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess(), ConnectionType.NEOFORGE);
            try {
                ItemStack.STREAM_CODEC.encode(buffer, diary);
                assertContents(helper, ItemStack.STREAM_CODEC.decode(buffer), owner, stars);
                helper.assertFalse(buffer.isReadable(), "Unexpected bytes after the diary's synced components");
            } finally {
                buffer.release();
            }

            diary.overrideOtherStackedOnMe(ItemStack.EMPTY, diarySlot, ClickAction.SECONDARY, player, cursor);
            helper.assertTrue(ItemStack.isSameItemSameComponents(cursor.get(), stars)
                    && cursor.get().getCount() == 1 && DioDiaryItem.star(diary).isEmpty(),
                    "Empty-cursor extraction did not return the exact star");
            sourceSlot.set(stars);
            diary.overrideStackedOnOther(sourceSlot, ClickAction.SECONDARY, player);
            helper.assertTrue(stars.getCount() == 1 && DioDiaryItem.hasStar(diary), "Diary-on-star insertion failed");
            sourceSlot.set(ItemStack.EMPTY);
            diary.overrideStackedOnOther(sourceSlot, ClickAction.SECONDARY, player);
            helper.assertTrue(sourceSlot.getItem().is(Items.NETHER_STAR) && !DioDiaryItem.hasStar(diary),
                    "Diary-on-empty-slot extraction failed");
            helper.assertFalse(diary.overrideOtherStackedOnMe(new ItemStack(Items.DIAMOND), diarySlot,
                    ClickAction.SECONDARY, player, cursor), "The star socket intercepted a different item");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void b9DiaryVesselUsesFirstIncompleteWorldDiary(GameTestHelper helper) {
        registerTestFallback();
        try (var first = new TestPlayer(helper); var second = new TestPlayer(helper)) {
            ItemStack diary = new ItemStack(TwohItems.DIO_DIARY.get());
            ItemStack secondDiary = new ItemStack(TwohItems.DIO_DIARY.get());
            ItemStack fallback = new ItemStack(Items.BONE);
            first.getInventory().setItem(1, diary);
            first.getInventory().setItem(2, secondDiary);
            first.getInventory().setItem(FALLBACK_SLOT, fallback);
            var sinner = EntityType.PILLAGER.create(helper.getLevel());

            CommonHooks.onLivingDeath(sinner, first.damageSources().playerAttack(first));
            helper.assertTrue(SinnerSoulLedger.effective(diary) == 0 && SinnerSoulLedger.effective(fallback) == 1
                    && DioDiaryItem.owner(diary).isEmpty(), "A user without The World claimed the diary credit");

            first.grantStand(ModStands.THE_WORLD.get());
            CommonHooks.onLivingDeath(sinner, first.damageSources().playerAttack(first));
            helper.assertTrue(SinnerSoulLedger.effective(diary) == 1 && SinnerSoulLedger.effective(secondDiary) == 0
                    && SinnerSoulLedger.effective(fallback) == 1, "A death credited the wrong vessel");
            var owner = DioDiaryItem.owner(diary).orElseThrow();
            helper.assertTrue(owner.id().equals(first.getUUID()), "The first actual credit did not set the owner");

            second.grantStand(ModStands.THE_WORLD.get());
            first.getInventory().setItem(1, ItemStack.EMPTY);
            second.setItemInHand(DIARY_HAND, diary);
            CommonHooks.onLivingDeath(sinner, second.damageSources().playerAttack(second));
            helper.assertTrue(SinnerSoulLedger.effective(diary) == 2 && DioDiaryItem.owner(diary).orElseThrow().equals(owner),
                    "A subsequent player's off-hand credit changed or failed to retain the owner");

            second.setItemInHand(DIARY_HAND, ItemStack.EMPTY);
            SinnerSoulLedger.addWildcard(diary, SinnerQuotas.current().total());
            first.getInventory().setItem(1, diary);
            CommonHooks.onLivingDeath(sinner, first.damageSources().playerAttack(first));
            helper.assertTrue(SinnerSoulLedger.effective(secondDiary) == 1 && SinnerSoulLedger.effective(fallback) == 1,
                    "A full diary prevented the next incomplete diary from recording");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void b10DiaryHoldRequiresAllConditionsAnd100Ticks(GameTestHelper helper) {
        // the run keeps its server config file between runs, so the live value alone cannot show a shipped default
        helper.assertValueEqual(TwohConfig.ASCENSION_HOLD_TICKS.getDefault(), 100, "Default ascension hold ticks");
        try (var player = new TestPlayer(helper, "TwohDiaryAscend"); var uniqueness = new AscensionUniquenessFixture(helper);
                var conditions = new AscensionConditions(helper.getLevel())) {
            conditions.disablePlaceAndMoon();
            uniqueness.login(player);
            helper.assertTrue(StandUniquenessApi.isSameStand(ModStands.THE_WORLD.getId(), TheWorldOverHeavenAddon.STAND_ID),
                    "The diary must evolve The World within its loaded Stand family");
            var world = ModStands.THE_WORLD.get();
            ItemStack diary = completeDiary();
            player.setItemInHand(DIARY_HAND, diary);
            var item = TwohItems.DIO_DIARY.get();
            diary.set(TwohItems.DIARY_STAR.get(), new DiaryStar(new ItemStack(Items.NETHER_STAR)));
            item.use(helper.getLevel(), player, DIARY_HAND);
            helper.assertTrue(!player.isUsingItem() && HeavenPlace.firstMissing(player, diary) == Missing.STAND,
                    "A56_WORLD: a player without The World entered the ritual");
            player.getInventory().setItem(3, DioDiaryItem.star(diary));
            diary.remove(TwohItems.DIARY_STAR.get());

            StandPower power = player.grantStand(world);
            item.use(helper.getLevel(), player, DIARY_HAND);
            helper.assertTrue(!player.isUsingItem() && HeavenPlace.firstMissing(player, diary) == Missing.STAND,
                    "A56_WORLD: dismissed The World could start the hold");
            helper.assertTrue(world.summon(player, power), "Could not summon the original Stand");
            item.use(helper.getLevel(), player, DIARY_HAND);
            helper.assertTrue(!player.isUsingItem() && HeavenPlace.firstMissing(player, diary) == Missing.STAR,
                    "A56_STAR: an inventory-only star could start the hold");

            ItemStack incomplete = new ItemStack(item);
            incomplete.set(TwohItems.DIARY_STAR.get(), new DiaryStar(new ItemStack(Items.NETHER_STAR)));
            player.setItemInHand(DIARY_HAND, incomplete);
            item.use(helper.getLevel(), player, DIARY_HAND);
            helper.assertTrue(!player.isUsingItem() && HeavenPlace.firstMissing(player, incomplete) == Missing.SOULS,
                    "A56_SOULS: an incomplete diary could start the hold");

            diary.set(TwohItems.DIARY_STAR.get(), new DiaryStar(new ItemStack(Items.NETHER_STAR)));
            player.setItemInHand(DIARY_HAND, diary);
            player.prepareFriendAndPasswords();
            item.use(helper.getLevel(), player, DIARY_HAND);
            player.tickHeldItem(9);
            player.releaseUsingItem();
            helper.assertTrue(power.getPowerType() == world && !diary.isEmpty() && player.ascensionFx == null,
                    "A short use ascended or consumed the diary");

            item.use(helper.getLevel(), player, DIARY_HAND);
            player.tickHeldItem(20);
            helper.assertTrue(player.isUsingItem() && !power.isSummoned(), "A56_SURRENDER: continued hold did not recall The World");
            player.releaseUsingItem();
            helper.assertFalse(player.isUsingItem(), "Releasing the diary did not cancel the hold");
            helper.assertTrue(DioDiaryItem.hasStar(diary) && !diary.isEmpty(), "Cancelling a hold took its cost");
            helper.assertTrue(power.isSummoned(), "Cancelling did not re-summon the original Stand");

            String worldLearning = TimeStopLearning.getDefaultLearningName(power);
            power.getCurTypeData()._setSkillUnlocked(worldLearning, true, false);
            power.getCurTypeData().setAbilityLearningProgressPoints(worldLearning, 25.5F,
                    TimeStopLearning.getMaxTrainingPoints(power), power);
            helper.assertTrue(power.getCurTypeData().getAbilityLearningProgressPoints(worldLearning) == 25.5F,
                    "The World training fixture did not apply");
            long previousSouls = TwohSoulEnergy.set(player, 10);

            item.use(helper.getLevel(), player, DIARY_HAND);
            player.tickHeldItem(99);
            helper.assertTrue(player.isUsingItem() && power.getPowerType() == world && !diary.isEmpty(),
                    "A56_TICKS: the ritual completed before its 100th use tick");
            player.tickHeldItem(1);
            helper.assertTrue(TheWorldOverHeavenAddon.isTwoh(player) && power.isSummoned(),
                    "A56_TICKS: the 100th use tick did not switch and summon TWOH");
            var evolved = uniqueness.registry.holding(player.getUUID());
            helper.assertTrue(evolved != null && TheWorldOverHeavenAddon.STAND_ID.equals(evolved.equipped()),
                    "The owner's evolution did not update the core registry");
            helper.assertTrue(player.getItemInHand(DIARY_HAND).isEmpty()
                    && player.getInventory().getItem(3).is(Items.NETHER_STAR), "Ascension consumed the wrong stack");
            helper.assertTrue(TwohSoulEnergy.get(player) == previousSouls + Math.round(5000 * TwohConfig.SOUL_GAIN_MULTIPLIER.get()),
                    "Ascension applied the wrong soul grant");
            helper.assertTrue(power.getCurTypeData().getAbilityLearningProgressPoints(TimeStopLearning.getDefaultLearningName(power))
                    == 25.5F, "The World training was lost at ascension");
            var stand = power.getSummonedStandEntity();
            helper.assertTrue(player.ascensionCount == 1 && !player.ascensionFx.rite() && player.ascensionFx.durationTicks() == 60
                    && player.ascensionFx.standId() == stand.getId() && stand.getCurStandAction() == null,
                    "The awakening must send its own effect once and leave the Stand free");
            giveWholeCorpse(player);
            countParts(player);
            helper.assertTrue(SaintCorpseHolders.isStandUserWithAll(player) && player.ascensionCount == 1
                    && stand.getCurStandAction() == null, "The rite interrupted the awakening");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpseRite")
    public static void theWholeCorpseIsAbsorbedOnlyOnTheOwnersPress(GameTestHelper helper) throws IOException {
        var heaven = TwohRealmGameTests.heavenLevel(helper.getLevel());
        try (var player = new TestPlayer(helper, "RiteHolder"); var host = new TestPlayer(helper, "RiteHost");
                var logins = new AscensionUniquenessFixture(helper)) {
            logins.login(player);
            logins.login(host);
            var type = TheWorldOverHeavenAddon.TWOH.get();
            var power = player.grantStand(type);
            giveWholeCorpse(player);
            helper.assertTrue(type.summon(player, power), "Could not summon outside");
            countParts(player);
            refuseAbsorption(helper, player, CorpsePower.PART_COUNT, "outside");
            helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(host, player), 45)
                    && player.level() == heaven && TwohRealm.isInsideOwnRealm(host, player), "The holder did not enter as a guest");
            try {
                countParts(player);
                helper.assertTrue(power.isSummoned(), "The guest lost the Stand");
                refuseAbsorption(helper, player, CorpsePower.PART_COUNT, "guest");
            } finally {
                RealmService.back(host);
            }
            type.forceUnsummon(player, power);
            enterOwnRealm(helper, player);
            try {
                countParts(player);
                helper.assertFalse(power.isSummoned(), "Completing the corpse summoned the Stand");
                refuseAbsorption(helper, player, CorpsePower.PART_COUNT, "Stand away");
                helper.assertTrue(type.summon(player, power), "Could not summon in the holder's arena");
                int others = CorpsePower.PART_COUNT - 1;
                var last = player.getInventory().removeItemNoUpdate(9 + others);
                countParts(player);
                helper.assertValueEqual(CorpsePower.partIds(player).size(), others, "Published parts without the last one");
                refuseAbsorption(helper, player, others, "a part less");
                player.getInventory().setItem(9 + others, last);
                countParts(player);
                helper.assertTrue(player.mayAbsorb && !host.mayAbsorb && player.ascensionCount == 0,
                        "The last part must reveal the slot only to its holder and wait for the press");
                assertRite(helper, player, power);
                helper.assertFalse(player.mayAbsorb, "The used slot remained available");
                refuseAbsorption(helper, player, 0, "already played");
                helper.assertValueEqual(player.ascensionCount, 1, "A repeated press replayed the rite");
                type.forceUnsummon(player, power);
            } finally {
                RealmService.back(player);
            }

            logins.logout(player);
            try (var returned = new TestPlayer(helper, player.getGameProfile())) {
                logins.login(returned);
                var restored = StandPower.get(returned);
                helper.assertTrue(TheWorldOverHeavenAddon.isTwoh(returned) && SaintCorpseHolders.isStandUserWithAll(returned)
                        && returned.ascensionCount == 0 && !restored.isSummoned(), "Logging in replayed or lost the whole corpse");
                enterOwnRealm(helper, returned);
                try {
                    helper.assertTrue(type.summon(returned, restored), "The returning player could not summon");
                    countParts(returned);
                    refuseAbsorption(helper, returned, 0, "after login");
                    restored.setStand(null);
                    returned.grantStand(type);
                    helper.assertTrue(type.summon(returned, restored), "The new Stand could not summon");
                    countParts(returned);
                    assertRite(helper, returned, restored);
                    restored.setStand(null);
                    returned.grantStand(type);
                    helper.assertTrue(type.summon(returned, restored), "The third Stand could not summon");
                    countParts(returned);
                    helper.assertTrue(returned.mayAbsorb && RealmService.toggle(returned)
                            && TwohRealm.isInsideOwnRealm(returned, returned), "The Dark Dimension did not begin to close");
                    countParts(returned);
                    refuseAbsorption(helper, returned, 0, "while the Dark Dimension closes");
                    restored.setStand(null);
                } finally {
                    RealmService.back(returned);
                }
                logins.logout(returned);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpseRite")
    public static void wholeCorpseAtEvolutionPlaysOnlyTheAwakening(GameTestHelper helper) {
        try (var player = new TestPlayer(helper, "RiteDiary"); var logins = new AscensionUniquenessFixture(helper);
                var conditions = new AscensionConditions(helper.getLevel())) {
            conditions.disablePlaceAndMoon();
            logins.login(player);
            var power = player.grantStand(ModStands.THE_WORLD.get());
            var diary = prepareAscension(helper, player, power);
            giveWholeCorpse(player);
            finishAscensionHold(helper, player, diary);
            var stand = power.getSummonedStandEntity();
            helper.assertTrue(TheWorldOverHeavenAddon.isTwoh(player) && SaintCorpseHolders.isStandUserWithAll(player)
                    && stand != null && stand.getCurStandAction() == null && player.ascensionCount == 1
                    && !player.ascensionFx.rite() && player.ascensionFx.standId() == stand.getId()
                    && player.ascensionFx.durationTicks() == 60, "The whole corpse displaced the awakening");
            refuseAbsorption(helper, player, CorpsePower.PART_COUNT, "evolution outside");
        }
        helper.succeed();
    }

    private static void enterOwnRealm(GameTestHelper helper, TestPlayer player) {
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(player), 45) && TwohRealm.isInsideOwnRealm(player, player),
                "The player did not enter their own Dark Dimension");
    }

    private static boolean pressAbsorption(TestPlayer player) {
        var ability = StandPower.get(player).getAbility("ascension");
        var press = BufferingState.clickOnly();
        AbilityInput.keyPress((short) 61, ability, player, null, InputMethod.CLICK, 0, press, ability.getAbilityId());
        return press.isActionSuccess;
    }

    private static void refuseAbsorption(GameTestHelper helper, TestPlayer player, int carried, String reason) {
        var power = StandPower.get(player);
        int before = player.ascensionCount;
        int absorbed = CorpsePower.absorbedParts(player);
        var stand = power.getSummonedStandEntity();
        var action = stand == null ? null : stand.getCurStandAction();
        helper.assertTrue(power.recomputeAvailableMoves().getContextVariationContainer("ascension") == null
                && !player.mayAbsorb && !pressAbsorption(player), "Absorption shown or accepted " + reason);
        helper.assertTrue(player.ascensionCount == before && CorpsePower.absorbedParts(player) == absorbed
                && power.getSummonedStandEntity() == stand && (stand == null || stand.getCurStandAction() == action),
                "A refused press changed the body or the Stand " + reason);
        for (int i = 0; i < carried; i++) {
            helper.assertTrue(ItemStack.matches(player.getInventory().getItem(9 + i), part(i)),
                    "A refused press took part " + i + " " + reason);
        }
    }

    private static ItemStack part(int index) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(CorpsePower.PART_IDS.get(index)).orElseThrow());
    }

    private static void giveWholeCorpse(TestPlayer player) {
        for (int i = 0; i < CorpsePower.PART_COUNT; i++) {
            player.getInventory().setItem(9 + i, part(i));
        }
    }

    private static void countParts(TestPlayer player) {
        player.tickCount = (player.tickCount / 20 + 1) * 20;
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
    }

    private static void assertRite(GameTestHelper helper, TestPlayer player, StandPower power) {
        var stand = power.getSummonedStandEntity();
        var slot = power.recomputeAvailableMoves().getContextVariationContainer("ascension");
        helper.assertTrue(slot != null && slot.conditionCheck.isPositive() && player.mayAbsorb,
                "The holder cannot select absorption");
        helper.assertTrue(pressAbsorption(player), "The absorption press was refused");
        helper.assertValueEqual(CorpsePower.absorbedParts(player), CorpsePower.PART_COUNT, "Absorbed parts");
        for (int i = 0; i < CorpsePower.PART_COUNT; i++) {
            helper.assertTrue(player.getInventory().getItem(9 + i).isEmpty(), "Part still carried after absorption " + i);
        }
        helper.assertTrue(stand != null && player.ascensionCount == 1 && player.ascensionFx.rite()
                && player.ascensionFx.userId() == player.getId() && player.ascensionFx.standId() == stand.getId()
                && player.ascensionFx.durationTicks() == 60 && player.ascensionFx.startGameTime() == player.level().getGameTime()
                && stand.getCurStandAction() != null && "ascension".equals(stand.getCurStandAction().getEntityAnim().name()),
                "The whole corpse must start exactly one rite and its Stand action together");
    }

    @GameTest(template = "empty")
    public static void b23DiaryHoldRequiresConfiguredHeavenPlace(GameTestHelper helper) {
        var level = helper.getLevel();
        try (var player = new TestPlayer(helper); var conditions = new AscensionConditions(level)) {
            helper.assertTrue(TwohConfig.ASCENSION_NEEDS_PLACE.getDefault()
                    && TwohConfig.HEAVEN_PLACE_X.getDefault() == -8036 && TwohConfig.HEAVEN_PLACE_Z.getDefault() == -2824
                    && TwohConfig.HEAVEN_PLACE_RADIUS.getDefault() == 32
                    && TwohConfig.HEAVEN_PLACE_DIMENSION.getDefault().equals("minecraft:overworld"),
                    "Heaven's default place must follow the specified coordinates, radius and dimension");

            BlockPos site = helper.absolutePos(BlockPos.ZERO);
            conditions.configure(site);
            int x = site.getX();
            int z = site.getZ();
            int radius = HeavenPlace.radius();
            double height = level.getMaxBuildHeight() - 8.0;
            var world = ModStands.THE_WORLD.get();
            var power = player.grantStand(world);
            ItemStack diary = prepareAscension(helper, player, power);
            ItemStack cost = diary.copy();

            player.setPos(x + 0.5 + radius + 1, height, z + 0.5);
            helper.assertTrue(HeavenPlace.isNewMoonNight(player), "The place fixture needs an open new-moon night");
            assertHoldRefused(helper, player, diary,
                    Component.translatable("message.rotp_twoh.ascension_needs_place", x, z, 1));

            var incomplete = new ItemStack(TwohItems.DIO_DIARY.get());
            incomplete.set(TwohItems.DIARY_STAR.get(), new DiaryStar(new ItemStack(Items.NETHER_STAR)));
            player.setItemInHand(DIARY_HAND, incomplete);
            helper.assertTrue(HeavenPlace.firstMissing(player, incomplete) == Missing.SOULS,
                    "An incomplete diary must report souls before place");
            incomplete.use(level, player, DIARY_HAND);
            helper.assertFalse(player.isUsingItem(), "An incomplete diary could start a hold outside Heaven's place");
            player.setItemInHand(DIARY_HAND, diary);

            player.setPos(x + 0.5 + radius, height, z + 0.5);
            startAscensionHold(helper, player, diary);
            player.tickHeldItem(1);
            player.setPos(x + 0.5 + radius + 1, height, z + 0.5);
            player.tickHeldItem(1);
            helper.assertTrue(player.isUsingItem(), "A56_START_ONLY: leaving the site interrupted the hold");
            player.releaseUsingItem();
            assertHoldCancelled(helper, player, power, cost, "Releasing outside Heaven's place");

            TwohConfig.ASCENSION_NEEDS_PLACE.set(false);
            startAscensionHold(helper, player, diary);
            player.stopUsingItem();
            TwohConfig.ASCENSION_NEEDS_PLACE.set(true);

            int movedX = x + 5;
            int movedZ = z - 5;
            TwohConfig.HEAVEN_PLACE_X.set(movedX);
            TwohConfig.HEAVEN_PLACE_Z.set(movedZ);
            TwohConfig.HEAVEN_PLACE_RADIUS.set(2);
            player.setPos(movedX + 0.5, height, movedZ + 0.5 + 3);
            assertHoldRefused(helper, player, diary,
                    Component.translatable("message.rotp_twoh.ascension_needs_place", movedX, movedZ, 1));

            player.setPos(movedX + 0.5, height, movedZ + 0.5 + 2);
            startAscensionHold(helper, player, diary);
            player.stopUsingItem();
            TwohConfig.HEAVEN_PLACE_DIMENSION.set("minecraft:the_nether");
            helper.assertTrue(HeavenPlace.distance(player) == Double.POSITIVE_INFINITY,
                    "The configured coordinates must be inaccessible in another dimension");
            assertHoldRefused(helper, player, diary,
                    Component.translatable("message.rotp_twoh.ascension_needs_place.dimension", movedX, movedZ,
                            DimensionNames.of(Level.NETHER.location())));

            level.setDayTime(6000L);
            level.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(2),
                    "twoh ascend @s");
            helper.assertTrue(TheWorldOverHeavenAddon.isTwoh(player) && ItemStack.matches(cost, diary),
                    "The command must evolve The World regardless of place or moon without consuming a diary");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void b24DiaryHoldRequiresNewMoonNightAndOpenSky(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos openEye = helper.absolutePos(BlockPos.ZERO).atY(level.getMaxBuildHeight() - 10);
        BlockPos coveredEye = openEye.east();
        BlockPos roof = coveredEye.above();
        var previousRoof = level.getBlockState(roof);
        level.setBlockAndUpdate(roof, Blocks.STONE.defaultBlockState());
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(
                level.canSeeSky(openEye) && !level.canSeeSky(coveredEye), "Open sky and roof must have settled"))
                .thenExecute(() -> {
                    try (var player = new TestPlayer(helper); var conditions = new AscensionConditions(level)) {
                        helper.assertTrue(TwohConfig.ASCENSION_NEEDS_NEW_MOON.getDefault(), "The new moon must default to required");
                        conditions.configure(openEye);
                        var power = player.grantStand(ModStands.THE_WORLD.get());
                        ItemStack diary = prepareAscension(helper, player, power);
                        ItemStack cost = diary.copy();
                        player.setPos(Vec3.atBottomCenterOf(openEye.below()));

                        level.setDayTime(18_000L);
                        assertHoldRefused(helper, player, diary,
                                Component.translatable("message.rotp_twoh.ascension_needs_moon", 4));
                        level.setDayTime(3 * 24_000L + 18_000L);
                        assertHoldRefused(helper, player, diary,
                                Component.translatable("message.rotp_twoh.ascension_needs_moon", 1));
                        level.setDayTime(5 * 24_000L + 18_000L);
                        assertHoldRefused(helper, player, diary,
                                Component.translatable("message.rotp_twoh.ascension_needs_moon", 7));

                        level.setDayTime(4 * 24_000L + 6000L);
                        Component tonight = Component.translatable("message.rotp_twoh.ascension_needs_moon.tonight");
                        assertHoldRefused(helper, player, diary, tonight);
                        level.setDayTime(4 * 24_000L + 13_000L);
                        startAscensionHold(helper, player, diary);
                        player.stopUsingItem();
                        player.setPos(Vec3.atBottomCenterOf(coveredEye.below()));
                        assertHoldRefused(helper, player, diary, tonight);

                        player.setPos(Vec3.atBottomCenterOf(openEye.below()));
                        level.setDayTime(4 * 24_000L + 23_000L);
                        startAscensionHold(helper, player, diary);
                        player.tickHeldItem(1);
                        player.setPos(Vec3.atBottomCenterOf(coveredEye.below()));
                        player.tickHeldItem(1);
                        helper.assertTrue(player.isUsingItem(), "A56_START_ONLY: moving under a roof interrupted the hold");
                        player.releaseUsingItem();
                        assertHoldCancelled(helper, player, power, cost, "Releasing under a roof");

                        player.setPos(Vec3.atBottomCenterOf(openEye.below()));
                        startAscensionHold(helper, player, diary);
                        player.tickHeldItem(1);
                        level.setDayTime(4 * 24_000L + 23_001L);
                        player.tickHeldItem(1);
                        helper.assertTrue(player.isUsingItem(), "A56_START_ONLY: dawn interrupted the hold");
                        player.releaseUsingItem();
                        assertHoldCancelled(helper, player, power, cost, "Releasing at dawn");

                        TwohConfig.ASCENSION_NEEDS_NEW_MOON.set(false);
                        level.setDayTime(6000L);
                        player.setPos(Vec3.atBottomCenterOf(coveredEye.below()));
                        startAscensionHold(helper, player, diary);
                    } finally {
                        level.setBlockAndUpdate(roof, previousRoof);
                    }
                }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void b25DiaryAscendsWithAnOwnedFriendAtResolveZero(GameTestHelper helper) {
        var level = helper.getLevel();
        try (var player = new TestPlayer(helper); var conditions = new AscensionConditions(level)) {
            BlockPos site = helper.absolutePos(BlockPos.ZERO);
            conditions.configure(site);
            var power = player.grantStand(ModStands.THE_WORLD.get());
            ItemStack diary = prepareAscension(helper, player, power);
            power.setResolveLevel(0);
            helper.assertTrue(power.getResolveLevel() == 0, "Could not set The World's resolve to zero");
            player.setPos(Vec3.atBottomCenterOf(site.atY(level.getMaxBuildHeight() - 8)));
            finishAscensionHold(helper, player, diary);
            helper.assertTrue(TheWorldOverHeavenAddon.isTwoh(player) && diary.isEmpty(),
                    "A player with zero resolve and all six conditions met must ascend");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void heavenSiteGetsOneWaterAndAirFoothold(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos center = helper.absolutePos(BlockPos.ZERO).atY(level.getSeaLevel());
        BlockPos from = center.offset(-4, 0, -4);
        BlockPos to = center.offset(4, 0, 4);
        BlockPos kept = center.offset(2, 0, 1);
        BlockPos outside = center.offset(5, 0, 0);
        Map<BlockPos, BlockState> original = new LinkedHashMap<>();
        try (var player = new TestPlayer(helper); var conditions = new AscensionConditions(level)) {
            conditions.configure(center);
            for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
                original.put(pos.immutable(), level.getBlockState(pos));
                level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            }
            original.put(outside, level.getBlockState(outside));
            level.setBlockAndUpdate(outside, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(center, Blocks.WATER.defaultBlockState());
            level.setBlockAndUpdate(kept, Blocks.OBSIDIAN.defaultBlockState());

            player.setPos(Vec3.atCenterOf(center).add(129, 0, 0));
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            helper.assertTrue(level.getBlockState(center).is(Blocks.WATER), "The foothold appeared before the first approach");

            player.setPos(Vec3.atCenterOf(center).add(128, 0, 0));
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
                helper.assertTrue(level.getBlockState(pos).is(pos.equals(kept) ? Blocks.OBSIDIAN : Blocks.STONE_BRICKS),
                        "The foothold did not preserve the block or fill its 9-by-9 footprint at " + pos);
            }
            helper.assertTrue(level.getBlockState(outside).isAir(), "The foothold extended past 9-by-9");

            level.setBlockAndUpdate(center, Blocks.AIR.defaultBlockState());
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            helper.assertTrue(level.getBlockState(center).isAir(), "A removed foothold block was built a second time");
        } finally {
            original.forEach(level::setBlockAndUpdate);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a56FriendMustBeAliveOwnedAndWithin32Blocks(GameTestHelper helper) {
        var level = helper.getLevel();
        try (var player = new TestPlayer(helper); var conditions = new AscensionConditions(level)) {
            conditions.disablePlaceAndMoon();
            var power = player.grantStand(ModStands.THE_WORLD.get());
            ItemStack diary = prepareAscension(helper, player, power);
            Wolf wolf = player.friend;
            wolf.setOwnerUUID(UUID.randomUUID());
            helper.assertTrue(HeavenPlace.firstMissing(player, diary) == Missing.FRIEND,
                    "A56_FRIEND_OWNER: another player's animal satisfied the condition");

            wolf.setOwnerUUID(player.getUUID());
            var at = player.position();
            wolf.setPos(at.add(0, 33, 0));
            helper.assertTrue(HeavenPlace.firstMissing(player, diary) == Missing.FRIEND,
                    "A56_FRIEND_RANGE: accepted an owned animal beyond 32 blocks");
            wolf.setPos(at.add(0, 32, 0));
            helper.assertTrue(HeavenPlace.firstMissing(player, diary) == Missing.NONE,
                    "A56_FRIEND_RANGE: rejected the inclusive 32-block boundary");
            wolf.setHealth(0);
            helper.assertTrue(HeavenPlace.firstMissing(player, diary) == Missing.FRIEND,
                    "A56_FRIEND_LIVING: a dead animal satisfied the condition");

            var follower = ModEntityTypes.HUNGRY_ZOMBIE.get().create(level);
            follower.setOwner(player);
            follower.setPos(at.add(0, 0, 2));
            level.addFreshEntity(follower);
            try {
                helper.assertTrue(CreatureBonds.isBondedTo(follower, player.getUUID())
                                && TwohAscensionRequirements.friend(player).orElse(null) == follower
                                && HeavenPlace.firstMissing(player, diary) == Missing.NONE,
                        "A56_FRIEND_FOLLOWER: the core-owned follower was missed");
                PowerClass.STAND.attachGet(follower).setStand(ModStands.STAR_PLATINUM.get());
                helper.assertTrue(StandPower.get(follower).hasPower()
                                && TwohAscensionRequirements.friend(player).orElse(null) == follower
                                && HeavenPlace.firstMissing(player, diary) == Missing.NONE,
                        "A56_FRIEND_FOLLOWER_STAND: a bonded follower with a Stand was missed");
            } finally {
                follower.discard();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void tamedMaidCanBeTheDiaryFriend(GameTestHelper helper) {
        if (!ModList.get().isLoaded("touhou_little_maid")) {
            helper.assertFalse(Boolean.getBoolean("rotp.twoh.gametest.requireIntegrationHosts"),
                    "The diary friend test needs Touhou Little Maid");
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var maidType = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.parse("touhou_little_maid:maid")).orElseThrow();
        var maid = (TamableAnimal) maidType.create(level);
        try (var player = new TestPlayer(helper)) {
            maid.tame(player);
            maid.setPos(player.position().add(0, 0, 2));
            level.addFreshEntity(maid);
            helper.assertTrue(TwohAscensionRequirements.friend(player).orElse(null) == maid,
                    "The player's tamed maid could not qualify as the trusted friend");
        } finally {
            maid.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a56EveryPasswordIsRequiredAndDiaryShowsBothHints(GameTestHelper helper) {
        try (var player = new TestPlayer(helper); var conditions = new AscensionConditions(helper.getLevel())) {
            conditions.disablePlaceAndMoon();
            ItemStack diary = prepareAscension(helper, player, player.grantStand(ModStands.THE_WORLD.get()));
            var settings = TwohAscensionRequirements.settings();
            helper.assertTrue(settings.advancements().size() == 14, "A56_PASSWORDS: the default list must have fourteen entries");
            for (ResourceLocation id : settings.advancements()) {
                setAdvancement(player, id, false);
                assertHoldRefused(helper, player, diary, Component.translatable("message.rotp_twoh.ascension_needs_passwords"));
                var row = TwohAscensionRequirements.diaryData(player, diary).phrases().stream()
                        .filter(phrase -> phrase.advancement().equals(id)).findFirst().orElseThrow();
                helper.assertFalse(row.complete(), "A56_PASSWORDS: incomplete row showed as complete: " + id);
                setAdvancement(player, id, true);
            }
            var data = TwohAscensionRequirements.diaryData(player, diary);
            helper.assertTrue(data.allPhrasesComplete() && data.friend().orElseThrow().equals(player.friend.getDisplayName()),
                    "A56_DIARY: completed phrases or the friend's display name were missing");
            helper.assertTrue(data.phrases().get(9).hint().stream().anyMatch(Component.translatable(
                            "diary.rotp_twoh.ascension.password_hint.stand_kill_stand")::equals)
                            && data.phrases().get(13).hint().stream().anyMatch(Component.translatable(
                            "diary.rotp_twoh.ascension.password_hint.soul")::equals),
                    "A56_DIARY_HINT: one of the two hints was missing");

            var replacement = settings.advancements().getLast();
            var restore = TwohAscensionRequirements.installSettings(() ->
                    new TwohAscensionRequirements.Settings(32, 100, List.of(replacement)));
            try {
                var original = settings.advancements().getFirst();
                setAdvancement(player, original, false);
                helper.assertTrue(HeavenPlace.firstMissing(player, diary) == Missing.NONE,
                        "A56_PASSWORD_SETTINGS: the original list remained mandatory");
                setAdvancement(player, replacement, false);
                helper.assertTrue(HeavenPlace.firstMissing(player, diary) == Missing.PASSWORDS,
                        "A56_PASSWORD_SETTINGS: the configured list was ignored");
            } finally {
                TwohAscensionRequirements.installSettings(restore);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a56SurrenderBlocksStandUseAndReleaseRestoresOriginalWorld(GameTestHelper helper) {
        var calls = new ArrayList<String>();
        var presentation = TwohAscensionRite.installPresentation(new TwohAscensionRite.Presentation() {
            @Override public void recitationStarted(ServerPlayer player) { calls.add("start"); }
            @Override public void recitationEnded(ServerPlayer player, boolean completed) { calls.add("end:" + completed); }
        });
        try (var player = new TestPlayer(helper); var conditions = new AscensionConditions(helper.getLevel())) {
            conditions.disablePlaceAndMoon();
            var world = ModStands.THE_WORLD.get();
            var power = player.grantStand(world);
            ItemStack diary = prepareAscension(helper, player, power);
            ItemStack cost = diary.copy();
            var original = power.getStandInstance().orElseThrow();
            long originalSouls = TwohSoulEnergy.get(player);
            startAscensionHold(helper, player, diary);
            helper.assertTrue(!power.isSummoned() && power.getStandInstance().orElseThrow() == original,
                    "A56_SURRENDER: the rite failed to recall The World or changed ownership");
            helper.assertTrue(TwohAscensionRequirements.diaryData(player, diary).courage(),
                    "A56_SURRENDER: the diary did not report courage during recitation");
            world.onUserSummonCommand(player, power);
            helper.assertTrue(!power.isSummoned(), "A56_SUMMON_LOCK: a summon command bypassed the rite");
            var refusal = AbilityRefusals.refusal(power.getAbility("time_stop"), power);
            helper.assertTrue(refusal != null && !refusal.isPositive(), "A56_ABILITY_LOCK: an action bypassed the rite");
            player.tickHeldItem(99);
            player.releaseUsingItem();
            helper.assertTrue(power.isSummoned() && power.getStandInstance().orElseThrow() == original
                            && !TwohAscensionRite.isReciting(player), "A56_RESTORE: release did not restore the original Stand");
            helper.assertTrue(ItemStack.matches(cost, diary) && TwohSoulEnergy.get(player) == originalSouls,
                    "A56_RESTORE: release consumed its cost");
            helper.assertTrue(calls.equals(List.of("start", "end:false")), "A56_VOICE: wrong recitation lifecycle: " + calls);
        } finally {
            TwohAscensionRite.installPresentation(presentation);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a56RecitationIsAudibleNearbyAndStopsOnReleaseAndFinish(GameTestHelper helper) {
        var level = helper.getLevel();
        var sound = TheWorldOverHeavenAddon.id("twoh.voice.ascension_phrases");
        try (var player = new TestPlayer(helper, "PhraseCaster"); var near = new TestPlayer(helper, "PhraseNear");
                var far = new TestPlayer(helper, "PhraseFar"); var logins = new AscensionUniquenessFixture(helper);
                var conditions = new AscensionConditions(level)) {
            conditions.disablePlaceAndMoon();
            logins.login(player);
            logins.login(near);
            logins.login(far);
            near.setPos(player.position().add(4, 0, 0));
            far.setPos(player.position().add(40, 0, 0));
            var power = player.grantStand(ModStands.THE_WORLD.get());
            ItemStack diary = prepareAscension(helper, player, power);
            startAscensionHold(helper, player, diary);
            helper.assertTrue(player.phrasePlays(sound, player) == 1 && near.phrasePlays(sound, player) == 1
                            && far.phrasePlays(sound, player) == 0,
                    "A56_PHRASES_PLAY: caster and nearby listener did not hear the same registered spatial voice");
            player.tickHeldItem(12);
            helper.assertTrue(near.phraseStops(sound) == 0, "A56_PHRASES_EARLY_STOP: voice stopped while still reciting");
            player.releaseUsingItem();
            helper.assertTrue(player.phraseStops(sound) == 1 && near.phraseStops(sound) == 1 && far.phraseStops(sound) == 0,
                    "A56_PHRASES_RELEASE: release did not stop the voice for its listeners");
            finishAscensionHold(helper, player, diary);
            helper.assertTrue(TheWorldOverHeavenAddon.isTwoh(player) && near.phrasePlays(sound, player) == 2
                            && near.phraseStops(sound) == 2,
                    "A56_PHRASES_FINISH: completing the rite did not stop its recitation");
        }
        helper.succeed();
    }

    /** A rewind gives a living man another body. The one that recited is gone, so nothing may keep his Stand from him. */
    @GameTest(template = "empty")
    public static void aRewindEndsTheRecitation(GameTestHelper helper) {
        var sound = TheWorldOverHeavenAddon.id("twoh.voice.ascension_phrases");
        try (var player = new TestPlayer(helper, "PhraseRewound"); var near = new TestPlayer(helper, "PhraseWitness");
                var logins = new AscensionUniquenessFixture(helper); var conditions = new AscensionConditions(helper.getLevel())) {
            conditions.disablePlaceAndMoon();
            logins.login(player);
            logins.login(near);
            var world = ModStands.THE_WORLD.get();
            startAscensionHold(helper, player, prepareAscension(helper, player, player.grantStand(world)));
            var online = player.server.getPlayerList();
            var rewound = online.respawn(player, true, Entity.RemovalReason.CHANGED_DIMENSION);
            player.connection.player = rewound;
            var power = StandPower.get(rewound);
            try {
                helper.assertFalse(TwohAscensionRite.isReciting(rewound), "In his new body he still counts as reciting");
                world.onUserSummonCommand(rewound, power);
                helper.assertTrue(power.isSummoned(), "The rite of his old body kept his Stand from him");
                helper.assertTrue(player.phraseStops(sound) == 1 && near.phraseStops(sound) == 1,
                        "The voice of his old body went on");
            } finally {
                power.setStand(null);
                online.remove(rewound);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a56TakingDamageDoesNotInterruptRecitation(GameTestHelper helper) {
        var level = helper.getLevel();
        try (var player = new TestPlayer(helper); var conditions = new AscensionConditions(level)) {
            conditions.disablePlaceAndMoon();
            for (int tick = 0; tick < 60; tick++) {
                player.tick();
            }
            var power = player.grantStand(ModStands.THE_WORLD.get());
            ItemStack diary = prepareAscension(helper, player, power);
            startAscensionHold(helper, player, diary);
            player.tickHeldItem(25);
            float health = player.getHealth();
            var attacker = EntityType.ZOMBIE.create(level);
            try {
                helper.assertTrue(player.hurt(level.damageSources().mobAttack(attacker), 2.0F) && player.getHealth() < health,
                        "A56_HURT_PREMISE: the normal damage path did not hurt the player");
                player.tickHeldItem(74);
                helper.assertTrue(player.isUsingItem() && !power.isSummoned(),
                        "A56_HURT: taking damage interrupted the ritual or returned The World");
                player.tickHeldItem(1);
                helper.assertTrue(TheWorldOverHeavenAddon.isTwoh(player), "A56_HURT: the complete recitation did not evolve");
            } finally {
                attacker.discard();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void fullResolveVampireCompletesSoulPasswordWithoutTheSoulAdvancement(GameTestHelper helper) {
        try (var player = new TestPlayer(helper); var conditions = new AscensionConditions(helper.getLevel())) {
            conditions.disablePlaceAndMoon();
            ItemStack diary = prepareAscension(helper, player, player.grantStand(ModStands.THE_WORLD.get()));
            setAdvancement(player, PHRASE_14, false);
            setAdvancement(player, STAND_MAX, false);
            var race = PowerClass.PLAYER_POWER.attachGet(player);
            race.setPowerType(ModPlayerPowers.VAMPIRISM.get());
            assertPassword(helper, player, diary, PHRASE_14, false, Missing.PASSWORDS);

            race.setPowerType(null);
            setAdvancement(player, STAND_MAX, true);
            boolean hardcore = player.serverLevel().getLevelData().isHardcore();
            assertPassword(helper, player, diary, PHRASE_14, hardcore, hardcore ? Missing.NONE : Missing.PASSWORDS);

            race.setPowerType(ModPlayerPowers.VAMPIRISM.get());
            assertPassword(helper, player, diary, PHRASE_14, true, Missing.NONE);
            startAscensionHold(helper, player, diary);
            player.releaseUsingItem();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void standVictoryPasswordExcludesFollowersAndCountsPowerUsersAndBosses(GameTestHelper helper) {
        var level = helper.getLevel();
        try (var player = new TestPlayer(helper); var bossKiller = new TestPlayer(helper);
                var conditions = new AscensionConditions(level)) {
            conditions.disablePlaceAndMoon();
            var power = player.grantStand(ModStands.THE_WORLD.get());
            ItemStack diary = prepareAscension(helper, player, power);
            var legacy = player.server.getAdvancements().get(PHRASE_10);
            for (String criterion : legacy.value().criteria().keySet()) {
                player.getAdvancements().revoke(legacy, criterion);
            }
            var stand = power.getSummonedStandEntity();
            var hamon = EntityType.VILLAGER.create(level);
            var plain = EntityType.ZOMBIE.create(level);
            try {
                PowerClass.PLAYER_POWER.attachGet(hamon).setPowerType(ModPlayerPowers.HAMON.get());
                PowerClass.STAND.attachGet(player.friend).setStand(ModStands.STAR_PLATINUM.get());
                DamageSource standHit = level.damageSources().mobAttack(stand);
                CommonHooks.onLivingDeath(player.friend, standHit);
                helper.assertTrue(player.getAdvancements().getOrStartProgress(legacy).isDone(),
                        "The core kill advancement did not award the legacy result exercised by this fixture");
                assertPassword(helper, player, diary, PHRASE_10, false, Missing.PASSWORDS);
                CommonHooks.onLivingDeath(stand, standHit);
                CommonHooks.onLivingDeath(plain, standHit);
                CommonHooks.onLivingDeath(hamon, level.damageSources().playerAttack(player));
                assertPassword(helper, player, diary, PHRASE_10, false, Missing.PASSWORDS);

                CommonHooks.onLivingDeath(hamon, standHit);
                assertPassword(helper, player, diary, PHRASE_10, true, Missing.NONE);
            } finally {
                hamon.discard();
                plain.discard();
            }

            StandPower bossKillerPower = bossKiller.grantStand(ModStands.THE_WORLD.get());
            ItemStack bossDiary = prepareAscension(helper, bossKiller, bossKillerPower);
            setAdvancement(bossKiller, PHRASE_10, false);
            var boss = EntityType.WARDEN.create(level);
            var arrow = new Arrow(level, bossKiller, new ItemStack(Items.ARROW), null);
            try {
                StandDamageContext.claim(arrow, bossKillerPower);
                CommonHooks.onLivingDeath(boss, level.damageSources().arrow(arrow, bossKiller));
                assertPassword(helper, bossKiller, bossDiary, PHRASE_10, true, Missing.NONE);
            } finally {
                boss.discard();
                arrow.discard();
            }
        }
        helper.succeed();
    }

    private static void assertPassword(GameTestHelper helper, TestPlayer player, ItemStack diary, ResourceLocation id,
            boolean complete, Missing missing) {
        var row = TwohAscensionRequirements.diaryData(player, diary).phrases().stream()
                .filter(phrase -> phrase.advancement().equals(id)).findFirst().orElseThrow();
        helper.assertTrue(row.complete() == complete && HeavenPlace.firstMissing(player, diary) == missing,
                "The diary and the rite did not agree on " + id + " being " + (complete ? "complete" : "missing"));
    }

    private static void setAdvancement(ServerPlayer player, ResourceLocation id, boolean complete) {
        var advancement = player.server.getAdvancements().get(id);
        if (advancement == null) {
            throw new AssertionError("Missing test advancement " + id);
        }
        var progress = player.getAdvancements().getOrStartProgress(advancement);
        for (String criterion : advancement.value().criteria().keySet()) {
            if (complete) progress.grantProgress(criterion);
            else progress.revokeProgress(criterion);
        }
    }

    @GameTest(template = "empty")
    public static void o51AscensionRefusesAnotherFamilyHolderOnlineAndOffline(GameTestHelper helper) {
        try (var holder = new TestPlayer(helper, "TwohDiaryHolder"); var player = new TestPlayer(helper, "TwohDiaryClaim");
                var uniqueness = new AscensionUniquenessFixture(helper); var conditions = new AscensionConditions(helper.getLevel())) {
            conditions.disablePlaceAndMoon();
            var world = ModStands.THE_WORLD.get();
            var destination = TheWorldOverHeavenAddon.STAND_ID;
            uniqueness.login(holder);
            uniqueness.login(player);
            helper.assertTrue(holder.grantStand(world).getPowerType() == world, "Could not register the other owner");
            StandPower power;
            try (var ignored = StandUniqueness.override()) {
                power = player.grantStand(world);
            }
            // The fixture registry recognizes only the other owner, while the claimant's diary remains eligible.
            uniqueness.registry.readFrom(new CompoundTag());
            StandUniqueness.sync(holder);
            helper.assertTrue(uniqueness.registry.snapshot().online().contains(holder.getUUID())
                    && uniqueness.registry.holding(player.getUUID()) == null && StandUniquenessApi.isCountedPlayer(player),
                    "The online holder fixture did not create a conflict in the core registry");
            ItemStack diary = prepareAscension(helper, player, power);
            var onlineRefusal = StandUniquenessApi.refusal(player, destination);
            helper.assertTrue(onlineRefusal.isPresent() && StandUniquenessApi.exactStandRefusal(player, destination).isEmpty(),
                    "The online holder must block through the core family check");
            assertAscensionRefused(helper, player, power, diary, onlineRefusal.orElseThrow());

            uniqueness.logout(holder);
            helper.assertTrue(!uniqueness.registry.snapshot().online().contains(holder.getUUID())
                    && holder.getServer().getPlayerList().getPlayer(holder.getUUID()) == null,
                    "The holder remained online in the fixture");
            var offlineRefusal = StandUniquenessApi.refusal(player, destination);
            helper.assertTrue(offlineRefusal.isPresent(), "The core released an ordinary holder on logout");
            assertAscensionRefused(helper, player, power, diary, offlineRefusal.orElseThrow());
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void o51GrandfatheredFamilyRefusesSecondAscensionUntilNormalLoss(GameTestHelper helper) {
        try (var first = new TestPlayer(helper, "TwohDiaryFirst"); var second = new TestPlayer(helper, "TwohDiarySecond");
                var uniqueness = new AscensionUniquenessFixture(helper); var conditions = new AscensionConditions(helper.getLevel())) {
            conditions.disablePlaceAndMoon();
            var world = ModStands.THE_WORLD.get();
            var destination = TheWorldOverHeavenAddon.STAND_ID;
            uniqueness.login(first);
            uniqueness.login(second);
            StandPower firstPower = first.grantStand(world);
            StandPower secondPower;
            try (var ignored = StandUniqueness.override()) {
                secondPower = second.grantStand(world);
            }
            helper.assertTrue(uniqueness.registry.holding(first.getUUID()) != null
                    && uniqueness.registry.holding(second.getUUID()) != null, "The duplicate holders did not enter the registry");
            helper.assertTrue(StandUniquenessApi.refusal(first, destination).isEmpty()
                    && StandUniquenessApi.exactStandRefusal(first, destination).isEmpty(),
                    "A second grandfathered base form blocked the first evolution");
            helper.assertTrue(TwohAscension.ascend(first) && TheWorldOverHeavenAddon.isTwoh(first),
                    "The command ascension path did not evolve the first owner");
            helper.assertTrue(StandUniquenessApi.refusal(second, destination).isEmpty(),
                    "Ordinary core evolution no longer admits grandfathered holders");
            var refusal = StandUniquenessApi.exactStandRefusal(second, destination);
            helper.assertTrue(refusal.isPresent(), "The core exact check did not see the occupied destination");
            ItemStack diary = prepareAscension(helper, second, secondPower);
            assertAscensionRefused(helper, second, secondPower, diary, refusal.orElseThrow());

            var context = new TransitionContext(TheWorldOverHeavenAddon.id("test_stand_loss"), first);
            helper.assertTrue(StandPowerTransitions.clear(firstPower, context).applied()
                    && uniqueness.registry.holding(first.getUUID()) == null,
                    "A normal Stand loss did not release the destination in the core registry");
            finishAscensionHold(helper, second, diary);
            helper.assertTrue(TheWorldOverHeavenAddon.isTwoh(second) && second.getItemInHand(DIARY_HAND).isEmpty(),
                    "The same eligible diary could not ascend once the held Stand was lost");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void twohSurvivesDeathAndIgnoresOldRegressionFlag(GameTestHelper helper) {
        var level = helper.getLevel();
        var keepStand = keepPowersSetting("keepStandOnDeath");
        var dropDisc = keepPowersSetting("dropStandDisc");
        boolean previousKeep = keepStand.get();
        boolean previousDrop = dropDisc.get();
        try (var killer = new TestPlayer(helper); var victim = new TestPlayer(helper);
                var respawned = new TestPlayer(helper, victim.getGameProfile())) {
            keepStand.set(false);
            dropDisc.set(false);
            helper.assertFalse(JojoModConfig.getCommonConfigInstance(false).keepStandOnDeath.get(),
                    "The fixture could not make the core take Stands at death");
            victim.grantStand(ModStands.THE_WORLD.get());
            helper.assertTrue(TwohAscension.ascend(victim) && TheWorldOverHeavenAddon.isTwoh(victim),
                    "The operator ascension did not evolve The World");
            TwohSoulEnergy.set(victim, 99);
            StandPower power = StandPower.get(victim);
            helper.assertTrue(power.getPowerType().keepOnDeath(power),
                    "TWOH must stay through death even where the core takes Stands at death");
            try (var clone = new TestPlayer(helper)) {
                power.onPlayerClone(clone, true);
                helper.assertTrue(TheWorldOverHeavenAddon.isTwoh(clone), "The core's death clone did not carry TWOH");
            }

            var persisted = victim.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
            persisted.putBoolean("rotp_twoh:regression", true);
            victim.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
            victim.setHealth(0);
            CommonHooks.onLivingDeath(victim, level.damageSources().playerAttack(killer));
            respawned.restoreFrom(victim, false);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(respawned, false));
            helper.assertTrue(TheWorldOverHeavenAddon.isTwoh(respawned) && TwohSoulEnergy.get(respawned) == 99,
                    "TWOH or the soul balance was lost when the player died with an old regression flag");
            helper.assertFalse(TwohAscension.ascend(respawned), "An ascended player was able to ascend again");
        } finally {
            keepStand.set(previousKeep);
            dropDisc.set(previousDrop);
        }
        helper.succeed();
    }

    /** The core's ConfigValue.set does not reach a value read from the config file; its spec entry does. */
    private static ModConfigSpec.ConfigValue<Boolean> keepPowersSetting(String name) {
        return JojoModConfig.COMMON_SPEC.getValues().get(List.of("Keep Powers After Death", name));
    }

    @GameTest(template = "empty")
    public static void b13DiaryRecipeAndFallbackChestPage(GameTestHelper helper) {
        var level = helper.getLevel();
        var recipes = level.getRecipeManager();
        var recipeId = TheWorldOverHeavenAddon.id("dio_diary");
        helper.assertTrue(recipes.byKey(recipeId).isPresent() == TwohConfig.CRAFTABLE_DIARY.get(),
                "Recipe loading did not follow craftableDiary");
        helper.assertTrue(recipes.byKey(TheWorldOverHeavenAddon.id("diary_page")).isEmpty(), "Note pages have a crafting recipe");
        checkCraftabilityCondition(helper);

        if (TwohConfig.CRAFTABLE_DIARY.get()) {
            ItemStack page = new ItemStack(TwohItems.DIARY_PAGE.get());
            ItemStack otherPage = page;
            if (ModList.get().isLoaded("rotp_shadowtheworld")) {
                otherPage = BuiltInRegistries.ITEM.getTag(DIARY_PAGES).orElseThrow().stream()
                        .filter(holder -> holder.value() != TwohItems.DIARY_PAGE.get()).findFirst().orElseThrow().value().getDefaultInstance();
            }
            var layout = List.of(page, new ItemStack(Items.LEATHER), otherPage, otherPage, ItemStack.EMPTY,
                    page, page, otherPage, page);
            var recipe = recipes.getRecipeFor(RecipeType.CRAFTING, CraftingInput.of(3, 3, layout), level).orElseThrow();
            helper.assertTrue(recipe.id().equals(recipeId)
                    && recipe.value().assemble(CraftingInput.of(3, 3, layout), level.registryAccess()).is(TwohItems.DIO_DIARY.get()),
                    "Seven tagged pages and leather did not produce the diary");
        }

        var loot = level.getServer().reloadableRegistries();
        var params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN,
                Vec3.atCenterOf(helper.absolutePos(BlockPos.ZERO))).create(LootContextParamSets.CHEST);
        var city = loot.getLootTable(BuiltInLootTables.ANCIENT_CITY);
        var iceBox = loot.getLootTable(BuiltInLootTables.ANCIENT_CITY_ICE_BOX);
        RandomSource random = RandomSource.create(773);
        int hits = 0;
        for (int roll = 0; roll < 400; roll++) {
            int pages = countPages(city.getRandomItems(params, random));
            helper.assertTrue(pages <= 1 && countPages(iceBox.getRandomItems(params, random)) == 0,
                    "More than one page or a page outside the ancient-city main chest");
            hits += pages;
        }
        if (ModList.get().isLoaded("rotp_shadowtheworld")) {
            helper.assertTrue(hits == 0, "TWOH dropped its fallback page while Shadow The World was loaded");
        } else {
            helper.assertTrue(hits >= 70 && hits <= 130, "Expected ~25% page loot in 400 seeded chests, got " + hits);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theDiaryLiesBehindItsPagesInTheCreativeTab(GameTestHelper helper) {
        var level = helper.getLevel();
        var tab = ModItems.MAIN_TAB.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(level.enabledFeatures(), true, level.registryAccess()));
        for (var entries : List.of(tab.getDisplayItems(), tab.getSearchTabDisplayItems())) {
            var shown = List.copyOf(entries);
            var diaries = shown.stream().filter(stack -> stack.is(TwohItems.DIO_DIARY.get())).toList();
            helper.assertValueEqual(diaries.size(), 1, "Diaries in the creative tab or its search");
            int at = shown.indexOf(diaries.getFirst());
            helper.assertTrue(at > 0 && shown.get(at - 1).is(DIARY_PAGES),
                    "The diary does not follow its pages but " + (at > 0 ? shown.get(at - 1) : "nothing"));
        }
        helper.succeed();
    }

    private static void assertContents(GameTestHelper helper, ItemStack diary, DiaryOwner owner, ItemStack stars) {
        helper.assertTrue(DioDiaryItem.owner(diary).orElseThrow().equals(owner)
                && ItemStack.isSameItemSameComponents(DioDiaryItem.star(diary), stars)
                && DioDiaryItem.star(diary).getCount() == 1, "Diary components did not round-trip");
    }

    private static void registerTestFallback() {
        if (!testVesselRegistered) {
            SinnerVessels.register(TheWorldOverHeavenAddon.id("gametest_diary_fallback"), 50,
                    (killer, victim) -> killer instanceof TestPlayer && killer.getInventory().getItem(FALLBACK_SLOT).is(Items.BONE)
                            ? killer.getInventory().getItem(FALLBACK_SLOT) : ItemStack.EMPTY);
            testVesselRegistered = true;
        }
    }

    private static ItemStack completeDiary() {
        var diary = new ItemStack(TwohItems.DIO_DIARY.get());
        SinnerSoulLedger.addWildcard(diary, SinnerQuotas.current().total());
        return diary;
    }

    private static ItemStack prepareAscension(GameTestHelper helper, TestPlayer player, StandPower power) {
        helper.assertTrue(power.getPowerType() == ModStands.THE_WORLD.get()
                && power.getPowerType().summon(player, power), "Could not summon The World");
        ItemStack diary = completeDiary();
        diary.set(TwohItems.DIARY_STAR.get(), new DiaryStar(new ItemStack(Items.NETHER_STAR)));
        player.setItemInHand(DIARY_HAND, diary);
        player.prepareFriendAndPasswords();
        TwohSoulEnergy.set(player, 25);
        return diary;
    }

    private static void assertHoldRefused(GameTestHelper helper, TestPlayer player, ItemStack diary, Component reason) {
        player.messages.clear();
        diary.use(player.level(), player, DIARY_HAND);
        helper.assertFalse(player.isUsingItem(), "Diary started a hold despite " + reason.getContents());
        helper.assertTrue(player.messages.contains(new DisplayedMessage(reason, true)),
                "Expected action-bar reason " + reason.getContents() + ", got " + player.messages);
    }

    private static void startAscensionHold(GameTestHelper helper, TestPlayer player, ItemStack diary) {
        player.positionFriend();
        diary.use(player.level(), player, DIARY_HAND);
        helper.assertTrue(player.isUsingItem() && player.getUseItem() == diary,
                "The eligible diary never entered its ascension hold");
    }

    private static void assertHoldCancelled(GameTestHelper helper, TestPlayer player, StandPower power, ItemStack cost,
            String change) {
        helper.assertFalse(player.isUsingItem(), change + " did not cancel the hold");
        helper.assertTrue(ItemStack.matches(cost, player.getItemInHand(DIARY_HAND))
                && power.getPowerType() == ModStands.THE_WORLD.get() && power.isSummoned(),
                change + " changed the diary or star, or failed to restore The World");
    }

    private static void finishAscensionHold(GameTestHelper helper, TestPlayer player, ItemStack diary) {
        startAscensionHold(helper, player, diary);
        player.tickHeldItem(DioDiaryItem.ASCENSION_TICKS);
        helper.assertFalse(player.isUsingItem(), "The diary did not finish its use");
    }

    private static void assertAscensionRefused(GameTestHelper helper, TestPlayer player, StandPower power, ItemStack diary,
            Component coreReason) {
        ItemStack originalDiary = diary.copy();
        var originalStand = power.getStandInstance().orElseThrow();
        long originalSouls = TwohSoulEnergy.get(player);
        player.messages.clear();
        finishAscensionHold(helper, player, diary);
        helper.assertTrue(power.getPowerType() == ModStands.THE_WORLD.get()
                && power.getStandInstance().orElseThrow() == originalStand && power.isSummoned() && player.ascensionFx == null,
                "Refusal did not restore the original Stand instance");
        helper.assertTrue(ItemStack.matches(originalDiary, player.getItemInHand(DIARY_HAND))
                && TwohSoulEnergy.get(player) == originalSouls,
                "Refusal changed the diary, its star or souls");
        helper.assertTrue(player.messages.contains(new DisplayedMessage(coreReason, true))
                && player.messages.contains(new DisplayedMessage(
                        Component.translatable("message.rotp_twoh.ascension.unique_taken"), false)),
                "Refusal did not show both the core reason and the ascension explanation");
    }

    @GameTest(template = "empty")
    public static void b13FallbackLootChanceBoundaries(GameTestHelper helper) {
        var level = helper.getLevel();
        var params = new LootParams.Builder(level)
                .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(helper.absolutePos(BlockPos.ZERO)))
                .create(LootContextParamSets.CHEST);
        var ops = RegistryOps.create(JsonOps.INSTANCE, level.registryAccess());
        try (var reader = level.getServer().getResourceManager().getResourceOrThrow(
                TheWorldOverHeavenAddon.id("loot_modifiers/ancient_city_diary_page.json")).openAsReader()) {
            var json = JsonParser.parseReader(reader).getAsJsonObject();
            var chanceCondition = json.getAsJsonArray("conditions").get(1).getAsJsonObject();
            for (int chance : new int[]{0, 1}) {
                chanceCondition.addProperty("chance", chance);
                var modifier = rotp.core.loot.AdditionalSingleItemLootModifier.CODEC.codec().parse(ops, json).getOrThrow();
                for (var table : java.util.List.of(BuiltInLootTables.ANCIENT_CITY, BuiltInLootTables.ANCIENT_CITY_ICE_BOX)) {
                    var context = new net.minecraft.world.level.storage.loot.LootContext.Builder(params)
                            .withOptionalRandomSeed(773).create(java.util.Optional.empty());
                    context.setQueriedLootTableId(table.location());
                    int pages = countPages(modifier.apply(new it.unimi.dsi.fastutil.objects.ObjectArrayList<>(), context));
                    helper.assertTrue(pages == (table == BuiltInLootTables.ANCIENT_CITY ? chance : 0),
                            "Wrong page yield at chance " + chance + " from " + table.location());
                }
            }
            helper.succeed();
        }
        catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    private static int countPages(List<ItemStack> stacks) {
        return stacks.stream().filter(stack -> stack.is(TwohItems.DIARY_PAGE.get())).mapToInt(ItemStack::getCount).sum();
    }

    private static void checkCraftabilityCondition(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        boolean configured = TwohConfig.CRAFTABLE_DIARY.get();
        try (var reader = level.getServer().getResourceManager().getResourceOrThrow(
                TheWorldOverHeavenAddon.id("recipe/dio_diary.json")).openAsReader()) {
            var json = JsonParser.parseReader(reader);
            var ops = RegistryOps.create(JsonOps.INSTANCE, level.registryAccess());
            TwohConfig.CRAFTABLE_DIARY.set(false);
            helper.assertFalse(ICondition.conditionsMatched(ops, json), "Conditional recipe was admitted with crafting disabled");
            TwohConfig.CRAFTABLE_DIARY.set(true);
            helper.assertTrue(ICondition.conditionsMatched(ops, json), "Conditional recipe was refused with crafting enabled");
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } finally {
            TwohConfig.CRAFTABLE_DIARY.set(configured);
        }
    }

    private static final class AscensionConditions implements AutoCloseable {
        private final ServerLevel level;
        private final long dayTime;
        private final boolean needsPlace = TwohConfig.ASCENSION_NEEDS_PLACE.get();
        private final int x = TwohConfig.HEAVEN_PLACE_X.get();
        private final int z = TwohConfig.HEAVEN_PLACE_Z.get();
        private final int radius = TwohConfig.HEAVEN_PLACE_RADIUS.get();
        private final String dimension = TwohConfig.HEAVEN_PLACE_DIMENSION.get();
        private final boolean needsMoon = TwohConfig.ASCENSION_NEEDS_NEW_MOON.get();

        AscensionConditions(ServerLevel level) {
            this.level = level;
            dayTime = level.getDayTime();
        }

        void disablePlaceAndMoon() {
            TwohConfig.ASCENSION_NEEDS_PLACE.set(false);
            TwohConfig.ASCENSION_NEEDS_NEW_MOON.set(false);
        }

        void configure(BlockPos site) {
            TwohConfig.ASCENSION_NEEDS_PLACE.set(true);
            TwohConfig.HEAVEN_PLACE_X.set(site.getX());
            TwohConfig.HEAVEN_PLACE_Z.set(site.getZ());
            TwohConfig.HEAVEN_PLACE_RADIUS.set(4);
            TwohConfig.HEAVEN_PLACE_DIMENSION.set(level.dimension().location().toString());
            TwohConfig.ASCENSION_NEEDS_NEW_MOON.set(true);
            level.setDayTime(4 * 24_000L + 18_000L);
        }

        @Override
        public void close() {
            TwohConfig.ASCENSION_NEEDS_PLACE.set(needsPlace);
            TwohConfig.HEAVEN_PLACE_X.set(x);
            TwohConfig.HEAVEN_PLACE_Z.set(z);
            TwohConfig.HEAVEN_PLACE_RADIUS.set(radius);
            TwohConfig.HEAVEN_PLACE_DIMENSION.set(dimension);
            TwohConfig.ASCENSION_NEEDS_NEW_MOON.set(needsMoon);
            level.setDayTime(dayTime);
        }
    }

    /** Gives synchronous tests the core's real counted-player and offline registry behavior. */
    private static final class AscensionUniquenessFixture implements AutoCloseable {
        private final GameTestHelper helper;
        private final PlayerStandRegistry registry;
        private final CompoundTag previousRegistry;
        private final List<TestPlayer> players = new ArrayList<>();
        private final List<Runnable> restoreSettings = new ArrayList<>();

        AscensionUniquenessFixture(GameTestHelper helper) {
            this.helper = helper;
            var server = helper.getLevel().getServer();
            registry = PlayerStandRegistry.get(server);
            previousRegistry = registry.save(new CompoundTag(), helper.getLevel().registryAccess());
            registry.readFrom(new CompoundTag());
            set("uniquePlayerStands", true);
            restoreSettings.add(GameTestStandUsers.playersCounted()::close);
            set("standIdentity", Identity.FAMILY);
            set("offlinePlayersHold", true);
            set("offlineHoldExpiryDays", 0);
        }

        void login(TestPlayer player) {
            players.add(player);
            var cookie = new CommonListenerCookie(player.getGameProfile(), 0, ClientInformation.createDefault(),
                    false, ConnectionType.NEOFORGE);
            NetworkRegistry.configureMockConnection(player.transport);
            player.getServer().getPlayerList().placeNewPlayer(player.transport, player, cookie);
            TwohTestIsolation.of(helper).guard(player);
            // Native GameTest logins inherit Creative. Exercise the Survival diary cost.
            player.setGameMode(GameType.SURVIVAL);
            player.setPos(helper.absoluteVec(new Vec3(0.5, 1.0, 0.5)));
        }

        void logout(TestPlayer player) {
            player.getServer().getPlayerList().remove(player);
        }

        private <T> void set(String key, T value) {
            ModConfigSpec.ConfigValue<T> setting = JojoModConfig.COMMON_SPEC.getValues()
                    .get(List.of("Stand settings", "Stand uniqueness", key));
            T previous = setting.get();
            restoreSettings.add(() -> setting.set(previous));
            setting.set(value);
        }

        @Override
        public void close() {
            for (TestPlayer player : players) {
                if (player.getServer().getPlayerList().getPlayer(player.getUUID()) == player) {
                    StandPower power = StandPower.get(player);
                    if (power != null) {
                        power.setStand(null);
                    }
                    logout(player);
                }
                StandHolders.get(player.getServer()).setHeld(player.getUUID(), null);
            }
            restoreSettings.reversed().forEach(Runnable::run);
            registry.readFrom(previousRegistry);
        }
    }

    private record DisplayedMessage(Component message, boolean overlay) {}

    private static final class TestPlayer extends ServerPlayer implements AutoCloseable {
        private AscensionFxPayload ascensionFx;
        private int ascensionCount;
        private boolean mayAbsorb;
        private final List<DisplayedMessage> messages = new ArrayList<>();
        private final List<PlayVoiceLinePacket> voices = new ArrayList<>();
        private final List<ClientboundStopSoundPacket> stopped = new ArrayList<>();
        private final Connection transport;
        private final EmbeddedChannel channel;
        private Wolf friend;

        TestPlayer(GameTestHelper helper) {
            this(helper, "twoh-diary-test");
        }

        TestPlayer(GameTestHelper helper, String name) {
            this(helper, new GameProfile(UUID.randomUUID(), name));
        }

        TestPlayer(GameTestHelper helper, GameProfile profile) {
            super(helper.getLevel().getServer(), helper.getLevel(), profile, ClientInformation.createDefault());
            transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(new ChannelOutboundHandlerAdapter() {
                @Override
                public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
                    recordAscensionFx(message);
                    super.write(context, message, promise);
                }
            }, transport);
            this.connection = new ServerGamePacketListenerImpl(server, transport, this,
                    CommonListenerCookie.createInitial(profile, false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {
                    recordAscensionFx(packet);
                }
            };
            setPos(helper.absoluteVec(new Vec3(0.5, 1.0, 0.5)));
        }

        private void recordAscensionFx(Object packet) {
            if (packet instanceof ClientboundCustomPayloadPacket message && message.payload() instanceof MayAbsorbPayload slot) {
                mayAbsorb = slot.available();
            } else if (packet instanceof ClientboundCustomPayloadPacket message
                    && message.payload() instanceof AscensionFxPayload fx) {
                ascensionFx = fx;
                ascensionCount++;
            } else if (packet instanceof ClientboundCustomPayloadPacket message
                    && message.payload() instanceof PlayVoiceLinePacket voice) {
                voices.add(voice);
            } else if (packet instanceof ClientboundStopSoundPacket stop) {
                stopped.add(stop);
            }
        }

        long phrasePlays(ResourceLocation sound, ServerPlayer speaker) {
            return voices.stream().filter(voice -> voice.entityId() == speaker.getId() && voice.sound() != null
                    && voice.sound().value().getLocation().equals(sound)).count();
        }

        long phraseStops(ResourceLocation sound) {
            return stopped.stream().filter(stop -> sound.equals(stop.getName()) && stop.getSource() == SoundSource.VOICE).count();
        }

        StandPower grantStand(StandType type) {
            StandPower power = PowerClass.STAND.attachGet(this);
            power.setStand(type);
            return power;
        }

        void prepareFriendAndPasswords() {
            for (ResourceLocation id : TwohAscensionRequirements.settings().advancements()) {
                setAdvancement(this, id, true);
            }
            if (friend == null) {
                friend = EntityType.WOLF.create(level());
                friend.tame(this);
                positionFriend();
                serverLevel().addFreshEntity(friend);
            }
        }

        void positionFriend() {
            if (friend != null) {
                friend.setPos(position().add(0, 0, 1));
            }
        }

        void tickHeldItem(int ticks) {
            for (int tick = 0; tick < ticks && isUsingItem(); tick++) {
                updateUsingItem(getUseItem());
            }
        }

        @Override
        public void displayClientMessage(Component message, boolean overlay) {
            messages.add(new DisplayedMessage(message, overlay));
        }

        @Override
        public void close() {
            stopUsingItem();
            if (friend != null) {
                friend.discard();
            }
            StandPower power = StandPower.get(this);
            if (power != null && power.isSummoned()) {
                power.getPowerType().forceUnsummon(this, power);
            }
            discard();
            channel.finishAndReleaseAll();
        }
    }
}
