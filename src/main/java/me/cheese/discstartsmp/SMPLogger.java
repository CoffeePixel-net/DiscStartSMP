package me.cheese.discstartsmp;

import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;

public class SMPLogger {

    private final File logFile;
    private final JavaPlugin plugin;

    // Thread-safe because each write is single-threaded (Bukkit async tasks not used here)
    private final SimpleDateFormat timestampFormat =
            new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

    public SMPLogger(JavaPlugin plugin, File dataFolder) {
        this.plugin = plugin;

        // Create /logs folder
        File logsFolder = new File(dataFolder, "logs");
        try {
            Files.createDirectories(logsFolder.toPath());
        } catch (IOException e) {
            plugin.getLogger().severe("[SMPLogger] Failed to create logs directory: " + logsFolder.getPath());
        }

        // Create smp-log.txt
        logFile = new File(logsFolder, "smp-log.txt");
        if (!logFile.exists()) {
            try {
                Files.createFile(logFile.toPath());
            } catch (IOException e) {
                plugin.getLogger().severe("[SMPLogger] Failed to create log file: " + e.getMessage());
            }
        }
    }

    public void log(String message) {
        String timestamp = timestampFormat.format(new Date());
        String line = "[" + timestamp + "] " + message + "\n";

        try (FileWriter writer = new FileWriter(logFile, true)) {
            writer.write(line);
        } catch (IOException e) {
            plugin.getLogger().severe("[SMPLogger] Failed to write to log file: " + e.getMessage());
        }
    }
}
