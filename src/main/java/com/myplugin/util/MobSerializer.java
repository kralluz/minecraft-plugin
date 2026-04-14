package com.myplugin.util;

import org.bukkit.DyeColor;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.*;

import java.util.HashMap;
import java.util.Map;

/**
 * Serializa e desserializa dados basicos de mobs para armazenamento no PDC da Pokebola.
 * Formato: linhas "chave=valor" separadas por \n
 */
public class MobSerializer {

    public static String serialize(LivingEntity entity) {
        StringBuilder sb = new StringBuilder();

        put(sb, "type", entity.getType().name());
        put(sb, "health", String.valueOf(entity.getHealth()));

        AttributeInstance maxHp = entity.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        if (maxHp != null) put(sb, "maxHealth", String.valueOf(maxHp.getBaseValue()));

        if (entity.getCustomName() != null) {
            put(sb, "customName", entity.getCustomName());
        }

        if (entity instanceof Ageable ageable) {
            put(sb, "baby", String.valueOf(!ageable.isAdult()));
        }
        if (entity instanceof Sheep sheep) {
            if (sheep.getColor() != null) put(sb, "woolColor", sheep.getColor().name());
            put(sb, "sheared", String.valueOf(sheep.isSheared()));
        }
        if (entity instanceof Horse horse) {
            put(sb, "horseColor", horse.getColor().name());
            put(sb, "horseStyle", horse.getStyle().name());
            put(sb, "tamed", String.valueOf(horse.isTamed()));
        }
        if (entity instanceof Cat cat) {
            put(sb, "catType", cat.getCatType().name());
            put(sb, "tamed", String.valueOf(cat.isTamed()));
            if (cat.getCollarColor() != null) put(sb, "collarColor", cat.getCollarColor().name());
        }
        if (entity instanceof Wolf wolf) {
            put(sb, "tamed", String.valueOf(wolf.isTamed()));
            if (wolf.getCollarColor() != null) put(sb, "collarColor", wolf.getCollarColor().name());
        }
        if (entity instanceof Villager villager) {
            put(sb, "profession", villager.getProfession().name());
            put(sb, "villagerType", villager.getVillagerType().name());
            put(sb, "villagerLevel", String.valueOf(villager.getVillagerLevel()));
        }

        return sb.toString();
    }

    private static void put(StringBuilder sb, String key, String value) {
        if (sb.length() > 0) sb.append('\n');
        sb.append(key).append('=').append(value);
    }

    public static LivingEntity deserialize(Location location, String data) {
        Map<String, String> map = new HashMap<>();
        for (String line : data.split("\n")) {
            int idx = line.indexOf('=');
            if (idx < 0) continue;
            map.put(line.substring(0, idx), line.substring(idx + 1));
        }

        String typeName = map.get("type");
        if (typeName == null) return null;

        EntityType type;
        try {
            type = EntityType.valueOf(typeName);
        } catch (IllegalArgumentException e) {
            return null;
        }

        Entity entity = location.getWorld().spawnEntity(location, type);
        if (!(entity instanceof LivingEntity living)) {
            entity.remove();
            return null;
        }

        if (map.containsKey("customName")) {
            living.setCustomName(map.get("customName"));
            living.setCustomNameVisible(true);
        }

        if (map.containsKey("health")) {
            try {
                double health = Double.parseDouble(map.get("health"));
                AttributeInstance maxHp = living.getAttribute(Attribute.GENERIC_MAX_HEALTH);
                double cap = maxHp != null ? maxHp.getValue() : 20.0;
                living.setHealth(Math.min(health, cap));
            } catch (NumberFormatException ignored) {}
        }

        if (map.containsKey("baby") && Boolean.parseBoolean(map.get("baby"))) {
            if (living instanceof Ageable ageable) ageable.setBaby();
        }

        if (living instanceof Sheep sheep) {
            if (map.containsKey("woolColor")) {
                try { sheep.setColor(DyeColor.valueOf(map.get("woolColor"))); } catch (IllegalArgumentException ignored) {}
            }
            if (map.containsKey("sheared")) sheep.setSheared(Boolean.parseBoolean(map.get("sheared")));
        }
        if (living instanceof Horse horse) {
            if (map.containsKey("horseColor")) {
                try { horse.setColor(Horse.Color.valueOf(map.get("horseColor"))); } catch (IllegalArgumentException ignored) {}
            }
            if (map.containsKey("horseStyle")) {
                try { horse.setStyle(Horse.Style.valueOf(map.get("horseStyle"))); } catch (IllegalArgumentException ignored) {}
            }
            if (map.containsKey("tamed") && Boolean.parseBoolean(map.get("tamed"))) horse.setTamed(true);
        }
        if (living instanceof Cat cat) {
            if (map.containsKey("catType")) {
                try { cat.setCatType(Cat.Type.valueOf(map.get("catType"))); } catch (IllegalArgumentException ignored) {}
            }
            if (map.containsKey("tamed") && Boolean.parseBoolean(map.get("tamed"))) cat.setTamed(true);
            if (map.containsKey("collarColor")) {
                try { cat.setCollarColor(DyeColor.valueOf(map.get("collarColor"))); } catch (IllegalArgumentException ignored) {}
            }
        }
        if (living instanceof Wolf wolf) {
            if (map.containsKey("tamed") && Boolean.parseBoolean(map.get("tamed"))) wolf.setTamed(true);
            if (map.containsKey("collarColor")) {
                try { wolf.setCollarColor(DyeColor.valueOf(map.get("collarColor"))); } catch (IllegalArgumentException ignored) {}
            }
        }
        if (living instanceof Villager villager) {
            if (map.containsKey("profession")) {
                try { villager.setProfession(Villager.Profession.valueOf(map.get("profession"))); } catch (IllegalArgumentException ignored) {}
            }
            if (map.containsKey("villagerType")) {
                try { villager.setVillagerType(Villager.Type.valueOf(map.get("villagerType"))); } catch (IllegalArgumentException ignored) {}
            }
            if (map.containsKey("villagerLevel")) {
                try { villager.setVillagerLevel(Integer.parseInt(map.get("villagerLevel"))); } catch (NumberFormatException ignored) {}
            }
        }

        return living;
    }
}
