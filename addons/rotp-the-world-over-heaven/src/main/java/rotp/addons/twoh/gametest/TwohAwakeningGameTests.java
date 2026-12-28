package rotp.addons.twoh.gametest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohAwakening;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohItems;
import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandArrowPoolOverrides;
import rotp.core.api.stand.StandVirusMobGiverContext;
import rotp.core.api.stand.StandVirusMobGivers;
import rotp.core.init.ModItems;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.SimpleTagKey.LoadedTag;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohAwakeningGameTests {
    private static final String REFUSAL = "message.rotp_twoh.awakening_refused";

    private TwohAwakeningGameTests() {}

    @GameTest(template = "empty")
    public static void diaryArrowRefusesItsBannedStand(GameTestHelper helper) {
        var player = new RefusalPlayer(helper);
        var bans = bannedStands();
        var previousBans = bans.get();
        try {
            StandType diaryStand = TwohAwakening.diaryStand();
            bans.set(List.of(diaryStand.getId().toString()));
            ItemStack diary = TwohItems.DIO_DIARY.toStack();
            player.getInventory().setItem(17, diary);
            helper.assertTrue(StandUtil.unadjustedRandomStandOrError(player, player.getRandom()).left().isPresent(),
                    "A different ordinary Stand must be available");
            assertRefusedArrow(helper, player);
            helper.assertTrue(player.getInventory().getItem(17).is(TwohItems.DIO_DIARY.get()) && diary.getCount() == 1,
                    "The denied awakening consumed the diary");
        }
        finally {
            bans.set(previousBans);
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void actualWorldRollAwakensShadowInItsPlace(GameTestHelper helper) {
        if (!ModList.get().isLoaded("rotp_shadowtheworld")) {
            helper.succeed();
            return;
        }
        var world = ModStands.THE_WORLD.getId();
        var shadow = TwohAwakening.diaryStand().getId();
        var arrowTag = ModStands.PLAYER_CAN_GET_FROM_ARROW;
        var previousTags = arrowTag.getType().loadedTags();
        var bans = bannedStands();
        var previousBans = bans.get();
        boolean previousMapping = TwohConfig.THE_WORLD_ONLY_THROUGH_SHADOW.get();
        helper.assertTrue(!world.equals(shadow)
                && StandArrowPoolOverrides.ownersExcluding(world).equals(Set.of(ModStands.CORE_ARROW_EXCLUSIONS)),
                "The fixture needs Shadow and only the core's exclusion for The World");
        var player = new RefusalPlayer(helper);
        try {
            // The normal core pool excludes The World. Make it the only actual draw in this fixture.
            StandArrowPoolOverrides.releaseForTests(ModStands.CORE_ARROW_EXCLUSIONS);
            arrowTag.getType().setLoaded(Map.of(arrowTag.getTagName(), new LoadedTag(true, Map.of(world, true))));
            bans.set(List.of(shadow.toString()));
            TwohConfig.THE_WORLD_ONLY_THROUGH_SHADOW.set(true);
            helper.assertTrue(!TwohAwakening.carriesDiary(player)
                    && StandUtil.unadjustedRandomStandOrError(player, player.getRandom()).left().orElse(null) == ModStands.THE_WORLD.get(),
                    "The real roll must be The World without a diary");
            assertRefusedArrow(helper, player);

            bans.set(List.of());
            player.getAbilities().instabuild = true;
            ItemStack arrow = player.getMainHandItem();
            helper.assertTrue(arrow.getItem().use(helper.getLevel(), player, InteractionHand.MAIN_HAND).getResult()
                    .consumesAction() && PowerClass.STAND.attachGet(player).getPowerType() == TwohAwakening.diaryStand(),
                    "The allowed actual World roll did not awaken Shadow");
        }
        finally {
            StandArrowPoolOverrides.exclude(ModStands.CORE_ARROW_EXCLUSIONS, world);
            arrowTag.getType().setLoaded(previousTags);
            bans.set(previousBans);
            TwohConfig.THE_WORLD_ONLY_THROUGH_SHADOW.set(previousMapping);
            player.discard();
        }
        helper.succeed();
    }

    // The owner, 2026-12-12: The World Over Heaven awakens only players; a mob carrying the diary keeps its own roll.
    @GameTest(template = "empty")
    public static void aMobCarryingTheDiaryKeepsItsOwnRoll(GameTestHelper helper) throws ClassNotFoundException {
        if (!ModList.get().isLoaded("rotp_mwp")) {
            helper.succeed();
            return;
        }
        // Stand-Bearing Creatures keeps the diary's time stoppers from mobs today, so the roll alone cannot show
        // that no hook of this add-on claims a mob's roll.
        helper.assertTrue(Arrays.stream(Class.forName("rotp.addons.stand_bearing_creatures.api.MobStandRollAdjusters")
                        .getDeclaredMethods()).noneMatch(method -> method.getName().contains("twoh$")),
                "The World Over Heaven hooks the mob Stand roll");
        var bans = bannedStands();
        var previousBans = bans.get();
        ModConfigSpec.ConfigValue<Boolean> mobUniqueness = JojoModConfig.COMMON_SPEC.getValues()
                .get(List.of("Stand settings", "Stand uniqueness", "mobsAvoidPlayerStands"));
        boolean previousUniqueness = mobUniqueness.get();
        var mob = EntityType.ZOMBIE.create(helper.getLevel());
        try {
            // Stand-Bearing Creatures never rolls its disruptive Stands (Star Platinum among them) for a mob.
            StandType ordinary = ModStands.MAGICIANS_RED.get();
            bans.set(StandType.getAllEnabledStands().filter(stand -> stand != ordinary)
                    .map(stand -> stand.getId().toString()).toList());
            mobUniqueness.set(false);
            mob.setItemInHand(InteractionHand.OFF_HAND, TwohItems.DIO_DIARY.toStack());
            var provider = StandVirusMobGivers.find(mob).orElseThrow();
            var context = new StandVirusMobGiverContext(provider.owner(), mob, ModItems.STAND_ARROW.toStack(), null, 0, 0);
            helper.assertTrue(provider.giver().giveStand(context) && PowerClass.STAND.attachGet(mob).getPowerType() == ordinary
                    && mob.getOffhandItem().is(TwohItems.DIO_DIARY.get()),
                    "A mob carrying the diary did not keep its own roll");
        }
        finally {
            bans.set(previousBans);
            mobUniqueness.set(previousUniqueness);
            mob.discard();
        }
        helper.succeed();
    }

    private static void assertRefusedArrow(GameTestHelper helper, RefusalPlayer player) {
        ItemStack arrow = ModItems.STAND_ARROW.toStack();
        player.setItemInHand(InteractionHand.MAIN_HAND, arrow);
        player.experienceLevel = 3;
        float health = player.getHealth();
        var result = arrow.getItem().use(helper.getLevel(), player, InteractionHand.MAIN_HAND).getResult();
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
        helper.assertTrue(result == InteractionResult.FAIL && player.getHealth() == health && player.experienceLevel == 3
                && !player.hasEffect(ModStatusEffects.STAND_VIRUS) && !PowerClass.STAND.attachGet(player).hasPower()
                && arrow.getCount() == 1 && arrow.getDamageValue() == 0 && player.messages.equals(List.of(REFUSAL)),
                "A denied diary claim must report its refusal before granting a Stand or charging Arrow costs");
    }

    private static ModConfigSpec.ConfigValue<List<? extends String>> bannedStands() {
        return JojoModConfig.COMMON_SPEC.getValues().get(List.of("Stand settings", "bannedStands"));
    }

    private static final class RefusalPlayer extends FakePlayer {
        private final List<String> messages = new ArrayList<>();

        RefusalPlayer(GameTestHelper helper) {
            super(helper.getLevel(), new GameProfile(UUID.randomUUID(), "TwohArrowRefusal"));
        }

        @Override
        public void displayClientMessage(Component message, boolean actionBar) {
            if (actionBar && message.getContents() instanceof TranslatableContents contents) {
                messages.add(contents.getKey());
            }
        }
    }
}
