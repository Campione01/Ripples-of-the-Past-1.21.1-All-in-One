package rotp.core.client.entityrender.stand;

import java.util.Locale;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.UnaryOperator;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.serialization.JsonOps;

import rotp.core.api.stand.StandWeaponProfiles;
import rotp.core.client.entityrender.stand.StandWeaponHold.Place;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.UtilFunctions;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

/**
 * Moves the item in the hand of the player's own Stand while they look at it, until the resources load again, and prints
 * the files that keep it there ({@link StandWeaponHolds}).
 *
 * <pre>
 * /rotp_stand_hold                           shows what counts; a click copies the whole file, the log has it too
 * /rotp_stand_hold stand position X Y Z      how this Stand holds its weapons, whichever they are:
 *                                            sixteenths of a block to its left, up and to its back
 * /rotp_stand_hold stand rotation X Y Z      degrees
 * /rotp_stand_hold stand scale X Y Z
 * /rotp_stand_hold stand bone NAME
 * /rotp_stand_hold stand reset               drops the entry
 * </pre>
 *
 * <p>With {@code skin} for the skin the Stand wears, with {@code item} for the item's grip in every Stand's hand (which has
 * no bone). An item in the left hand gets values of its own. Registered only on a client started with
 * -Drotp.standWeaponHold=true; players never see it.</p>
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class StandWeaponHoldCommand {
	static final String NAME = "rotp_stand_hold";
	private static final boolean ENABLED = Boolean.getBoolean("rotp.standWeaponHold");
	private static final Gson FILE_FORMAT = new GsonBuilder().setPrettyPrinting().create();

	private StandWeaponHoldCommand() {}

	private enum Entry { STAND, SKIN, ITEM }

	/** An item in the hand of the player's own Stand. */
	private record InHand(ResourceLocation item, HumanoidArm arm, ResourceLocation standType, @Nullable ResourceLocation skin) {}

	@SubscribeEvent
	public static void register(RegisterClientCommandsEvent event) {
		if (ENABLED) {
			event.getDispatcher().register(command());
		}
	}

	static LiteralArgumentBuilder<CommandSourceStack> command() {
		LiteralArgumentBuilder<CommandSourceStack> command = Commands.literal(NAME).executes(context -> show(context.getSource()));
		for (Entry entry : Entry.values()) {
			LiteralArgumentBuilder<CommandSourceStack> values = Commands.literal(entry.name().toLowerCase(Locale.ROOT))
					.then(numbers("position", entry, Place::withPosition))
					.then(numbers("rotation", entry, Place::withRotation))
					.then(numbers("scale", entry, Place::withScale))
					.then(Commands.literal("reset").executes(context -> edit(context.getSource(), entry, null)));
			if (entry != Entry.ITEM) {
				values.then(Commands.literal("bone").then(Commands.argument("name", StringArgumentType.word()).executes(context -> {
					Optional<String> bone = Optional.of(StringArgumentType.getString(context, "name"));
					return edit(context.getSource(), entry, place -> place.withBone(bone));
				})));
			}
			command.then(values);
		}
		return command;
	}

	private static LiteralArgumentBuilder<CommandSourceStack> numbers(String name, Entry entry, BiFunction<Place, Vector3f, Place> set) {
		return Commands.literal(name).then(Commands.argument("x", FloatArgumentType.floatArg())
				.then(Commands.argument("y", FloatArgumentType.floatArg())
						.then(Commands.argument("z", FloatArgumentType.floatArg()).executes(context -> {
							Vector3f numbers = new Vector3f(FloatArgumentType.getFloat(context, "x"),
									FloatArgumentType.getFloat(context, "y"), FloatArgumentType.getFloat(context, "z"));
							return edit(context.getSource(), entry, place -> set.apply(place, numbers));
						}))));
	}

	/** @param change null to drop the entry */
	private static int edit(CommandSourceStack source, Entry entry, @Nullable UnaryOperator<Place> change) {
		InHand held = held();
		if (held != null) {
			StandWeaponHolds holds = StandWeaponHolds.getInstance();
			ResourceLocation standType = held.standType();
			ResourceLocation skin = held.skin();
			switch (entry) {
				case ITEM -> holds.editGrip(held.item(), edited(holds.grip(held.item()), held, change));
				case STAND -> holds.editStands(stands -> stands.withStand(standType, edited(stands.hold(standType, null), held, change)));
				case SKIN -> {
					if (skin != null) {
						holds.editStands(stands -> stands.withSkin(skin, edited(stands.hold(standType, skin), held, change)));
					}
				}
			}
		}
		return show(source);
	}

	@Nullable
	private static StandWeaponHold edited(@Nullable StandWeaponHold hold, InHand held, @Nullable UnaryOperator<Place> change) {
		return change != null ? StandWeaponHold.edited(hold, held.arm(), change) : null;
	}

	private static int show(CommandSourceStack source) {
		InHand held = held();
		if (held == null) {
			source.sendFailure(Component.translatable("commands.jojo_ripples.stand_hold.none"));
			return 0;
		}
		StandWeaponHolds holds = StandWeaponHolds.getInstance();
		StandWeaponHold hold = holds.stands().hold(held.standType(), held.skin());
		show(source, StandWeaponHolds.STANDS_FILE + ": " + held.standType() + (held.skin() != null ? ", " + held.skin() : ""),
				hold != null ? StandWeaponHold.CODEC.encodeStart(JsonOps.INSTANCE, hold).getOrThrow() : new JsonObject(),
				holds.stands().toJson());
		StandWeaponHold grip = holds.grip(held.item());
		JsonElement gripFile = grip != null ? StandWeaponHold.GRIP_CODEC.encodeStart(JsonOps.INSTANCE, grip).getOrThrow() : new JsonObject();
		show(source, StandWeaponHolds.gripPath(held.item()), gripFile, gripFile);
		return 1;
	}

	private static void show(CommandSourceStack source, String name, JsonElement entry, JsonElement file) {
		String text = FILE_FORMAT.toJson(file);
		JojoMod.getLogger().info("{}\n{}", name, text);
		source.sendSuccess(() -> Component.literal(name + " " + entry).withStyle(style -> style
				.withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, text))
				.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("chat.copy.click")))), false);
	}

	@Nullable
	private static InHand held() {
		LocalPlayer player = Minecraft.getInstance().player;
		StandEntity stand = player != null ? StandPower.getOptional(player).map(StandPower::getSummonedStandEntity).orElse(null) : null;
		if (stand == null || stand.getStandType() == null) {
			return null;
		}
		StandWeaponProfiles.Held weapon = StandWeaponProfiles.held(stand);
		InteractionHand hand = weapon != null ? weapon.hand()
				: stand.getMainHandItem().isEmpty() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
		if (stand.getItemInHand(hand).isEmpty()) {
			return null;
		}
		StandSkin skin = StandSkinsLoader.getInstance().getSkin(stand);
		return new InHand(BuiltInRegistries.ITEM.getKey(stand.getItemInHand(hand).getItem()), UtilFunctions.getHandSide(stand, hand),
				stand.getStandType(), skin != null ? skin.skinId : null);
	}
}
