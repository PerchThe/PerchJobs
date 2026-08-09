package me.perch.manager;

import me.perch.Jobs;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

public class BossBarListener implements Listener {

    private final Jobs plugin;

    public BossBarListener(Jobs plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        plugin.getBossBarManager().removeBar(event.getPlayer());
    }
}