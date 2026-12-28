package rotp.addons.tomboftheboom;

import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.StringUtil;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.util.functions.JojoModUtil;

/** Benjamin's iron face. The player keeps their own hitbox, inventory and account identity. */
public final class Disguise {
    private static final ResourceLocation BREAK = TombOfTheBoomAddon.id("break_disguise");
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TombOfTheBoomAddon.MOD_ID);
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<Face>> FACE =
            ATTACHMENTS.register("player_disguise", () -> AttachmentType.builder(() -> Face.NONE)
                    .serialize(Face.CODEC).sync(Face.STREAM_CODEC).build());
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<UUID>> CHOICE =
            ATTACHMENTS.register("disguise_choice", () -> AttachmentType.builder(() -> new UUID(0, 0)).build());

    private static final DeferredHolder<AttachmentType<?>, AttachmentType<String>> NAME =
            ATTACHMENTS.register("disguise_nickname", () -> AttachmentType.builder(() -> "").build());

    private Disguise() {}

    private record Face(Optional<ResolvableProfile> profile, float remaining) {
        static final Face NONE = new Face(Optional.empty(), 0.0F);
        static final Codec<Face> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResolvableProfile.CODEC.optionalFieldOf("profile").forGetter(Face::profile),
                Codec.floatRange(0.0F, Float.MAX_VALUE).fieldOf("remaining").forGetter(Face::remaining))
                .apply(instance, Face::new));
        static final StreamCodec<RegistryFriendlyByteBuf, Face> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(ResolvableProfile.STREAM_CODEC), Face::profile,
                ByteBufCodecs.FLOAT, Face::remaining, Face::new);
    }

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        modBus.addListener(DisguiseSelectionPayload::register);
        modBus.addListener(DisguiseNamePayload::register);
        IEventBus game = NeoForge.EVENT_BUS;
        game.addListener(Disguise::visibility);
        game.addListener(EventPriority.LOW, Disguise::target);
        game.addListener(Disguise::pursuit);
        game.addListener(EventPriority.LOWEST, Disguise::attack);
        game.addListener(EventPriority.LOW, Disguise::damage);
        game.addListener(Disguise::displayName);
        game.addListener(EventPriority.LOWEST, Disguise::death);
        game.addListener(Disguise::tick);
        game.addListener(Disguise::tabName);
        game.addListener(Disguise::login);
        game.addListener(Disguise::respawn);
    }

    public static boolean active(LivingEntity user) {
        return user.hasData(FACE) && user.getData(FACE).remaining() > 0 && user.getData(FACE).profile().isPresent();
    }

    public static float resolveBonus(LivingEntity user) {
        return user instanceof Player && active(user) ? ArmorConfig.resolveBonus.get().floatValue() : 0.0F;
    }

    public static Optional<ResolvableProfile> profile(LivingEntity user) {
        return active(user) ? user.getData(FACE).profile() : Optional.empty();
    }

    // Only worn armor or loose iron qualifies. No material is consumed by the cast.
    static boolean hasIron(LivingEntity user) {
        for (ItemStack piece : user.getArmorSlots()) {
            if (piece.getItem() instanceof ArmorItem armor && armor.getMaterial().equals(ArmorMaterials.IRON)) return true;
        }
        return user instanceof Player player && player.getInventory().contains(
                stack -> stack.is(Tags.Items.INGOTS_IRON) || stack.is(Tags.Items.NUGGETS_IRON));
    }

    private static boolean eligible(ServerPlayer player) {
        return player.isAlive() && TombOfTheBoomAddon.hasStand(player)
                && (PlayerVessels.isBound(player) ? PlayerVessels.keepsPowers(player)
                        : JojoModUtil.getGameModeConsiderPossessing(player) != GameType.SPECTATOR);
    }

    static void selectName(ServerPlayer player, String name) {
        // The face is saved and synced as a game profile; a name it cannot carry would break both.
        if (!eligible(player) || !StringUtil.isValidPlayerName(name)) return;
        if (name.isEmpty() || name.equalsIgnoreCase(player.getGameProfile().getName())) {
            clear(player);
            return;
        }
        player.removeData(CHOICE);
        player.setData(NAME, name);
    }

    // Selection never casts a skill or installs client-supplied profile data.
    static void select(ServerPlayer player, UUID id) {
        if (!eligible(player)) return;
        player.removeData(NAME);
        if (player.getUUID().equals(id)) {
            clear(player);
        } else if (player.serverLevel().getPlayerByUUID(id) instanceof ServerPlayer other
                && other.isAlive() && !other.isSpectator()) {
            player.setData(CHOICE, id);
        } else {
            player.removeData(CHOICE);
        }
    }

    /** The caller handles the skill's stamina and cooldown only after a successful cast. */
    public static boolean cast(LivingEntity user, @Nullable LivingEntity target) {
        if (!(user instanceof ServerPlayer player) || !eligible(player) || !hasIron(player)) return false;
        if (player.hasData(NAME)) {
            String name = player.getData(NAME);
            ServerPlayer online = player.server.getPlayerList().getPlayerByName(name);
            ResolvableProfile face = online == null
                    ? new ResolvableProfile(Optional.of(name), Optional.empty(), new com.mojang.authlib.properties.PropertyMap())
                    : new ResolvableProfile(online.getGameProfile());
            install(player, face);
            if (!face.isResolved()) {
                face.resolve().thenAcceptAsync(resolved -> {
                    if (profile(player).orElse(null) == face) {
                        player.setData(FACE, new Face(Optional.of(resolved), player.getData(FACE).remaining()));
                        refreshName(player);
                    }
                }, player.server);
            }
            return true;
        }
        if (player.hasData(CHOICE)) {
            target = player.serverLevel().getPlayerByUUID(player.getData(CHOICE));
            if (target == null || !target.isAlive() || target.isSpectator()) {
                player.removeData(CHOICE);
                return false;
            }
        }
        if (!(target instanceof ServerPlayer other) || other == player || !other.isAlive()
                || other.isSpectator() || other.level() != player.level()) return false;
        install(player, new ResolvableProfile(other.getGameProfile()));
        return true;
    }

    private static void install(ServerPlayer player, ResolvableProfile profile) {
        player.removeData(CHOICE);
        player.removeData(NAME);
        player.setData(FACE, new Face(Optional.of(profile), ArmorConfig.maskDurability.get().floatValue()));
        refreshName(player);
        faceSand(player, false);
        StandPower.addExp(player, ArmorConfig.disguiseExperience.get().floatValue());
    }

    private static void faceSand(ServerPlayer player, boolean breaking) {
        Vec3 face = player.getEyePosition().add(player.getLookAngle().scale(0.28));
        player.serverLevel().sendParticles(TombOfTheBoomAddon.IRON_SAND.get(), face.x, face.y, face.z,
                breaking ? 24 : 14, 0.13, 0.14, 0.13, breaking ? 0.11 : 0.015);
        player.serverLevel().playSound(null, face.x, face.y, face.z,
                breaking ? SoundEvents.CHAIN_BREAK : SoundEvents.ARMOR_EQUIP_IRON.value(),
                player.getSoundSource(), 0.45F, breaking ? 1.35F : 1.1F);
    }

    private static void refreshName(ServerPlayer player) {
        player.refreshDisplayName();
        player.refreshTabListName();
    }

    private static void displayName(PlayerEvent.NameFormat event) {
        profile(event.getEntity()).flatMap(ResolvableProfile::name)
                .ifPresent(name -> event.setDisplayname(Component.literal(name)));
    }

    public static void clear(LivingEntity user) {
        if (!(user instanceof ServerPlayer player)) return;
        player.removeData(CHOICE);
        player.removeData(NAME);
        if (player.removeData(FACE) != null) {
            refreshName(player);
            faceSand(player, true);
        }
    }

    private static void tabName(PlayerEvent.TabListNameFormat event) {
        profile(event.getEntity()).flatMap(ResolvableProfile::name)
                .ifPresent(name -> event.setDisplayName(Component.literal(name)));
    }

    private static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) restore(player);
    }

    private static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) restore(player);
    }

    private static void restore(ServerPlayer player) {
        if (!active(player)) return;
        if (!TombOfTheBoomAddon.hasStand(player)) clear(player);
        else refreshName(player);
    }

    private static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!active(player)) {
            if ((player.hasData(CHOICE) || player.hasData(NAME)) && !TombOfTheBoomAddon.hasStand(player)) clear(player);
            return;
        }
        if (!player.isAlive() || !TombOfTheBoomAddon.hasStand(player)) {
            clear(player);
            return;
        }
        StandPower.addExp(player, ArmorConfig.disguiseTickExperience.get().floatValue());
    }

    private static void visibility(LivingEvent.LivingVisibilityEvent event) {
        if (event.getLookingEntity() instanceof Mob mob && mob instanceof Enemy
                && event.getEntity() instanceof ServerPlayer player && active(player) && !mob.isAlliedTo(player)) {
            event.modifyVisibility(1.0 - ArmorConfig.detectionReduction.getAsDouble());
        }
    }

    // Some goals acquire a target directly or retain one from before the disguise.
    private static boolean hidden(Mob mob, @Nullable LivingEntity target) {
        if (!(target instanceof ServerPlayer player) || !active(player) || mob.isAlliedTo(player)) return false;
        double range = mob.getAttributeValue(Attributes.FOLLOW_RANGE) * (1.0 - ArmorConfig.detectionReduction.getAsDouble());
        return mob.distanceToSqr(player) > range * range;
    }

    private static void target(LivingChangeTargetEvent event) {
        if (event.getEntity() instanceof Mob mob && mob instanceof Enemy && hidden(mob, event.getNewAboutToBeSetTarget())) {
            event.setCanceled(true);
        }
    }

    private static void pursuit(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Mob mob) || !(mob instanceof Enemy) || mob.level().isClientSide()) return;
        LivingEntity target = mob.getTarget();
        if (!hidden(mob, target)) return;
        if (mob.getBrain().isMemoryValue(MemoryModuleType.ATTACK_TARGET, target)) {
            mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
        }
        mob.setTarget(null);
        mob.getNavigation().stop();
    }

    private static void attack(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer attacker && active(attacker)) clear(attacker);
    }

    private static void death(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && (active(player) || player.hasData(CHOICE) || player.hasData(NAME))) {
            clear(player);
        }
    }

    private static void damage(LivingDamageEvent.Post event) {
        if (event.getEntity().level().isClientSide() || event.getNewDamage() <= 0) return;
        LivingEntity cause = event.getSource().getEntity() instanceof LivingEntity source
                ? StandUtil.getStandUser(source) : null;
        // Stand and ranged hits do not pass through Player.attack. Passive thorns are not a new attack.
        if (cause instanceof ServerPlayer attacker && attacker != event.getEntity()
                && !event.getSource().is(DamageTypes.THORNS) && active(attacker)) clear(attacker);
        if (!(event.getEntity() instanceof ServerPlayer player) || !active(player)) return;
        Face current = player.getData(FACE);
        float remaining = current.remaining() - event.getNewDamage();
        if (remaining > 0) {
            player.setData(FACE, new Face(current.profile(), remaining));
            return;
        }
        clear(player);
        if (cause instanceof ServerPlayer breaker && breaker != player) {
            var advancement = breaker.server.getAdvancements().get(BREAK);
            if (advancement != null) breaker.getAdvancements().award(advancement, "done");
        }
    }
}
