package me.perch;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import me.perch.hooks.PerchJobsExpansion;
import me.perch.manager.DebugManager;
import me.perch.manager.JobConfigManager;
import me.perch.manager.JobManager;
import me.perch.manager.LeaderboardManager;
import me.perch.util.EconomyUtil;
import me.perch.util.MessageUtil;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

public class Jobs extends JavaPlugin {

    private static Jobs instance;
    private HikariDataSource dataSource;
    private JobManager jobManager;
    private JobConfigManager jobConfigManager;
    private LeaderboardManager leaderboardManager;
    private DebugManager debugManager;
    private MessageUtil messageUtil;
    private EconomyUtil economyUtil;
    private FileConfiguration messagesConfig;

    // Store the expansion instances so we can unregister them cleanly on disable
    private PerchJobsExpansion perchPapiExpansion;
    private PerchJobsExpansion evergreenPapiExpansion;

    private void migrateLegacyDataFolder(String legacyName) {
        File oldDir = new File(getDataFolder().getParentFile(), legacyName);
        File newDir = getDataFolder();
        if (!oldDir.isDirectory()) return;
        if (!newDir.exists()) newDir.mkdirs();

        int copied = 0;
        // Migrate SQLite database files atomically ONLY when EvergreenJobs/jobs.db does not yet exist
        File oldDb = new File(oldDir, "jobs.db");
        File newDb = new File(newDir, "jobs.db");
        if (oldDb.isFile() && !newDb.exists()) {
            try {
                File tmpDb = new File(newDir, "jobs.db.migrating");
                java.nio.file.Files.copy(oldDb.toPath(), tmpDb.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                File oldWal = new File(oldDir, "jobs.db-wal");
                File newWal = new File(newDir, "jobs.db-wal");
                if (oldWal.isFile() && oldWal.length() > 0 && !newWal.exists()) {
                    java.nio.file.Files.copy(oldWal.toPath(), newWal.toPath());
                    copied++;
                }
                try {
                    java.nio.file.Files.move(tmpDb.toPath(), newDb.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE);
                } catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
                    java.nio.file.Files.move(tmpDb.toPath(), newDb.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
                copied++;
                getLogger().info("Migrated SQLite database jobs.db (" + newDb.length() + " bytes) from " + legacyName + " to " + getName() + ".");
            } catch (java.io.IOException e) {
                getLogger().severe("Failed migrating jobs.db from " + legacyName + ": " + e.getMessage());
            }
        }

        // Copy all remaining configs / job YAMLs if missing (never overwriting existing files or touching jobs.db*)
        try (java.util.stream.Stream<java.nio.file.Path> stream = java.nio.file.Files.walk(oldDir.toPath())) {
            for (java.nio.file.Path src : stream.toList()) {
                java.nio.file.Path rel = oldDir.toPath().relativize(src);
                if (rel.toString().isEmpty()) continue;
                String name = src.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
                if (name.startsWith("jobs.db")) continue;
                if (name.endsWith(".tar.gz") || name.endsWith(".zip")) continue;
                java.nio.file.Path dst = newDir.toPath().resolve(rel);
                if (java.nio.file.Files.isDirectory(src)) {
                    if (!java.nio.file.Files.exists(dst)) java.nio.file.Files.createDirectories(dst);
                } else if (!java.nio.file.Files.exists(dst)) {
                    if (dst.getParent() != null) java.nio.file.Files.createDirectories(dst.getParent());
                    java.nio.file.Files.copy(src, dst);
                    copied++;
                }
            }
        } catch (java.io.IOException e) {
            getLogger().warning("Failed migrating data from " + legacyName + ": " + e.getMessage());
        }

        if (copied > 0) {
            getLogger().info("Migrated " + copied + " file(s) from " + legacyName + " to " + getName() + ".");
        }
    }

    @Override
    public void onEnable() {
        instance = this;
        migrateLegacyDataFolder("PerchJobs");
        saveDefaultConfig();
        loadMessages();
        initDatabase();

        this.messageUtil = new MessageUtil();
        this.economyUtil = new EconomyUtil(this);
        this.jobConfigManager = new JobConfigManager(this);
        this.leaderboardManager = new LeaderboardManager(this);
        this.debugManager = new DebugManager(this);
        this.jobManager = new JobManager(this);

        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            perchPapiExpansion = new PerchJobsExpansion(this, "perchjobs");
            perchPapiExpansion.register();
            evergreenPapiExpansion = new PerchJobsExpansion(this, "evergreenjobs");
            evergreenPapiExpansion.register();
        }

        JobsCommand cmdExecutor = new JobsCommand(this);

        if (getCommand("jobs") != null) {
            getCommand("jobs").setExecutor(cmdExecutor);
            getCommand("jobs").setTabCompleter(cmdExecutor);
        }

        if (getCommand("evergreenjobs") != null) {
            getCommand("evergreenjobs").setExecutor(cmdExecutor);
            getCommand("evergreenjobs").setTabCompleter(cmdExecutor);
        }

        long interval = getConfig().getLong("auto-save-interval", 12000L);
        Bukkit.getScheduler().runTaskTimerAsynchronously(this, jobManager::saveAllDirty, interval, interval);
    }

    @Override
    public void onDisable() {
        if (economyUtil != null) {
            economyUtil.flushAll();
        }
        if (jobManager != null) {
            jobManager.shutdown();
        }
        if (dataSource != null) dataSource.close();

        // Unregister both PAPI expansions so reloads work cleanly
        if (perchPapiExpansion != null) {
            perchPapiExpansion.unregister();
        }
        if (evergreenPapiExpansion != null) {
            evergreenPapiExpansion.unregister();
        }
    }

    public void loadMessages() {
        File msgFile = new File(getDataFolder(), "messages.yml");
        if (!msgFile.exists()) saveResource("messages.yml", false);
        this.messagesConfig = YamlConfiguration.loadConfiguration(msgFile);
    }

    private void initDatabase() {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl("jdbc:sqlite:" + new File(getDataFolder(), "jobs.db").getAbsolutePath() + "?busy_timeout=5000");
        config.setDriverClassName("org.sqlite.JDBC");
        config.setMaximumPoolSize(2);
        // Single statement in connectionInitSql so SQLite executes busy_timeout on every connection
        config.setConnectionInitSql("PRAGMA busy_timeout=5000");

        this.dataSource = new HikariDataSource(config);

        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {

            stmt.execute("PRAGMA journal_mode=WAL");
            stmt.execute("PRAGMA synchronous=NORMAL");
            stmt.execute("PRAGMA busy_timeout=5000");

            stmt.execute("CREATE TABLE IF NOT EXISTS job_data (" +
                    "uuid VARCHAR(36) PRIMARY KEY, " +
                    "data TEXT)");

            stmt.execute("CREATE TABLE IF NOT EXISTS job_levels (" +
                    "uuid VARCHAR(36) NOT NULL, " +
                    "job_id VARCHAR(32) NOT NULL, " +
                    "level INT NOT NULL, " +
                    "xp DOUBLE NOT NULL, " +
                    "PRIMARY KEY (uuid, job_id))");

            stmt.execute("CREATE INDEX IF NOT EXISTS idx_job_rank ON job_levels(job_id, level DESC, xp DESC)");

        } catch (SQLException e) {
            e.printStackTrace();
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    public static Jobs getInstance() { return instance; }
    public HikariDataSource getDataSource() { return dataSource; }
    public JobManager getJobManager() { return jobManager; }
    public JobConfigManager getJobConfigManager() { return jobConfigManager; }
    public LeaderboardManager getLeaderboardManager() { return leaderboardManager; }
    public DebugManager getDebugManager() { return debugManager; }
    public MessageUtil getMessageUtil() { return messageUtil; }
    public EconomyUtil getEconomyUtil() { return economyUtil; }
    public FileConfiguration getMessagesConfig() { return messagesConfig; }
}