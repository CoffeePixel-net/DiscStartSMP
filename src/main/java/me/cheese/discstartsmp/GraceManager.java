package me.cheese.discstartsmp;

import org.bukkit.Bukkit;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

public class GraceManager {

    private final DiscStartSMP plugin;
    private final SMPLogger logger;
    private final NotificationManager notifier;
    @SuppressWarnings("FieldCanBeLocal")
    private final BorderScheduler borderScheduler;

    private BossBar graceBar;
    private BukkitTask countdownTask;

    public GraceManager(DiscStartSMP plugin,
                        SMPLogger logger,
                        NotificationManager notifier,
                        BorderScheduler borderScheduler) {
        this.plugin = plugin;
        this.logger = logger;
        this.notifier = notifier;
        this.borderScheduler = borderScheduler;
    }

    /**
     * Starts the full 1-hour grace countdown.
     */
    public void startCountdown() {
        startCountdown(3600);
    }

    /**
     * Starts or resumes a grace countdown with the given number of seconds remaining.
     * Used both for initial start (3600s) and resume after restart.
     */
    public void startCountdown(int totalSeconds) {
        if (totalSeconds <= 0) {
            logger.log("Grace countdown requested with <=0 seconds; skipping.");
            return;
        }

        // Avoid double countdowns
        if (countdownTask != null) {
            logger.log("Grace countdown already active; ignoring new start.");
            return;
        }

        logger.log("Grace countdown started (" + totalSeconds + " seconds).");

        graceBar = Bukkit.createBossBar(
                "Grace Period: 01h 00m 00s",
                BarColor.YELLOW,
                BarStyle.SEGMENTED_6
        );
        Bukkit.getOnlinePlayers().forEach(graceBar::addPlayer);

        countdownTask = new BukkitRunnable() {

            int time = totalSeconds;

            @Override
            public void run() {

                if (time <= 0) {
                    notifier.broadcastRaw("§a§lGO! §7SMP has officially started!");
                    logger.log("Grace period finished. SMP officially started.");

                    if (graceBar != null) {
                        graceBar.removeAll();
                        graceBar = null;
                    }

                    countdownTask = null;
                    plugin.handleSmpOfficialStart();
                    cancel();
                    return;
                }

                updateBossBar(time, totalSeconds);
                sendMilestoneWarnings(time);

                time--;
            }

        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void updateBossBar(int time, int totalSeconds) {
        if (graceBar == null) return;

        int hours = time / 3600;
        int minutes = (time % 3600) / 60;
        int seconds = time % 60;

        double progress = Math.max(0.0, Math.min(1.0, time / (double) totalSeconds));
        graceBar.setProgress(progress);
        graceBar.setTitle(String.format(
                "Grace Period: %02dh %02dm %02ds",
                hours, minutes, seconds
        ));
    }

    /**
     * Milestone broadcasts so chat isn't spammed.
     */
    private void sendMilestoneWarnings(int time) {

        // These are seconds BEFORE the end.
        if (time == 3600
                || time == 1800   // 30m
                || time == 900    // 15m
                || time == 600    // 10m
                || time == 300    // 5m
                || time == 60     // 1m
                || time == 30
                || time == 10
                || time <= 5) {

            notifier.broadcastRaw("§eGrace ends in §c" + time + "§e seconds...");
        }
    }

    /**
     * When a player joins while the grace BossBar is active,
     * add them so they can see the timer.
     */
    public void handleJoin(Player player) {
        if (graceBar != null) {
            graceBar.addPlayer(player);
        }
    }

    /**
     * Cancel countdown & remove BossBar (used on reset / plugin disable).
     */
    public void reset() {
        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }
        if (graceBar != null) {
            graceBar.removeAll();
            graceBar = null;
        }
    }
}
