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
import java.util.logging.Level;
import java.util.stream.Collectors;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.EventExecutor;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.tag.DamageTypeTags;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.minimessage.MiniMessage;

import net.wandermc.socketenhancements.enhancement.EmptySocket;
import net.wandermc.socketenhancements.enhancement.Enhancement;
import net.wandermc.socketenhancements.item.EnhancedItemForge.EnhancedItem;
import net.wandermc.socketenhancements.item.EnhancedItemForge;
import net.wandermc.socketenhancements.util.event.BlockableAction;
import net.wandermc.socketenhancements.util.event.ItemEventBlocker;

/**
 * A class for managing the creation and use of Enhancement Gems.
 *
 * Enhancement gems are Enhancements in item form, allowing players to easily
 * remove, collect and re-bind Enhancements.
 */
public class EnhancementGemManager implements Listener {
    public static final TextComponent ENHANCEMENT_GEM_NAME = (TextComponent)
        MiniMessage.miniMessage().deserialize("<!italic><aqua>Enhancement Gem");

    private final JavaPlugin plugin;
    private final EnhancedItemForge forge;

    private final NamespacedKey gemKey;
    private final ItemStack enhancementGem;

    private final Material blockType;
    private final Material gemType;
    private final boolean flammable;

    private final ItemEventBlocker eventBlocker;

    /**
     * Create an EnhancementGemManager for `plugin`.
     *
     * `config` defaults:
     * obtainable: true
     * block: "GRINDSTONE"
     * material: "END_CRYSTAL"
     * flammable: false
     *
     * @param plugin The plugin this manager is working for.
     * @param forge The current EnhancedItemForge.
     * @param config Configuration options for enhancement gems.
     */
    public EnhancementGemManager(JavaPlugin plugin, EnhancedItemForge forge,
        ConfigurationSection config) {
        this.plugin = plugin;
        this.forge = forge;
        this.gemKey = new NamespacedKey(plugin, "is_gem");

        Material bt = Material.getMaterial(config.getString("block",
            "GRINDSTONE"));
        if (bt == null || bt == Material.AIR)
            bt = Material.GRINDSTONE;
        this.blockType = bt;

        Material gt = Material.getMaterial(config.getString(
            "material", "END_CRYSTAL"));
        if (gt == null || gt == Material.AIR)
            gt = Material.END_CRYSTAL;
        this.gemType = gt;

        this.flammable = config.getBoolean("flammable", false);

        this.enhancementGem = createGem().itemStack();

        BlockableAction[] javaIsDumb = {};
        this.eventBlocker = new ItemEventBlocker(plugin,
            item -> isGem(item),
            BlockableAction.getValidActions(gemType).toArray(javaIsDumb));

        registerRecipe();

        try {
            registerHandlers(config.getBoolean("obtainable", true));
        } catch (NoSuchMethodException exception) {
            plugin.getLogger().log(Level.SEVERE, this.getClass().getName() +
                "Encountered an exception while setting up event handlers:");
            plugin.getLogger().log(Level.SEVERE, exception.getMessage());
        }
    }

    /**
     * Register event handlers.
     *
     * @param registerInteract Whether to register the 'interact' handler.
     * @throws NoSuchMethodException if one of the handler methods cannot be
     *    found.
     */
    private void registerHandlers(boolean registerInteract) throws
        NoSuchMethodException {
        if (registerInteract) {
            plugin.getServer().getPluginManager().registerEvent(
                PlayerInteractEvent.class, this, EventPriority.LOWEST,
                EventExecutor.create(this.getClass().getMethod("handleInteract",
                    PlayerInteractEvent.class), PlayerInteractEvent.class),
                plugin, true);
        }

        plugin.getServer().getPluginManager().registerEvent(
            PrepareItemCraftEvent.class, this, EventPriority.LOWEST,
            EventExecutor.create(this.getClass().getMethod("handleCraft",
                PrepareItemCraftEvent.class), PrepareItemCraftEvent.class),
            plugin, true);
    }

    /**
     * Create and register the recipe for applying Enhancement Gems to items.
     */
    private void registerRecipe() {
        ShapelessRecipe recipe = new ShapelessRecipe(
                new NamespacedKey(plugin, "enhancement_gem_addition"),
                new ItemStack(Material.STONE, 1));

        recipe.addIngredient(new RecipeChoice.MaterialChoice(
                forge.enhanceableMaterials().stream().collect(Collectors.
                    toList())));
        recipe.addIngredient(enhancementGem.getType());

        plugin.getServer().addRecipe(recipe);
    }

    /**
     * Convert a bound Enhancement to an Enhancement Gem when interacting with
     * the appropriate block.
     *
     * Default 'interaction' is right-clicking while sneaking.
     *
     * @param event The event.
     */
    @EventHandler(ignoreCancelled=true)
    public void handleInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK
            || event.getClickedBlock().getType() != blockType
            || !event.getPlayer().isSneaking()
            || event.getHand() != EquipmentSlot.HAND)
            return;

        ItemStack item = event.getItem();

        // Don't let players remove enhancements from enhancement gems,
        // otherwise infinite duplication glitch!
        if (item == null || isGem(item))
            return;

        EnhancedItem enhancedItem = forge.create(item);
        Enhancement enhancement = last(forge.create(item));
        if (enhancement == null)
            return;

        ItemStack gem = createGemOfType(enhancement);
        if (gem.isEmpty())
            return;

        enhancedItem.remove(enhancement);
        enhancedItem.update();

        event.getPlayer().getWorld().dropItemNaturally(
            event.getClickedBlock().getLocation(), gem);
    }

    /**
     * Add Enhancements to an item when combined with Enhancement Gems in a
     * crafting table.
     *
     * @param event The event.
     */
    @EventHandler(ignoreCancelled=true)
    public void handleCraft(PrepareItemCraftEvent event) {
        // Find gems and item to be enhanced in crafting "matrix"
        ArrayList<Enhancement> enhancements = new ArrayList<>();
        EnhancedItem itemToEnhance = null;
        for (ItemStack item : event.getInventory().getMatrix()) {
            if (item == null)
                continue;

            if (isGem(item)) {
                Enhancement enhancement = last(forge.create(item));
                if (enhancement != null)
                    enhancements.add(enhancement);
            } else {
                itemToEnhance = forge.create(item.clone());
            }
        }

        if (enhancements.size() < 1 || itemToEnhance == null)
            return;

        // If a binding fails, don't allow the player to take the item.
        for (Enhancement enhancement : enhancements) {
            if (!itemToEnhance.bind(enhancement)) {
                event.getInventory().setResult(new ItemStack(Material.AIR));
                return;
            }
        }

        event.getInventory().setResult(itemToEnhance.update());
    }

    /**
     * Create an enhancement gem of type `enhancement`.
     *
     * An "Enhancement Gem" is an item of type `this.gemType` with
     * a single socket. The enhancement in that socket is the "type" of the
     * Enhancement Gem.
     *
     * In the event of an unsuccessful binding, an "empty" ItemStack
     * (ItemStack.empty) will be returned instead.
     *
     * @param enhancement The Enhancement the gem represents.
     * @return An Enhancement Gem OR an empty ItemStack.
     */
    private ItemStack createGemOfType(Enhancement enhancement) {
        EnhancedItem enhancedItem = createGem();

        if (enhancedItem.checklessBind(enhancement))
            return enhancedItem.update();
        else
            return ItemStack.empty();
    }

    /**
     * Create a typeless enhancement gem.
     *
     * @return An Enhancement Gem.
     */
    private EnhancedItem createGem() {
        ItemStack item = new ItemStack(gemType);

        ItemMeta meta = item.getItemMeta();

        if (!flammable)
            meta.setDamageResistant(DamageTypeTags.IS_FIRE);
        meta.displayName(ENHANCEMENT_GEM_NAME);
        meta.getPersistentDataContainer()
            .set(gemKey, PersistentDataType.BOOLEAN, true);

        item.setItemMeta(meta);

        EnhancedItem enhancedItem = forge.create(item);
        enhancedItem.addSockets(1);
        enhancedItem.update();

        return enhancedItem;
    }

    /**
     * Whether `item` is an enhancement gem.
     *
     * First checks for existence of `this.gemKey`, if this isn't present
     * compares type and name to reference gem.
     *
     * @param item The item to check.
     * @return Whether `item` is an Enhancement Gem.
     */
    private boolean isGem(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta.getPersistentDataContainer().has(gemKey))
            return true;

        return item.getType() == enhancementGem.getType()
            && Component.EQUALS.test(meta.displayName(),
                enhancementGem.getItemMeta() .displayName());
    }

    /**
     * The last (most recently bound) Enhancement on `item`.
     *
     * @return The last Enhancement, or null if none are bound.
     */
    private Enhancement last(EnhancedItem item) {
        Enhancement enhancement = null;
        for (int i = 0; i < item.sockets(); i++) {
            if (item.get(i) instanceof EmptySocket)
                break;

            enhancement = item.get(i);
        }
        return enhancement;
    }
}
