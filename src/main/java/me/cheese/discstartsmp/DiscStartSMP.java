package me.cheese.discstartsmp;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;

public class DiscStartSMP extends JavaPlugin implements Listener {

    // Managers
    private SMPLogger smpLogger;
    private NotificationManager notifier;
    private DimensionManager dimensionManager;
    private BorderScheduler borderScheduler;
    private GraceManager graceManager;

    // SMP state
    private boolean started = false;
    private boolean pvpEnabled = false;
    /**
     * true once handleSmpOfficialStart has run at least once
     */
    private boolean officialStartDone = false;

    // Test task
    private BukkitTask testTask;

    // Timestamps (millis since epoch)
    private long smpStartTimestamp = -1;
    private long dayUnlockTimestamp = -1;
    private long endUnlockTimestamp = -1;
    private long borderWeek2Timestamp = -1;
    private long borderWeek3Timestamp = -1;
    private long borderWeek4Timestamp = -1;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        reloadConfig();

        smpLogger = new SMPLogger(this, getDataFolder());
        notifier = new NotificationManager(this);
        borderScheduler = new BorderScheduler(this, smpLogger, notifier);
        graceManager = new GraceManager(this, smpLogger, notifier, borderScheduler);
        dimensionManager = new DimensionManager(this, smpLogger, notifier);

        var pm = getServer().getPluginManager();
        pm.registerEvents(this, this);
        pm.registerEvents(dimensionManager, this);
        pm.registerEvents(new PlayerActivityListener(this, smpLogger, notifier), this);
        pm.registerEvents(new PvPAndDeathListener(this, smpLogger, notifier), this);
        pm.registerEvents(new AdminActionListener(this, smpLogger, notifier), this);
        pm.registerEvents(new AdvancementListener(this, smpLogger, notifier), this);

        // Load SMP state (if any) and resume grace/border/dimensions
        loadStateOnEnable();

        smpLogger.log("DiscStartSMP plugin enabled.");
        getLogger().info("[DiscStartSMP] Enabled.");
    }

    @Override
    public void onDisable() {
        cancelAllTasks();
        saveState(); // persist current flags & timestamps
        smpLogger.log("DiscStartSMP plugin disabled.");
        getLogger().info("[DiscStartSMP] Disabled.");
    }

    // ======================================================
    // GETTERS FOR SCHEDULERS (if you want them elsewhere)
    // ======================================================
    public long getSmpStartTimestamp() {
        return smpStartTimestamp;
    }

    public long getDayUnlockTimestamp() {
        return dayUnlockTimestamp;
    }

    public long getEndUnlockTimestamp() {
        return endUnlockTimestamp;
    }

    public long getBorderWeek2Timestamp() {
        return borderWeek2Timestamp;
    }

    public long getBorderWeek3Timestamp() {
        return borderWeek3Timestamp;
    }

    public long getBorderWeek4Timestamp() {
        return borderWeek4Timestamp;
    }

    // ======================================================
    // COMMANDS
    // ======================================================
    @Override
    public boolean onCommand(CommandSender sender,
                             Command cmd,
                             String label,
                             String[] args) {

        String name = cmd.getName().toLowerCase();

        switch (name) {

            case "startsmp" -> {
                if (!(sender instanceof Player)) {
                    sender.sendMessage("Only players may run this command.");
                    return true;
                }

                if (!sender.hasPermission("discstartsmp.start")) {
                    sender.sendMessage("§cYou do not have permission (discstartsmp.start)");
                    return true;
                }

                if (started) {
                    sender.sendMessage("§cSMP already started! Use /resetsmp to restart.");
                    return true;
                }

                // Mark SMP as started (grace period active, PvP disabled until countdown ends)
                started = true;
                pvpEnabled = false;
                officialStartDone = false;

                long now = System.currentTimeMillis();
                smpStartTimestamp = now;
                dayUnlockTimestamp = now + (24L * 60L * 60L * 1000L);          // +1 day
                endUnlockTimestamp = now + (7L * 24L * 60L * 60L * 1000L);     // +1 week
                borderWeek2Timestamp = now + (14L * 24L * 60L * 60L * 1000L);  // +2 weeks
                borderWeek3Timestamp = now + (21L * 24L * 60L * 60L * 1000L);  // +3 weeks
                borderWeek4Timestamp = now + (28L * 24L * 60L * 60L * 1000L);  // +4 weeks

                smpLogger.log("SMP start initiated by " + sender.getName());
                notifier.broadcastRaw("§a§lSMP STARTING! §7Grace period has begun...");
                notifier.sendDiscordEmbed(
                        "SMP Start Initiated",
                        "SMP start triggered by **" + sender.getName() + "**.\n" +
                                "Grace period started, PvP disabled, dimensions locked.",
                        notifier.getColor("discord.colors.smp-lifecycle", 0x00FF00),
                        "smp-lifecycle"
                );

                // Lock dimensions for day/week using absolute timestamps
                dimensionManager.lockForFirstDay(dayUnlockTimestamp, endUnlockTimestamp);

                // Start the full 1h grace timer
                graceManager.startCountdown();

                saveState();
                return true;
            }

            case "resetsmp" -> {
                if (!sender.hasPermission("discstartsmp.reset")) {
                    sender.sendMessage("§cYou do not have permission (discstartsmp.reset)");
                    return true;
                }

                resetSMP(sender.getName());
                sender.sendMessage("§aSMP successfully reset!");
                return true;
            }

            case "testsmp" -> {
                if (!sender.hasPermission("discstartsmp.test")) {
                    sender.sendMessage("§cYou do not have permission (discstartsmp.test)");
                    return true;
                }

                runTestSequence();
                return true;
            }

            case "smpreload" -> {
                if (!sender.hasPermission("discstartsmp.reload")) {
                    sender.sendMessage("§cYou do not have permission (discstartsmp.reload)");
                    return true;
                }

                reloadSmpConfig(sender.getName());
                sender.sendMessage("§aDiscStartSMP config reloaded!");
                return true;
            }

            case "smpstatus" -> {
                if (!sender.hasPermission("discstartsmp.status")) {
                    sender.sendMessage("§cYou do not have permission (discstartsmp.status)");
                    return true;
                }

                sendStatus(sender);
                return true;
            }
        }

        return false;
    }

    // ======================================================
    // SMP LIFECYCLE
    // ======================================================

    /**
     * Called by GraceManager when the grace countdown reaches 0.
     * Also used on restart if grace ended while the server was offline.
     */
    public void handleSmpOfficialStart() {
        if (!started || officialStartDone) return;

        setInitialBorder();

        // Use absolute timestamps for border warnings + expansions
        borderScheduler.scheduleFromTimestamps(
                borderWeek2Timestamp,
                borderWeek3Timestamp,
                borderWeek4Timestamp
        );

        pvpEnabled = true;
        officialStartDone = true;

        notifier.broadcastRaw("§a§lPVP ENABLED! §7You may now fight other players.");
        smpLogger.log("PvP enabled (SMP officially started).");

        notifier.sendDiscordEmbed(
                "SMP Officially Started",
                "The SMP has officially started.\n" +
                        "PvP is now enabled and the border is set to **5,000** blocks.",
                notifier.getColor("discord.colors.smp-lifecycle", 0x00FF00),
                "smp-lifecycle"
        );

        saveState();
    }

    private void setInitialBorder() {
        World world = Bukkit.getWorld("world");
        if (world == null) {
            getLogger().warning("[DiscStartSMP] World 'world' not found when setting initial border.");
            return;
        }

        WorldBorder border = world.getWorldBorder();
        border.setCenter(0, 0);
        border.setSize(10000); // worldborder size (you’re treating this as 5k for messaging)

        notifier.broadcastRaw("§bWorld border set to §f5,000§b blocks!");
        smpLogger.log("World border set to 5000 at SMP official start.");
    }

    private void resetSMP(String byWho) {
        cancelAllTasks();

        started = false;
        pvpEnabled = false;
        officialStartDone = false;

        smpStartTimestamp = -1;
        dayUnlockTimestamp = -1;
        endUnlockTimestamp = -1;
        borderWeek2Timestamp = -1;
        borderWeek3Timestamp = -1;
        borderWeek4Timestamp = -1;

        World world = Bukkit.getWorld("world");
        if (world != null) {
            WorldBorder border = world.getWorldBorder();
            border.setCenter(0, 0);
            border.setSize(2000);
        }

        graceManager.reset();
        borderScheduler.cancelAll();
        dimensionManager.reset();

        clearStateFile();

        notifier.broadcastRaw("§c§lSMP RESET! §7You may now run §e/startsmp §7again.");
        notifier.broadcastConfig("messages.dimensions-reset");

        smpLogger.log("SMP reset by " + byWho + ". Border reset to 2000, PvP disabled, dimensions unlocked.");

        notifier.sendDiscordEmbed(
                "SMP Reset",
                "SMP has been reset by **" + byWho + "**.\n" +
                        "Border reset to **2,000**, PvP disabled, dimensions unlocked.",
                notifier.getColor("discord.colors.smp-lifecycle", 0x00FF00),
                "smp-lifecycle"
        );
    }

    private void reloadSmpConfig(String reloadedBy) {
        reloadConfig();
        smpLogger.log("Config reloaded by " + reloadedBy + ".");
        notifier.broadcastRaw("§e§lDiscStartSMP config reloaded by §6" + reloadedBy + "§e.");

        notifier.sendDiscordEmbed(
                "DiscStartSMP Reloaded",
                "Config reloaded by **" + reloadedBy + "**.",
                notifier.getColor("discord.colors.smp-lifecycle", 0x00FF00),
                "smp-lifecycle"
        );
    }

    // ======================================================
    // PERSISTENT STATE (smp-state.yml)
    // ======================================================

    private void saveState() {
        try {
            File file = new File(getDataFolder(), "smp-state.yml");
            YamlConfiguration cfg = new YamlConfiguration();

            cfg.set("started", started);
            cfg.set("pvp-enabled", pvpEnabled);
            cfg.set("official-start-done", officialStartDone);
            cfg.set("smp-start-timestamp", smpStartTimestamp);
            cfg.set("day-unlock-timestamp", dayUnlockTimestamp);
            cfg.set("end-unlock-timestamp", endUnlockTimestamp);
            cfg.set("border-week2-timestamp", borderWeek2Timestamp);
            cfg.set("border-week3-timestamp", borderWeek3Timestamp);
            cfg.set("border-week4-timestamp", borderWeek4Timestamp);

            cfg.save(file);
        } catch (Exception e) {
            getLogger().severe("[DiscStartSMP] Failed to save SMP state: " + e.getMessage());
        }
    }

    private void clearStateFile() {
        File file = new File(getDataFolder(), "smp-state.yml");
        if (file.exists() && !file.delete()) {
            getLogger().warning("[DiscStartSMP] Could not delete smp-state.yml; overwriting with defaults.");
            try {
                YamlConfiguration cfg = new YamlConfiguration();
                cfg.set("started", false);
                cfg.save(file);
            } catch (Exception e) {
                getLogger().severe("[DiscStartSMP] Failed to overwrite smp-state.yml: " + e.getMessage());
            }
        }
    }

    private void loadStateOnEnable() {
        File file = new File(getDataFolder(), "smp-state.yml");
        if (!file.exists()) {
            // No previous SMP state
            return;
        }

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);

        started = cfg.getBoolean("started", false);
        pvpEnabled = cfg.getBoolean("pvp-enabled", false);
        officialStartDone = cfg.getBoolean("official-start-done", false);
        smpStartTimestamp = cfg.getLong("smp-start-timestamp", -1L);
        dayUnlockTimestamp = cfg.getLong("day-unlock-timestamp", -1L);
        endUnlockTimestamp = cfg.getLong("end-unlock-timestamp", -1L);
        borderWeek2Timestamp = cfg.getLong("border-week2-timestamp", -1L);
        borderWeek3Timestamp = cfg.getLong("border-week3-timestamp", -1L);
        borderWeek4Timestamp = cfg.getLong("border-week4-timestamp", -1L);

        if (!started || smpStartTimestamp <= 0L) {
            // Invalid or no active SMP
            return;
        }

        long now = System.currentTimeMillis();
        long graceEnd = smpStartTimestamp + 3_600_000L; // 1 hour grace in ms

        // Always restore dimension locks & schedules based on timestamps
        dimensionManager.resumeLocks(dayUnlockTimestamp, endUnlockTimestamp);

        if (!officialStartDone) {
            // We are in grace or grace should have just ended
            if (now < graceEnd) {
                int remainingSeconds = (int) ((graceEnd - now) / 1000L);
                if (remainingSeconds < 5) {
                    remainingSeconds = 5; // avoid weird tiny countdowns
                }

                smpLogger.log("Resuming grace period after restart (" + remainingSeconds + "s remaining).");
                getLogger().info("[DiscStartSMP] Resuming grace with " + remainingSeconds + " seconds left.");

                graceManager.startCountdown(remainingSeconds);
                pvpEnabled = false;
            } else {
                // Grace finished while the server was offline -> start SMP now
                smpLogger.log("Grace expired while server was offline. Starting SMP immediately.");
                getLogger().info("[DiscStartSMP] Grace expired while offline. Starting SMP now.");
                handleSmpOfficialStart();
            }
        } else {
            // SMP already fully started in a previous run
            pvpEnabled = true;

            smpLogger.log("Resuming SMP in active state (grace already finished).");
            getLogger().info("[DiscStartSMP] SMP resumed in active state.");

            // Re-schedule remaining border warnings/expansions based on stored timestamps
            borderScheduler.scheduleFromTimestamps(
                    borderWeek2Timestamp,
                    borderWeek3Timestamp,
                    borderWeek4Timestamp
            );
        }
    }

    // ======================================================
    // TEST SEQUENCE (/testsmp)
    // ======================================================
    private void runTestSequence() {
        notifier.broadcastRaw("§6§lTEST SMP! §7Simulating border expansions (5s → 5k, 10s → 10k, 15s → 15k, 20s → 20k)...");
        smpLogger.log("Test SMP sequence started.");

        cancelTestTask();

        World world = Bukkit.getWorld("world");
        if (world == null) {
            getLogger().warning("[DiscStartSMP] World 'world' not found for /testsmp.");
            return;
        }

        WorldBorder border = world.getWorldBorder();

        testTask = new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                t++;

                switch (t) {
                    case 5 -> {
                        border.setSize(10000);
                        notifier.broadcastRaw("§e[Test] Border → §f5,000");
                        smpLogger.log("[TEST] Border set to 5000 at 5s.");
                    }
                    case 10 -> {
                        border.setSize(20000);
                        notifier.broadcastRaw("§e[Test] Border → §f10,000");
                        smpLogger.log("[TEST] Border set to 10000 at 10s.");
                    }
                    case 15 -> {
                        border.setSize(30000);
                        notifier.broadcastRaw("§e[Test] Border → §f15,000");
                        smpLogger.log("[TEST] Border set to 15000 at 15s.");
                    }
                    case 20 -> {
                        border.setSize(40000);
                        notifier.broadcastRaw("§e[Test] Border → §f20,000");
                        smpLogger.log("[TEST] Border set to 20000 at 20s. Test complete.");
                        cancel();
                    }
                }
            }
        }.runTaskTimer(this, 0L, 20L);
    }

    // ======================================================
    // /smpstatus
    // ======================================================
    private void sendStatus(CommandSender sender) {
        World world = Bukkit.getWorld("world");
        double borderSize = -1;
        if (world != null) {
            borderSize = world.getWorldBorder().getSize();
        }

        long now = System.currentTimeMillis();

        boolean netherLockedDay1 = dimensionManager.areDimensionsLocked();
        boolean endLockedWeek1 = endUnlockTimestamp > 0 && now < endUnlockTimestamp;

        sender.sendMessage("§8§m------------------------------------------------");
        sender.sendMessage("    §a§lSMP STATUS");
        sender.sendMessage("§8§m------------------------------------------------");

        sender.sendMessage("§eSMP Started: §f" + (started ? "§aYes" : "§cNo"));
        sender.sendMessage("§ePvP Enabled: §f" + (pvpEnabled ? "§aYes" : "§cNo"));

        String graceText;
        if (!started) {
            graceText = "§7(Not started)";
        } else if (!officialStartDone) {
            graceText = "§eActive (grace period)";
        } else {
            graceText = "§aEnded";
        }
        sender.sendMessage("§eGrace Period: §f" + graceText);

        sender.sendMessage("§eWorld Border: §b" + (borderSize > 0 ? (int) borderSize : 0));

        sender.sendMessage("§eNether Locked (Day 1): §f" + (netherLockedDay1 ? "§cYes" : "§aNo"));
        sender.sendMessage("§eEnd Locked (Week 1): §f" + (endLockedWeek1 ? "§cYes" : "§aNo"));

        sender.sendMessage(" ");

        sender.sendMessage("§eTime until Nether unlock (Day 1): §f" + formatTimeRemaining(dayUnlockTimestamp));
        sender.sendMessage("§eTime until End unlock (Week 1): §f" + formatTimeRemaining(endUnlockTimestamp));

        sender.sendMessage(" ");
        sender.sendMessage("§eNext Border Events:");
        sender.sendMessage(" §7→ §f10,000 blocks (Week 2): " + formatTimeRemaining(borderWeek2Timestamp));
        sender.sendMessage(" §7→ §f15,000 blocks (Week 3): " + formatTimeRemaining(borderWeek3Timestamp));
        sender.sendMessage(" §7→ §f20,000 blocks (Week 4): " + formatTimeRemaining(borderWeek4Timestamp));

        sender.sendMessage("§8§m------------------------------------------------");
    }

    private String formatTimeRemaining(long futureMillis) {
        if (futureMillis <= 0 || !started) {
            return "§7(Not scheduled)";
        }

        long now = System.currentTimeMillis();
        long diff = futureMillis - now;
        if (diff <= 0) {
            return "§a(Completed)";
        }

        long seconds = diff / 1000;
        long minutes = seconds / 60;
        long hours = minutes / 60;
        long days = hours / 24;

        seconds %= 60;
        minutes %= 60;
        hours %= 24;

        return String.format("§f%d§7d §f%d§7h §f%d§7m §f%d§7s",
                days, hours, minutes, seconds);
    }

    // ======================================================
    // TASK HELPERS
    // ======================================================
    private void cancelAllTasks() {
        cancelTestTask();
        borderScheduler.cancelAll();
        graceManager.reset();
        dimensionManager.reset();
    }

    private void cancelTestTask() {
        if (testTask != null) {
            testTask.cancel();
            testTask = null;
        }
    }

    // ======================================================
    // EVENTS
    // ======================================================
    @EventHandler
    public void onPvP(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player)) return;

        Player attacker = null;

        if (event.getDamager() instanceof Player p) {
            attacker = p;
        } else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            attacker = p;
        }

        if (attacker == null) return;

        if (!pvpEnabled) {
            event.setCancelled(true);
            attacker.sendMessage("§cYou cannot PvP until the SMP officially starts!");
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        // Ensure joining players see the grace BossBar if grace is active
        graceManager.handleJoin(event.getPlayer());
    }
}
