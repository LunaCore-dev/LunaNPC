package net.lunacore.luna_npc.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.lunacore.luna_npc.LunaNpc;
import net.lunacore.luna_npc.api.NpcBodyguardMode;
import net.lunacore.luna_npc.api.NpcJobType;
import net.lunacore.luna_npc.entity.NpcEntity;

public final class LunaNpcCommand {

    private LunaNpcCommand() {
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("lunanpc")
                    .then(Commands.literal("info").executes(LunaNpcCommand::showInfo))
                    .then(bodyguardCommand());
            dispatcher.register(root);
        });
    }

    // /lunanpc bodyguard assign <npcs> <player> [seconds] | dismiss <npcs> | order <npcs> follow|stay|home —
    // the command side of bodyguard hires. Seconds 0 = until it gives up; left out = the job's hire time.
    private static LiteralArgumentBuilder<CommandSourceStack> bodyguardCommand() {
        LiteralArgumentBuilder<CommandSourceStack> order = Commands.literal("order");
        var orderTargets = Commands.argument("npcs", EntityArgument.entities());
        for (NpcBodyguardMode mode : NpcBodyguardMode.values()) {
            orderTargets.then(Commands.literal(mode.getSerializedName()).executes(context ->
                    forEachGuard(context, guard -> guard.bodyguardController().order(mode))));
        }
        return Commands.literal("bodyguard")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("assign").then(Commands.argument("npcs", EntityArgument.entities())
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> assignGuards(context, -1))
                                .then(Commands.argument("seconds", IntegerArgumentType.integer(0,
                                                net.lunacore.luna_npc.npc.NpcValidation.MAX_BODYGUARD_HIRE_SECONDS))
                                        .executes(context -> assignGuards(context,
                                                IntegerArgumentType.getInteger(context, "seconds")))))))
                .then(Commands.literal("dismiss").then(Commands.argument("npcs", EntityArgument.entities())
                        .executes(context -> forEachGuard(context, guard -> guard.bodyguardController()
                                .release(net.lunacore.luna_npc.api.NpcBodyguardRelease.DISMISSED)))))
                .then(order.then(orderTargets));
    }

    private static int assignGuards(CommandContext<CommandSourceStack> context, int seconds)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer owner = EntityArgument.getPlayer(context, "player");
        return forEachGuard(context, guard -> guard.bodyguardController()
                .hire(owner.getUUID(), owner.getGameProfile().name(), seconds));
    }

    // Applies the change to every selected NPC whose job is BODYGUARD; reports how many it reached.
    private static int forEachGuard(CommandContext<CommandSourceStack> context, java.util.function.Consumer<NpcEntity> change)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        int count = 0;
        for (Entity selected : EntityArgument.getEntities(context, "npcs")) {
            if (selected instanceof NpcEntity guard && guard.jobSettings().jobType() == NpcJobType.BODYGUARD) {
                change.accept(guard);
                count++;
            }
        }
        if (count == 0) {
            context.getSource().sendFailure(Component.literal("No bodyguard NPC selected"));
            return 0;
        }
        int reached = count;
        context.getSource().sendSuccess(() -> Component.literal("Updated " + reached + " bodyguard(s)"), true);
        return reached;
    }

    private static int showInfo(CommandContext<CommandSourceStack> context) {
        String modVersion = installedVersionOf(LunaNpc.MOD_ID);
        String minecraftVersion = installedVersionOf("minecraft");
        String fabricLoaderVersion = installedVersionOf("fabricloader");
        boolean everythingResolved = modVersion != null && minecraftVersion != null && fabricLoaderVersion != null;

        MutableComponent info = Component.empty()
                .append(fieldLine("Current Version", modVersion)).append(Component.literal("\n"))
                .append(fieldLine("MC Version", minecraftVersion)).append(Component.literal("\n"))
                .append(fieldLine("Fabric Version", fabricLoaderVersion)).append(Component.literal("\n"))
                .append(statusLine(everythingResolved));

        context.getSource().sendSuccess(() -> info, false);
        return Command.SINGLE_SUCCESS;
    }

    private static MutableComponent fieldLine(String label, String value) {
        return Component.literal(label + ": ").withStyle(ChatFormatting.WHITE)
                .append(Component.literal(value == null ? "Unknown" : value).withStyle(ChatFormatting.GOLD));
    }

    private static MutableComponent statusLine(boolean everythingResolved) {
        return Component.literal("Status: ").withStyle(ChatFormatting.WHITE)
                .append(Component.literal(everythingResolved ? "OK" : "Failed")
                        .withStyle(everythingResolved ? ChatFormatting.GREEN : ChatFormatting.RED));
    }

    private static String installedVersionOf(String modId) {
        return FabricLoader.getInstance().getModContainer(modId)
                .map(mod -> mod.getMetadata().getVersion().getFriendlyString())
                .orElse(null);
    }
}
