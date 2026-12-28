package rotp.core.api.client.render;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import rotp.core.powersystem.ability.controls.InputMethod;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * OQ-C22: a held item can claim a mouse button from the Stand's moves (Sex Pistols' revolver takes the left button), and
 * the HUD then shows the item in that button's slot. A claim that throws counts as none; one owner registers once. What the
 * slot looks like is an in-game check; rotp-sex-pistols registers the revolver's claim.
 */
public final class HeldItemButtonClaimsSmokeTest {
	private HeldItemButtonClaimsSmokeTest() {}

	public static void main(String[] args) {
		run();
	}

	public static void run() {
		require(!HeldItemButtonClaims.claims(null, null, HeldItemButtonClaims.Button.LEFT), "nothing claims a button by default");
		HeldItemButtonClaims.register(ResourceLocation.fromNamespaceAndPath("rotp_test", "throws"), (player, held, button) -> {
			throw new IllegalStateException("a broken claim");
		});
		HeldItemButtonClaims.register(ResourceLocation.fromNamespaceAndPath("rotp_test", "gun"),
				(player, held, button) -> button == HeldItemButtonClaims.Button.LEFT);
		require(HeldItemButtonClaims.claims(null, null, HeldItemButtonClaims.Button.LEFT),
				"a held item that claims the left button takes it, past a claim that throws");
		require(!HeldItemButtonClaims.claims(null, null, HeldItemButtonClaims.Button.RIGHT), "it leaves the right button");
		boolean refused = false;
		try {
			HeldItemButtonClaims.register(ResourceLocation.fromNamespaceAndPath("rotp_test", "gun"), (player, held, button) -> true);
		}
		catch (IllegalStateException expected) {
			refused = true;
		}
		require(refused, "an owner registers its claim once");
		verifyPictures();

		String hud = compact(source("client/ui/hud_power/PowerHudControlsElement.java"));
		require(hud.contains("ItemStackclaimingItem=HeldItemButtonClaims.claimingItem(mc.player,claimedButton(ability.key));"
				+ "if(!claimingItem.isEmpty()){"), "the HUD asks the claims for each mouse-button slot");
		require(hud.contains("GuiItemIcon.render(guiGraphics,null,claimingItem,x+3,y+3,alpha);"),
				"a claimed slot shows the held item");
		require(hud.contains("if(!renderClaimPicture(guiGraphics,mc,ability,claimingItem,x+3,y+3,alpha)){GuiItemIcon.render(")
				&& hud.contains("if(!renderClaimPicture(guiGraphics,mc,ability,claimingItem,x+SkillSprite.ICON_OFFSET,iconY(y,ability),alpha)){GuiItemIcon.render("),
				"or the claim's own picture, in both looks");
	}

	/** A claim may give a picture for the tap and one for the hold; one that gives none, or fails at it, leaves the held item. */
	private static void verifyPictures() {
		HeldItemButtonClaims.Button left = HeldItemButtonClaims.Button.LEFT;
		HeldItemButtonClaims.Button right = HeldItemButtonClaims.Button.RIGHT;
		require(HeldItemButtonClaims.claimingPicture(null, null, left, InputMethod.CLICK) == null, "a claim that says nothing of a picture shows the item");
		HeldItemButtonClaims.register(ResourceLocation.fromNamespaceAndPath("rotp_test", "sword"), new HeldItemButtonClaims.Claim() {
			@Override
			public boolean claims(Player player, ItemStack held, HeldItemButtonClaims.Button button) {
				return button == right;
			}

			@Override
			public ResourceLocation picture(Player player, ItemStack held, HeldItemButtonClaims.Button button, InputMethod inputMethod) {
				if (player == null && inputMethod == null) {
					throw new IllegalStateException("a broken picture");
				}
				return ResourceLocation.fromNamespaceAndPath("rotp_test", inputMethod == InputMethod.HOLD ? "flurry" : "slash");
			}
		});
		require(HeldItemButtonClaims.claimingPicture(null, null, right, InputMethod.CLICK).getPath().equals("slash")
				&& HeldItemButtonClaims.claimingPicture(null, null, right, InputMethod.HOLD).getPath().equals("flurry"), "one picture for the tap, one for the hold");
		require(HeldItemButtonClaims.claimingPicture(null, null, right, null) == null, "a picture that fails leaves the item");
		require(HeldItemButtonClaims.claimingPicture(null, null, left, InputMethod.HOLD) == null, "the other button's claim is another one's");
	}

	private static String compact(String text) {
		return text.replaceAll("\\s+", "");
	}

	private static String source(String file) {
		Path path = Path.of(System.getProperty("user.dir")).resolve("src/main/java/rotp/core").resolve(file);
		try {
			return Files.readString(path);
		}
		catch (IOException e) {
			throw new IllegalStateException("HeldItemButtonClaimsSmokeTest: cannot read " + path, e);
		}
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException("HeldItemButtonClaimsSmokeTest: " + message);
		}
	}
}
