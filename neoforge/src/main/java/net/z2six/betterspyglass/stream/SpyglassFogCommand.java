package net.z2six.betterspyglass.stream;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class SpyglassFogCommand {
    private static boolean fogDisabled;

    private SpyglassFogCommand() {}

    public static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PacketDistributor.sendToPlayer(player, new FogOverridePayload(fogDisabled));
        }
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(
            Commands.literal("betterspyglass")
                .then(
                    Commands.literal("fog")
                        .then(Commands.literal("disable").executes(context -> setFogDisabled(context.getSource(), true)))
                        .then(Commands.literal("enable").executes(context -> setFogDisabled(context.getSource(), false)))
                        .then(Commands.literal("status").executes(context -> showStatus(context.getSource())))
                )
        );
    }

    private static int setFogDisabled(CommandSourceStack source, boolean disabled) {
        fogDisabled = disabled;
        PacketDistributor.sendToAllPlayers(new FogOverridePayload(fogDisabled));
        source.sendSuccess(
            () -> Component.literal("BetterSpyglass fog override is now " + (fogDisabled ? "DISABLED globally" : "using vanilla/client rules")),
            true
        );
        return 1;
    }

    private static int showStatus(CommandSourceStack source) {
        source.sendSuccess(
            () -> Component.literal("BetterSpyglass fog override: " + (fogDisabled ? "DISABLED globally" : "vanilla/client rules")),
            false
        );
        return 1;
    }
}
