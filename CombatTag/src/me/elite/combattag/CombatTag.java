package me.elite.combattag;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class CombatTag extends JavaPlugin implements Listener {

    private final Map<UUID, Long> combatPlayers = new ConcurrentHashMap<>();
    private final Map<UUID, BossBar> combatBossBars = new ConcurrentHashMap<>();
    private final Map<UUID, BukkitTask> combatTasks = new ConcurrentHashMap<>();

    // Combat duration in seconds
    private static final int COMBAT_DURATION = 10;
    private static final long COMBAT_DURATION_MS = COMBAT_DURATION * 1000L;

    // Blocked commands during combat
    private final Set<String> blockedCommands = new HashSet<>(Arrays.asList(
            "home", "sethome", "homes", "delhome", "tpa", "tpaccept", "tpahere",
            "spawn", "warp", "warps", "back", "pv", "privatevault", "privatevaults",
            "f home", "f warp", "fhome", "fwarp", "faction home", "faction warp"
    ));

    private BukkitTask updateTask;

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("combattag")) {
            return false;
        }

        if (!sender.hasPermission("combattag.admin")) {
            sender.sendMessage(ChatColor.RED + "You don't have permission to use this command!");
            return true;
        }

        if (args.length == 0) {
            sendAdminHelp(sender);
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "reload":
                handleReload(sender);
                break;
            case "check":
                handleCheck(sender, args);
                break;
            case "force":
                handleForce(sender, args);
                break;
            case "remove":
                handleRemove(sender, args);
                break;
            default:
                sendAdminHelp(sender);
                break;
        }

        return true;
    }

    private void sendAdminHelp(CommandSender sender) {
        sender.sendMessage(ChatColor.GOLD + "=== CombatTag Admin Commands ===");
        sender.sendMessage(ChatColor.YELLOW + "/combattag reload" + ChatColor.WHITE + " - Reload configuration");
        sender.sendMessage(ChatColor.YELLOW + "/combattag check <player>" + ChatColor.WHITE + " - Check player's combat status");
        sender.sendMessage(ChatColor.YELLOW + "/combattag force <player>" + ChatColor.WHITE + " - Force combat tag a player");
        sender.sendMessage(ChatColor.YELLOW + "/combattag remove <player>" + ChatColor.WHITE + " - Remove player's combat tag");
    }

    private void handleReload(CommandSender sender) {
        reloadPluginConfig();
        sender.sendMessage(ChatColor.GREEN + "CombatTag configuration reloaded!");
    }

    private void handleCheck(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + "Usage: /combattag check <player>");
            return;
        }

        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) {
            sender.sendMessage(ChatColor.RED + "Player not found!");
            return;
        }

        if (isInCombat(target)) {
            int remaining = getRemainingCombatTime(target);
            sender.sendMessage(ChatColor.RED + target.getName() + " is in combat (" + remaining + "s remaining)");
        } else {
            sender.sendMessage(ChatColor.GREEN + target.getName() + " is not in combat");
        }
    }

    private void handleForce(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + "Usage: /combattag force <player>");
            return;
        }

        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) {
            sender.sendMessage(ChatColor.RED + "Player not found!");
            return;
        }

        forceCombatTag(target);
        sender.sendMessage(ChatColor.YELLOW + target.getName() + " has been combat tagged");
    }

    private void handleRemove(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + "Usage: /combattag remove <player>");
            return;
        }

        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) {
            sender.sendMessage(ChatColor.RED + "Player not found!");
            return;
        }

        if (isInCombat(target)) {
            removeCombatTagForce(target);
            sender.sendMessage(ChatColor.GREEN + target.getName() + "'s combat tag has been removed");
        } else {
            sender.sendMessage(ChatColor.YELLOW + target.getName() + " is not in combat");
        }
    }
    public void onEnable() {
        // Create config
        saveDefaultConfig();

        // Load blocked commands from config
        loadBlockedCommands();

        // Register events
        getServer().getPluginManager().registerEvents(this, this);

        // Start update task for boss bars
        startUpdateTask();

        getLogger().info("CombatTag has been enabled!");
    }

    @Override
    public void onDisable() {
        // Clean up all boss bars
        for (BossBar bossBar : combatBossBars.values()) {
            bossBar.removeAll();
        }
        combatBossBars.clear();

        // Cancel all tasks
        for (BukkitTask task : combatTasks.values()) {
            task.cancel();
        }
        combatTasks.clear();

        // Cancel update task
        if (updateTask != null) {
            updateTask.cancel();
        }

        // Clear combat data
        combatPlayers.clear();

        getLogger().info("CombatTag has been disabled!");
    }

    @Override
    public void saveDefaultConfig() {
        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }

        if (!new java.io.File(getDataFolder(), "config.yml").exists()) {
            saveResource("config.yml", false);
        }
    }

    private void loadBlockedCommands() {
        if (getConfig().contains("blocked-commands")) {
            blockedCommands.clear();
            blockedCommands.addAll(getConfig().getStringList("blocked-commands"));
        }
    }

    private void startUpdateTask() {
        updateTask = new BukkitRunnable() {
            @Override
            public void run() {
                updateCombatTimers();
            }
        }.runTaskTimer(this, 0L, 20L); // Run every second
    }

    private void updateCombatTimers() {
        long currentTime = System.currentTimeMillis();

        combatPlayers.entrySet().removeIf(entry -> {
            UUID playerUUID = entry.getKey();
            long combatEndTime = entry.getValue();

            Player player = Bukkit.getPlayer(playerUUID);
            if (player == null || !player.isOnline()) {
                // Clean up offline player
                cleanupPlayer(playerUUID);
                return true;
            }

            if (currentTime >= combatEndTime) {
                // Combat ended
                removeCombatTag(player);
                return true;
            } else {
                // Update boss bar
                updateBossBar(player, combatEndTime - currentTime);
                return false;
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        Player attacker = null;
        Player victim = null;

        // Get the victim
        if (event.getEntity() instanceof Player) {
            victim = (Player) event.getEntity();
        } else {
            return; // Not a player being damaged
        }

        // Get the attacker
        Entity damager = event.getDamager();

        if (damager instanceof Player) {
            attacker = (Player) damager;
        } else if (damager instanceof Projectile) {
            Projectile projectile = (Projectile) damager;
            ProjectileSource shooter = projectile.getShooter();
            if (shooter instanceof Player) {
                attacker = (Player) shooter;
            }
        }

        // If both are players and damage > 0, combat tag them
        if (attacker != null && victim != null && event.getFinalDamage() > 0) {
            // Don't combat tag if attacking yourself
            if (attacker.getUniqueId().equals(victim.getUniqueId())) {
                return;
            }

            // Combat tag both players
            addCombatTag(attacker);
            addCombatTag(victim);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();

        if (!isInCombat(player)) {
            return;
        }

        String command = event.getMessage().toLowerCase();

        // Remove the leading slash and get the base command
        if (command.startsWith("/")) {
            command = command.substring(1);
        }

        // Check if command is blocked
        for (String blockedCmd : blockedCommands) {
            if (command.startsWith(blockedCmd.toLowerCase())) {
                event.setCancelled(true);
                player.sendMessage(ChatColor.RED + "You cannot use this command while in combat!");
                player.sendMessage(ChatColor.YELLOW + "Combat ends in " + getRemainingCombatTime(player) + " seconds.");
                return;
            }
        }

        // Handle faction commands with spaces (f home, f warp)
        String[] parts = command.split(" ");
        if (parts.length >= 2) {
            String factionCommand = parts[0] + " " + parts[1];
            for (String blockedCmd : blockedCommands) {
                if (factionCommand.equals(blockedCmd.toLowerCase())) {
                    event.setCancelled(true);
                    player.sendMessage(ChatColor.RED + "You cannot use this command while in combat!");
                    player.sendMessage(ChatColor.YELLOW + "Combat ends in " + getRemainingCombatTime(player) + " seconds.");
                    return;
                }
            }
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();

        // Clean up any leftover data
        cleanupPlayer(player.getUniqueId());
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID playerUUID = player.getUniqueId();

        if (isInCombat(player)) {
            // Player is logging out during combat - drop items
            handleCombatLogout(player);
        }

        // Clean up
        cleanupPlayer(playerUUID);
    }

    private void addCombatTag(Player player) {
        UUID playerUUID = player.getUniqueId();
        long combatEndTime = System.currentTimeMillis() + COMBAT_DURATION_MS;

        boolean wasInCombat = combatPlayers.containsKey(playerUUID);
        combatPlayers.put(playerUUID, combatEndTime);

        if (!wasInCombat) {
            // First time entering combat
            player.sendMessage(ChatColor.RED + "⚔ You are now in combat!");
            player.sendMessage(ChatColor.YELLOW + "⚠ Do not log out or you will lose your items!");

            // Create boss bar
            createBossBar(player);
        }

        // Cancel existing task if any
        BukkitTask existingTask = combatTasks.get(playerUUID);
        if (existingTask != null) {
            existingTask.cancel();
        }

        // Create new removal task
        BukkitTask task = new BukkitRunnable() {
            @Override
            public void run() {
                if (Bukkit.getPlayer(playerUUID) != null) {
                    removeCombatTag(Bukkit.getPlayer(playerUUID));
                }
                combatTasks.remove(playerUUID);
            }
        }.runTaskLater(this, COMBAT_DURATION * 20L);

        combatTasks.put(playerUUID, task);
    }

    private void removeCombatTag(Player player) {
        UUID playerUUID = player.getUniqueId();

        if (!combatPlayers.containsKey(playerUUID)) {
            return;
        }

        combatPlayers.remove(playerUUID);

        // Remove boss bar
        BossBar bossBar = combatBossBars.remove(playerUUID);
        if (bossBar != null) {
            bossBar.removeAll();
        }

        // Cancel task
        BukkitTask task = combatTasks.remove(playerUUID);
        if (task != null) {
            task.cancel();
        }

        // Notify player
        player.sendMessage(ChatColor.GREEN + "✓ You are no longer in combat!");
    }

    private void createBossBar(Player player) {
        BossBar bossBar = Bukkit.createBossBar(
                ChatColor.RED + "⚔ COMBAT ⚔",
                BarColor.RED,
                BarStyle.SOLID
        );

        bossBar.addPlayer(player);
        bossBar.setProgress(1.0);

        combatBossBars.put(player.getUniqueId(), bossBar);
    }

    private void updateBossBar(Player player, long timeRemaining) {
        BossBar bossBar = combatBossBars.get(player.getUniqueId());
        if (bossBar == null) {
            createBossBar(player);
            bossBar = combatBossBars.get(player.getUniqueId());
        }

        int seconds = (int) Math.ceil(timeRemaining / 1000.0);
        double progress = (double) timeRemaining / COMBAT_DURATION_MS;

        bossBar.setTitle(ChatColor.RED + "⚔ COMBAT - " + seconds + "s remaining ⚔");
        bossBar.setProgress(Math.max(0.0, Math.min(1.0, progress)));

        // Change color based on time remaining
        if (seconds <= 3) {
            bossBar.setColor(BarColor.YELLOW);
        } else {
            bossBar.setColor(BarColor.RED);
        }
    }

    private void handleCombatLogout(Player player) {
        player.sendMessage(ChatColor.DARK_RED + "You logged out during combat! Your items have been dropped.");

        // Drop all items
        player.getWorld().dropItemNaturally(player.getLocation(), player.getInventory().getItemInMainHand());
        player.getWorld().dropItemNaturally(player.getLocation(), player.getInventory().getItemInOffHand());

        for (int i = 0; i < player.getInventory().getSize(); i++) {
            if (player.getInventory().getItem(i) != null) {
                player.getWorld().dropItemNaturally(player.getLocation(), player.getInventory().getItem(i));
            }
        }

        // Drop armor
        if (player.getInventory().getHelmet() != null) {
            player.getWorld().dropItemNaturally(player.getLocation(), player.getInventory().getHelmet());
        }
        if (player.getInventory().getChestplate() != null) {
            player.getWorld().dropItemNaturally(player.getLocation(), player.getInventory().getChestplate());
        }
        if (player.getInventory().getLeggings() != null) {
            player.getWorld().dropItemNaturally(player.getLocation(), player.getInventory().getLeggings());
        }
        if (player.getInventory().getBoots() != null) {
            player.getWorld().dropItemNaturally(player.getLocation(), player.getInventory().getBoots());
        }

        // Clear inventory
        player.getInventory().clear();

        getLogger().info("Player " + player.getName() + " logged out during combat. Items dropped at " +
                player.getLocation().getBlockX() + ", " + player.getLocation().getBlockY() + ", " + player.getLocation().getBlockZ());
    }

    private void cleanupPlayer(UUID playerUUID) {
        combatPlayers.remove(playerUUID);

        BossBar bossBar = combatBossBars.remove(playerUUID);
        if (bossBar != null) {
            bossBar.removeAll();
        }

        BukkitTask task = combatTasks.remove(playerUUID);
        if (task != null) {
            task.cancel();
        }
    }

    // Public API methods for other plugins
    public boolean isInCombat(Player player) {
        if (player == null) return false;

        Long combatEndTime = combatPlayers.get(player.getUniqueId());
        if (combatEndTime == null) {
            return false;
        }

        return System.currentTimeMillis() < combatEndTime;
    }

    public int getRemainingCombatTime(Player player) {
        if (!isInCombat(player)) {
            return 0;
        }

        long remaining = combatPlayers.get(player.getUniqueId()) - System.currentTimeMillis();
        return (int) Math.ceil(remaining / 1000.0);
    }

    public void forceCombatTag(Player player) {
        addCombatTag(player);
    }

    public void removeCombatTagForce(Player player) {
        removeCombatTag(player);
    }

    // Reload config
    public void reloadPluginConfig() {
        reloadConfig();
        loadBlockedCommands();
    }
}