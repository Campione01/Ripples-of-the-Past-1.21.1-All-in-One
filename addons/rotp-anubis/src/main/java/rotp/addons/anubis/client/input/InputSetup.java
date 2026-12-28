package rotp.addons.anubis.client.input;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.client.ClientSword;
import rotp.core.api.client.render.HeldItemButtonClaims;
import rotp.core.api.skillbar.SkillBarExtraRows;

/** The mouse that follows our own blade, and the sword's own row in the skill bar. No key is ours: the game and the core have enough of them. */
public final class InputSetup {
    private InputSetup() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(InputSetup::clientSetup);
        NeoForge.EVENT_BUS.addListener(InputSetup::onTick);
    }

    private static void clientSetup(FMLClientSetupEvent event) {
        SkillBarExtraRows.register(AnubisAddon.id("sword"), SwordRow.PRIORITY, new SwordRow());
        HeldItemButtonClaims.register(AnubisAddon.id("sword"), (player, held, button) -> BladeMouse.claims(held, button));
        HeldItemButtonClaims.register(AnubisAddon.id("lent_sword"), new StandMouse.Claim());
    }

    private static void onTick(ClientTickEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null || minecraft.gameMode == null) {
            BladeMouse.forget();
            StandMouse.forget();
            HeldActs.forget();
            return;
        }
        BladeMouse.tick(minecraft);
        StandMouse.tick(minecraft);
        HeldActs.tick();
    }

    /** The game's own click of the use button is at its end: nothing the player looks at and neither hand has taken it. Client thread. */
    public static void nobodyTookTheClick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.gameMode == null || minecraft.level == null || minecraft.player == null) {
            return;
        }
        BladeMouse.onClickLeft(minecraft);
    }

    /** What the player of this client has of the sword now. */
    static Held held(LocalPlayer player) {
        return Held.of(player, token -> ClientSword.facts(token) != null);
    }
}
