package rotp.addons.ultimate_lifeform;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import com.mojang.datafixers.util.Pair;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ultimate_lifeform.action.UltimateLifeformCombat;
import rotp.addons.ultimate_lifeform.power.UltimateLifeformData;
import rotp.addons.ultimate_lifeform.power.UltimateLifeformSpec;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.controls.ControlSchemeTemplate;
import rotp.core.powersystem.ability.controls.InputBindTemplate;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.target.ActionTarget;

/**
 * What the Ultimate Lifeform's own keys and slots reach since its Hamon moves are the core's: the moves 1.16 gave it
 * beside those, on the slots and variations they had.
 */
@GameTestHolder(UltimateLifeformAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class UltimateHamonReachGameTests {
    private static final String HEAVY_PUNCH = UltimateLifeformSpec.HEAVY_PUNCH.id;
    private static final String BARRAGE = UltimateLifeformSpec.ULTIMATE_BARRAGE.id;
    private static final String BLADE_BARRAGE = UltimateLifeformSpec.BLADE_BARRAGE.id;

    private UltimateHamonReachGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void theMouseKeysAreThePunchAndTheBarrageAlone(GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateReachControls", "d4f3b5c7-3e4a-4f6b-9c7d-8e9f0a1b2c01");
        ControlSchemeTemplate template = holder.power.getPowerType().makeDefaultControlSchemeTemplate();
        helper.assertTrue(template.groups.size() == 1 && template.defaultGroup.hotbars.size() == 1,
                "the moves share one group and one skill bar");
        ControlSchemeTemplate.GroupTemplate group = template.defaultGroup;
        assertBind(helper, group, HEAVY_PUNCH, InputMethod.CLICK, InputKey.LMB, null);
        assertBind(helper, group, BARRAGE, InputMethod.HOLD, InputKey.RMB, null);
        assertBind(helper, group, UltimateLifeformSpec.HORN_ATTACK.id, InputMethod.CLICK, InputKey.MMB,
                InputKey.Modifier.SHIFT);
        helper.assertTrue(group.separateBinds.size() == 3, "keys of moves that are gone: " + group.separateBinds.keySet());
        List<Map<InputKey.Modifier, Map<InputMethod, String>>> slots = group.hotbars.get(0).slots;
        for (String button : new String[] { HEAVY_PUNCH, BARRAGE }) {
            helper.assertTrue(slots.stream().filter(slot -> slot.get(null) != null && slot.get(null).containsValue(button))
                            .allMatch(slot -> slot.get(InputKey.Modifier.SHIFT) == null),
                    button + " has no variation any more, so the variation key leaves it as it is");
        }
        helper.assertTrue(slots.stream().noneMatch(slot -> slot.values().stream().anyMatch(by -> by.containsValue(BLADE_BARRAGE))),
                "1.16 reached the Blade Barrage through replaceAction alone, it has a slot here");
        holder.expect(helper, HEAVY_PUNCH, HEAVY_PUNCH, "the left click is the heavy punch however full the Hamon bar is");
        holder.expect(helper, BARRAGE, BARRAGE, "the right click is the Ultimate Barrage");
        holder.data.setPreviousMode(holder.player, PillarmanMode.LIGHT);
        holder.expect(helper, BARRAGE, BLADE_BARRAGE, "in the Light mode it is the Blade Barrage");
        holder.close();
        helper.succeed();
    }

    // 1.16's 11 attacks and 12 abilities less the five that are the core's now, plus the mode's own that
    // clAddMissingActions added
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void theBarHoldsWhat116GaveForTheModeAlone(GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateReachBar", "d4f3b5c7-3e4a-4f6b-9c7d-8e9f0a1b2c0f");
        List<Map<InputKey.Modifier, Map<InputMethod, String>>> slots = holder.power.getPowerType()
                .makeDefaultControlSchemeTemplate().defaultGroup.hotbars.get(0).slots;
        for (UltimateLifeformSpec[] pair : new UltimateLifeformSpec[][] {
                { UltimateLifeformSpec.ULTIMATE_AGILITY, UltimateLifeformSpec.EVASION },
                { UltimateLifeformSpec.BLADE_DASH_ATTACK, UltimateLifeformSpec.BLADE_SLASH },
                { UltimateLifeformSpec.LIGHT_FLASH_DECOY, UltimateLifeformSpec.LIGHT_FLASH },
                { UltimateLifeformSpec.DIVINE_SANDSTORM, UltimateLifeformSpec.SMALL_SANDSTORM },
                { UltimateLifeformSpec.SCALE_SPLIT_SHOT, UltimateLifeformSpec.SCALE_SHOT },
                { UltimateLifeformSpec.PHANTOM_SUMMON, UltimateLifeformSpec.BUNNY_SUMMON },
                { UltimateLifeformSpec.ARMOR_FIRE_PROTECTION, UltimateLifeformSpec.ARMOR_PROTECTION },
                { UltimateLifeformSpec.ENDERMAN_TELEPORT, UltimateLifeformSpec.ULTIMATE_FLIGHT_DASH },
                { UltimateLifeformSpec.ABSOLUTE_IMMORTALITY, UltimateLifeformSpec.UNLIMITED_POWER } }) {
            helper.assertTrue(slots.stream().anyMatch(slot -> slot.get(null) != null
                            && slot.get(null).containsValue(pair[1].id)
                            && slot.get(InputKey.Modifier.SHIFT) != null
                            && slot.get(InputKey.Modifier.SHIFT).containsValue(pair[0].id)),
                    pair[0].id + " must be the variation of " + pair[1].id + "'s slot, as 1.16's shiftVariationOf");
            helper.assertTrue(slots.stream().noneMatch(slot -> slot.get(null) != null
                            && slot.get(null).containsValue(pair[0].id)),
                    pair[0].id + " had no slot of its own in 1.16");
        }
        helper.assertTrue(slots.stream().anyMatch(slot -> slot.get(null) != null
                        && slot.get(null).containsValue(UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE.id)),
                "the Ultimate Hamon Overdrive keeps its slot");
        helper.assertTrue(slots.size() == 25, "18 slots of 1.16's arrays and the 7 of its modes, got " + slots.size());
        Map<PillarmanMode, Integer> barPerMode = Map.of(
                PillarmanMode.NONE, 18, PillarmanMode.LIGHT, 20, PillarmanMode.WIND, 20, PillarmanMode.HEAT, 21);
        for (var expected : barPerMode.entrySet()) {
            holder.data.setPreviousMode(holder.player, expected.getKey());
            int drawn = 0;
            for (Map<InputKey.Modifier, Map<InputMethod, String>> slot : slots) {
                if (slot.get(null).values().stream()
                        .anyMatch(id -> holder.power.getMoveset().getAbility(id).isAbilityAvailable(holder.power))) {
                    drawn++;
                }
            }
            helper.assertTrue(drawn == expected.getValue(),
                    expected.getKey() + " must have " + expected.getValue() + " slots on the bar, has " + drawn);
            for (UltimateLifeformSpec spec : UltimateLifeformSpec.values()) {
                helper.assertTrue(holder.power.getMoveset().getAbility(spec.id).isAbilityAvailable(holder.power)
                                == (spec.requiredMode == null || spec.requiredMode == expected.getKey()),
                        spec.id + " in " + expected.getKey() + " must show for its own mode only");
            }
        }
        holder.close();
        helper.succeed();
    }

    private static void assertBind(GameTestHelper helper, ControlSchemeTemplate.GroupTemplate group, String ability,
            InputMethod method, InputKey button, InputKey.Modifier modifier) {
        Pair<InputMethod, InputBindTemplate> bind = group.separateBinds.get(ability);
        helper.assertTrue(bind != null && bind.getFirst() == method && bind.getSecond() instanceof InputKey key
                        && key.device == button.device && key.keyCode == button.keyCode && key.modifier == modifier,
                ability + " must be " + method + " on " + button.keyCode + " with modifier " + modifier + ", got "
                        + (bind != null ? bind.getFirst() + " " + bind.getSecond() : "no bind"));
    }

    // A conducted aim can name a distant entity: the fist does not reach it.
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void ultimateBarrageCannotStrikeBeyondReach(GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateBlow", UUID.randomUUID().toString());
        ServerPlayer player = holder.player;
        Cow far = cow(helper);
        far.setPos(player.position().add(0.0D, 0.0D, 8.0D));
        Cow near = cow(helper);
        List<Entity> blows = new ArrayList<>();
        Consumer<AttackEntityEvent> listener = event -> {
            if (event.getEntity() == player) {
                blows.add(event.getTarget());
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, true, AttackEntityEvent.class, listener);
        try {
            helper.assertTrue(!player.canInteractWithEntity(far, 1.0D) && player.canInteractWithEntity(near, 1.0D),
                    "The two targets must be on opposite sides of the player's melee reach");
            holder.aim(far);
            UltimateLifeformCombat.tickHeld(player, holder.data, UltimateLifeformSpec.ULTIMATE_BARRAGE, 1);
            helper.assertTrue(blows.isEmpty() && far.getHealth() == far.getMaxHealth(),
                    "The barrage struck eight blocks away");
            holder.aim(near);
            UltimateLifeformCombat.tickHeld(player, holder.data, UltimateLifeformSpec.ULTIMATE_BARRAGE, 1);
            helper.assertTrue(blows.equals(List.of(near)) && near.getHealth() < near.getMaxHealth(),
                    "The barrage missed the player's blow within reach");
        }
        finally {
            NeoForge.EVENT_BUS.unregister(listener);
            far.discard();
            near.discard();
            holder.close();
        }
        helper.succeed();
    }

    private static Cow cow(GameTestHelper helper) {
        Cow cow = EntityType.COW.create(helper.getLevel());
        if (cow == null) {
            throw new IllegalStateException("Cow fixture failed");
        }
        cow.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 4))));
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1_000.0D);
        cow.setHealth(1_000.0F);
        helper.getLevel().addFreshEntity(cow);
        return cow;
    }

    private static Holder holder(GameTestHelper helper, String name, String uuid) {
        ServerPlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.fromString(uuid), name));
        UltimateLifeformFixtures.claim(helper, player);
        player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2))));
        player.setOnGround(true);
        player.setGameMode(GameType.SURVIVAL);
        if (!helper.getLevel().addFreshEntity(player)) {
            throw new IllegalStateException("Hamon reach test player could not be added: " + name);
        }
        PlayerPower power = PowerClass.PLAYER_POWER.attachGet(player);
        if (!power.trySetPowerType(UltimateLifeformAddon.ULTIMATE_LIFEFORM.get())) {
            throw new IllegalStateException("Hamon reach test power grant failed: " + name);
        }
        power.updateAvailableMoves();
        UltimateLifeformData data = power.getCurTypeData(UltimateLifeformAddon.ULTIMATE_LIFEFORM).orElseThrow();
        data.setCommandEnergy(player, UltimateLifeformData.MAX_ENERGY);
        return new Holder(player, power, data);
    }

    private record Holder(ServerPlayer player, PlayerPower power, UltimateLifeformData data) {
        // a fresh resolution: the power caches its moves within a tick
        void expect(GameTestHelper helper, String base, String ability, String why) {
            AvailableAbilities available = new AvailableAbilities();
            available.update(power, power.getMoveset());
            var resolved = available.getContextVariationContainer(base);
            String got = resolved != null ? resolved.ability.name() : null;
            helper.assertTrue(ability.equals(got), why + ": the key of " + base + " resolved to " + got);
        }

        void aim(Entity target) {
            player.lookAt(EntityAnchorArgument.Anchor.EYES, target.getBoundingBox().getCenter());
            player.yRotO = player.getYRot();
            player.xRotO = player.getXRot();
            LivingComponentAction.getComponent(player).entityAim.setTarget(new ActionTarget(target));
        }

        void close() {
            power.setPowerType(null);
            player.discard();
        }
    }
}
