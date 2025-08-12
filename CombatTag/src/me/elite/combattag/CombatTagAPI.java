package me.elite.combattag;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Public API for CombatTag plugin
 * Other plugins can use this to check combat status
 */
public class CombatTagAPI {

    private static CombatTag plugin;

    public static void initialize(CombatTag combatTagPlugin) {
        plugin = combatTagPlugin;
    }

    /**
     * Check if a player is currently in combat
     * @param player The player to check
     * @return true if player is in combat, false otherwise
     */
    public static boolean isInCombat(Player player) {
        if (plugin == null) {
            return false;
        }
        return plugin.isInCombat(player);
    }

    /**
     * Get remaining combat time for a player
     * @param player The player to check
     * @return remaining combat time in seconds, 0 if not in combat
     */
    public static int getRemainingCombatTime(Player player) {
        if (plugin == null) {
            return 0;
        }
        return plugin.getRemainingCombatTime(player);
    }

    /**
     * Force combat tag a player
     * @param player The player to combat tag
     */
    public static void forceCombatTag(Player player) {
        if (plugin != null) {
            plugin.forceCombatTag(player);
        }
    }

    /**
     * Remove combat tag from a player
     * @param player The player to remove combat tag from
     */
    public static void removeCombatTag(Player player) {
        if (plugin != null) {
            plugin.removeCombatTagForce(player);
        }
    }

    /**
     * Check if CombatTag plugin is available
     * @return true if CombatTag is loaded and initialized
     */
    public static boolean isAvailable() {
        return plugin != null && plugin.isEnabled();
    }

    /**
     * Get the CombatTag plugin instance
     * @return CombatTag plugin instance or null if not available
     */
    public static CombatTag getPlugin() {
        return plugin;
    }

    /**
     * Get CombatTag plugin from Bukkit plugin manager
     * Useful for other plugins to access the API
     * @return CombatTag instance or null if not found
     */
    public static CombatTag getCombatTagPlugin() {
        try {
            JavaPlugin plugin = (JavaPlugin) Bukkit.getPluginManager().getPlugin("CombatTag");
            if (plugin instanceof CombatTag) {
                return (CombatTag) plugin;
            }
        } catch (Exception e) {
            // Plugin not found or error accessing it
        }
        return null;
    }
}