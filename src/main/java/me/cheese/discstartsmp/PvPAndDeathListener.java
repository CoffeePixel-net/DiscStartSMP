package me.cheese.discstartsmp;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

public record PvPAndDeathListener(DiscStartSMP plugin,
                                  SMPLogger logger,
                                  NotificationManager notifier) implements Listener {

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {

        Player victim = event.getEntity();
        Player killer = victim.getKiller();

        var loc = victim.getLocation();
        String world = loc.getWorld().getName();

        String cause = event.getDeathMessage() != null
                ? ChatColor.stripColor(event.getDeathMessage())
                : "Unknown";

        // Build inventory snapshot if enabled
        String inventorySummary = "";
        if (plugin.getConfig().getBoolean("discord.death-inventory-snapshot", false)) {
            inventorySummary = buildInventorySummary(victim.getInventory().getContents());
        }

        // --- Embed Description ---
        StringBuilder desc = new StringBuilder("""
                **Player:** %s
                **World:** %s
                **Location:** %d, %d, %d
                **Cause:** %s
                """.formatted(
                victim.getName(),
                world,
                loc.getBlockX(),
                loc.getBlockY(),
                loc.getBlockZ(),
                cause
        ));

        if (!inventorySummary.isEmpty()) {
            desc.append("\n**Inventory (Summary):**\n").append(inventorySummary);
        }

        notifier.sendDiscordEmbed(
                "Player Death",
                desc.toString(),
                0xFF0000,
                "death-events"
        );

        logger.log("Player death: %s at %s (%d,%d,%d) cause=%s"
                .formatted(
                        victim.getName(),
                        world,
                        loc.getBlockX(),
                        loc.getBlockY(),
                        loc.getBlockZ(),
                        cause
                )
        );

        // --- PvP Kill Embed ---
        if (killer != null) {
            String pvpDesc = """
                    **Killer:** %s
                    **Victim:** %s
                    **World:** %s
                    **Location:** %d, %d, %d
                    """.formatted(
                    killer.getName(),
                    victim.getName(),
                    world,
                    loc.getBlockX(),
                    loc.getBlockY(),
                    loc.getBlockZ()
            );

            notifier.sendDiscordEmbed(
                    "PvP Kill",
                    pvpDesc,
                    0xFF8800,
                    "pvp-events"
            );
        }
    }

    /**
     * Builds a short inventory summary for Discord embeds.
     */
    private String buildInventorySummary(ItemStack[] contents) {

        Map<String, Integer> counts = new LinkedHashMap<>();

        for (ItemStack item : contents) {
            if (item == null || item.getType() == Material.AIR) continue;
            counts.merge(item.getType().name(), item.getAmount(), Integer::sum);
        }

        if (counts.isEmpty()) return "";

        return counts.entrySet()
                .stream()
                .limit(15) // Limit to prevent embed spam
                .map(e -> "- " + e.getKey() + " x" + e.getValue())
                .collect(Collectors.joining("\n"));
    }
}
