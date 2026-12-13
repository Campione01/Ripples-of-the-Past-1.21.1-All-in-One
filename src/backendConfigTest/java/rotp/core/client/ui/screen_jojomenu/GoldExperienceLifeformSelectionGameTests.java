package rotp.core.client.ui.screen_jojomenu;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.CatVariant;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.client.ui.hamonkit.ModGroups;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeforms;
import rotp.core.impl.stands.goldexperience.client.LifeformVariantsView;
import rotp.core.network.c2s.ClGELifeformButtonPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GoldExperienceLifeformSelectionGameTests {
    private GoldExperienceLifeformSelectionGameTests() {}

    @GameTest(template = "empty")
    public static void geDoneChangesTheNextCreateRequestBeforeServerSync(GameTestHelper helper) {
        String rabbit = "minecraft:rabbit";
        String wolf = "minecraft:wolf";
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ge-selection-test"));
        try {
            var power = PowerClass.STAND.attachGet(player);
            var stand = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("gold_experience"));
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).status()
                    == StandPowerTransitions.Status.APPLIED, "Gold Experience was unavailable");
            var clientState = GoldExperienceLifeformState.get(player);
            clientState.setMetLifeformsFromSync(List.of(rabbit, wolf));
            clientState.setSelectedFromSync(rabbit);

            List<CustomPacketPayload> outgoing = new ArrayList<>();
            GoldExperienceLifeformSelection.done(false, wolf, true, null, false, clientState, outgoing::add);
            helper.assertTrue(outgoing.size() == 1 && outgoing.getFirst() instanceof ClGELifeformButtonPacket sent
                    && wolf.equals(sent.selectedLifeformId()), "Done did not request the newly chosen form");

            FriendlyByteBuf createInput = new FriendlyByteBuf(Unpooled.buffer());
            try {
                power.getAbility("create_lifeform").writeExtraInput(createInput, player, true);
                helper.assertTrue(createInput.readBoolean() && wolf.equals(createInput.readUtf(256)),
                        "Create sent the old form before the server replied to Done");
            }
            finally {
                createInput.release();
            }

            clientState.setSelectedFromSync(rabbit);
            helper.assertTrue(rabbit.equals(clientState.selectedLifeformId()), "The authoritative sync did not replace the choice");
        }
        finally {
            player.discard();
        }
        helper.succeed();
    }

    // a creature of another mod as Choose Lifeform shows it (owner: modded creatures in their mods' groups, the mod's name
    // in the tooltip, mod: in the search): the core's turtle under the mod list's name, the fixture's creature of a
    // namespace no mod has under its words in title case, never a raw id; one click on the fixture's sends it, and Create
    // asks for it
    @GameTest(template = "empty")
    public static void geModdedCreatureIsGroupedFoundAndChosen(GameTestHelper helper) {
        String wolf = "minecraft:wolf";
        String turtle = "jojo_ripples:coco_jumbo_turtle";
        String fixture = "rotp_pf12_fixture:unclassified";
        var level = helper.getLevel();
        helper.assertTrue(GoldExperienceLifeforms.isValidLifeformId(turtle, level)
                && GoldExperienceLifeforms.isValidLifeformId(fixture, level), "the modded creatures are no lifeforms");
        String ripples = ModGroups.modName(JojoMod.MOD_ID);
        helper.assertTrue(!ripples.equals(JojoMod.MOD_ID) && ripples.equals(SearchQuery.modName(JojoMod.MOD_ID)),
                "the core's group is not named by the mod list: " + ripples);
        List<ModGroups.Group<String>> groups = ModGroups.byMod(List.of(fixture, turtle, wolf), SearchQuery::namespace,
                ModGroups::modName);
        helper.assertTrue(groups.size() == 3 && groups.get(0).name().equals("Minecraft")
                && groups.get(0).items().equals(List.of(wolf)), "Minecraft's group is not first: " + groups);
        helper.assertTrue(groups.stream().anyMatch(group -> group.name().equals(ripples) && group.items().equals(List.of(turtle)))
                && groups.stream().anyMatch(group -> group.name().equals("Rotp Pf12 Fixture")
                        && group.items().equals(List.of(fixture))), "the modded groups' names: " + groups);
        String word = java.util.Arrays.stream(ripples.split(" ")).map(part -> part.toLowerCase(java.util.Locale.ROOT))
                .filter(part -> part.length() >= 4 && !JojoMod.MOD_ID.contains(part)).findFirst().orElse(null);
        helper.assertTrue(word != null && SearchQuery.parse("mod:" + word).matchesId("Coco Jumbo Turtle", turtle, ripples)
                && !SearchQuery.parse("mod:" + word).matchesId("Wolf", wolf, ModGroups.modName("minecraft")),
                "mod: does not find the core's creature by its mod's listed name: " + word);
        helper.assertTrue(SearchQuery.parse("mod:fixture").matchesId("Unclassified", fixture, ModGroups.modName("rotp_pf12_fixture")),
                "mod: does not find the fixture's creature by its group's name");

        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ge-modded-test"));
        try {
            var power = PowerClass.STAND.attachGet(player);
            var stand = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("gold_experience"));
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).status()
                    == StandPowerTransitions.Status.APPLIED, "Gold Experience was unavailable");
            var state = GoldExperienceLifeformState.get(player);
            state.setMetLifeformsFromSync(List.of(wolf, fixture));
            state.setSelectedFromSync(wolf);
            helper.assertTrue(state.visibleLifeforms(level).stream().anyMatch(kind -> kind.getId().toString().equals(fixture)),
                    "the fixture's creature met is not listed");

            List<CustomPacketPayload> outgoing = new ArrayList<>();
            helper.assertTrue(GoldExperienceLifeformSelection.done(false, fixture, true, null, false, state, outgoing::add)
                    && outgoing.size() == 1 && outgoing.getFirst() instanceof ClGELifeformButtonPacket sent
                    && fixture.equals(sent.selectedLifeformId()), "a click on the modded creature did not send it");
            FriendlyByteBuf createInput = new FriendlyByteBuf(Unpooled.buffer());
            try {
                power.getAbility("create_lifeform").writeExtraInput(createInput, player, true);
                helper.assertTrue(createInput.readBoolean() && fixture.equals(createInput.readUtf(256)),
                        "Create does not ask for the modded creature chosen");
            }
            finally {
                createInput.release();
            }
        }
        finally {
            player.discard();
        }
        helper.succeed();
    }

    // the strip's forms as the GE variants backend gives them (owner, 2026-12-13): a cat opens its coats and the age
    // toggle, a cow the toggle and its own slot, a creeper is chosen at once; each form's slot draws a creature of that
    // coat and age, made once; one click on a form sends the kind, and the next Create asks for that coat and age
    @GameTest(template = "empty")
    public static void geFormStripShowsAndSendsTheBackendForms(GameTestHelper helper) {
        String cat = "minecraft:cat";
        String cow = "minecraft:cow";
        String creeper = "minecraft:creeper";
        String black = "minecraft:black";
        var level = helper.getLevel();
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ge-forms-test"));
        try {
            var power = PowerClass.STAND.attachGet(player);
            var stand = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("gold_experience"));
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).status()
                    == StandPowerTransitions.Status.APPLIED, "Gold Experience was unavailable");
            var state = GoldExperienceLifeformState.get(player);
            state.setMetLifeformsFromSync(List.of(cat, cow, creeper));
            state.setSelectedFromSync(creeper);

            LifeformVariantsView view = LifeformVariantsView.of(state, level);
            List<String> coats = view.variants(cat).stream().map(LifeformVariantsView.Variant::id).toList();
            helper.assertTrue(view.expands(cat) && view.hasBaby(cat) && coats.contains(black) && coats.equals(
                    state.variants(cat).appearances().stream().map(appearance -> appearance.id()).toList()),
                    "the cat's strip does not list the backend's coats and age: " + coats);
            helper.assertTrue(view.expands(cow) && view.hasBaby(cow) && view.variants(cow).isEmpty(),
                    "the cow's strip is not the toggle and its own slot");
            helper.assertTrue(!view.expands(creeper), "a creeper has no forms and is chosen at once");

            Entity drawn = view.creature(cat, black, true);
            helper.assertTrue(drawn instanceof Cat kitten && kitten.isBaby() && kitten.getVariant().is(CatVariant.BLACK)
                    && view.creature(cat, black, true) == drawn && view.creature(cat, null, false) == null,
                    "the black kitten's slot does not draw a black kitten made once");

            List<CustomPacketPayload> outgoing = new ArrayList<>();
            helper.assertTrue(!GoldExperienceLifeformSelection.form(cat, false, black, true, state, outgoing::add)
                    && outgoing.isEmpty() && creeper.equals(state.selectedLifeformId()),
                    "a form of a kind the window does not list was sent");
            helper.assertTrue(GoldExperienceLifeformSelection.form(cat, true, black, true, state, outgoing::add)
                    && outgoing.size() == 1 && outgoing.getFirst() instanceof ClGELifeformButtonPacket sent
                    && cat.equals(sent.selectedLifeformId()) && cat.equals(state.selectedLifeformId()),
                    "a click on the black kitten does not choose the cat");
            FriendlyByteBuf createInput = new FriendlyByteBuf(Unpooled.buffer());
            try {
                power.getAbility("create_lifeform").writeExtraInput(createInput, player, true);
                helper.assertTrue(createInput.readBoolean() && cat.equals(createInput.readUtf(256)) && !createInput.readBoolean()
                        && createInput.readBoolean() && black.equals(createInput.readUtf(256)) && createInput.readBoolean(),
                        "Create does not ask for the black kitten chosen");
            }
            finally {
                createInput.release();
            }
        }
        finally {
            player.discard();
        }
        helper.succeed();
    }
}
