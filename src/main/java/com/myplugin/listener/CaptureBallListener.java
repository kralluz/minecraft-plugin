package com.myplugin.listener;

import com.myplugin.Main;
import com.myplugin.item.CaptureBallItem;
import com.myplugin.util.MobSerializer;
import org.bukkit.entity.*;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerTeleportEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.block.Action;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class CaptureBallListener implements Listener {

    private static final long RELEASE_GUARD_MS = 300L;
    private static final long TELEPORT_GUARD_MS = 1500L;

    private final Main plugin;
    private final Map<UUID, Long> recentCaptures = new HashMap<>();
    private final Map<UUID, Long> recentUses = new HashMap<>();

    public CaptureBallListener(Main plugin) {
        this.plugin = plugin;
    }

    // --- Capturar mob (clique direito no mob) ---
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;

        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();

        if (!CaptureBallItem.isCaptureBall(item)) return;

        recentUses.put(player.getUniqueId(), System.currentTimeMillis());

        event.setCancelled(true);

        if (CaptureBallItem.hasMob(item)) {
            player.sendMessage("§cEsta Pokebola ja contem um mob! Solte-o primeiro.");
            return;
        }

        Entity target = event.getRightClicked();

        if (!isCapturable(target)) {
            player.sendMessage("§cEste mob nao pode ser capturado!");
            return;
        }

        LivingEntity mob = (LivingEntity) target;
        String serialized = MobSerializer.serialize(mob);
        String displayName = mob.getCustomName() != null ? mob.getCustomName()
                : capitalize(mob.getType().name().replace("_", " ").toLowerCase());

        ItemStack filledBall = item.clone();
        filledBall.setAmount(1);

        ItemMeta meta = filledBall.getItemMeta();
        meta.setDisplayName("§5§lPokebola §7[" + displayName + "]");
        meta.setLore(List.of(
            "§eMob capturado: §f" + displayName,
            "§7Clique direito no ar para soltar."
        ));
        meta.getPersistentDataContainer().set(CaptureBallItem.KEY_MOB_DATA, PersistentDataType.STRING, serialized);
        meta.getPersistentDataContainer().set(CaptureBallItem.KEY_MOB_TYPE, PersistentDataType.STRING, mob.getType().name());
        filledBall.setItemMeta(meta);

        // Se a pilha tiver mais de 1 pokebola, separa uma unica unidade preenchida.
        if (item.getAmount() > 1) {
            item.setAmount(item.getAmount() - 1);
            Map<Integer, ItemStack> leftovers = player.getInventory().addItem(filledBall);
            if (!leftovers.isEmpty()) {
                leftovers.values().forEach(left ->
                        player.getWorld().dropItemNaturally(player.getLocation(), left));
                player.sendMessage("§eInventario cheio: Pokebola cheia dropada no chao.");
            }
        } else {
            item.setItemMeta(meta);
        }

        mob.remove();
        recentCaptures.put(player.getUniqueId(), System.currentTimeMillis());
        player.sendMessage("§a" + displayName + " foi capturado!");
    }

    // --- Soltar mob (clique direito no ar) ou cancelar lancamento da perola ---
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        EquipmentSlot hand = event.getHand();
        if (hand == null || hand != EquipmentSlot.HAND) return;

        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        ItemStack item = event.getItem();
        if (item == null || !CaptureBallItem.isCaptureBall(item)) return;

        recentUses.put(event.getPlayer().getUniqueId(), System.currentTimeMillis());

        Long capturedAt = recentCaptures.get(event.getPlayer().getUniqueId());
        if (capturedAt != null && (System.currentTimeMillis() - capturedAt) < RELEASE_GUARD_MS) {
            return;
        }

        // Sempre cancela o uso do item (impede lancamento da perola do end)
        event.setUseItemInHand(Event.Result.DENY);

        if (!CaptureBallItem.hasMob(item)) return;

        // Tem mob: cancela tudo e solta
        event.setCancelled(true);
        releaseMob(event.getPlayer(), item);
    }

    private void releaseMob(Player player, ItemStack item) {
        String mobData = item.getItemMeta().getPersistentDataContainer()
                .get(CaptureBallItem.KEY_MOB_DATA, PersistentDataType.STRING);

        if (mobData == null) {
            player.sendMessage("§cErro: dados do mob corrompidos.");
            return;
        }

        // Solta o mob em uma posicao segura, acima do solo e fora de blocos solidos.
        LivingEntity spawned = MobSerializer.deserialize(
            findSafeReleaseLocation(player),
                mobData
        );

        if (spawned == null) {
            player.sendMessage("§cErro ao soltar o mob.");
            return;
        }

        // Consome a Pokebola
        if (item.getAmount() > 1) {
            item.setAmount(item.getAmount() - 1);
        } else {
            player.getInventory().setItemInMainHand(null);
        }

        String name = spawned.getCustomName() != null ? spawned.getCustomName()
                : capitalize(spawned.getType().name().replace("_", " ").toLowerCase());
        player.sendMessage("§a" + name + " foi solto!");
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onProjectileLaunch(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof EnderPearl pearl)) return;
        if (!(pearl.getShooter() instanceof Player player)) return;

        ItemStack main = player.getInventory().getItemInMainHand();
        ItemStack off = player.getInventory().getItemInOffHand();
        if (!CaptureBallItem.isCaptureBall(main) && !CaptureBallItem.isCaptureBall(off)) return;

        Long usedAt = recentUses.get(player.getUniqueId());
        if (usedAt == null || (System.currentTimeMillis() - usedAt) > TELEPORT_GUARD_MS) return;

        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        if (event.getCause() != PlayerTeleportEvent.TeleportCause.ENDER_PEARL) return;

        Player player = event.getPlayer();
        Long usedAt = recentUses.get(player.getUniqueId());
        if (usedAt == null || (System.currentTimeMillis() - usedAt) > TELEPORT_GUARD_MS) return;

        ItemStack main = player.getInventory().getItemInMainHand();
        ItemStack off = player.getInventory().getItemInOffHand();
        if (!CaptureBallItem.isCaptureBall(main) && !CaptureBallItem.isCaptureBall(off)) return;

        event.setCancelled(true);
    }

    private org.bukkit.Location findSafeReleaseLocation(Player player) {
        org.bukkit.Location base = player.getLocation().add(player.getLocation().getDirection().multiply(2.0));
        base.setY(base.getY() + 1.0);

        org.bukkit.World world = base.getWorld();
        if (world == null) return player.getLocation().add(0, 1, 0);

        int x = base.getBlockX();
        int z = base.getBlockZ();
        int y = Math.max(base.getBlockY(), world.getHighestBlockYAt(x, z));

        org.bukkit.Location candidate = new org.bukkit.Location(world, x + 0.5, y + 1.0, z + 0.5);

        // Sobe alguns blocos se ainda estiver colidindo com bloco solido.
        for (int i = 0; i < 4; i++) {
            if (candidate.getBlock().isPassable() && candidate.clone().add(0, 1, 0).getBlock().isPassable()) {
                return candidate;
            }
            candidate.add(0, 1, 0);
        }

        return player.getLocation().add(0, 1, 0);
    }

    /**
     * Pode capturar: qualquer entidade viva que NAO seja um mob hostil ou jogador.
     */
    private boolean isCapturable(Entity entity) {
        if (!(entity instanceof LivingEntity)) return false;
        if (entity instanceof Player) return false;
        if (entity instanceof Monster) return false;   // Zumbis, esqueletos, creepers, etc.
        if (entity instanceof Ghast) return false;
        if (entity instanceof Slime) return false;
        if (entity instanceof Phantom) return false;
        return true;
    }

    private String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
