package com.myplugin.item;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.List;

public class CaptureBallItem {

    public static final NamespacedKey KEY_CAPTURE_BALL = new NamespacedKey("myplugin", "capture_ball");
    public static final NamespacedKey KEY_MOB_DATA     = new NamespacedKey("myplugin", "mob_data");
    public static final NamespacedKey KEY_MOB_TYPE     = new NamespacedKey("myplugin", "mob_type");

    /**
     * Cria uma Pokebola vazia.
     */
    public static ItemStack createEmpty() {
        ItemStack item = new ItemStack(Material.ENDER_PEARL);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName("§5§lPokebola");
        meta.setLore(List.of(
            "§7Clique direito em um mob pacifico para capturar.",
            "§7Clique direito no ar para soltar o mob capturado."
        ));
        meta.getPersistentDataContainer().set(KEY_CAPTURE_BALL, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public static boolean isCaptureBall(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer()
                .has(KEY_CAPTURE_BALL, PersistentDataType.BYTE);
    }

    public static boolean hasMob(ItemStack item) {
        if (!isCaptureBall(item)) return false;
        return item.getItemMeta().getPersistentDataContainer()
                .has(KEY_MOB_DATA, PersistentDataType.STRING);
    }

    /**
     * Recipe:
     *   _ P _
     *   P S P   (P = Ender Pearl, S = Slime Ball)  ->  1 Pokebola
     *   _ P _
     */
    public static void registerRecipe(Plugin plugin) {
        NamespacedKey key = new NamespacedKey(plugin, "capture_ball_recipe");
        ShapedRecipe recipe = new ShapedRecipe(key, createEmpty());
        recipe.shape(
            " P ",
            "PSP",
            " P "
        );
        recipe.setIngredient('P', Material.ENDER_PEARL);
        recipe.setIngredient('S', Material.SLIME_BALL);
        plugin.getServer().addRecipe(recipe);
    }
}
