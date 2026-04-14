package com.myplugin.listener;

import com.myplugin.Main;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.BrewingStand;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.BrewerInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

/**
 * Adiciona uma "fase extra" na mesa de alquimia:
 * Coloque Prismarine Crystal no slot de ingrediente enquanto
 * ha pocoes nas garrafas -> apos 20 segundos (com animacao),
 * a duracao das pocoes validas
 * e multiplicada por 5 (minimo 30min, maximo 60min).
 */
public class BrewingListener implements Listener {

    // Duracao alvo: minimo 30 min (36000 ticks), maximo 60 min (72000 ticks)
    private static final int MIN_DURATION = 36000;
    private static final int MAX_DURATION = 72000;
     private static final int BREW_DELAY   = 400; // 20 segundos

    private final Main plugin;
     private final Map<Location, BukkitTask> activeBrews = new HashMap<>();

    public BrewingListener(Main plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory() instanceof BrewerInventory)) return;

        // O slot de ingrediente da mesa de alquimia rejeita itens fora das receitas vanilla.
        // Forcamos a insercao de Prismarine Crystals para habilitar a fase extra.
        if (handlePrismarineInsert(event)) {
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!(event.getInventory().getHolder() instanceof BrewingStand stand)) return;
                checkBrewState(stand.getBlock().getLocation(), (BrewerInventory) event.getInventory());
            });
            return;
        }

        // Roda no proximo tick para ler o estado atualizado do inventario
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!(event.getInventory().getHolder() instanceof BrewingStand stand)) return;
            checkBrewState(stand.getBlock().getLocation(), (BrewerInventory) event.getInventory());
        });
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getInventory() instanceof BrewerInventory brewer)) return;

        // raw slot 3 = slot de ingrediente da mesa de alquimia
        if (!event.getRawSlots().contains(3)) return;
        if (event.getOldCursor() == null || event.getOldCursor().getType() != Material.PRISMARINE_CRYSTALS) return;

        event.setCancelled(true);

        ItemStack ingredient = brewer.getIngredient();
        int current = ingredient == null ? 0 : ingredient.getAmount();
        int canAdd = 64 - current;
        if (canAdd <= 0) return;

        int toAdd = Math.min(canAdd, event.getOldCursor().getAmount());
        if (toAdd <= 0) return;

        if (ingredient == null || ingredient.getType().isAir()) {
            brewer.setIngredient(new ItemStack(Material.PRISMARINE_CRYSTALS, toAdd));
        } else if (ingredient.getType() == Material.PRISMARINE_CRYSTALS) {
            ingredient.setAmount(current + toAdd);
            brewer.setIngredient(ingredient);
        }

        int remaining = event.getOldCursor().getAmount() - toAdd;
        event.getWhoClicked().setItemOnCursor(remaining > 0
                ? new ItemStack(Material.PRISMARINE_CRYSTALS, remaining)
                : null);

        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!(event.getInventory().getHolder() instanceof BrewingStand stand)) return;
            checkBrewState(stand.getBlock().getLocation(), brewer);
        });
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getInventory() instanceof BrewerInventory)) return;
        if (!(event.getInventory().getHolder() instanceof BrewingStand stand)) return;

        // Continua mesmo com a GUI fechada, mas ajusta/cancela conforme estado real.
        plugin.getServer().getScheduler().runTask(plugin, () ->
            checkBrewState(stand.getBlock().getLocation(), (BrewerInventory) event.getInventory())
        );
    }

    private void checkBrewState(Location loc, BrewerInventory inv) {
        boolean canBrew = hasPrismarineCrystal(inv) && hasExtendablePotion(inv);
        boolean running = activeBrews.containsKey(loc);

        if (canBrew && !running) {
            startBrewProcess(loc);
        } else if (!canBrew && running) {
            stopBrewProcess(loc, true);
        }
    }

    private void startBrewProcess(Location loc) {
        if (activeBrews.containsKey(loc)) return;
        if (!(loc.getBlock().getState() instanceof BrewingStand stand)) return;

        setBrewingTime(stand, BREW_DELAY);

        final int[] remaining = {BREW_DELAY};
        BukkitTask task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!(loc.getBlock().getState() instanceof BrewingStand currentStand)) {
                stopBrewProcess(loc, false);
                return;
            }

            BrewerInventory inv = currentStand.getInventory();
            if (!hasPrismarineCrystal(inv) || !hasExtendablePotion(inv)) {
                stopBrewProcess(loc, true);
                return;
            }

            remaining[0]--;
            setBrewingTime(currentStand, Math.max(remaining[0], 0));

            if (remaining[0] > 0) return;

            boolean changed = applyPotionExtension(inv);
            if (changed) {
                consumeOneCrystal(inv);
                loc.getWorld().playSound(loc.clone().add(0.5, 0.5, 0.5),
                        Sound.BLOCK_BREWING_STAND_BREW, 1.0f, 1.0f);
            }

            stopBrewProcess(loc, true);
        }, 1L, 1L);

        activeBrews.put(loc, task);
    }

    private void stopBrewProcess(Location loc, boolean resetBrewingTime) {
        BukkitTask task = activeBrews.remove(loc);
        if (task != null) task.cancel();

        if (!resetBrewingTime) return;
        if (!(loc.getBlock().getState() instanceof BrewingStand stand)) return;
        setBrewingTime(stand, 0);
    }

    private void setBrewingTime(BrewingStand stand, int ticks) {
        stand.setBrewingTime(Math.max(ticks, 0));
        stand.update(true, false);
    }

    private void consumeOneCrystal(BrewerInventory inv) {
        ItemStack ingredient = inv.getIngredient();
        if (ingredient == null || ingredient.getType() != Material.PRISMARINE_CRYSTALS) return;

        if (ingredient.getAmount() > 1) {
            ingredient.setAmount(ingredient.getAmount() - 1);
            inv.setIngredient(ingredient);
        } else {
            inv.setIngredient(null);
        }
    }

    private boolean applyPotionExtension(BrewerInventory inv) {
        boolean changed = false;
        for (int i = 0; i < 3; i++) {
            ItemStack item = inv.getItem(i);
            if (item == null || !(item.getItemMeta() instanceof PotionMeta)) continue;
            if (extendPotionDuration(item)) {
                inv.setItem(i, item);
                changed = true;
            }
        }
        return changed;
    }

    private boolean hasExtendablePotion(BrewerInventory inv) {
        for (int i = 0; i < 3; i++) {
            ItemStack item = inv.getItem(i);
            if (item == null || !(item.getItemMeta() instanceof PotionMeta)) continue;
            if (canExtend(item)) return true;
        }
        return false;
    }

    private boolean canExtend(ItemStack item) {
        if (!(item.getItemMeta() instanceof PotionMeta meta)) return false;

        Map<PotionEffectType, PotionEffect> effectMap = buildEffectMap(meta);
        if (effectMap.isEmpty()) return false;

        for (PotionEffect effect : effectMap.values()) {
            if (effect.getType().isInstant()) continue;
            int extended = Math.max(MIN_DURATION, Math.min(effect.getDuration() * 5, MAX_DURATION));
            if (extended != effect.getDuration()) return true;
        }
        return false;
    }

    /**
     * Multiplica a duracao de cada efeito por 5.
     * Minimo: 30 min (36000 ticks) | Maximo: 60 min (72000 ticks)
     */
    private boolean extendPotionDuration(ItemStack item) {
        PotionMeta meta = (PotionMeta) item.getItemMeta();
        if (meta == null) return false;

        // Junta efeitos base + efeitos custom (custom sobrescreve base do mesmo tipo)
        Map<PotionEffectType, PotionEffect> effectMap = buildEffectMap(meta);

        if (effectMap.isEmpty()) return false;

        meta.clearCustomEffects();
        boolean changed = false;

        for (PotionEffect effect : effectMap.values()) {
            if (effect.getType().isInstant()) continue;

            int extended = Math.max(MIN_DURATION, Math.min(effect.getDuration() * 5, MAX_DURATION));
            if (extended != effect.getDuration()) changed = true;
            meta.addCustomEffect(new PotionEffect(
                    effect.getType(),
                    extended,
                    effect.getAmplifier(),
                    effect.isAmbient(),
                    effect.hasParticles(),
                    effect.hasIcon()
            ), true);
        }

        if (!changed) return false;

        // Evita duplicidade no tooltip (ex.: 8:00 + 1:00:00 do mesmo efeito).
        meta.setBasePotionType(PotionType.AWKWARD);

        item.setItemMeta(meta);
        return true;
    }

    private Map<PotionEffectType, PotionEffect> buildEffectMap(PotionMeta meta) {
        Map<PotionEffectType, PotionEffect> effectMap = new LinkedHashMap<>();

        PotionType base = meta.getBasePotionType();
        if (base != null) {
            for (PotionEffect effect : base.getPotionEffects()) {
                effectMap.put(effect.getType(), effect);
            }
        }
        for (PotionEffect effect : meta.getCustomEffects()) {
            effectMap.put(effect.getType(), effect);
        }

        return effectMap;
    }

    private boolean hasPrismarineCrystal(BrewerInventory inv) {
        ItemStack ing = inv.getIngredient();
        return ing != null && ing.getType() == Material.PRISMARINE_CRYSTALS;
    }

    private boolean handlePrismarineInsert(InventoryClickEvent event) {
        // raw slot 3 = slot de ingrediente no top inventory (mesa de alquimia)
        if (event.getRawSlot() != 3) {
            // Shift-click do inventario do jogador para a mesa
            if (!event.isShiftClick()) return false;
            Inventory clicked = event.getClickedInventory();
            if (clicked == null || clicked.equals(event.getView().getTopInventory())) return false;

            ItemStack moving = event.getCurrentItem();
            if (moving == null || moving.getType() != Material.PRISMARINE_CRYSTALS) return false;

            BrewerInventory brewer = (BrewerInventory) event.getInventory();
            ItemStack ingredient = brewer.getIngredient();
            if (ingredient != null && ingredient.getType() != Material.PRISMARINE_CRYSTALS && !ingredient.getType().isAir()) {
                return false;
            }

            event.setCancelled(true);

            int current = ingredient == null ? 0 : ingredient.getAmount();
            int canAdd = 64 - current;
            if (canAdd <= 0) return true;

            int toAdd = Math.min(canAdd, moving.getAmount());
            if (ingredient == null || ingredient.getType().isAir()) {
                brewer.setIngredient(new ItemStack(Material.PRISMARINE_CRYSTALS, toAdd));
            } else {
                ingredient.setAmount(current + toAdd);
                brewer.setIngredient(ingredient);
            }

            int remaining = moving.getAmount() - toAdd;
            if (remaining <= 0) {
                event.setCurrentItem(null);
            } else {
                moving.setAmount(remaining);
                event.setCurrentItem(moving);
            }

            return true;
        }

        ItemStack cursor = event.getCursor();
        if (cursor == null || cursor.getType() != Material.PRISMARINE_CRYSTALS) return false;

        BrewerInventory brewer = (BrewerInventory) event.getInventory();
        ItemStack ingredient = brewer.getIngredient();
        if (ingredient != null && ingredient.getType() != Material.PRISMARINE_CRYSTALS && !ingredient.getType().isAir()) {
            return false;
        }

        event.setCancelled(true);

        int current = ingredient == null ? 0 : ingredient.getAmount();
        int canAdd = 64 - current;
        if (canAdd <= 0) return true;

        int toAdd = Math.min(canAdd, cursor.getAmount());
        if (ingredient == null || ingredient.getType().isAir()) {
            brewer.setIngredient(new ItemStack(Material.PRISMARINE_CRYSTALS, toAdd));
        } else {
            ingredient.setAmount(current + toAdd);
            brewer.setIngredient(ingredient);
        }

        int remaining = cursor.getAmount() - toAdd;
        event.setCursor(remaining > 0 ? new ItemStack(Material.PRISMARINE_CRYSTALS, remaining) : null);

        return true;
    }
}
