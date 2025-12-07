package me.cheese.discstartsmp;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.*;

public record AdminActionListener(
        DiscStartSMP plugin,
        SMPLogger logger,
        NotificationManager notifier
) implements Listener {

    // ========================================================================
    // ADMIN COMMAND MONITORING
    // ========================================================================
    @EventHandler
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        String msg = event.getMessage().toLowerCase();

        if (!(msg.startsWith("/tp ")
                || msg.startsWith("/gamemode ")
                || msg.startsWith("/gm "))) {
            return;
        }

        String desc = """
                **Admin:** %s
                **Command:** `%s`
                """.formatted(
                player.getName(),
                event.getMessage()
        );

        notifier.sendDiscordEmbed(
                "Admin Command",
                desc,
                notifier.getColor("discord.colors.admin", 0x3498DB),
                "admin-actions"
        );

        logger.log("Admin command by " + player.getName() + ": " + event.getMessage());
    }

    // ========================================================================
    // TELEPORT ACTION MONITORING
    // ========================================================================
    @EventHandler
    public void onTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        PlayerTeleportEvent.TeleportCause cause = event.getCause();

        if (cause != PlayerTeleportEvent.TeleportCause.COMMAND
                && cause != PlayerTeleportEvent.TeleportCause.PLUGIN) {
            return;
        }

        String desc = formatTeleport(event, player);

        notifier.sendDiscordEmbed(
                "Admin Teleport",
                desc,
                notifier.getColor("discord.colors.admin", 0x9B59B6),
                "admin-actions"
        );

        logger.log("Admin teleport by " + player.getName() + " cause=" + cause);
    }

    private static String formatTeleport(PlayerTeleportEvent event, Player player) {
        Location from = event.getFrom();
        Location to = event.getTo();

        return """
                **Admin:** %s
                **Teleport Cause:** %s
                **From:** %s (%d, %d, %d)
                **To:** %s (%d, %d, %d)
                """.formatted(
                player.getName(),
                event.getCause().name(),
                from.getWorld().getName(),
                from.getBlockX(),
                from.getBlockY(),
                from.getBlockZ(),
                to.getWorld().getName(),
                to.getBlockX(),
                to.getBlockY(),
                to.getBlockZ()
        );
    }

    // ========================================================================
    // GAMEMODE CHANGES
    // ========================================================================
    @EventHandler
    public void onGamemodeChange(PlayerGameModeChangeEvent event) {
        Player player = event.getPlayer();
        GameMode oldMode = player.getGameMode();
        GameMode newMode = event.getNewGameMode();

        String desc = """
                **Admin:** %s
                **Gamemode:** %s → %s
                """.formatted(
                player.getName(),
                oldMode.name(),
                newMode.name()
        );

        notifier.sendDiscordEmbed(
                "Gamemode Change",
                desc,
                notifier.getColor("discord.colors.admin", 0xE67E22),
                "admin-actions"
        );

        logger.log("Gamemode change for " + player.getName() + ": " + oldMode + " -> " + newMode);
    }
}
