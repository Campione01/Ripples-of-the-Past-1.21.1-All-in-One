package rotp.addons.rokakaka;

import java.util.Comparator;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.powersystem.standpower.StandPower;

final class Shrine {
    private static final long COOLDOWN = 7L * 24_000;
    private static final int CONSENT_TICKS = 40;
    // A held use button repeats every four ticks, and lag can bunch repeats. Only a fresh press confirms.
    private static final int HELD_REPEAT_TICKS = 6;
    private static final String FIRSTBORN = "rotp_rokakaka:firstborn_checked";
    private static ModConfigSpec.DoubleValue naturalFirstbornChance;

    // Consent belongs to a particular player session and never survives a rewind or a relog.
    private static final Map<ServerPlayer, Prompt> PROMPTS = new WeakHashMap<>();
    private static final Map<ServerPlayer, Long> PRESSES = new WeakHashMap<>();

    private record Prompt(long stone, UUID patient, int entityId, int stage, long deadline) {}

    private Shrine() {}

    static void configure(ModConfigSpec.Builder builder) {
        builder.push("shrine");
        naturalFirstbornChance = builder.comment("Chance to begin at rock disease stage 1 on first login.")
                .defineInRange("naturalFirstbornChance", 0.0, 0.0, 1.0);
        builder.pop();
    }

    static void register(IEventBus bus) {
        NeoForge.EVENT_BUS.addListener(Shrine::registerCommand);
        NeoForge.EVENT_BUS.addListener(Shrine::login);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.Clone event) -> leave(event.getOriginal()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> leave(event.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> leave(event.getEntity()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            PROMPTS.clear();
            PRESSES.clear();
        });
        NeoForge.EVENT_BUS.addListener((RewindAppliedEvent event) -> {
            if (event.getLevel().dimension() == Level.OVERWORLD) {
                PROMPTS.values().removeIf(prompt -> event.getRegion().intersects(new AABB(BlockPos.of(prompt.stone()))));
            }
        });
    }

    private static void leave(Player player) {
        if (player instanceof ServerPlayer serverPlayer) {
            PROMPTS.remove(serverPlayer);
            PRESSES.remove(serverPlayer);
            PROMPTS.values().removeIf(prompt -> prompt.patient().equals(player.getUUID()));
        }
    }

    private static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            firstLogin(player, naturalFirstbornChance.get());
        }
    }

    static void firstLogin(ServerPlayer player, double chance) {
        CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (persisted.getBoolean(FIRSTBORN)) {
            return;
        }
        // The single roll survives death. The disease itself follows the normal attachment lifecycle.
        persisted.putBoolean(FIRSTBORN, true);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        if (chance > 0 && !StoneImmunity.applies(player) && RokakakaState.get(player).rockDiseaseStage == 0
                && player.getRandom().nextDouble() < chance) {
            RokakakaState.get(player).disease(1);
            RokakakaState.sync(player);
            tell(player, "afflicted");
        }
    }

    private static void registerCommand(RegisterCommandsEvent event) {
        var stage = Commands.argument("stage", IntegerArgumentType.integer(0, 4)).executes(Shrine::setDisease);
        var target = Commands.argument("target", EntityArgument.entity()).then(stage);
        event.getDispatcher().register(Commands.literal("rokakaka").requires(source -> source.hasPermission(2))
                .then(Commands.literal("disease").then(Commands.literal("set").then(target))));
    }

    private static int setDisease(CommandContext<CommandSourceStack> command) throws CommandSyntaxException {
        Entity target = EntityArgument.getEntity(command, "target");
        if (!(target instanceof LivingEntity living) || !living.isAlive()) {
            command.getSource().sendFailure(Component.translatable("commands.rotp_rokakaka.disease.invalid"));
            return 0;
        }
        int stage = IntegerArgumentType.getInteger(command, "stage");
        if (stage > 0 && StoneImmunity.applies(living)) {
            command.getSource().sendFailure(Component.translatable("message.rotp_rokakaka.exchange.immune"));
            return 0;
        }
        if (living instanceof Player player) leave(player);
        RokakakaState.get(living).disease(stage);
        RokakakaState.sync(living);
        command.getSource().sendSuccess(() -> Component.translatable("commands.rotp_rokakaka.disease.set",
                living.getDisplayName(), stage), true);
        return 1;
    }

    static void use(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        if (level.dimension() != Level.OVERWORLD || !level.hasChunkAt(pos)
                || !level.getBlockState(pos).is(Content.block(PlantBlock.SHRINE))) {
            return;
        }
        AABB basin = new AABB(pos.getX() - 1, pos.getY(), pos.getZ() - 1,
                pos.getX() + 2, pos.getY() + 2, pos.getZ() + 2);
        if (!basin.contains(player.position())) {
            tell(player, "outside");
            return;
        }
        if (StoneImmunity.applies(player)) {
            player.displayClientMessage(Component.translatable("message.rotp_rokakaka.exchange.immune"), true);
            return;
        }
        if (standOut(player)) {
            tell(player, "stand_out");
            return;
        }
        if (!bare(player) || !eligible(player)) {
            player.displayClientMessage(Component.translatable("message.rotp_rokakaka.exchange.ineligible"), true);
            return;
        }
        RokakakaWorldData data = RokakakaWorldData.get(level.getServer());
        long now = level.getGameTime();
        long deadline = data.shrines.getOrDefault(pos.asLong(), 0L);
        if (now < deadline) {
            tell(player, "cooldown", (deadline - now + 19) / 20);
            return;
        }

        Long previous = PRESSES.put(player, now);
        boolean held = previous != null && now - previous <= HELD_REPEAT_TICKS;
        Prompt prompt = PROMPTS.get(player);
        if (prompt != null && prompt.stone() == pos.asLong() && now <= prompt.deadline()) {
            if (held) return;
            PROMPTS.remove(player);
            accept(player, basin, prompt, data, now);
            return;
        }
        PROMPTS.remove(player);

        int stage = RokakakaState.get(player).rockDiseaseStage;
        Prompt offer = new Prompt(pos.asLong(), player.getUUID(), player.getId(), stage, now + CONSENT_TICKS);
        if (stage == 0) {
            PROMPTS.put(player, offer);
            tell(player, "confirm");
            return;
        }

        var others = level.getEntitiesOfClass(ServerPlayer.class, basin,
                other -> other != player && basin.contains(other.position()) && eligible(other));
        if (!others.isEmpty()) {
            for (ServerPlayer other : others) {
                // An invitation never replaces the offer another player is still answering.
                Prompt pending = PROMPTS.get(other);
                if (pending != null && now <= pending.deadline()) continue;
                PROMPTS.put(other, offer);
                tell(other, "invite", player.getDisplayName(), stage);
            }
            tell(player, "waiting");
            return;
        }
        var nearest = level.getEntitiesOfClass(Mob.class, basin,
                mob -> basin.contains(mob.position()) && eligible(mob)).stream()
                .min(Comparator.comparingDouble((Mob mob) -> mob.getBoundingBox().getCenter()
                        .distanceToSqr(pos.getCenter())).thenComparing(Mob::getUUID));
        if (nearest.isPresent()) {
            transfer(player, nearest.get(), offer, data, now);
        } else if (!level.getEntitiesOfClass(LivingEntity.class, basin, entity -> entity != player
                && basin.contains(entity.position()) && StoneImmunity.applies(entity)).isEmpty()) {
            player.displayClientMessage(Component.translatable("message.rotp_rokakaka.exchange.immune"), true);
        } else {
            tell(player, "alone");
        }
    }

    private static boolean eligible(LivingEntity entity) {
        return Exchange.eligible(entity) && !Pairings.open(entity);
    }

    private static boolean bare(ServerPlayer player) {
        return player.getMainHandItem().isEmpty() && !player.isShiftKeyDown() && !standOut(player);
    }

    private static boolean standOut(ServerPlayer player) {
        StandPower power = StandPower.get(player);
        return power != null && power.isSummoned();
    }

    private static void accept(ServerPlayer player, AABB basin, Prompt offer, RokakakaWorldData data, long now) {
        if (offer.stage() == 0) {
            if (RokakakaState.get(player).rockDiseaseStage == 0) {
                spend(data, offer.stone(), now);
                RokakakaState.get(player).disease(1);
                RokakakaState.sync(player);
                tell(player, "afflicted");
            }
            return;
        }
        if (player.serverLevel().getEntity(offer.patient()) instanceof ServerPlayer patient
                && patient != player && patient.getId() == offer.entityId() && basin.contains(patient.position())
                && bare(patient) && eligible(patient) && RokakakaState.get(patient).rockDiseaseStage == offer.stage()) {
            transfer(patient, player, offer, data, now);
        } else {
            tell(player, "cancelled");
        }
    }

    private static void transfer(ServerPlayer patient, LivingEntity recipient, Prompt offer,
                                 RokakakaWorldData data, long now) {
        RokakakaState from = RokakakaState.get(patient);
        RokakakaState to = RokakakaState.get(recipient);
        spend(data, offer.stone(), now);
        if (to.rockDiseaseStage < offer.stage()) {
            to.disease(offer.stage());
            to.rockDiseaseOnlineTicks = from.rockDiseaseOnlineTicks;
        } else if (to.rockDiseaseStage == offer.stage()) {
            to.rockDiseaseOnlineTicks = Math.max(to.rockDiseaseOnlineTicks, from.rockDiseaseOnlineTicks);
        }
        var recovery = Recovery.before(patient);
        from.disease(0);
        RokakakaState.sync(patient);
        RokakakaState.sync(recipient);
        recovery.shrine();
        tell(patient, "transferred", recipient.getDisplayName());
        if (recipient instanceof ServerPlayer volunteer) {
            tell(volunteer, "received", patient.getDisplayName(), to.rockDiseaseStage);
        } else if (offer.stage() >= 3) {
            recipient.hurt(RokakakaAddon.damage(recipient, "rokakaka_exchange", patient), 100.0F);
        }
    }

    private static void spend(RokakakaWorldData data, long stone, long now) {
        data.shrines.put(stone, now + COOLDOWN);
        data.setDirty();
        PROMPTS.values().removeIf(prompt -> prompt.stone() == stone);
    }

    private static void tell(ServerPlayer player, String key, Object... arguments) {
        player.displayClientMessage(Component.translatable("message.rotp_rokakaka.shrine." + key, arguments), true);
    }
}
