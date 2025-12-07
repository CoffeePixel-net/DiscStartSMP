package me.cheese.discstartsmp;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.logging.Level;

public record NotificationManager(DiscStartSMP plugin) {

    // =====================================================
    // Message Handling
    // =====================================================

    public String msg(String path) {
        String raw = plugin.getConfig().getString(path, "Missing config message: " + path);
        return ChatColor.translateAlternateColorCodes('&', raw);
    }

    public void broadcastConfig(String path) {
        Bukkit.broadcastMessage(msg(path));
    }

    public void sendConfigMessage(Player player, String path) {
        player.sendMessage(msg(path));
    }

    public void broadcastRaw(String msg) {
        Bukkit.broadcastMessage(msg);
    }

    // =====================================================
    // Sounds (Registry API)
    // =====================================================

    private Sound resolveSound(String name) {
        if (name == null || name.isEmpty()) return null;
        NamespacedKey key = NamespacedKey.minecraft(name.toLowerCase().replace("minecraft:", ""));
        return Registry.SOUNDS.get(key);
    }

    public void playConfiguredSoundToAll(String path) {
        String soundName = plugin.getConfig().getString(path, "");
        if (soundName.isEmpty()) return;

        Sound sound = resolveSound(soundName);
        if (sound == null) {
            plugin.getLogger().warning("[DiscStartSMP] Invalid sound in config: " + soundName);
            return;
        }

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), sound, 1.0f, 1.0f);
        }
    }

    // =====================================================
    // Discord Helpers
    // =====================================================

    private String normalizeCategory(String key) {
        if (key == null || key.isBlank()) return "default";
        if (key.equals("portal-attempts")) return "portal-alerts";
        return key.trim();
    }

    public int getColor(String path, int def) {
        return plugin.getConfig().getInt(path, def);
    }

    private String resolveWebhookUrl(String categoryKey) {
        if (!plugin.getConfig().getBoolean("discord.enabled", false)) {
            return null;
        }

        String category = normalizeCategory(categoryKey);

        ConfigurationSection sec =
                plugin.getConfig().getConfigurationSection("discord.webhooks");

        if (sec == null) {
            plugin.getLogger().warning("[Discord] Section 'discord.webhooks' missing.");
            return null;
        }

        String url = sec.getString(category, "");

        if (url.isBlank())
            url = sec.getString("default", "");

        if (url.isBlank())
            url = plugin.getConfig().getString("discord.webhook-url", "");

        if (url.isBlank()) {
            plugin.getLogger().warning("[Discord] No webhook configured for category: " + category);
            return null;
        }

        return url;
    }

    // =====================================================
    // JSON Escape
    // =====================================================

    private String escapeJson(String input) {
        if (input == null) return "";
        return input
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    // =====================================================
    // PLAIN TEXT WEBHOOK
    // =====================================================

    public void sendDiscordMessage(String content, String categoryKey) {
        String webhookUrl = resolveWebhookUrl(categoryKey);
        if (webhookUrl == null) return;

        String clean = ChatColor.stripColor(content);

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            HttpURLConnection connection = null;

            try {
                connection = createWebhookConnection(webhookUrl);

                String json = "{\"content\": \"" + escapeJson(clean) + "\"}";
                byte[] out = json.getBytes(StandardCharsets.UTF_8);

                try (OutputStream os = connection.getOutputStream()) {
                    os.write(out);
                }

                int code = connection.getResponseCode();
                if (code < 200 || code >= 300)
                    plugin.getLogger().severe("[Discord] HTTP Error (text): " + code);

            } catch (Exception e) {
                plugin.getLogger().log(
                        Level.SEVERE,
                        "[Discord] Failed to send text webhook",
                        e
                );
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    // =====================================================
    // EMBED WEBHOOK
    // =====================================================

    public void sendDiscordEmbed(String title, String description, int color, String categoryKey) {

        String cat = normalizeCategory(categoryKey);

        if (!plugin.getConfig().getBoolean("discord.embeds." + cat, true)) {
            return;
        }

        String webhookUrl = resolveWebhookUrl(cat);
        if (webhookUrl == null) return;

        String escTitle = escapeJson(ChatColor.stripColor(title));
        String escDesc = escapeJson(ChatColor.stripColor(description));

        String json = """
                {
                  "username": "DiscStartSMP",
                  "avatar_url": "https://i.imgur.com/3ZQ3Zvu.png",
                  "embeds": [
                    {
                      "title": "%s",
                      "description": "%s",
                      "color": %d
                    }
                  ]
                }
                """.formatted(escTitle, escDesc, color);

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            HttpURLConnection connection = null;

            try {
                connection = createWebhookConnection(webhookUrl);

                byte[] out = json.getBytes(StandardCharsets.UTF_8);
                try (OutputStream os = connection.getOutputStream()) {
                    os.write(out);
                }

                int code = connection.getResponseCode();
                if (code < 200 || code >= 300)
                    plugin.getLogger().severe("[Discord] HTTP Error (embed): " + code);

            } catch (Exception e) {
                plugin.getLogger().log(
                        Level.SEVERE,
                        "[Discord] Failed to send embed webhook",
                        e
                );

            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    // =====================================================
    // Connection Builder
    // =====================================================

    private HttpURLConnection createWebhookConnection(String webhookUrl) throws Exception {
        URL url = new URL(webhookUrl);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json");
        return conn;
    }
}
