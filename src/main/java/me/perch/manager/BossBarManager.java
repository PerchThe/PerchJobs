package me.perch.manager;

import me.perch.Jobs;
import org.bukkit.Bukkit;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class BossBarManager {

    private final Jobs plugin;
    private final Map<UUID, BossBar> activeBars = new HashMap<>();
    private final Map<UUID, BukkitTask> activeTasks = new HashMap<>();

    public BossBarManager(Jobs plugin) {
        this.plugin = plugin;
    }

    public void showProgression(Player player, String jobName, int level, double currentXp, double requiredXp) {
        if (!player.hasPermission("perchjobs.bossbar")) return;

        UUID uuid = player.getUniqueId();
        double progress = Math.min(1.0, currentXp / requiredXp);

        String title = "§7" + capitalize(jobName) + " Lvl. §f" + level;

        BossBar bar = activeBars.get(uuid);
        if (bar == null) {
            bar = Bukkit.createBossBar(title, BarColor.GREEN, BarStyle.SOLID);
            bar.addPlayer(player);
            activeBars.put(uuid, bar);
        } else {
            bar.setTitle(title);
        }

        bar.setProgress(progress);

        if (activeTasks.containsKey(uuid)) activeTasks.get(uuid).cancel();

        BukkitTask timeoutTask = new BukkitRunnable() {
            @Override
            public void run() { removeBar(player); }
        }.runTaskLater(plugin, 60L);

        activeTasks.put(uuid, timeoutTask);
    }

    public void removeBar(Player player) {
        UUID uuid = player.getUniqueId();
        if (activeBars.containsKey(uuid)) {
            activeBars.get(uuid).removePlayer(player);
            activeBars.remove(uuid);
        }
        if (activeTasks.containsKey(uuid)) {
            activeTasks.get(uuid).cancel();
            activeTasks.remove(uuid);
        }
    }

    private String capitalize(String str) {
        if (str == null || str.isEmpty()) return str;
        return str.substring(0, 1).toUpperCase() + str.substring(1);
    }
}