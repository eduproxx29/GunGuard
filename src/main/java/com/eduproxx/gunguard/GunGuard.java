package com.eduproxx.gunguard;

import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.*;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

public class GunGuard extends JavaPlugin implements Listener {

    private static final long SHOT_COOLDOWN_MS = 900L; // 0.9s entre disparos
    private static final double BULLET_DAMAGE = 9.0;   // 4.5 corazones base
    private static final double BULLET_SPEED = 4.2;

    private NamespacedKey gunKey;
    private NamespacedKey bulletKey;
    private final Map<UUID, Long> cooldowns = new HashMap<>();

    @Override
    public void onEnable() {
        gunKey = new NamespacedKey(this, "gunguard_gun");
        bulletKey = new NamespacedKey(this, "gunguard_bullet");

        registerRecipes();
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("GunGuard 1.0 activado correctamente.");
    }

    private void registerRecipes() {
        // Receta de la Pistola: Ballesta + Pólvora + Hierro
        ShapedRecipe gunRecipe = new ShapedRecipe(new NamespacedKey(this, "gun_recipe"), createGunItem());
        gunRecipe.shape("III", "GCP", "  I");
        gunRecipe.setIngredient('I', Material.IRON_INGOT);
        gunRecipe.setIngredient('C', Material.CROSSBOW);
        gunRecipe.setIngredient('G', Material.GUNPOWDER);
        gunRecipe.setIngredient('P', Material.IRON_INGOT);
        Bukkit.addRecipe(gunRecipe);

        // Receta de Balas (x4): 1 Flecha + 1 Roca (Cobblestone)
        ShapelessRecipe bulletCobble = new ShapelessRecipe(new NamespacedKey(this, "bullet_cobble_recipe"), createBulletItem(4));
        bulletCobble.addIngredient(Material.ARROW);
        bulletCobble.addIngredient(Material.COBBLESTONE);
        Bukkit.addRecipe(bulletCobble);

        // Receta de Balas (x4): 1 Flecha + 1 Piedra (Stone)
        ShapelessRecipe bulletStone = new ShapelessRecipe(new NamespacedKey(this, "bullet_stone_recipe"), createBulletItem(4));
        bulletStone.addIngredient(Material.ARROW);
        bulletStone.addIngredient(Material.STONE);
        Bukkit.addRecipe(bulletStone);
    }

    private ItemStack createGunItem() {
        ItemStack gun = new ItemStack(Material.CROSSBOW);
        ItemMeta meta = gun.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "Pistola");
        meta.setLore(List.of(
                ChatColor.GRAY + "Clic derecho para disparar.",
                ChatColor.YELLOW + "Consume: 1 Bala + 1 Pólvora por disparo."
        ));
        meta.getPersistentDataContainer().set(gunKey, PersistentDataType.BYTE, (byte) 1);
        gun.setItemMeta(meta);
        return gun;
    }

    private ItemStack createBulletItem(int amount) {
        ItemStack bullet = new ItemStack(Material.IRON_NUGGET, amount);
        ItemMeta meta = bullet.getItemMeta();
        meta.setDisplayName(ChatColor.WHITE + "Bala");
        meta.setLore(List.of(
                ChatColor.GRAY + "Munición para la Pistola."
        ));
        meta.getPersistentDataContainer().set(bulletKey, PersistentDataType.BYTE, (byte) 1);
        bullet.setItemMeta(meta);
        return bullet;
    }

    @EventHandler
    public void onShoot(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        ItemStack hand = event.getItem();
        if (!isGun(hand)) return;

        event.setCancelled(true);
        Player player = event.getPlayer();

        // Cooldown
        long now = System.currentTimeMillis();
        long last = cooldowns.getOrDefault(player.getUniqueId(), 0L);
        if (now - last < SHOT_COOLDOWN_MS) return;

        // Verificar munición (si no está en Creativo)
        if (player.getGameMode() != GameMode.CREATIVE) {
            int bulletSlot = findBulletSlot(player.getInventory());
            int powderSlot = player.getInventory().first(Material.GUNPOWDER);

            if (bulletSlot == -1 || powderSlot == -1) {
                String missing = (bulletSlot == -1 && powderSlot == -1)
                        ? "Bala y Pólvora"
                        : (bulletSlot == -1 ? "Bala" : "Pólvora");
                player.playSound(player.getLocation(), Sound.BLOCK_DISPENSER_FAIL, 1.0f, 1.2f);
                player.spigot().sendMessage(ChatMessageType.ACTION_BAR,
                        new TextComponent(ChatColor.RED + "¡Te falta " + missing + " en el inventario!"));
                return;
            }

            consumeOne(player.getInventory(), bulletSlot);
            consumeOne(player.getInventory(), powderSlot);
        }

        cooldowns.put(player.getUniqueId(), now);

        // Disparar proyectil rápido
        Location eye = player.getEyeLocation();
        Arrow bullet = player.launchProjectile(Arrow.class);
        bullet.setVelocity(eye.getDirection().normalize().multiply(BULLET_SPEED));
        bullet.setDamage(BULLET_DAMAGE);
        bullet.setPickupStatus(Arrow.PickupStatus.DISALLOWED);
        bullet.setCritical(true);

        // Efectos de sonido y humo en el cañón
        Location muzzle = eye.clone().add(eye.getDirection().normalize().multiply(0.8));
        player.getWorld().spawnParticle(Particle.SMOKE, muzzle, 8, 0.08, 0.08, 0.08, 0.02);
        player.getWorld().spawnParticle(Particle.FLAME, muzzle, 3, 0.03, 0.03, 0.03, 0.01);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.8f);
    }

    private boolean isGun(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer()
                .getOrDefault(gunKey, PersistentDataType.BYTE, (byte) 0) == 1;
    }

    private boolean isBullet(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer()
                .getOrDefault(bulletKey, PersistentDataType.BYTE, (byte) 0) == 1;
    }

    private int findBulletSlot(PlayerInventory inv) {
        ItemStack[] contents = inv.getContents();
        for (int i = 0; i < contents.length; i++) {
            if (isBullet(contents[i])) return i;
        }
        return -1;
    }

    private void consumeOne(PlayerInventory inv, int slot) {
        ItemStack item = inv.getItem(slot);
        if (item == null) return;
        if (item.getAmount() > 1) {
            item.setAmount(item.getAmount() - 1);
        } else {
            inv.setItem(slot, null);
        }
    }
}
