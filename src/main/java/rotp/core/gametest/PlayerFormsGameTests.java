package rotp.core.gametest;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.entity.PlayerForms;
import rotp.core.api.entity.PlayerForms.Form;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PlayerFormsGameTests {
    private PlayerFormsGameTests() {}

    @GameTest(template = "empty", batch = "player_forms")
    public static void playerFormChangesBoxAndEyeHeightAndRestoresBoth(GameTestHelper helper) {
        CreatureScene scene = CreatureScene.open(helper, 355);
        var player = scene.player("FormGeometry", scene.at(0, 0));
        var power = scene.goldExperience(player, false);
        var cow = EntityType.COW.create(scene.level);
        var source = JojoMod.resLoc("form_geometry_test");
        var vanilla = player.getDimensions(Pose.STANDING);
        player.getInventory().setItem(0, new ItemStack(Items.APPLE, 2));
        helper.assertTrue(PlayerForms.set(player, new Form(source, EntityType.COW, true, true)), "Could not apply cow form");
        var size = cow.getDimensions(Pose.STANDING);
        helper.assertTrue(Math.abs(player.getBbWidth() - size.width()) < 1.0E-4 && Math.abs(player.getBbHeight() - size.height()) < 1.0E-4
                && Math.abs(player.getEyeHeight() - size.eyeHeight()) < 1.0E-4, "Species did not replace the player's box and eye height");
        helper.assertTrue(player.getDimensions(Pose.CROUCHING).equals(cow.getDimensions(Pose.CROUCHING)),
                "Pose lookup still used the player's dimensions");
        helper.assertTrue(power.canUsePower() && player.getInventory().getItem(0).getCount() == 2,
                "The morph changed power access or inventory");
        helper.assertFalse(PlayerForms.clear(player, JojoMod.resLoc("another_source")), "Another source cleared the form");
        helper.assertTrue(PlayerForms.clear(player, source) && PlayerForms.form(player).isEmpty()
                && player.getDimensions(Pose.STANDING).equals(vanilla)
                && Math.abs(player.getEyeHeight() - vanilla.eyeHeight()) < 1.0E-4, "Clearing did not restore player geometry");
        cow.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "player_forms")
    public static void playerFormPersistsAndSyncsButAppearanceOnlyKeepsPlayerGeometry(GameTestHelper helper) {
        CreatureScene scene = CreatureScene.open(helper, 356);
        var player = scene.player("FormSaved", scene.at(0, 0));
        var copy = scene.player("FormRespawn", scene.at(2, 0));
        var appearanceOnly = scene.player("FormAppearance", scene.at(4, 0));
        var afterDeath = scene.player("FormTransient", scene.at(6, 0));
        var source = JojoMod.resLoc("form_saved_test");
        var form = new Form(source, EntityType.RABBIT, true, true);
        helper.assertTrue(PlayerForms.set(player, form), "Could not apply persistent form");
        var state = player.getData(ModDataAttachmentTypes.PLAYER_FORM.get());
        var restored = new PlayerForms.State();
        restored.deserializeNBT(scene.level.registryAccess(), state.serializeNBT(scene.level.registryAccess()));
        player.setData(ModDataAttachmentTypes.PLAYER_FORM.get(), restored);
        helper.assertTrue(PlayerForms.form(player).orElseThrow().equals(form), "The form was lost on save and load");
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), scene.level.registryAccess());
        try {
            PlayerForms.State.SYNC.write(buffer, restored, true);
            helper.assertTrue(form.equals(PlayerForms.State.readForm(buffer)) && !buffer.isReadable(),
                    "The form was lost over the attachment's wire format");
        }
        finally {
            buffer.release();
        }
        PlayerForms.onClone(new PlayerEvent.Clone(copy, player, true));
        helper.assertTrue(PlayerForms.form(copy).filter(form::equals).isPresent(), "A persistent morph was lost on respawn");
        var vanilla = appearanceOnly.getDimensions(Pose.STANDING);
        helper.assertTrue(PlayerForms.set(appearanceOnly, new Form(source, EntityType.COW, false, false))
                && appearanceOnly.getDimensions(Pose.STANDING).equals(vanilla), "Appearance-only form resized the player");
        PlayerForms.onClone(new PlayerEvent.Clone(afterDeath, appearanceOnly, true));
        helper.assertTrue(PlayerForms.form(afterDeath).isEmpty(), "A temporary morph was copied through death");
        helper.assertFalse(PlayerForms.set(appearanceOnly, new Form(source, EntityType.PLAYER, true, true)),
                "The player type was accepted as a proxy");
        helper.succeed();
    }
}
