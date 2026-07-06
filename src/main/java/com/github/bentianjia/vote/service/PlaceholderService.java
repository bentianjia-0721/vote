package com.github.bentianjia.vote.service;

import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;

public final class PlaceholderService {
    private final JavaPlugin plugin;
    private final Method setPlaceholdersMethod;

    public PlaceholderService(JavaPlugin plugin) {
        this.plugin = plugin;
        this.setPlaceholdersMethod = resolveMethod();
    }

    public boolean available() {
        return setPlaceholdersMethod != null;
    }

    public String apply(OfflinePlayer player, String text) {
        if (text == null || text.isEmpty() || player == null || setPlaceholdersMethod == null
                || !text.contains("%")) {
            return text;
        }
        if (!setPlaceholdersMethod.getParameterTypes()[0].isInstance(player)) {
            return text;
        }
        try {
            Object result = setPlaceholdersMethod.invoke(null, player, text);
            return result instanceof String parsed ? parsed : text;
        } catch (ReflectiveOperationException ex) {
            plugin.getLogger().warning("PlaceholderAPI parse failed: " + ex.getMessage());
            return text;
        }
    }

    private Method resolveMethod() {
        if (!plugin.getConfig().getBoolean("placeholderapi.enabled", true)) {
            return null;
        }
        if (plugin.getServer().getPluginManager().getPlugin("PlaceholderAPI") == null) {
            return null;
        }
        try {
            Class<?> placeholderApi = Class.forName("me.clip.placeholderapi.PlaceholderAPI");
            try {
                return placeholderApi.getMethod("setPlaceholders", OfflinePlayer.class, String.class);
            } catch (NoSuchMethodException ignored) {
                return placeholderApi.getMethod("setPlaceholders", Player.class, String.class);
            }
        } catch (ReflectiveOperationException ex) {
            plugin.getLogger().warning("PlaceholderAPI was found but could not be hooked: " + ex.getMessage());
            return null;
        }
    }
}
