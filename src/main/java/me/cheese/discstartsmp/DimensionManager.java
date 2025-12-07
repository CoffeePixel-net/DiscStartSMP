package me.cheese.discstartsmp;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.world.PortalCreateEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class DimensionManager implements Listener {

    private final DiscStartSMP plugin;
    private final SMPLogger logger;
    private final NotificationManager notifier;

    /** Nether + End locked during first 24 hours */
    private boolean dimensionsLocked = false;

    /** End is locked for the entire first week */
    private boolean endLockedForWeek = false;

    private org.bukkit.scheduler.BukkitTask unlockTask;
    private org.bukkit.scheduler.BukkitTask endUnlockTask;

    /** Cooldown for portal-alert embeds */
    private final Map<UUID, Long> portalAlertCooldown = new HashMap<>();

    public DimensionManager(DiscStartSMP plugin, SMPLogger logger, NotificationManager notifier) {
        this.plugin = plugin;
        this.logger = logger;
        this.notifier = notifier;
    }

    public boolean areDimensionsLocked() {
        return dimensionsLocked;
    }

    // ========================================================================
    //  RELOAD-SAFE LOCK RESTORATION
    // ========================================================================
    public void resumeLocks(long dayUnlockMillis, long weekUnlockMillis) {

        long now = System.currentTimeMillis();

        dimensionsLocked = dayUnlockMillis > now;
        endLockedForWeek = weekUnlockMillis > now;

        // Re-schedule unlocks if still pending
        if (dimensionsLocked) {
            long delay = (dayUnlockMillis - now) / 50L;
            schedulePrimaryUnlock(delay);
        }

        if (endLockedForWeek) {
            long delay = (weekUnlockMillis - now) / 50L;
            scheduleEndUnlock(delay);
        }
    }

    // ========================================================================
    //  SCHEDULERS
    // ========================================================================
    private void schedulePrimaryUnlock(long delayTicks) {
        unlockTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {

            dimensionsLocked = false;

            notifier.broadcastConfig("messages.dimensions-unlocked-announce");
            notifier.playConfiguredSoundToAll("sounds.dimensions-unlock");

            logger.log("Primary dimension unlock triggered (restart-adjusted)");
            notifier.sendDiscordEmbed(
                    "Day 1 Passed – Nether Unlocked",
                    "The Nether is now accessible.\nThe End remains locked until the first week ends.",
                    notifier.getColor("discord.colors.smp-lifecycle", 0x00FF00),
                    "smp-lifecycle"
            );

        }, delayTicks);
    }

    private void scheduleEndUnlock(long delayTicks) {
        endUnlockTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {

            endLockedForWeek = false;

            notifier.broadcastRaw("§d§lTHE END HAS OPENED! §7The first week is complete.");
            logger.log("End unlocked after restart-adjusted schedule.");

            notifier.sendDiscordEmbed(
                    "The End Has Opened",
                    "The first week has passed — players may now enter the End.",
                    notifier.getColor("discord.colors.smp-lifecycle", 0x00FF00),
                    "smp-lifecycle"
            );

        }, delayTicks);
    }

    // ========================================================================
    //  RESET
    // ========================================================================
    public void reset() {
        if (unlockTask != null) {
            unlockTask.cancel();
            unlockTask = null;
        }

        if (endUnlockTask != null) {
            endUnlockTask.cancel();
            endUnlockTask = null;
        }

        dimensionsLocked = false;
        endLockedForWeek = false;

        portalAlertCooldown.clear();
    }

    // ========================================================================
    //  PORTAL TRAVEL BLOCKING
    // ========================================================================
    @EventHandler
    public void onPortal(PlayerPortalEvent event) {

        if (dimensionsLocked) {
            event.setCancelled(true);
            notifier.sendConfigMessage(event.getPlayer(), "messages.dimensions-blocked-player");
            return;
        }

        if (endLockedForWeek &&
                event.getTo().getWorld().getEnvironment() == World.Environment.THE_END) {

            event.setCancelled(true);
            notifier.sendConfigMessage(event.getPlayer(), "messages.end-first-week");
        }
    }

    // ========================================================================
    //  BLOCK NETHER PORTAL IGNITION
    // ========================================================================
    @EventHandler
    public void onIgnitePortal(BlockIgniteEvent event) {
        if (!dimensionsLocked) return;

        if (event.getBlock().getType() == Material.OBSIDIAN
                && event.getIgnitingBlock() != null
                && event.getIgnitingBlock().getType() == Material.FIRE) {

            event.setCancelled(true);

            Player player = event.getPlayer();
            if (player != null) {
                notifier.sendConfigMessage(player, "messages.dimensions-blocked-player");
                sendPortalAttemptEmbedNether(player);
            }

            logger.log("Blocked Nether Portal ignition attempt during dimension lock.");
        }
    }

    // ========================================================================
    //  BLOCK END PORTAL ACTIVATION
    // ========================================================================
    @EventHandler
    public void onEndPortalCreate(PlayerInteractEvent event) {

        if (event.getClickedBlock() == null || event.getItem() == null) return;

        if (event.getClickedBlock().getType() != Material.END_PORTAL_FRAME) return;
        if (event.getItem().getType() != Material.ENDER_EYE) return;

        Player player = event.getPlayer();

        // Day 1 lock
        if (dimensionsLocked) {
            event.setCancelled(true);
            notifier.sendConfigMessage(player, "messages.dimensions-blocked-player");

            logger.log("Blocked End Portal activation attempt (day-1 lock).");
            sendPortalAttemptEmbedEnd(
                    player,
                    event.getClickedBlock().getX(),
                    event.getClickedBlock().getY(),
                    event.getClickedBlock().getZ(),
                    player.getWorld().getName()
            );
            return;
        }

        // Week 1 lock
        if (endLockedForWeek) {
            event.setCancelled(true);
            notifier.sendConfigMessage(player, "messages.end-first-week");

            logger.log("Blocked End Portal activation attempt (week-1 End lock).");
            sendPortalAttemptEmbedEnd(
                    player,
                    event.getClickedBlock().getX(),
                    event.getClickedBlock().getY(),
                    event.getClickedBlock().getZ(),
                    player.getWorld().getName()
            );
        }
    }

    // ========================================================================
    //  BLOCK PORTAL AUTO-CREATION
    // ========================================================================
    @EventHandler
    public void onPortalCreate(PortalCreateEvent event) {

        if (!dimensionsLocked) return;
        if (event.getReason() != PortalCreateEvent.CreateReason.FIRE) return;

        event.setCancelled(true);
        logger.log("Blocked Nether Portal auto-creation attempt.");

        var b = event.getBlocks().getFirst();

        String desc = """
                **Action:** Nether Portal auto-creation blocked
                **Location:** %d, %d, %d
                **World:** %s
                """.formatted(
                b.getX(), b.getY(), b.getZ(), b.getWorld().getName()
        );

        notifier.sendDiscordEmbed(
                "⚠ Nether Portal Auto-Creation Blocked",
                desc,
                notifier.getColor("discord.colors.portal-auto", 0xFF2200),
                "portal-attempts"
        );
    }

    // ========================================================================
    //  PORTAL EMBED COOLDOWN
    // ========================================================================
    private boolean isPortalAlertBlocked(UUID uuid) {

        long now = System.currentTimeMillis();
        int cooldownSec = plugin.getConfig().getInt("discord.portal-cooldown-seconds", 60);

        long nextAllowed = portalAlertCooldown.getOrDefault(uuid, 0L);
        if (now < nextAllowed) return true;

        portalAlertCooldown.put(uuid, now + cooldownSec * 1000L);
        return false;
    }

    // ========================================================================
    //  EMBED HELPERS
    // ========================================================================
    private void sendPortalAttemptEmbedNether(Player player) {

        if (isPortalAlertBlocked(player.getUniqueId())) return;

        String desc = """
            **Player:** %s
            **Action:** Tried to light a Nether Portal
            **Location:** %d, %d, %d
            **World:** %s
            """.formatted(
                player.getName(),
                player.getLocation().getBlockX(),
                player.getLocation().getBlockY(),
                player.getLocation().getBlockZ(),
                player.getWorld().getName()
        );

        notifier.sendDiscordEmbed(
                "⚠ Nether Portal Ignition Blocked",
                desc,
                notifier.getColor("discord.colors.portal-nether", 0xFF5500),
                "portal-attempts"
        );
    }

    private void sendPortalAttemptEmbedEnd(Player player,
                                           int x, int y, int z,
                                           String worldName) {

        if (isPortalAlertBlocked(player.getUniqueId())) return;

        String desc = """
            **Player:** %s
            **Action:** Tried to activate an End Portal
            **Location:** %d, %d, %d
            **World:** %s
            """.formatted(
                player.getName(),
                x, y, z,
                worldName
        );

        notifier.sendDiscordEmbed(
                "⚠ End Portal Activation Blocked",
                desc,
                notifier.getColor("discord.colors.portal-end", 0xAA00FF),
                "portal-attempts"
        );
    }

    // ========================================================================
    //  NEW: LOCK FOR FIRST DAY (called on /startsmp)
    // ========================================================================
    public void lockForFirstDay(long dayUnlockTimestamp, long endUnlockTimestamp) {

        long now = System.currentTimeMillis();

        dimensionsLocked = true;
        this.endLockedForWeek = true;

        notifier.broadcastConfig("messages.dimensions-locked-announce");
        notifier.playConfiguredSoundToAll("sounds.dimensions-lock");

        logger.log("Nether+End locked for first 24h; End locked for full week.");

        notifier.sendDiscordEmbed(
                "Dimensions Locked",
                "The Nether and End are locked for the first 24 hours.\n"
                        + "The **End remains locked for the first week**.",
                notifier.getColor("discord.colors.smp-lifecycle", 0x00FF00),
                "smp-lifecycle"
        );

        // Schedule unlock tasks
        long delayDay = (dayUnlockTimestamp - now) / 50L;
        long delayWeek = (endUnlockTimestamp - now) / 50L;

        schedulePrimaryUnlock(delayDay);
        scheduleEndUnlock(delayWeek);
    }
}
