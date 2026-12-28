package rotp.addons.scarymonsters.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import rotp.addons.scarymonsters.state.DinosaurToolData;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.component.Unbreakable;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.BladeBonds;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.dwelling.Dwellings;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.grip.Wielders;
import rotp.addons.anubis.ledger.SpiritLedger;
import rotp.addons.anubis.strike.Stroke;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.state.ScaryInfectionData;
import rotp.addons.scarymonsters.client.tool.DinosaurToolTooltip;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.gametest.ScaryOwnerDeathGameTests.OnlinePlayer;
import rotp.addons.scarymonsters.network.ChannelPayload;
import rotp.addons.scarymonsters.network.DinosaurToolTuningPayload;
import rotp.addons.scarymonsters.tool.DinosaurToolChannel;
import rotp.addons.scarymonsters.tool.DinosaurizedTool;
import rotp.addons.scarymonsters.tool.DinosaurTools;
import rotp.addons.scarymonsters.tool.ToolRefusal;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryToolGameTests {
    private static final int TIMEOUT = 110 + GameTestChunkTickets.WAIT_TICKS;

    private ScaryToolGameTests() {}

    @GameTestHolder("scary_monsters_part_two")
    @PrefixGameTestTemplate(false)
    public static final class DragonBladeComparison {
        @GameTest(template = "empty", batch = "dragon_blows", timeoutTicks = 260)
        public static void compareDragonBlows(GameTestHelper helper) {
            rotp.addons.anubis.gametest.BladeComparison.compare(helper, "Dragon",
                    rotp.addons.scarymonsters.ScaryMonstersAddon.SCARY_MONSTERS.get(),
                    ScaryMonstersService::enableDragonForm, "example_stand_heavy_punch", false);
        }
    }

    private static void withSword(GameTestHelper helper, String name, java.util.function.BiConsumer<Fixture, ItemStack> test) {
        run(helper, name, f -> {
            var sword = new ItemStack(Items.IRON_SWORD);
            sword.setDamageValue(17);
            sword.enchant(f.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), 1);
            sword.set(DataComponents.CUSTOM_NAME, Component.literal("Fang"));
            helper.assertTrue(Dwellings.settle(f.owner, Dwellings.unseen(sword)), "Another sword has the spirit");
            try {
                f.owner.setYRot(0);
                f.owner.setXRot(0);
                helper.assertTrue(Grips.takeUp(f.owner, InteractionHand.MAIN_HAND, sword, true).done()
                        && Grips.holdsBare(f.owner, sword), "The player did not draw the inhabited sword");
                test.accept(f, sword);
            } finally {
                DinosaurToolChannel.forget(f.owner);
                if (DinosaurTools.isDinosaurized(sword)) DinosaurTools.remove(f.owner, sword);
                Dwellings.goBack(f.level.getServer());
                f.owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            }
            helper.succeed();
        });
    }

    /**
     * Apart from the tests: the game reads the signature of every method of a test holder, lambdas too, and one with a type of
     * rotp-anubis stops each test server that runs without that module.
     */
    private static final class Slash {
        private static boolean infects(Fixture f) {
            var victim = f.mob(EntityType.HUSK, f.at(0, 0, 2));
            var hit = AnubisServices.strikes().slash(Wielders.of(f.owner), Stroke.SLASHES.getFirst().shape(),
                    (wielder, target) -> target == victim);
            f.helper.assertTrue(hit.cut().contains(victim) && victim.getHealth() < victim.getMaxHealth(), "The stroke missed");
            var infection = ScaryInfectionData.get(f.level).get(victim.getUUID());
            return infection != null && infection.owner().equals(f.owner.getUUID());
        }
    }

    @GameTest(template = "empty", batch = "scary_dragon_sword", timeoutTicks = TIMEOUT)
    public static void dragonFormHalvesTheHoldAndCarriesTheVirus(GameTestHelper helper) {
        withSword(helper, "Dragon", (f, sword) -> {
            helper.assertTrue(BladeBonds.willShare(f.owner, sword) == 1 && !Slash.infects(f), "Unchanged hands carried the virus");
            ScaryMonstersService.enableDragonForm(f.owner);
            helper.assertTrue(BladeBonds.canWield(f.owner) && BladeBonds.willShare(f.owner, sword) == 0.5F && Slash.infects(f),
                    "Dragon form did not carry the virus at half will");
            ScaryMonstersService.enableDinosaurForm(f.owner);
            helper.assertFalse(BladeBonds.canWield(f.owner), "Full dinosaur form could wield the blade");
        });
    }

    @GameTest(template = "empty", batch = "scary_sword_will", timeoutTicks = TIMEOUT)
    public static void theDinosaurizedSwordLeavesItsDragonFree(GameTestHelper helper) {
        withSword(helper, "Quiet", (f, sword) -> {
            ScaryMonstersService.enableDragonForm(f.owner);
            apply(f, sword);
            var grip = Grips.of(f.owner);
            float before = grip.erosion();
            helper.assertTrue(BladeBonds.willShare(f.owner, sword) == 0 && Slash.infects(f) && grip.erosion() == before,
                    "The mark must stop erosion without losing dragon infection");
            helper.assertTrue(DinosaurTools.remove(f.owner, sword).isEmpty() && BladeBonds.willShare(f.owner, sword) == 0.5F,
                    "Removing the mark did not restore the dragon's half share");
        });
    }

    @GameTest(template = "empty", batch = "scary_sword_home", timeoutTicks = TIMEOUT)
    public static void toolChannelLeavesOneUnchangedHome(GameTestHelper helper) {
        withSword(helper, "Home", (f, sword) -> {
            var before = sword.copy();
            var identity = SwordStacks.identity(sword);
            var ledger = SpiritLedger.get(f.level.getServer());
            var spirit = ledger.spirit();
            helper.assertTrue(DinosaurToolChannel.start(f.owner), "The inhabited sword was refused");
            var progress = DinosaurToolChannel.Progress.RUNNING;
            for (int tick = 0; tick < ScaryMonstersConfig.TOOL_CHANNEL_TICKS.get(); tick++) {
                progress = DinosaurToolChannel.tick(f.owner);
            }
            helper.assertTrue(progress == DinosaurToolChannel.Progress.DONE && f.owner.getMainHandItem() == sword
                    && Dwelling.of(before).equals(Dwelling.of(sword)) && ledger.judge(identity) == SpiritLedger.Verdict.HOME
                    && ItemStack.isSameItemSameComponents(before, DinosaurTools.grindstoneRestore(sword)),
                    "Dinosaurization changed a component beyond the tool mark");
            helper.assertTrue(DinosaurTools.remove(f.owner, sword).isEmpty() && ItemStack.isSameItemSameComponents(before, sword)
                    && f.owner.getMainHandItem() == sword && spirit == ledger.spirit() && spirit.parts().size() == 1
                    && ledger.judge(SwordStacks.identity(sword)) == SpiritLedger.Verdict.HOME && Grips.holdsBare(f.owner, sword),
                    "The sword did not return with the same sole spirit, wear, enchantment and name");
        });
    }

    @GameTest(template = "empty", batch = "scary_t1_stack", timeoutTicks = TIMEOUT)
    public static void aSwordBecomesADinosaurizedToolAndBackUntouched(GameTestHelper helper) {
        run(helper, "Sword", f -> {
            var stack = new ItemStack(Items.DIAMOND_SWORD);
            stack.set(DataComponents.CUSTOM_NAME, Component.literal("Fixture sword"));
            stack.set(DataComponents.MAX_DAMAGE, 1560);
            stack.setDamageValue(123);
            var original = stack.copy();
            apply(f, stack);
            f.helper.assertTrue(stack.getMaxDamage() == 1950 && stack.getDamageValue() == 154,
                    "Explicit durability or its fraction was not boosted");
            f.helper.assertTrue(DinosaurTools.remove(f.owner, stack).isEmpty(), "Owner could not revert the sword");
            original.setDamageValue(stack.getDamageValue());
            f.helper.assertTrue(stack.getMaxDamage() == 1560 && stack.getDamageValue() == 124
                            && original.getComponentsPatch().equals(stack.getComponentsPatch()), "Restoring a sword changed its original patch");
            var defaultSword = new ItemStack(Items.DIAMOND_SWORD);
            apply(f, defaultSword);
            f.helper.assertTrue(defaultSword.getMaxDamage() == 1951 && DinosaurTools.get(defaultSword).ownMaxDamage().isEmpty(),
                    "A default diamond sword must get durability 1951");
            f.helper.assertTrue(DinosaurTools.remove(f.owner, defaultSword).isEmpty()
                            && defaultSword.getComponentsPatch().isEmpty(), "Reverting a default stack left a patch");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_tool_tooltip_order", timeoutTicks = TIMEOUT)
    public static void dinosaurizedTagStaysDirectlyBelowTheName(GameTestHelper helper) {
        run(helper, "Tooltip", f -> {
            var stack = new ItemStack(Items.IRON_SWORD);
            apply(f, stack);
            var rival = Component.literal("normal-priority test line");
            List<Component> tooltip = new ArrayList<>(List.of(stack.getHoverName()));
            var bus = BusBuilder.builder().build();
            bus.register(DinosaurToolTooltip.class);
            bus.addListener(EventPriority.NORMAL, false, ItemTooltipEvent.class,
                    e -> e.getToolTip().add(1, rival));
            bus.post(new ItemTooltipEvent(stack, f.owner, tooltip, TooltipFlag.NORMAL, Item.TooltipContext.EMPTY));
            f.helper.assertTrue(tooltip.get(1).getContents() instanceof TranslatableContents tag
                            && tag.getKey().equals(DinosaurToolTooltip.TAG_KEY)
                            && tooltip.contains(rival)
                            && tooltip.stream().anyMatch(line -> line.getContents() instanceof TranslatableContents key
                                    && key.getKey().equals(DinosaurToolTooltip.KILLS_KEY)),
                    "NORMAL's durability line displaced the dinosaurized marker, or a tooltip line was lost");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_t1_refusals", timeoutTicks = TIMEOUT)
    public static void refusalsInGame(GameTestHelper helper) {
        run(helper, "Refusals", f -> {
            var sword = new ItemStack(Items.DIAMOND_SWORD);
            sword.enchant(f.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                    .getOrThrow(Enchantments.SHARPNESS), 1);
            assertRefused(f, sword, ToolRefusal.ENCHANTED);
            sword = new ItemStack(Items.DIAMOND_SWORD);
            sword.set(DataComponents.UNBREAKABLE, new Unbreakable(true));
            assertRefused(f, sword, ToolRefusal.UNBREAKABLE);
            assertRefused(f, new ItemStack(Items.STICK), ToolRefusal.NO_DURABILITY);
            assertRefused(f, new ItemStack(Items.CHEST), ToolRefusal.BLOCK_ITEM);
            var blacklist = ScaryMonstersConfig.NEVER_DINOSAURIFY;
            var old = blacklist.get();
            blacklist.set(List.of("minecraft:iron_sword"));
            try {
                assertRefused(f, new ItemStack(Items.IRON_SWORD), ToolRefusal.BLACKLISTED);
            } finally {
                blacklist.set(old);
            }
            sword = new ItemStack(Items.DIAMOND_SWORD);
            apply(f, sword);
            assertRefused(f, sword, ToolRefusal.ALREADY);
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_t1_attributes", timeoutTicks = TIMEOUT)
    public static void bonusesOnAPlayer(GameTestHelper helper) {
        run(helper, "Attrs", f -> {
            f.power.setResolveLevel(4);
            var sword = new ItemStack(Items.DIAMOND_SWORD);
            var chest = new ItemStack(Items.DIAMOND_CHESTPLATE);
            var boots = new ItemStack(Items.DIAMOND_BOOTS);
            var pick = new ItemStack(Items.IRON_PICKAXE);
            for (var tool : List.of(sword, chest, boots, pick)) apply(f, tool);
            f.owner.setItemInHand(InteractionHand.MAIN_HAND, sword);
            f.owner.setItemSlot(EquipmentSlot.CHEST, chest);
            f.helper.runAfterDelay(3, () -> {
                // A mock connection does not advance the usual client-driven equipment tick.
                f.owner.doTick();
                f.helper.assertTrue(f.owner.getAttributeValue(Attributes.ATTACK_DAMAGE) == 8.75
                                && f.owner.getAttributeValue(Attributes.ARMOR) == 10.0
                                && f.owner.getAttributeValue(Attributes.ARMOR_TOUGHNESS) == 2.5,
                        "Equipped values attack/armor/toughness: " + f.owner.getAttributeValue(Attributes.ATTACK_DAMAGE)
                                + "/" + f.owner.getAttributeValue(Attributes.ARMOR)
                                + "/" + f.owner.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
                f.owner.setItemSlot(EquipmentSlot.FEET, boots);
                f.owner.setItemInHand(InteractionHand.MAIN_HAND, pick);
                f.helper.runAfterDelay(4, () -> {
                    f.owner.doTick();
                    f.helper.assertTrue(f.owner.getAttributeValue(Attributes.ARMOR) == 13.75
                                    && f.owner.getAttributeValue(Attributes.ARMOR_TOUGHNESS) == 5.0
                                    && f.owner.getAttributeValue(Attributes.BLOCK_BREAK_SPEED) == 1.25,
                            "Equipped values armor/toughness/break speed: " + f.owner.getAttributeValue(Attributes.ARMOR)
                                    + "/" + f.owner.getAttributeValue(Attributes.ARMOR_TOUGHNESS)
                                    + "/" + f.owner.getAttributeValue(Attributes.BLOCK_BREAK_SPEED));
                    f.owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    f.owner.setItemInHand(InteractionHand.OFF_HAND, pick);
                    f.helper.runAfterDelay(4, () -> {
                        f.owner.doTick();
                        f.helper.assertTrue(f.owner.getAttributeValue(Attributes.BLOCK_BREAK_SPEED) == 1.0,
                                "The offhand tool changed digging speed");
                        f.helper.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_t1_arrows", timeoutTicks = TIMEOUT)
    public static void arrowsFromADinosaurizedBow(GameTestHelper helper) {
        run(helper, "Arrows", f -> {
            var bow = new ItemStack(Items.BOW);
            var vanilla = new Arrow(f.level, f.owner, new ItemStack(Items.ARROW), bow);
            apply(f, bow);
            var boosted = new Arrow(f.level, f.owner, new ItemStack(Items.ARROW), bow);
            var trident = new ItemStack(Items.TRIDENT);
            apply(f, trident);
            var thrown = new ThrownTrident(f.level, f.owner, trident);
            assertHit(f, f.level.damageSources().arrow(vanilla, f.owner), 8);
            assertHit(f, f.level.damageSources().arrow(boosted, f.owner), 10);
            assertHit(f, f.level.damageSources().trident(thrown, f.owner), 10);
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_t1_cap", timeoutTicks = TIMEOUT)
    public static void capAndResolve(GameTestHelper helper) {
        run(helper, "Cap", f -> {
            f.power.setResolveLevel(0);
            var first = new ItemStack(Items.IRON_SWORD);
            apply(f, first);
            apply(f, new ItemStack(Items.IRON_PICKAXE));
            f.helper.assertTrue(DinosaurTools.apply(f.owner, new ItemStack(Items.BOW)).orElseThrow() == ToolRefusal.CAP_FULL
                            && DinosaurTools.used(f.owner) == 2, "Resolve 0 admitted a third tool");
            f.power.setResolveLevel(4);
            for (int i = 2; i < 6; i++) apply(f, new ItemStack(Items.IRON_PICKAXE));
            f.helper.assertTrue(DinosaurTools.used(f.owner) == 6 && DinosaurTools.remove(f.owner, first).isEmpty()
                            && DinosaurTools.used(f.owner) == 5, "Resolve cap or slot release is wrong");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_t1_channel", timeoutTicks = TIMEOUT)
    public static void channelBreaksWithoutCost(GameTestHelper helper) {
        run(helper, "Channel", f -> {
            var channelPackets = new ArrayList<ChannelPayload>();
            f.owner.observePackets(packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof ChannelPayload channel) {
                    channelPackets.add(channel);
                }
            });
            f.power.setStamina(f.power.getMaxStamina());
            float start = f.power.getStamina();
            var pick = new ItemStack(Items.IRON_PICKAXE);
            f.owner.setItemInHand(InteractionHand.MAIN_HAND, pick);
            f.helper.assertTrue(DinosaurToolChannel.start(f.owner), "Channel could not start");
            f.helper.assertTrue(channelPackets.size() == 1 && channelPackets.getFirst().totalTicks() == 20,
                    "Tool channel sent no 20-tick HUD start packet");
            f.owner.setItemInHand(InteractionHand.MAIN_HAND, pick.copy());
            f.helper.assertTrue(DinosaurToolChannel.tick(f.owner) == DinosaurToolChannel.Progress.BROKEN
                            && f.power.getStamina() == start && !DinosaurTools.isDinosaurized(pick),
                    "Channel did not break on a different stack or charged an interrupted cast");
            f.helper.assertTrue(channelPackets.size() == 2 && channelPackets.getLast().equals(ChannelPayload.ENDED),
                    "Tool channel did not clear the HUD on interruption");
            f.owner.setItemInHand(InteractionHand.MAIN_HAND, pick);
            f.helper.assertTrue(DinosaurToolChannel.start(f.owner), "Second channel could not start");
            var result = DinosaurToolChannel.Progress.RUNNING;
            for (int i = 0; i < 20; i++) result = DinosaurToolChannel.tick(f.owner);
            f.helper.assertTrue(result == DinosaurToolChannel.Progress.DONE && DinosaurTools.isDinosaurized(pick)
                            && f.power.getStamina() == start - 40.0F, "Successful channel did not charge only 40");
            DinosaurToolChannel.stop(f.owner);
            f.helper.assertTrue(channelPackets.size() == 4 && channelPackets.get(2).totalTicks() == 20
                            && channelPackets.getLast().equals(ChannelPayload.ENDED),
                    "Tool channel must send one start and one end for completion");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_t1_smithing", timeoutTicks = TIMEOUT)
    public static void smithingKeepsTheId(GameTestHelper helper) {
        run(helper, "Smith", f -> {
            var diamond = new ItemStack(Items.DIAMOND_SWORD);
            apply(f, diamond);
            var id = DinosaurTools.get(diamond).id();
            var netherite = diamond.transmuteCopy(Items.NETHERITE_SWORD, 1);
            f.owner.setItemInHand(InteractionHand.MAIN_HAND, netherite);
            f.helper.runAfterDelay(3, () -> {
                f.owner.doTick();
                var upgraded = DinosaurTools.get(netherite);
                f.helper.assertTrue(upgraded != null && id.equals(upgraded.id()) && netherite.getMaxDamage() == 2538,
                        "Upgraded tool component/max damage: " + upgraded + "/" + netherite.getMaxDamage());
                f.helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_t1_codec", timeoutTicks = TIMEOUT)
    public static void savedRoundTrip(GameTestHelper helper) {
        run(helper, "Codec", f -> {
            var sword = new ItemStack(Items.DIAMOND_SWORD);
            apply(f, sword);
            var live = DinosaurTools.get(sword);
            var marked = new DinosaurizedTool(live.id(), live.owner(), live.since(), 37, java.util.Optional.of(721));
            var registry = DinosaurToolData.get(f.level);
            var reloaded = DinosaurToolData.load(registry.save(new CompoundTag(), f.level.registryAccess()), f.level.registryAccess());
            f.helper.assertTrue(reloaded.used(f.owner.getUUID()) == 1, "The saved registry lost the owner's slot");
            var encoded = DinosaurizedTool.CODEC.encodeStart(NbtOps.INSTANCE, marked).getOrThrow();
            f.helper.assertTrue(marked.equals(DinosaurizedTool.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow()),
                    "The tool component NBT round trip lost fields");
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), f.level.registryAccess());
            try {
                DinosaurizedTool.STREAM_CODEC.encode(buffer, marked);
                f.helper.assertTrue(marked.equals(DinosaurizedTool.STREAM_CODEC.decode(buffer)) && !buffer.isReadable(),
                        "The tool component stream round trip lost fields");
            } finally {
                buffer.release();
            }
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_t1_tuning", timeoutTicks = TIMEOUT)
    public static void tuningReachesTheClient(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            var player = new OnlinePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "ToolTuning"));
            List<DinosaurToolTuningPayload> packets = new ArrayList<>();
            player.observePackets(packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof DinosaurToolTuningPayload tuning)
                    packets.add(tuning);
            });
            player.login();
            try {
                var tuning = DinosaurTools.serverTuning();
                h.assertTrue(packets.contains(new DinosaurToolTuningPayload(tuning.durability(), tuning.efficiency(),
                        tuning.damage(), tuning.defense())), "Login did not send the server tool tuning");
            } finally {
                player.close();
            }
            h.succeed();
        });
    }

    static void run(GameTestHelper helper, String name, Consumer<Fixture> test) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> test.accept(new Fixture(h, "T1" + name)));
    }

    static void apply(Fixture f, ItemStack stack) {
        f.helper.assertTrue(DinosaurTools.apply(f.owner, stack).isEmpty() && DinosaurTools.isDinosaurized(stack),
                "Fixture tool was refused: " + stack);
    }

    private static void assertRefused(Fixture f, ItemStack stack, ToolRefusal expected) {
        f.owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var ability = f.power.getAbility("dinosaurize_tool");
        var warnings = new ArrayList<Component>();
        ability.appendWarnings(warnings, f.power, f.owner);
        var pressed = ability.checkSpecificConditions(f.power);
        f.helper.assertTrue(DinosaurTools.refusal(stack).orElseThrow() == expected
                        && !pressed.isPositive() && pressed.getWarning() != null
                        && pressed.getWarning().getContents() instanceof TranslatableContents message
                        && expected.translationKey().equals(message.getKey())
                        && warnings.stream().anyMatch(c -> c.getContents() instanceof TranslatableContents text
                                && expected.translationKey().equals(text.getKey())),
                "Wrong ability refusal or warning for " + expected);
    }

    private static void assertHit(Fixture f, DamageSource source, float damage) {
        var target = f.mob(EntityType.HUSK, f.at(4, 0, 0));
        target.getAttribute(Attributes.ARMOR).setBaseValue(0);
        float health = target.getHealth();
        f.helper.assertTrue(target.hurt(source, 8) && health - target.getHealth() == damage,
                "Projectile damage was " + (health - target.getHealth()) + " instead of " + damage);
    }
}
