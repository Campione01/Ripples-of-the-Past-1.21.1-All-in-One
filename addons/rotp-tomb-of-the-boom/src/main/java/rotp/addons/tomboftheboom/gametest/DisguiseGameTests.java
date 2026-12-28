package rotp.addons.tomboftheboom.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import rotp.addons.tomboftheboom.Blood;
import rotp.addons.tomboftheboom.Disguise;
import rotp.addons.tomboftheboom.DisguiseSelectionPayload;
import rotp.addons.tomboftheboom.Magnetism;
import rotp.addons.tomboftheboom.TombOfTheBoomAddon;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(TombOfTheBoomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DisguiseGameTests {
    private static final String MOD = TombOfTheBoomAddon.MOD_ID;
    private static final String BATCH = "tomb_disguise";

    private DisguiseGameTests() {}

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH, timeoutTicks = 40)
    public static void ironAndPlayerFace(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            try (User user = new User(helper, "IronFace"); User other = new User(helper, "MountainTim")) {
                StandPower power = user.giveStand();
                var ability = power.getAbility("disguise");
                helper.assertTrue(ability.getStaminaCost(power) == 60 && ability.getCooldown(power, -1) == 100,
                        "Disguise should cost sixty stamina with a five-second cooldown");
                user.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
                power.setStamina(59);
                helper.assertTrue(!ability.checkSpecificConditions(power).isPositive(), "Short stamina passed");
                power.setStamina(60);
                helper.assertTrue(ability.checkSpecificConditions(power).isPositive(), "Iron helmet rejected");
                helper.assertTrue(Disguise.cast(user, other) && user.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET),
                        "Iron helmet must permit the cast without being consumed");
                var face = Disguise.profile(user).orElseThrow();
                helper.assertTrue(face.gameProfile().getId().equals(other.getUUID())
                                && face.name().orElseThrow().equals("MountainTim")
                                && user.getGameProfile().getName().equals("IronFace"),
                        "Copied profile or real account identity was wrong");
                var tab = NeoForge.EVENT_BUS.post(new PlayerEvent.TabListNameFormat(user));
                helper.assertTrue(tab.getDisplayName() != null && tab.getDisplayName().getString().equals("MountainTim")
                                && user.getDisplayName().getString().equals("MountainTim"),
                        "Display name and Tab name must both follow the copy");
                Disguise.clear(user);
                user.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
                helper.assertTrue(!Disguise.cast(user, other), "A leather helmet counted as iron");
                user.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
                helper.assertTrue(Disguise.cast(user, other), "Iron helmet no longer qualified");
                new rotp.addons.tomboftheboom.DisguiseNamePayload("  IronFace  ").apply(user);
                helper.assertTrue(!Disguise.active(user), "Own nickname must clear the iron mask");
                helper.assertTrue(Disguise.cast(user, other), "Could not copy the player again");
                new DisguiseSelectionPayload(user.getUUID()).apply(user);
                helper.assertTrue(!Disguise.active(user) && Disguise.profile(user).isEmpty(), "Self-selection kept a mask");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH, timeoutTicks = 40)
    public static void theDisguiseSlotsVariationOpensThePicker(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            try (User user = new User(helper, "FacePicker")) {
                StandPower power = user.giveStand();
                var slot = power.getPowerType().makeDefaultControlSchemeTemplate().defaultGroup.hotbars.getFirst().slots.stream()
                        .filter(moves -> "disguise".equals(moves.get(null).get(InputMethod.CLICK))).findFirst().orElseThrow();
                helper.assertValueEqual(slot.get(InputKey.Modifier.SHIFT).get(InputMethod.CLICK), "choose_disguise",
                        "the disguise slot's Variation");
                var picker = power.getAbility("choose_disguise");
                power.getCurTypeData()._setSkillUnlocked("disguise", false, false);
                helper.assertTrue(!picker.isAbilityAvailable(power), "The picker came before its skill");
                power.getCurTypeData()._setSkillUnlocked("disguise", true, false);
                power.setStamina(0);
                helper.assertTrue(!power.getAbility("disguise").checkConditions(power).isPositive()
                                && picker.isAbilityAvailable(power) && picker.checkConditions(power).isPositive(),
                        "Choosing a face must need neither the iron nor the stamina of the disguise itself");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH, timeoutTicks = 40)
    public static void aNicknameAProfileCannotCarryIsRefused(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            try (User user = new User(helper, "IronFace")) {
                user.giveStand();
                user.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
                for (String bad : new String[] {"Diego Brando", "Funny Valentine17"}) {
                    new rotp.addons.tomboftheboom.DisguiseNamePayload(bad).apply(user);
                    helper.assertTrue(!Disguise.cast(user, null) && !Disguise.active(user),
                            "A nickname no game profile can hold was taken: " + bad);
                }
                new rotp.addons.tomboftheboom.DisguiseNamePayload("Diego_Brando").apply(user);
                helper.assertTrue(Disguise.cast(user, null)
                        && Disguise.profile(user).flatMap(net.minecraft.world.item.component.ResolvableProfile::name)
                                .orElse("").equals("Diego_Brando"), "A valid nickname was refused");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH, timeoutTicks = 40)
    public static void ironArmorOrLooseIronIsRetained(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            try (User user = new User(helper, "IronSupply"); User model = new User(helper, "IronModel")) {
                StandPower power = user.giveStand();
                var ability = power.getAbility("disguise");
                power.setStamina(60);
                user.getInventory().setItem(18, new ItemStack(Items.IRON_SWORD));
                helper.assertTrue(!ability.checkSpecificConditions(power).isPositive() && !Disguise.cast(user, model),
                        "An iron weapon counted as armor or loose iron");
                user.getInventory().setItem(18, ItemStack.EMPTY);
                for (var piece : new ItemStack[] {new ItemStack(Items.IRON_CHESTPLATE),
                        new ItemStack(Items.IRON_LEGGINGS), new ItemStack(Items.IRON_BOOTS)}) {
                    EquipmentSlot slot = user.getEquipmentSlotForItem(piece);
                    user.setItemSlot(slot, piece);
                    helper.assertTrue(ability.checkSpecificConditions(power).isPositive() && Disguise.cast(user, model)
                                    && user.getItemBySlot(slot).is(piece.getItem()) && piece.getDamageValue() == 0,
                            "One worn armor piece must suffice without taking wear");
                    Disguise.clear(user);
                    user.setItemSlot(slot, ItemStack.EMPTY);
                }
                user.getInventory().setItem(18, new ItemStack(Items.IRON_INGOT, 2));
                helper.assertTrue(ability.checkSpecificConditions(power).isPositive() && Disguise.cast(user, model)
                                && user.getInventory().getItem(18).getCount() == 2, "Inventory ingots were missed or consumed");
                Disguise.clear(user);
                user.getInventory().setItem(18, ItemStack.EMPTY);
                user.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.IRON_NUGGET));
                helper.assertTrue(ability.checkSpecificConditions(power).isPositive() && Disguise.cast(user, model)
                                && user.getOffhandItem().is(Items.IRON_NUGGET), "Offhand nugget was missed or consumed");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH, timeoutTicks = 40)
    public static void selectionOnlyPreparesTheNextCast(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            FakePlayer model = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "SelectedFace"));
            model.setPos(helper.absoluteVec(new Vec3(12.5, 2, 12.5)));
            helper.getLevel().addNewPlayer(model);
            try (User user = new User(helper, "Selector"); User aimed = new User(helper, "AimedFace")) {
                model.setGameMode(GameType.SURVIVAL);
                var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess(),
                        ConnectionType.NEOFORGE);
                DisguiseSelectionPayload request;
                try {
                    DisguiseSelectionPayload.STREAM_CODEC.encode(buffer, new DisguiseSelectionPayload(model.getUUID()));
                    request = DisguiseSelectionPayload.STREAM_CODEC.decode(buffer);
                } finally {
                    buffer.release();
                }
                request.apply(user);
                user.giveStand();
                user.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
                helper.assertTrue(Disguise.cast(user, aimed)
                                && Disguise.profile(user).orElseThrow().gameProfile().getId().equals(aimed.getUUID()),
                        "Selection without the Stand was accepted");
                Disguise.clear(user);
                request.apply(user);
                helper.assertTrue(!Disguise.active(user), "The packet bypassed the skill");
                helper.assertTrue(Disguise.cast(user, aimed)
                                && Disguise.profile(user).orElseThrow().gameProfile().getId().equals(model.getUUID()),
                        "Server selection did not beat the crosshair target");
                helper.assertTrue(Disguise.cast(user, aimed)
                                && Disguise.profile(user).orElseThrow().gameProfile().getId().equals(aimed.getUUID()),
                        "The same selection was reused twice");
            } finally {
                helper.getLevel().removePlayerImmediately(model, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH, timeoutTicks = 40)
    public static void playerMaskReducesAggroWithoutResolveBonus(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            Zombie guard = new Zombie(helper.getLevel());
            try (User user = new User(helper, "IronMask"); User other = new User(helper, "Model")) {
                StandPower power = user.giveStand();
                user.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
                guard.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(10);
                guard.setPos(user.position().add(5, 0, 0));
                guard.setTarget(user);
                helper.assertTrue(guard.getTarget() == user, "Missing initial hostile target");
                double visibility = CommonHooks.getEntityVisibilityMultiplier(user, guard, 1.0);
                float shown = power.resolveCounter.getTotalBoostVisible(user);
                float points = power.resolveCounter.getResolveValue();
                helper.assertTrue(!Disguise.cast(user, guard) && Disguise.cast(user, other), "Expected player profiles only");
                helper.assertTrue(Math.abs(CommonHooks.getEntityVisibilityMultiplier(user, guard, 1.0)
                                - visibility * 0.4) < 0.0001
                                && CommonHooks.getEntityVisibilityMultiplier(user, other, 1.0) == 1.0,
                        "Only hostile detection should fall by sixty percent");
                NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(guard));
                helper.assertTrue(guard.getTarget() == null, "An existing pursuit continued beyond the reduced range");
                guard.setTarget(user);
                helper.assertTrue(guard.getTarget() == null, "Direct target acquisition bypassed the mask");
                guard.setPos(user.position().add(4, 0, 0));
                guard.setTarget(user);
                helper.assertTrue(guard.getTarget() == user, "At four of ten blocks a hostile mob must still detect the player");
                power.resolveCounter.addResolveValue(power, 1.0F);
                helper.assertTrue(Disguise.resolveBonus(user) == 0.0F
                                && power.resolveCounter.getTotalBoostVisible(user) == shown
                                && Math.abs(power.resolveCounter.getResolveValue() - points - 1.0F) < 0.001F,
                        "Disguise must leave both the displayed and applied Resolve multiplier unchanged by default");
                NeoForge.EVENT_BUS.post(new AttackEntityEvent(user, guard));
                helper.assertTrue(!Disguise.active(user) && power.resolveCounter.getTotalBoostVisible(user) == shown
                                && CommonHooks.getEntityVisibilityMultiplier(user, guard, 1.0) == visibility,
                        "Attacking must restore detection without changing Resolve");
            } finally {
                guard.discard();
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH, timeoutTicks = 40)
    public static void tenDamageAwardsOnlyTheBreaker(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            try (User user = new User(helper, "IronBenjamin"); User breaker = new User(helper, "Breaker")) {
                user.giveStand();
                user.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
                helper.assertTrue(Disguise.cast(user, breaker), "Could not cast disguise");
                var advancement = breaker.server.getAdvancements().get(TombOfTheBoomAddon.id("break_disguise"));
                helper.assertTrue(advancement != null, "Missing break_disguise");
                var nearby = SandGameTests.cow(helper, 13, 11);
                nearby.setPos(user.position().add(2, 0, 0));
                NeoForge.EVENT_BUS.post(new LivingDamageEvent.Post(user,
                        new DamageContainer(user.damageSources().mobAttack(nearby), 1.0F)));
                helper.assertTrue(Disguise.active(user) && Blood.tier(user, nearby) == 1 && Magnetism.isMarked(user, nearby),
                        "A minor wound must splash and magnetize a nearby target through the disguise");
                NeoForge.EVENT_BUS.post(new LivingDamageEvent.Post(user,
                        new DamageContainer(user.damageSources().fall(), 9.0F)));
                helper.assertTrue(!Disguise.active(user) && !breaker.getAdvancements().getOrStartProgress(advancement).isDone(),
                        "Environmental damage should complete the ten-point break without awarding a player");
                helper.assertTrue(Disguise.cast(user, breaker), "Could not reapply after environmental damage");
                var first = new DamageContainer(user.damageSources().playerAttack(breaker), 12.0F);
                first.setNewDamage(6.0F);
                NeoForge.EVENT_BUS.post(new LivingDamageEvent.Post(user, first));
                helper.assertTrue(Disguise.active(user) && !breaker.getAdvancements().getOrStartProgress(advancement).isDone(),
                        "Pre-mitigation or partial damage broke the disguise");
                var last = new DamageContainer(user.damageSources().playerAttack(breaker), 4.0F);
                NeoForge.EVENT_BUS.post(new LivingDamageEvent.Post(user, last));
                helper.assertTrue(!Disguise.active(user), "Six plus four post-mitigation damage left the mask intact");
                helper.assertTrue(breaker.getAdvancements().getOrStartProgress(advancement).isDone()
                                && !user.getAdvancements().getOrStartProgress(advancement).isDone(),
                        "The breaking hit did not grant the challenge exclusively to the attacker");
                helper.assertTrue(Disguise.cast(user, breaker), "Could not recast the disguise");
                NeoForge.EVENT_BUS.post(new LivingDamageEvent.Post(breaker,
                        new DamageContainer(breaker.damageSources().thorns(user), 1.0F)));
                helper.assertTrue(Disguise.active(user), "Passive thorns counted as an attack");
                Arrow arrow = new Arrow(EntityType.ARROW, helper.getLevel());
                arrow.setOwner(user);
                NeoForge.EVENT_BUS.post(new LivingDamageEvent.Post(breaker,
                        new DamageContainer(breaker.damageSources().arrow(arrow, user), 1.0F)));
                helper.assertTrue(!Disguise.active(user), "A ranged hit left the attacker disguised");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH, timeoutTicks = 40)
    public static void faceFollowsStandOwnership(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            try (User user = new User(helper, "DisguiseXP"); User model = new User(helper, "IronModel")) {
                StandPower power = user.giveStand();
                user.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
                float before = user.exp(power);
                helper.assertTrue(Disguise.cast(user, model), "Could not cast disguise");
                float cast = user.exp(power);
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(user));
                helper.assertTrue(cast > before && user.exp(power) > cast, "Missing cast or ongoing disguise experience");
                power.setStand(null);
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(user));
                helper.assertTrue(!Disguise.active(user), "Losing the Stand kept a copied face");
            }
            helper.succeed();
        });
    }

    // A non-fake offline player exercises the actual advancement tracker. No connection joins the player list.
    private static final class User extends ServerPlayer implements AutoCloseable {
        private final EmbeddedChannel channel;

        User(GameTestHelper helper, String name) {
            super(helper.getLevel().getServer(), helper.getLevel(),
                    new GameProfile(UUID.randomUUID(), name), ClientInformation.createDefault());
            Connection transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            connection = new ServerGamePacketListenerImpl(server, transport, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {}
            };
            setPos(helper.absoluteVec(new Vec3(11.5, 2, 11.5)));
            setGameMode(GameType.SURVIVAL);
        }

        StandPower giveStand() {
            StandPower power = PowerClass.STAND.attachGet(this);
            power.setStand(TombOfTheBoomAddon.STAND.get());
            return power;
        }

        float exp(StandPower power) {
            return power.getCurTypeData().serializeNBT(registryAccess()).getFloat("exp");
        }

        @Override
        public void close() {
            Disguise.clear(this);
            getAdvancements().stopListening();
            discard();
            channel.finishAndReleaseAll();
        }
    }
}
