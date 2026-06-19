package com.modforge.cloudrunner;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

public final class CloudrunnerBootsPlugin extends JavaPlugin implements Listener, CommandExecutor {
    private static final long LEAP_COOLDOWN_MS = 2_800;
    private static final long SAFE_LANDING_WINDOW_MS = 4_000;

    private NamespacedKey bootsKey;
    private NamespacedKey recipeKey;
    private final Map<UUID, Long> leapCooldowns = new HashMap<>();
    private final Map<UUID, Long> safeLandingUntil = new HashMap<>();
    private final Map<UUID, Integer> airCharges = new HashMap<>();

    @Override
    public void onEnable() {
        bootsKey = new NamespacedKey(this, "cloudrunner_boots");
        recipeKey = new NamespacedKey(this, "cloudrunner_boots_recipe");

        Bukkit.getPluginManager().registerEvents(this, this);
        registerRecipe();

        if (getCommand("cloudrunner") != null) {
            getCommand("cloudrunner").setExecutor(this);
        }
    }

    @Override
    public void onDisable() {
        leapCooldowns.clear();
        safeLandingUntil.clear();
        airCharges.clear();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can receive Cloudrunner Boots.");
            return true;
        }

        player.getInventory().addItem(createBoots());
        player.sendMessage(ChatColor.AQUA + "Cloudrunner Boots added to your inventory.");
        return true;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || !event.getAction().isRightClick()) {
            return;
        }

        Player player = event.getPlayer();
        if (!isWearingCloudrunners(player)) {
            return;
        }

        event.setCancelled(true);
        long now = System.currentTimeMillis();
        long lastLeap = leapCooldowns.getOrDefault(player.getUniqueId(), 0L);
        long remaining = LEAP_COOLDOWN_MS - (now - lastLeap);

        if (remaining > 0) {
            player.sendActionBar(ChatColor.RED + "Cloudrunner recharge: " + String.format("%.1f", remaining / 1000.0) + "s");
            return;
        }

        int charges = airCharges.getOrDefault(player.getUniqueId(), 1);
        if (!player.isOnGround() && charges <= 0) {
            player.sendActionBar(ChatColor.RED + "Touch ground to recover your air leap.");
            return;
        }

        if (!player.isOnGround()) {
            airCharges.put(player.getUniqueId(), charges - 1);
        }

        leapCooldowns.put(player.getUniqueId(), now);
        safeLandingUntil.put(player.getUniqueId(), now + SAFE_LANDING_WINDOW_MS);

        Vector direction = player.getLocation().getDirection().normalize();
        Vector velocity = direction.multiply(1.05).setY(player.isOnGround() ? 0.85 : 0.72);
        player.setVelocity(velocity);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_PHANTOM_FLAP, 0.85f, 1.55f);
        player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation().add(0, 0.25, 0), 32, 0.25, 0.1, 0.25, 0.04);
        player.getWorld().spawnParticle(Particle.END_ROD, player.getLocation().add(0, 0.3, 0), 16, 0.2, 0.1, 0.2, 0.02);
        player.sendActionBar(ChatColor.AQUA + "Cloudrunner leap!");
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (player.isOnGround()) {
            airCharges.put(player.getUniqueId(), 1);
        }
    }

    @EventHandler
    public void onFallDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }

        if (event.getCause() != EntityDamageEvent.DamageCause.FALL) {
            return;
        }

        Long safeUntil = safeLandingUntil.remove(player.getUniqueId());
        if (safeUntil != null && safeUntil >= System.currentTimeMillis() && isWearingCloudrunners(player)) {
            event.setCancelled(true);
            player.getWorld().playSound(player.getLocation(), Sound.BLOCK_WOOL_FALL, 0.9f, 1.6f);
            player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation(), 36, 0.45, 0.1, 0.45, 0.03);
            player.sendActionBar(ChatColor.AQUA + "Cloudrunner landing cushioned.");
        }
    }

    private void registerRecipe() {
        ShapedRecipe recipe = new ShapedRecipe(recipeKey, createBoots());
        recipe.shape("F F", "D D", "B B");
        recipe.setIngredient('F', Material.FEATHER);
        recipe.setIngredient('D', Material.DIAMOND);
        recipe.setIngredient('B', Material.BREEZE_ROD);
        Bukkit.addRecipe(recipe);
    }

    private ItemStack createBoots() {
        ItemStack item = new ItemStack(Material.DIAMOND_BOOTS);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.AQUA + "" + ChatColor.BOLD + "Cloudrunner Boots");
        meta.setLore(java.util.List.of(
                ChatColor.GRAY + "Wear and right-click to leap through the air.",
                ChatColor.GRAY + "One air leap before touching ground again.",
                ChatColor.GRAY + "Recent leaps cushion fall damage.",
                ChatColor.DARK_GRAY + "Craftable ModForge gear"));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        meta.getPersistentDataContainer().set(bootsKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isWearingCloudrunners(Player player) {
        ItemStack boots = player.getInventory().getBoots();
        if (boots == null || boots.getType() != Material.DIAMOND_BOOTS || !boots.hasItemMeta()) {
            return false;
        }

        Byte marker = boots.getItemMeta().getPersistentDataContainer().get(bootsKey, PersistentDataType.BYTE);
        return marker != null && marker == (byte) 1;
    }
}
