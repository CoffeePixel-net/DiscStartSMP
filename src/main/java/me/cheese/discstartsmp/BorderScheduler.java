package me.cheese.discstartsmp;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.scheduler.BukkitTask;

public class BorderScheduler {

    private final DiscStartSMP plugin;
    private final SMPLogger logger;
    private final NotificationManager notifier;

    // Scheduled tasks (cancel-safe)
    private BukkitTask warn2w_24h, warn2w_1h, warn2w_10m, expand2w;
    private BukkitTask warn3w_24h, warn3w_1h, warn3w_10m, expand3w;
    private BukkitTask warn4w_24h, warn4w_1h, warn4w_10m, expand4w;

    // Constants
    private static final long DAY_MS = 24L * 60 * 60 * 1000;
    private static final long HOUR_MS = 60L * 60 * 1000;
    private static final long TEN_MIN_MS = 10L * 60 * 1000;

    public BorderScheduler(DiscStartSMP plugin, SMPLogger logger, NotificationManager notifier) {
        this.plugin = plugin;
        this.logger = logger;
        this.notifier = notifier;
    }

    // =====================================================================
    //  RELOAD-SAFE SCHEDULING
    // =====================================================================
    public void schedulePersistent(long week2Millis, long week3Millis, long week4Millis) {
        cancelAll();

        long now = System.currentTimeMillis();
        World world = Bukkit.getWorld("world");
        if (world == null) return;

        WorldBorder border = world.getWorldBorder();
        int color = notifier.getColor("discord.colors.border", 0x4CA3B0);

        scheduleWeek(now, border, week2Millis, "10,000", 20000, color);
        scheduleWeek(now, border, week3Millis, "15,000", 30000, color);
        scheduleWeek(now, border, week4Millis, "20,000", 40000, color);
    }

    private void scheduleWeek(long now, WorldBorder border,
                              long targetMillis,
                              String sizeText,
                              int newSize,
                              int color) {

        if (targetMillis <= 0) return;

        long t24 = targetMillis - DAY_MS;
        long t1h = targetMillis - HOUR_MS;
        long t10m = targetMillis - TEN_MIN_MS;

        if (t24 > now) warn2w_24h = scheduleLater(t24 - now, () -> broadcastBorderWarning(sizeText, "24 hours", color));
        if (t1h > now) warn2w_1h = scheduleLater(t1h - now, () -> broadcastBorderWarning(sizeText, "1 hour", color));
        if (t10m > now) warn2w_10m = scheduleLater(t10m - now, () -> broadcastBorderWarning(sizeText, "10 minutes", color));

        if (targetMillis > now) {
            expand2w = scheduleLater(targetMillis - now, () ->
                    performBorderExpansion(border, newSize, sizeText, color));
        } else if (border.getSize() < newSize) {
            border.setSize(newSize);
        }
    }

    // =====================================================================
    // SMALL HELPERS
    // =====================================================================
    private BukkitTask scheduleLater(long msDelay, Runnable r) {
        return Bukkit.getScheduler().runTaskLater(plugin, r, msDelay / 50);
    }

    private void broadcastBorderWarning(String size, String when, int color) {
        Bukkit.broadcastMessage("§e[Border Notice] §fThe world border will expand to §a" + size +
                "§f blocks in §c" + when + "§f!");

        notifier.sendDiscordEmbed(
                "Border Expansion in " + when,
                "The world border will expand to **" + size + "** blocks in " + when + ".",
                color,
                "border-events"
        );

        logger.log("[Border Notice] " + when + " until " + size);
    }

    private void performBorderExpansion(WorldBorder border, int newSize, String sizeText, int color) {
        border.setSize(newSize, 60);

        Bukkit.broadcastMessage("§aWorld border expanded to §f" + sizeText + "§a blocks!");
        logger.log("Border expanded to " + sizeText);

        notifier.sendDiscordEmbed(
                "Border Expanded",
                "The world border has expanded to **" + sizeText + "** blocks.",
                color,
                "border-events"
        );
    }

    // =====================================================================
    // BOOT / RESTART PERSISTENT RE-SCHEDULING
    // =====================================================================
    public void scheduleFromTimestamps(long week2, long week3, long week4) {
        cancelAll();

        long now = System.currentTimeMillis();
        int color = notifier.getColor("discord.colors.border", 0x4CA3B0);

        tryScheduleSimple(week2, now, 10000, color);
        tryScheduleSimple(week3, now, 15000, color);
        tryScheduleSimple(week4, now, 20000, color);
    }

    private void tryScheduleSimple(long ts, long now, int borderSize, int color) {
        if (ts <= now) return;

        long ticksDelay = (ts - now) / 50;

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            World world = Bukkit.getWorld("world");
            if (world == null) return;

            WorldBorder border = world.getWorldBorder();
            border.setSize(borderSize);

            notifier.broadcastRaw("§bWORLD BORDER → §f" + borderSize);
            logger.log("Border expanded to " + borderSize);

            notifier.sendDiscordEmbed(
                    "Border Expanded",
                    "The world border has expanded to **" + borderSize + "**.",
                    color,
                    "border-events"
            );
        }, ticksDelay);
    }

    // =====================================================================
    // CANCEL ALL
    // =====================================================================
    public void cancelAll() {
        BukkitTask[] tasks = {
                warn2w_24h, warn2w_1h, warn2w_10m, expand2w,
                warn3w_24h, warn3w_1h, warn3w_10m, expand3w,
                warn4w_24h, warn4w_1h, warn4w_10m, expand4w
        };

        for (BukkitTask t : tasks) {
            if (t != null) t.cancel();
        }
    }
}
