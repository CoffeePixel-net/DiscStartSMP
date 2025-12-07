package me.cheese.discstartsmp;

import org.bukkit.NamespacedKey;
import org.bukkit.advancement.Advancement;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;

public record AdvancementListener(
        DiscStartSMP plugin,
        SMPLogger logger,
        NotificationManager notifier
) implements Listener {

    @EventHandler
    public void onAdvancement(PlayerAdvancementDoneEvent event) {
        Player player = event.getPlayer();
        Advancement adv = event.getAdvancement();
        NamespacedKey key = adv.getKey();

        String path = key.getKey(); // e.g., "story/mine_diamond"

        // Ignore recipe advancements
        if (path.startsWith("recipes/")) return;

        String category = categorize(path);

        String desc = """
                **Player:** %s
                **Advancement:** %s
                **Category:** %s
                """.formatted(
                player.getName(),
                path,
                category
        );

        notifier.sendDiscordEmbed(
                "Advancement Completed",
                desc,
                notifier.getColor("discord.colors.advancements", 0x2ECC71),
                "player-advancements"
        );

        logger.log("Advancement: " + player.getName() + " -> " + path + " (" + category + ")");
    }

    // Clean, fast category lookup
    private static String categorize(String path) {
        if (path.startsWith("nether/")) return "Nether";
        if (path.startsWith("end/")) return "End";
        if (path.startsWith("husbandry/")) return "Husbandry";
        if (path.startsWith("adventure/")) return "Adventure";
        if (path.startsWith("story/")) return "Story";
        return "Other";
    }
}
