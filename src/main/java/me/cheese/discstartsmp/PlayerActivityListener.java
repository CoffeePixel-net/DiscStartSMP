package me.cheese.discstartsmp;

import com.destroystokyo.paper.event.player.PlayerSetSpawnEvent;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.*;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;

@SuppressWarnings("FieldCanBeLocal")
public class PlayerActivityListener implements Listener {

    private final DiscStartSMP plugin;
    private final SMPLogger logger;
    private final NotificationManager notifier;

    private boolean firstNetherEntered = false;
    private boolean firstEndEntered = false;

    // Cooldowns
    private final Map<UUID, Long> borderAlertCooldown = new HashMap<>();
    private final Map<UUID, Long> strongholdCooldown = new HashMap<>();
    private final Map<UUID, Long> oreAlertCooldown = new HashMap<>();
    private final Set<UUID> fullNetheriteAnnounced = new HashSet<>();

    public PlayerActivityListener(DiscStartSMP plugin,
                                  SMPLogger logger,
                                  NotificationManager notifier) {

        this.plugin = plugin;
        this.logger = logger;
        this.notifier = notifier;

        // Periodic full-netherite check (every minute)
        new BukkitRunnable() {
            @Override
            public void run() {
                Bukkit.getOnlinePlayers().forEach(PlayerActivityListener.this::checkFullNetherite);
            }
        }.runTaskTimer(plugin, 20L * 60L, 20L * 60L);
    }

    // ========================================================================
    // JOIN / QUIT
    // ========================================================================
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();

        String desc = """
            **Player:** %s
            **Action:** Joined the SMP
            **World:** %s
            """.formatted(
                p.getName(),
                p.getWorld().getName()
        );

        notifier.sendDiscordEmbed("Player Joined", desc, 0x55FF55, "player-activity");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();

        String desc = """
            **Player:** %s
            **Action:** Left the SMP
            """.formatted(p.getName());

        notifier.sendDiscordEmbed("Player Left", desc, 0xFF5555, "player-activity");
    }

    // ========================================================================
    // BED / SPAWN SET
    // ========================================================================
    @EventHandler
    public void onSpawnSet(PlayerSetSpawnEvent event) {
        Player p = event.getPlayer();
        Location loc = event.getLocation();
        if (loc == null) return;

        String desc = """
            **Player:** %s
            **Action:** Set new spawn point
            **Location:** %d, %d, %d
            **World:** %s
            """.formatted(
                p.getName(),
                loc.getBlockX(), loc.getBlockY(), loc.getBlockZ(),
                loc.getWorld().getName()
        );

        notifier.sendDiscordEmbed("Bed / Spawn Set", desc, 0xFFD700, "player-activity");
    }

    // ========================================================================
    // DIMENSION CHANGE
    // ========================================================================
    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player p = event.getPlayer();
        World from = event.getFrom();
        World to = p.getWorld();

        if (to.getEnvironment() == World.Environment.NETHER) {
            handleNetherEntry(p, from, to);
        } else if (to.getEnvironment() == World.Environment.THE_END) {
            handleEndEntry(p, from, to);
        }
    }

    private void handleNetherEntry(Player p, World from, World to) {
        String desc = """
            **Player:** %s
            **Action:** Entered the Nether
            **From:** %s
            **To:** %s
            """.formatted(
                p.getName(),
                from.getName(),
                to.getName()
        );

        notifier.sendDiscordEmbed("Player Entered Nether", desc, 0xFF5500, "player-activity");

        if (!firstNetherEntered) {
            firstNetherEntered = true;

            notifier.sendDiscordEmbed(
                    "FIRST to Enter Nether",
                    "**" + p.getName() + "** is the first player to enter the Nether!",
                    0xFF8800,
                    "smp-lifecycle"
            );
        }
    }

    private void handleEndEntry(Player p, World from, World to) {
        String desc = """
            **Player:** %s
            **Action:** Entered the End
            **From:** %s
            **To:** %s
            """.formatted(
                p.getName(),
                from.getName(),
                to.getName()
        );

        notifier.sendDiscordEmbed("Player Entered End", desc, 0xAA00FF, "player-activity");

        if (!firstEndEntered) {
            firstEndEntered = true;

            notifier.sendDiscordEmbed(
                    "FIRST to Enter End",
                    "**" + p.getName() + "** is the first player to enter the End!",
                    0xAA00FF,
                    "smp-lifecycle"
            );
        }
    }

    // ========================================================================
    // DIAMOND / ORE ALERTS
    // ========================================================================
    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        Player p = event.getPlayer();
        Block b = event.getBlock();
        Material type = b.getType();

        if (type == Material.DIAMOND_ORE || type == Material.DEEPSLATE_DIAMOND_ORE) {

            if (!isOnCooldown(oreAlertCooldown, p.getUniqueId(), 60)) {

                String desc = """
                    **Player:** %s
                    **Action:** Found Diamonds
                    **Block:** %s
                    **Location:** %d, %d, %d
                    **World:** %s
                    """.formatted(
                        p.getName(),
                        type.name(),
                        b.getX(), b.getY(), b.getZ(),
                        b.getWorld().getName()
                );

                notifier.sendDiscordEmbed("Diamonds Found", desc, 0x00FFFF, "player-activity");
            }
        }

        // Check netherite status on every break
        checkFullNetherite(p);
    }

    // ========================================================================
    // BORDER + STRONGHOLD DETECTION
    // ========================================================================
    @EventHandler
    public void onMove(PlayerMoveEvent event) {

        if (event.getFrom().getChunk().equals(event.getTo().getChunk())) return;

        Player p = event.getPlayer();
        Location loc = p.getLocation();
        World world = p.getWorld();
        WorldBorder border = world.getWorldBorder();

        // Border hit detection
        if (!border.isInside(loc)) {
            if (!isOnCooldown(borderAlertCooldown, p.getUniqueId(), 60)) {

                String desc = """
                    **Player:** %s
                    **Action:** Hit the World Border
                    **World:** %s
                    **Distance from Center:** %.1f
                    **Border Size:** %.1f
                    """.formatted(
                        p.getName(),
                        world.getName(),
                        loc.distance(border.getCenter()),
                        border.getSize()
                );

                notifier.sendDiscordEmbed("Player Reached World Border", desc, 0x4CA3B0, "border-events");
            }
        }

        // Stronghold detection for overworld
        if (world.getEnvironment() == World.Environment.NORMAL) {
            detectStronghold(p, loc);
        }
    }

    private void detectStronghold(Player p, Location loc) {

        if (isOnCooldown(strongholdCooldown, p.getUniqueId(), 120)) return;

        try {
            Location nearest = p.getWorld().locateNearestStructure(
                    loc,
                    StructureType.STRONGHOLD,
                    1,
                    false
            );

            if (nearest != null && nearest.distanceSquared(loc) <= (32 * 32)) {

                String desc = """
                    **Player:** %s
                    **Action:** Entered a Stronghold area
                    **Location:** %d, %d, %d
                    **World:** %s
                    """.formatted(
                        p.getName(),
                        loc.getBlockX(), loc.getBlockY(), loc.getBlockZ(),
                        loc.getWorld().getName()
                );

                notifier.sendDiscordEmbed("Stronghold Discovered", desc, 0x00AAFF, "player-activity");
            }
        } catch (Exception ignored) {
            // If structure API fails, do nothing
        }
    }

    // ========================================================================
    // FULL NETHERITE DETECTION
    // ========================================================================
    private void checkFullNetherite(Player p) {
        if (fullNetheriteAnnounced.contains(p.getUniqueId())) return;

        var armor = p.getInventory().getArmorContents();
        if (armor.length == 0) return;

        boolean allNetherite = Arrays.stream(armor)
                .filter(Objects::nonNull)
                .allMatch(i -> i.getType().name().startsWith("NETHERITE_"));

        if (allNetherite) {
            fullNetheriteAnnounced.add(p.getUniqueId());

            String desc = """
                **Player:** %s
                **Action:** Achieved Full Netherite Armor
                """.formatted(p.getName());

            notifier.sendDiscordEmbed("Full Netherite Achieved", desc, 0x804000, "player-advancements");
        }
    }

    // ========================================================================
    // COOLDOWN
    // ========================================================================
    private boolean isOnCooldown(Map<UUID, Long> map, UUID uuid, int seconds) {
        long now = System.currentTimeMillis();
        long next = map.getOrDefault(uuid, 0L);
        if (now < next) return true;
        map.put(uuid, now + seconds * 1000L);
        return false;
    }
}
