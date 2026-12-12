/*
 *    This file is part of SocketEnhancements: A gear enhancement plugin for
 *    PaperMC servers.
 *
 *    This program is free software: you can redistribute it and/or modify
 *    it under the terms of the GNU General Public License as published by
 *    the Free Software Foundation, either version 3 of the License, or
 *    (at your option) any later version.
 *
 *    This program is distributed in the hope that it will be useful,
 *    but WITHOUT ANY WARRANTY; without even the implied warranty of
 *    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *    GNU General Public License for more details.
 *
 *    You should have received a copy of the GNU General Public License
 *    along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package net.wandermc.socketenhancements.manager;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.tag.DamageTypeTags;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.minimessage.MiniMessage;

import net.wandermc.socketenhancements.item.EnhancedItemForge.EnhancedItem;
import net.wandermc.socketenhancements.item.EnhancedItemForge;
import net.wandermc.socketenhancements.util.event.BlockableAction;
import net.wandermc.socketenhancements.util.event.ItemEventBlocker;

/**
 * Manages the crafting and usage of orbs of binding.
 *
 * The only requirement to enable orbs of binding is to construct one of these.
 */
public class OrbOfBindingManager implements Listener {
    private static final TextComponent ORB_OF_BINDING_NAME = (TextComponent)
        MiniMessage.miniMessage().deserialize("<!italic>Orb Of Binding");

    /**
     * Retrieve the list of ingredients to craft an orb of binding.
     *
     * @param config The orbs of binding configuration.
     * @return Orb ingredients.
     */
    private static List<Material> retrieveIngredients(ConfigurationSection
        config) {
        ArrayList<Material> ingredients = new ArrayList<Material>();

        for (String ingredient : config.getStringList("ingredients")) {
            Material material = Material.getMaterial(ingredient);
            if (material != null && material != Material.AIR)
                ingredients.add(material);

            if (ingredients.size() >= 9)
                break;
        }

        if (ingredients.size() == 0) {
            ingredients.add(Material.BLAZE_POWDER);
            ingredients.add(Material.PRISMARINE_SHARD);
            ingredients.add(Material.CHORUS_FRUIT);
        }

        return ingredients;
    }

    /**
     * Create an Orb of Binding.
     *
     * @param key NamespacedKey identifying Orbs of binding.
     * @param type The type of orbs of binding.
     * @param flammable Whether orbs should be flammable.
     * @return An Orb of Binding ItemStack.
     */
    private static ItemStack createOrbOfBinding(NamespacedKey key, Material
        type, boolean flammable) {
        ItemStack orb = new ItemStack(type);

        ItemMeta meta = orb.getItemMeta();
        meta.displayName(ORB_OF_BINDING_NAME);

        if (!flammable)
            meta.setDamageResistant(DamageTypeTags.IS_FIRE);

        meta.getPersistentDataContainer()
            .set(key, PersistentDataType.BOOLEAN, true);

        orb.setItemMeta(meta);

        return orb;
    }

    private final JavaPlugin plugin;
    private final EnhancedItemForge forge;
    private final ItemEventBlocker eventBlocker;

    private final NamespacedKey orbKey;
    private final ItemStack orbOfBinding;

    private final int bonusSockets;

    /**
     * Create an OrbOfBindingManager for `plugin`.
     *
     * `config` defaults:
     * craftable: true
     * bonus_sockets: 0
     * material: "CONDUIT"
     * ingredients: ["BLAZE_POWDER", "PRISMARINE_SHARD", "CHORUS_FRUIT"]
     * flammable: false
     *
     * @param plugin The plugin this manager is working for.
     * @param forge The current EnhancedItemForge.
     * @param config Configuration options for orbs of binding.
     */
    public OrbOfBindingManager(JavaPlugin plugin, EnhancedItemForge forge,
        ConfigurationSection config) {
        this.plugin = plugin;
        this.forge = forge;

        this.bonusSockets = config.getInt("bonus_sockets", 0);

        this.orbKey = new NamespacedKey(plugin, "is_orb");

        Material orbType = Material.getMaterial(config.getString("material",
            "AIR"));
        if (orbType == null || orbType == Material.AIR)
            orbType = Material.CONDUIT;

        this.orbOfBinding = createOrbOfBinding(orbKey, orbType,
            config.getBoolean("flammable", false));

        BlockableAction[] a = {};
        this.eventBlocker = new ItemEventBlocker(plugin,
            item -> isOrb(item),
            BlockableAction.getValidActions(orbType).toArray(a));

        registerRecipes(retrieveIngredients(config),
            config.getBoolean("craftable", true));

        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    /**
     * Create and register the recipes for crafting and applying orbs of
     * binding.
     *
     * @param ingredients List of ingredients for crafting an orb.
     * @param registerCraft Whether to register the recipe for crafting an orb
     *    of binding.
     */
    private void registerRecipes(List<Material> ingredients,
        boolean registerCraft) {
        if (registerCraft) {
            ShapelessRecipe orbOfBindingRecipe = new ShapelessRecipe(
                new NamespacedKey(plugin, "orb_of_binding_craft"),
                orbOfBinding);

            for (Material ingredient : ingredients)
                orbOfBindingRecipe.addIngredient(ingredient);

            plugin.getServer().addRecipe(orbOfBindingRecipe, true);
        }

        if (forge.enhanceableMaterials().isEmpty())
            return;

        ShapelessRecipe upgradeRecipe = new ShapelessRecipe(
                new NamespacedKey(plugin, "orb_of_binding_upgrade"),
                new ItemStack(Material.STONE, 1));

        upgradeRecipe.addIngredient(new RecipeChoice.MaterialChoice(
            forge.enhanceableMaterials().stream().collect(
                Collectors.toList())));
        upgradeRecipe.addIngredient(orbOfBinding.getType());

        plugin.getServer().addRecipe(upgradeRecipe);
    }

    /**
     * Add sockets to an item when combined with one or more orbs of binding in
     * a crafting table.
     *
     * @param event The event
     */
    @EventHandler(ignoreCancelled=true)
    public void handleCraft(PrepareItemCraftEvent event) {
        int orbs = 0;
        EnhancedItem itemToUpgrade = null;

        for (ItemStack item : event.getInventory().getMatrix()) {
            if (item == null)
                continue;

            if (isOrb(item)) {
                orbs++;
            } else if (item.getType() == orbOfBinding.getType()) {
                // Don't allow items with matching type to be used as orbs
                event.getInventory().setResult(new ItemStack(Material.AIR));
                return;
            } else {
                itemToUpgrade = forge.create(item.clone());
            }
        }

        if (orbs < 1 || itemToUpgrade == null)
            return;

        // Confirm adding sockets will not push item over socket limit + bonus
        // sockets, do NOT add any sockets to an item with a socket limit < 1.
        if ((itemToUpgrade.socketLimit() > 0) &&
            itemToUpgrade.socketLimit() + bonusSockets
                >= itemToUpgrade.sockets() + orbs) {
            itemToUpgrade.addSockets(orbs);
            event.getInventory().setResult(itemToUpgrade.update());
        } else {
            event.getInventory().setResult(new ItemStack(Material.AIR));
        }
    }

    /**
     * Whether `item` is an Orb of Binding.
     *
     * First checks for existence of `this.orbKey`, if this isn't present
     * compares type and name to reference orb.
     *
     * @param item The item to check.
     * @return Whether it is an Orb.
     */
    private boolean isOrb(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta.getPersistentDataContainer().has(this.orbKey))
            return true;

        return item.getType() == orbOfBinding.getType()
            && Component.EQUALS.test(meta.displayName(),
                orbOfBinding.getItemMeta().displayName());
    }
}
