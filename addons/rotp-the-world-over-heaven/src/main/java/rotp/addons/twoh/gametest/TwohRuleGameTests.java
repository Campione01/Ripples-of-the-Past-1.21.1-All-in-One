package rotp.addons.twoh;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.core.JojoModConfig;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandInstance;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRuleGameTests {
    private TwohRuleGameTests() {}

    @GameTest(template = "empty")
    public static void b2BindingsUseSharedVariation(GameTestHelper helper) {
        var player = testPlayer(helper);
        try {
            var power = PowerClass.STAND.attachGet(player);
            power.setStandInstance(java.util.Optional.of(new StandInstance(TheWorldOverHeavenAddon.TWOH.get())));
            // the moveset's own scheme is the last one built ("keybinds", no hotbar, as in the core's Stands)
            var group = TheWorldOverHeavenAddon.TWOH.get().getDefaultMoveset().controlSchemes.get("hotbar")
                    .getMovesetGroup(null);
            var hotbar = group.hotbars.getFirst();
            var variant = rotp.core.powersystem.ability.controls.InputKey.Modifier.SHIFT;
            var names = new java.util.HashSet<String>();
            for (var slot : hotbar.slots) {
                var choices = slot.get(variant);
                if (choices != null) {
                    names.addAll(choices.values());
                }
            }
            helper.assertTrue(hotbar.useAbilityKey == ModStands.USE_SPECIAL
                    && hotbar.switchAbilityKey == ModStands.SWITCH_SPECIAL,
                    "Expected shared use and selection bindings");
            helper.assertTrue(names.equals(java.util.Set.of("time_stop_blink", "knife_volley", "dark_tornado", "whirlwind",
                    "overwrite_page", "overwrite_quick", "black_hole", "realm_copy")),
                    "Unexpected active Variation abilities: " + names);
            helper.assertTrue(hotbar.slots.stream().anyMatch(slot ->
                            java.util.Map.of(InputMethod.CLICK, "lightning_strike").equals(slot.get(null))
                            && java.util.Map.of(InputMethod.CLICK, "whirlwind").equals(slot.get(variant))),
                    "Lightning and the Whirlwind Variation must both use click in the same slot");
            helper.assertTrue(hotbar.slots.stream().anyMatch(slot ->
                            java.util.Map.of(InputMethod.CLICK, "realm").equals(slot.get(null))
                            && java.util.Map.of(InputMethod.CLICK, "realm_copy").equals(slot.get(variant))),
                    "Heaven and Reality Copy must both use click in the same slot");
            helper.assertTrue(group.separateBinds.get("punch").getSecond() ==
                    rotp.core.powersystem.ability.controls.InputKey.LMB
                    && group.separateBinds.get("heavy_punch").getSecond() ==
                            rotp.core.powersystem.ability.controls.InputKey.RMB,
                    "Base action bindings changed");
            helper.succeed();
        }
        finally {
            player.discard();
        }
    }

    @GameTest(template = "empty")
    public static void diaryOverridesEvenWhenShadowIsAbsent(GameTestHelper helper) {
        var star = ModStands.STAR_PLATINUM.get();
        var world = ModStands.THE_WORLD.get();
        helper.assertTrue(TwohAwakening.choose(true, star, star, false) == star, "Diary did not select the registered Shadow candidate");
        helper.assertTrue(TwohAwakening.choose(true, star, null, false) == world, "Diary lacked the core fallback");
        helper.assertTrue(TwohAwakening.choose(false, star, star, true) == null, "Ordinary roll was replaced");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void ordinaryWorldMappingRequiresConfigAndShadow(GameTestHelper helper) {
        var shadowFixture = ModStands.STAR_PLATINUM.get();
        var world = ModStands.THE_WORLD.get();
        helper.assertTrue(TwohAwakening.choose(false, world, shadowFixture, true) == shadowFixture,
                "Enabled route did not map The World");
        helper.assertTrue(TwohAwakening.choose(false, world, shadowFixture, false) == null,
                "Disabled route mapped The World");
        helper.assertTrue(TwohAwakening.choose(false, world, null, true) == null,
                "Route with Shadow absent claimed an awakening");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void diaryCarriedInInventoryAndMobHands(GameTestHelper helper) {
        var player = testPlayer(helper);
        var mob = EntityType.ZOMBIE.create(helper.getLevel());
        var diary = new ItemStack(TwohItems.DIO_DIARY.get());
        try {
            helper.assertTrue(!TwohAwakening.carriesDiary(player) && !TwohAwakening.carriesDiary(mob), "Empty inventories triggered diary");
            player.getInventory().setItem(22, diary.copy());
            helper.assertTrue(TwohAwakening.carriesDiary(player), "Backpack slot was missed");
            player.getInventory().setItem(22, ItemStack.EMPTY);
            player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, diary.copy());
            mob.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, diary.copy());
            helper.assertTrue(TwohAwakening.carriesDiary(player) && TwohAwakening.carriesDiary(mob), "Offhand diary was missed");
            helper.succeed();
        }
        finally {
            player.discard();
            mob.discard();
        }
    }

    @GameTest(template = "empty")
    public static void b7MarksEvictAndClear(GameTestHelper helper) {
        ServerPlayer player = testPlayer(helper);
        var entries = new LivingEntity[33];
        int previousLimit = TwohConfig.maxEntityMarks();
        try {
            TwohConfig.MAX_ENTITY_MARKS.set(32);
            PowerClass.STAND.attachGet(player).setStandInstance(
                    java.util.Optional.of(new StandInstance(TheWorldOverHeavenAddon.TWOH.get())));
            for (int i = 0; i < entries.length; i++) {
                entries[i] = EntityType.PIG.create(helper.getLevel());
                entries[i].setPos(helper.absolutePos(BlockPos.ZERO).getCenter());
                helper.getLevel().addFreshEntity(entries[i]);
                if (i == 32) {
                    helper.assertTrue(OverwriteMarks.contact(player, entries[0]), "Could not refresh the oldest mark");
                }
                helper.assertTrue(OverwriteMarks.contact(player, entries[i]), "Could not mark entity " + i);
            }
            helper.assertTrue(OverwriteMarks.marks(player).size() == 32 && TwohCombat.hasMark(player, entries[0])
                    && !TwohCombat.hasMark(player, entries[1]) && TwohCombat.hasMark(player, entries[32]),
                    "The thirty-third mark failed to evict the least recent contact");
            var records = ReviveRecords.get(player.server);
            helper.assertTrue(records.live(player.getUUID(), entries[0].getUUID()) != null
                    && records.live(player.getUUID(), entries[1].getUUID()) == null,
                    "The evicted general snapshot did not follow its mark");
            entries[2].setHealth(0);
            helper.assertTrue(!TwohCombat.hasMark(player, entries[2]), "A dead target still has a live mark");
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(player));
            helper.assertTrue(!TwohCombat.hasMark(player, entries[32]), "Logout retained marks");
            helper.succeed();
        }
        finally {
            TwohConfig.MAX_ENTITY_MARKS.set(previousLimit);
            for (LivingEntity entity : entries) {
                if (entity != null) {
                    entity.discard();
                }
            }
            player.discard();
        }
    }

    @GameTest(template = "empty")
    public static void b14CommandsRequireTwo(GameTestHelper helper) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var server = helper.getLevel().getServer();
        var dispatcher = server.getCommands().getDispatcher();
        var root = dispatcher.getRoot().getChild("twoh");
        var source = server.createCommandSourceStack();
        helper.assertTrue(root != null && !root.canUse(source.withPermission(0)) && root.canUse(source.withPermission(2)),
                "TWOH command permission gate");
        for (String suffix : new String[]{"soul get @s", "soul set @s 1", "soul add @s 1",
                "ascend @s", "regress @s", "diary @s robber 1", "realm send @s", "realm send @s 30", "realm back @s"}) {
            var denied = dispatcher.parse("twoh " + suffix, source.withPermission(0));
            var allowed = dispatcher.parse("twoh " + suffix, source.withPermission(2));
            helper.assertTrue(denied.getContext().getNodes().isEmpty() && !allowed.getReader().canRead()
                    && allowed.getContext().getCommand() != null, "Wrong permission or route for " + suffix);
        }
        var player = testPlayer(helper);
        try {
            helper.assertTrue(dispatcher.execute("twoh soul set @s 11", source.withEntity(player).withPermission(2)) == 1
                    && TwohSoulEnergy.get(player) == 11, "Permission-2 command did not update the fixture balance");
        }
        finally {
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void b18FallRescueFreeAndCooldown(GameTestHelper helper) {
        ServerPlayer player = new net.neoforged.neoforge.common.util.FakePlayer(
                helper.getLevel(), new GameProfile(UUID.randomUUID(), "TwohRescueTest")) {
            @Override
            public void teleportTo(double x, double y, double z) {
                setPos(x, y, z);
            }
        };
        try {
            PowerClass.STAND.attachGet(player).setStandInstance(java.util.Optional.of(
                    new StandInstance(TheWorldOverHeavenAddon.TWOH.get())));
            BlockPos safe = helper.absolutePos(new BlockPos(2, 4, 2));
            helper.getLevel().setBlockAndUpdate(safe.below(), Blocks.STONE.defaultBlockState());
            helper.getLevel().setBlockAndUpdate(safe, Blocks.AIR.defaultBlockState());
            helper.getLevel().setBlockAndUpdate(safe.above(), Blocks.AIR.defaultBlockState());
            player.setPos(safe.getX() + 0.5, safe.getY(), safe.getZ() + 0.5);
            player.setOnGround(true);
            player.tickCount = 20;
            helper.assertTrue(TheWorldOverHeavenAddon.isTwoh(player) && player.onGround()
                    && !player.isOnFire() && !player.isInWater()
                    && player.level().getBlockState(player.blockPosition().below())
                            .isFaceSturdy(player.level(), player.blockPosition().below(), net.minecraft.core.Direction.UP),
                    "Fixture failed to place the TWOH player on a safe surface: " + player.position());
            helper.assertTrue(player.level().noCollision(player, player.getBoundingBox()), "The safe fixture body intersects a block");
            TwohCombat.tick(new PlayerTickEvent.Post(player));
            player.setPos(player.getX(), player.getY() - 12, player.getZ());
            helper.assertTrue(TwohSoulEnergy.get(player) == 0, "Fall rescue fixture started with souls");
            helper.assertTrue(TwohCombat.tryRescue(player), "Safe ground did not yield free fall rescue");
            helper.assertTrue(player.getY() == safe.getY(), "Fall rescue did not teleport to safe ground");
            helper.assertTrue(!TwohCombat.tryRescue(player), "Fall rescue ignored its cooldown");
            helper.succeed();
        }
        finally {
            TwohCombat.logout(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(player));
            player.discard();
        }
    }

    @GameTest(template = "empty")
    public static void b12AnnouncementsRespectConfigAndOnlyNamePlayer(GameTestHelper helper) {
        ServerPlayer player = testPlayer(helper);
        boolean announcementConfig = TwohConfig.ANNOUNCE_ASCENSION.get();
        try {
            for (String key : new String[]{"message.rotp_twoh.ascension.broadcast", "message.rotp_twoh.diary_full.broadcast"}) {
                TwohConfig.ANNOUNCE_ASCENSION.set(false);
                helper.assertTrue(TwohAscension.announcement(player, key).isEmpty(), "Disabled announcements created a broadcast");
                TwohConfig.ANNOUNCE_ASCENSION.set(true);
                var contents = TwohAscension.announcement(player, key).orElseThrow().getContents();
                helper.assertTrue(contents instanceof net.minecraft.network.chat.contents.TranslatableContents message
                        && message.getKey().equals(key) && message.getArgs().length == 1
                        && message.getArgs()[0].equals(player.getDisplayName()), "Broadcast includes more than the player's name");
            }
            helper.succeed();
        }
        finally {
            TwohConfig.ANNOUNCE_ASCENSION.set(announcementConfig);
            player.discard();
        }
    }

    @GameTest(template = "empty")
    public static void optionalModsRouteActualDiaryAwakening(GameTestHelper helper) {
        var shadow = TwohAwakening.diaryStand();
        boolean shadowLoaded = net.neoforged.fml.ModList.get().isLoaded("rotp_shadowtheworld");
        helper.assertTrue(shadow.getId().toString().equals(shadowLoaded
                ? "rotp_shadowtheworld:shadowtheworld" : "jojo_ripples:the_world"), "Wrong live diary Stand");
        var player = testPlayer(helper);
        var mob = EntityType.ZOMBIE.create(helper.getLevel());
        try {
            var diary = new ItemStack(TwohItems.DIO_DIARY.get());
            player.getInventory().setItem(17, diary.copy());
            var result = rotp.core.powersystem.standpower.StandUtil.randomStandOrError(player, player.getRandom());
            helper.assertTrue(result.left().orElseThrow() == shadow && player.getInventory().getItem(17).is(TwohItems.DIO_DIARY.get()),
                    "The live player roll or its non-consumption contract failed");
            if (net.neoforged.fml.ModList.get().isLoaded("rotp_mwp")) {
                ModConfigSpec.ConfigValue<Boolean> mobUniqueness = JojoModConfig.COMMON_SPEC.getValues()
                        .get(List.of("Stand settings", "Stand uniqueness", "mobsAvoidPlayerStands"));
                boolean previousUniqueness = mobUniqueness.get();
                try {
                    // Other GameTests can leave this Stand family held by offline fixture players.
                    mobUniqueness.set(false);
                    mob.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, diary.copy());
                    var found = rotp.core.api.stand.StandVirusMobGivers.find(mob).orElseThrow();
                    var context = new rotp.core.api.stand.StandVirusMobGiverContext(found.owner(), mob, ItemStack.EMPTY, null, 0, 0);
                    helper.assertTrue(found.giver().giveStand(context)
                            && rotp.core.powersystem.standpower.StandPower.get(mob).getPowerType() == shadow,
                            "The actual mob provider bypassed the diary selector");
                }
                finally {
                    mobUniqueness.set(previousUniqueness);
                }
            }
            helper.succeed();
        }
        finally {
            player.discard();
            mob.discard();
        }
    }

    private static ServerPlayer testPlayer(GameTestHelper helper) {
        return FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "TwohRuleTest"));
    }
}
