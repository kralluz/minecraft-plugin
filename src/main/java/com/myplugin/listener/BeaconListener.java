package com.myplugin.listener;

import com.destroystokyo.paper.event.block.BeaconEffectEvent;
import com.myplugin.Main;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Beacon;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.potion.PotionEffect;

import java.util.HashMap;
import java.util.Map;

/**
 * Sobrescreve o range do beacon baseado no material e no numero de camadas.
 *
 * Formula: range = (camadas * 10 + 10) * multiplicadorMaterial
 *
 * Multiplicadores:
 *   Iron     x1.0  -> 4 camadas = 50 blocos  (igual vanilla)
 *   Gold     x1.5  -> 4 camadas = 75 blocos
 *   Diamond  x2.0  -> 4 camadas = 100 blocos
 *   Emerald  x2.5  -> 4 camadas = 125 blocos
 *   Netherite x3.0 -> 4 camadas = 150 blocos
 *
 * Suporta ate 10 camadas. Exemplo com Netherite:
 *   8 camadas = (80 + 10) * 3.0 = 270 blocos
 */
public class BeaconListener implements Listener {

    private static final int MAX_LAYERS    = 10;
    private static final long PROCESS_INTERVAL_MS = 4500L; // 4.5s para nao duplicar no mesmo ciclo

    private final Main plugin;
    // Controla quando cada beacon foi processado pela ultima vez
    private final Map<Location, Long> lastProcessed = new HashMap<>();

    public BeaconListener(Main plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBeaconEffect(BeaconEffectEvent event) {
        Location beaconLoc = event.getBlock().getLocation();
        long now = System.currentTimeMillis();

        // Cancela o efeito vanilla sempre
        event.setCancelled(true);

        // Processa apenas uma vez por ciclo de ~4 segundos
        if (now - lastProcessed.getOrDefault(beaconLoc, 0L) < PROCESS_INTERVAL_MS) return;
        lastProcessed.put(beaconLoc, now);

        if (!(event.getBlock().getState() instanceof Beacon beacon)) return;

        PotionEffect primary   = beacon.getPrimaryEffect();
        PotionEffect secondary = beacon.getSecondaryEffect();

        if (primary == null) return;

        PyramidInfo info = analyzePyramid(event.getBlock());
        if (info.layers == 0) return;

        double range       = calculateRange(info.layers, info.material);
        int    duration    = 240; // 12 segundos (reaplica a cada ~4s, nunca expira na pratica)
        int    primaryAmp  = info.layers >= 4 ? Math.max(primary.getAmplifier(), 1) : primary.getAmplifier();

        World world = event.getBlock().getWorld();
        double rangeSquared = range * range;

        for (Player player : world.getPlayers()) {
            if (player.getLocation().distanceSquared(beaconLoc) <= rangeSquared) {
                player.addPotionEffect(new PotionEffect(primary.getType(), duration, primaryAmp, true, true, true));
                if (secondary != null) {
                    player.addPotionEffect(new PotionEffect(secondary.getType(), duration, secondary.getAmplifier(), true, true, true));
                }
            }
        }
    }

    /**
     * range = (camadas * 10 + 10) * multiplicadorMaterial
     * Com ferro e 4 camadas: (40 + 10) * 1.0 = 50 (igual vanilla)
     */
    private double calculateRange(int layers, Material material) {
        double multiplier = switch (material) {
            case IRON_BLOCK      -> 1.0;
            case GOLD_BLOCK      -> 1.5;
            case DIAMOND_BLOCK   -> 2.0;
            case EMERALD_BLOCK   -> 2.5;
            case NETHERITE_BLOCK -> 3.0;
            default              -> 1.0;
        };
        return (layers * 10.0 + 10.0) * multiplier;
    }

    /**
     * Varre as camadas da piramide abaixo do beacon.
     * Camada N esta em Y = beaconY - N, cobrindo um quadrado (2N+1) x (2N+1).
     */
    private PyramidInfo analyzePyramid(Block beacon) {
        Map<Material, Integer> counts = new HashMap<>();
        int completeLayers = 0;

        for (int layer = 1; layer <= MAX_LAYERS; layer++) {
            int y = beacon.getY() - layer;
            int x0 = beacon.getX() - layer;
            int x1 = beacon.getX() + layer;
            int z0 = beacon.getZ() - layer;
            int z1 = beacon.getZ() + layer;

            boolean layerComplete = true;
            outer:
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    Block block = beacon.getWorld().getBlockAt(x, y, z);
                    if (!isBeaconMaterial(block.getType())) {
                        layerComplete = false;
                        break outer;
                    }
                    counts.merge(block.getType(), 1, Integer::sum);
                }
            }

            if (!layerComplete) break;
            completeLayers++;
        }

        // Material dominante (o mais usado na piramide)
        Material dominant = counts.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse(Material.IRON_BLOCK);

        return new PyramidInfo(completeLayers, dominant);
    }

    private boolean isBeaconMaterial(Material m) {
        return m == Material.IRON_BLOCK
            || m == Material.GOLD_BLOCK
            || m == Material.DIAMOND_BLOCK
            || m == Material.EMERALD_BLOCK
            || m == Material.NETHERITE_BLOCK;
    }

    private record PyramidInfo(int layers, Material material) {}
}
