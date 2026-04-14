package com.myplugin;

import com.myplugin.item.CaptureBallItem;
import com.myplugin.listener.BeaconListener;
import com.myplugin.listener.BrewingListener;
import com.myplugin.listener.CaptureBallListener;
import org.bukkit.plugin.java.JavaPlugin;

public class Main extends JavaPlugin {

    private static Main instance;

    @Override
    public void onEnable() {
        instance = this;
        CaptureBallItem.registerRecipe(this);
        getServer().getPluginManager().registerEvents(new CaptureBallListener(this), this);
        getServer().getPluginManager().registerEvents(new BrewingListener(this), this);
        getServer().getPluginManager().registerEvents(new BeaconListener(this), this);
        getLogger().info("Plugin ativado com sucesso!");
    }

    @Override
    public void onDisable() {
        getLogger().info("Plugin desativado.");
    }

    public static Main getInstance() {
        return instance;
    }
}
