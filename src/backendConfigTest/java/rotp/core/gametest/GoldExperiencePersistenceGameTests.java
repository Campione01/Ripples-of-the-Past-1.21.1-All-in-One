package rotp.core.gametest;

import java.lang.reflect.Proxy;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.CatVariant;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.core.core.EventHandler;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformVariants.Selection;
import rotp.core.network.c2s.ClGELifeformButtonPacket;
import rotp.core.network.s2c.TrGELifeformStatePacket;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GoldExperiencePersistenceGameTests {
    private static final String CAT = "minecraft:cat";
    private static final Selection KITTEN = new Selection("minecraft:black", true);

    private GoldExperiencePersistenceGameTests() {}

    @GameTest(template = "empty")
    public static void geSelectionUpdatesSameKind(GameTestHelper helper) {
        var owner = new CreatureScene.TestPlayer(helper.getLevel(), "FormOwner");
        var state = GoldExperienceLifeformState.get(owner);
        state.learnLifeformId(CAT);
        var context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
                new Class<?>[] {IPayloadContext.class}, (proxy, method, args) -> owner);
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), owner.registryAccess());
        try {
            var picker = new CreatureScene.TestPlayer(helper.getLevel(), "FormPicker");
            GoldExperienceLifeformState.get(picker).selectionRequest(CAT, KITTEN.appearanceId(), true).write(buf);
            new ClGELifeformButtonPacket.Handler(JojoMod.resLoc("cl_ge_lifeform"))
                    .handle(new ClGELifeformButtonPacket(buf), context);
            assertKitten(helper, state, "Selection packet");
        }
        finally {
            buf.release();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void geSavedFormOnLogin(GameTestHelper helper) {
        var original = chosen(helper);
        var login = new CreatureScene.TestPlayer(helper.getLevel(), "FormLogin");
        restore(original, login);
        assertKitten(helper, GoldExperienceLifeformState.get(login), "NBT");
        login.recordPackets();
        EventHandler.onPlayerLoggedIn(new PlayerEvent.PlayerLoggedInEvent(login));
        assertOwnerSync(helper, login);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void geSavedFormOnDimensionChange(GameTestHelper helper) {
        var owner = chosen(helper);
        owner.recordPackets();
        EventHandler.onPlayerChangedDimension(new PlayerEvent.PlayerChangedDimensionEvent(owner, Level.NETHER, Level.OVERWORLD));
        assertOwnerSync(helper, owner);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void geSavedFormOnDeathAndRespawn(GameTestHelper helper) {
        var replacement = new CreatureScene.TestPlayer(helper.getLevel(), "FormRespawn");
        EventHandler.onPlayerClone(new PlayerEvent.Clone(replacement, chosen(helper), true));
        assertKitten(helper, GoldExperienceLifeformState.get(replacement), "Death clone");
        replacement.recordPackets();
        EventHandler.onPlayerRespawn(new PlayerEvent.PlayerRespawnEvent(replacement, false));
        assertOwnerSync(helper, replacement);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "ge_variants")
    public static void geCreatesSavedFormWithoutClientVariant(GameTestHelper helper) {
        var scene = CreatureScene.open(helper, 417);
        var owner = scene.player("FormCreator", scene.at(0, 0));
        var power = scene.goldExperience(owner, false);
        power.setResolveLevel(4);
        owner.getAbilities().instabuild = false;
        restore(chosen(helper), owner);
        owner.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.COBBLESTONE));
        power.getAbility("create_lifeform").onClick(scene.level, owner, null);
        var made = scene.level.getEntitiesOfClass(GETransformationEntity.class, owner.getBoundingBox().inflate(8));
        scene.onClose(() -> made.forEach(Entity::discard));
        helper.assertTrue(made.size() == 1 && made.getFirst().getTransformationTarget() instanceof Cat cat
                && cat.isBaby() && cat.getVariant().is(CatVariant.BLACK), "Create did not use the saved black kitten");
        helper.succeed();
    }

    private static CreatureScene.TestPlayer chosen(GameTestHelper helper) {
        var player = new CreatureScene.TestPlayer(helper.getLevel(), "FormOriginal");
        var state = GoldExperienceLifeformState.get(player);
        state.learnLifeformId(CAT);
        state.selectionRequest(CAT, KITTEN.appearanceId(), true);
        return player;
    }

    private static void restore(CreatureScene.TestPlayer original, CreatureScene.TestPlayer login) {
        var registries = login.registryAccess();
        GoldExperienceLifeformState.get(login).deserializeNBT(registries,
                GoldExperienceLifeformState.get(original).serializeNBT(registries));
    }

    private static void assertOwnerSync(GameTestHelper helper, CreatureScene.TestPlayer owner) {
        var packets = owner.sent(TrGELifeformStatePacket.class);
        helper.assertTrue(!packets.isEmpty() && packets.getLast().entityId() == owner.getId(), "Missing owner sync");
        var client = GoldExperienceLifeformState.get(new CreatureScene.TestPlayer(helper.getLevel(), "FormClient"));
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), owner.registryAccess());
        try {
            packets.getLast().write(buf);
            client.applySync(new TrGELifeformStatePacket(buf));
        }
        finally {
            buf.release();
        }
        assertKitten(helper, client, "Owner sync");
    }

    private static void assertKitten(GameTestHelper helper, GoldExperienceLifeformState state, String step) {
        helper.assertTrue(CAT.equals(state.selectedLifeformId()) && KITTEN.equals(state.selectedVariant(CAT)),
                step + " lost the black kitten");
    }
}
