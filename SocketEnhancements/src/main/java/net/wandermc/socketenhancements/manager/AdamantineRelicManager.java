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

import java.util.logging.Level;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.LightningStrike;
import org.bukkit.entity.Phantom;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.SmithingTransformRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.EventExecutor;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.tag.DamageTypeTags;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.minimessage.MiniMessage;

import net.wandermc.socketenhancements.enhancement.ReboundEnhancement;
import net.wandermc.socketenhancements.enhancement.SurpassingEnhancement;
import net.wandermc.socketenhancements.item.EnhancedItemForge.EnhancedItem;
import net.wandermc.socketenhancements.item.EnhancedItemForge;
import net.wandermc.socketenhancements.util.event.BlockableAction;
import net.wandermc.socketenhancements.util.event.ItemEventBlocker;

import static net.wandermc.socketenhancements.util.Dice.roll;

/**
 * Manages the crafting and usage of Adamantine Relics.
 *
 * Adamantine Relics are special items that, when combined with an item in a
 * smithing table, make that item unbreakable.
 *
 * They require one Bedrock Fragment (Surpassing), one Void Essence (Rebound)
 * and one Charged Membrane (This class).
 */
public class AdamantineRelicManager implements Listener {
    private static final TextComponent RELIC_NAME = (TextComponent)
        MiniMessage.miniMessage()
            .deserialize("<!italic><gold>Adamantine Relic");

    private static final TextComponent CHARGED_MEMBRANE_NAME = (TextComponent)
        MiniMessage.miniMessage()
            .deserialize("<!italic><Aqua>Charged Membrane");

    // Note the lack of an ItemEventBlocker for charged membrane - this is on
    // purpose!
    private static final ItemStack CHARGED_MEMBRANE = new ItemStack(
        Material.PHANTOM_MEMBRANE);
    static {
        ItemMeta meta = CHARGED_MEMBRANE.getItemMeta();
        meta.displayName(CHARGED_MEMBRANE_NAME);
        meta.setDamageResistant(DamageTypeTags.IS_LIGHTNING);
        meta.setDamageResistant(DamageTypeTags.IS_FIRE);
        meta.setEnchantmentGlintOverride(true);
        CHARGED_MEMBRANE.setItemMeta(meta);
    }

    /**
     * Create an Adamantine Relic.
     *
     * @param key NamespacedKey identifying Adamantine Relics.
     * @param mat Material type of Adamantine Relics.
     * @return An Adamantine Relic ItemStack.
     */
    private static ItemStack createRelic(NamespacedKey key, Material mat) {
        ItemStack relic = new ItemStack(mat);

        ItemMeta meta = relic.getItemMeta();
        meta.displayName(RELIC_NAME);
        meta.setDamageResistant(DamageTypeTags.IS_FIRE);
        meta.getPersistentDataContainer()
            .set(key, PersistentDataType.BOOLEAN, true);
        relic.setItemMeta(meta);

        return relic;
    }

    private final JavaPlugin plugin;
    private final EnhancedItemForge forge;
    private final ItemEventBlocker eventBlocker;

    private final ReboundEnhancement reboundEnhancement;
    private final SurpassingEnhancement surpassingEnhancement;

    private final NamespacedKey relicKey;
    private final ItemStack relic;

    private final double membraneDropChance;

    /**
     * Create an AdamantineRelicManager for `plugin`.
     *
     * `config` defaults:
     * craftable: true
     * material: "NETHER_STAR"
     * membrane_drop_chance: 0.8
     *
     * @param plugin The plugin this manager is working for.
     * @param forge The current EnhancedItemForge.
     * @param rebound The current ReboundEnhancement instance.
     * @param surpassing The current SurpassingEnhancement instance.
     * @param config Configuration options for adamantine relics.
     */
    public AdamantineRelicManager(JavaPlugin plugin, EnhancedItemForge
        forge, ReboundEnhancement rebound, SurpassingEnhancement surpassing,
        ConfigurationSection config) {
        this.plugin = plugin;
        this.forge = forge;
        this.reboundEnhancement = rebound;
        this.surpassingEnhancement = surpassing;

        this.relicKey = new NamespacedKey(plugin, "is_relic");

        Material type = Material.getMaterial(config.getString("material",
            "NETHER_STAR"));
        if (type == null || type == Material.AIR)
            type = Material.NETHER_STAR;

        this.relic = createRelic(this.relicKey, type);

        BlockableAction[] a = {};
        this.eventBlocker = new ItemEventBlocker(plugin,
            item -> isRelic(item),
            BlockableAction.getValidActions(type).toArray(a));

        registerRecipes(this.relic, config.getBoolean("craftable", true));

        double dropChance = config.getDouble("membrane_drop_chance", 0.8);
        if (dropChance <= 0)
            dropChance = 0.8;

        this.membraneDropChance = dropChance;

        try {
            registerHandlers(config.getBoolean("craftable", true));
        } catch (NoSuchMethodException exception) {
            plugin.getLogger().log(Level.SEVERE, this.getClass().getName() +
                "Encountered an exception while setting up event handlers:");
            plugin.getLogger().log(Level.SEVERE, exception.getMessage());
        }
    }

    /**
     * Register event handlers.
     *
     * @param registerCraft Whether to register the 'craft' handler.
     * @throws NoSuchMethodException if one of the handler methods cannot be
     *    found.
     */
    private void registerHandlers(boolean registerCraft) throws
        NoSuchMethodException {
        if (registerCraft) {
            plugin.getServer().getPluginManager().registerEvent(
                PrepareItemCraftEvent.class, this, EventPriority.LOWEST,
                EventExecutor.create(this.getClass().getMethod("handleCraft",
                    PrepareItemCraftEvent.class), PrepareItemCraftEvent.class),
                plugin, true);
        }

        plugin.getServer().getPluginManager().registerEvent(
            PrepareSmithingEvent.class, this, EventPriority.LOWEST,
            EventExecutor.create(this.getClass().getMethod("handleUpgrade",
                PrepareSmithingEvent.class), PrepareSmithingEvent.class),
            plugin, true);

        plugin.getServer().getPluginManager().registerEvent(
            EntityDamageByEntityEvent.class, this, EventPriority.LOWEST,
            EventExecutor.create(this.getClass()
                .getMethod("handleLightningStrike",
                EntityDamageByEntityEvent.class),
            EntityDamageByEntityEvent.class), plugin, true);
    }

    /**
     * Create and register the recipes for crafting and applying Adamantine
     * Relics.
     *
     * @param relic Adamantine Relic item.
     * @param registerCraft Whether to register the recipe for crafting a relic.
     */
    private void registerRecipes(ItemStack relic, boolean registerCraft) {
        if (registerCraft) {
            ShapelessRecipe craftingRecipe = new ShapelessRecipe(
                new NamespacedKey(plugin, "adamantine_relic_craft"),
                relic);

            craftingRecipe.addIngredient(CHARGED_MEMBRANE.getType());
            craftingRecipe.addIngredient(surpassingEnhancement.getFragment()
                .getType());
            craftingRecipe.addIngredient(reboundEnhancement.getEssence()
                .getType());

            plugin.getServer().addRecipe(craftingRecipe);
        }

        SmithingTransformRecipe upgradeRecipe = new SmithingTransformRecipe(
            new NamespacedKey(plugin, "adamantine_relic_upgrade"),
            new ItemStack(Material.STONE), RecipeChoice.empty(),
            new RecipeChoice.MaterialChoice(Tag.ITEMS_ENCHANTABLE_DURABILITY),
            new RecipeChoice.MaterialChoice(relic.getType()));

        plugin.getServer().addRecipe(upgradeRecipe);
    }

    /**
     * Set crafting result to an Adamantine Relic when recipe matches.
     *
     * @param event The event.
     */
    @EventHandler(ignoreCancelled=true)
    public void handleCraft(PrepareItemCraftEvent event) {
        boolean hasMembrane = false;
        boolean hasFragment = false;
        boolean hasEssence = false;

        // This is ugly and verbose and I hate it
        for (ItemStack item : event.getInventory().getMatrix()) {
            if (item == null)
                continue;

            // Don't allow items with matching types to be used as charged
            // membrane, fragments, or essence.
            if ((item.getType() == CHARGED_MEMBRANE.getType()
                    && !item.isSimilar(CHARGED_MEMBRANE))
                || (item.getType() == surpassingEnhancement.getFragment()
                    .getType() && !surpassingEnhancement.isFragment(item))
                || (item.getType() == reboundEnhancement.getEssence()
                    .getType() && !reboundEnhancement.isEssence(item))) {
                event.getInventory().setResult(new ItemStack(Material.AIR));
                return;
            }

            if (item.isSimilar(CHARGED_MEMBRANE)) {
                if (hasMembrane)
                    return;
                hasMembrane = true;
            }
            else if (surpassingEnhancement.isFragment(item)) {
                if (hasFragment)
                    return;
                hasFragment = true;
            }
            else if (reboundEnhancement.isEssence(item)) {
                if (hasEssence)
                    return;
                hasEssence = true;
            }
        }

        if (hasMembrane && hasFragment && hasEssence)
            event.getInventory().setResult(relic);
    }


    /**
     * Make items 'unbreakable' when upgraded with an Adamantine Relic.
     *
     * Items must not be unbreakable or Protected.
     *
     * @param event The event.
     */
    @EventHandler(ignoreCancelled=true)
    public void handleUpgrade(PrepareSmithingEvent event) {
        ItemStack equipment = event.getInventory().getInputEquipment();
        ItemStack upgrade = event.getInventory().getInputMineral();

        // Don't allow items with same type as relics to be used as relics
        if (upgrade != null && upgrade.getType() == relic.getType()
            && !isRelic(upgrade)) {
            event.setResult(new ItemStack(Material.AIR));
            return;
        }

        if (equipment != null && upgrade != null && isRelic(upgrade)) {
            ItemStack result = equipment.clone();

            ItemMeta meta = result.getItemMeta();

            // Don't apply if item is Protected or already unbreakable
            if (forge.has(result, "protected") || meta.isUnbreakable()) {
                event.setResult(new ItemStack(Material.AIR));
                return;
            }

            meta.setUnbreakable(true);
            result.setItemMeta(meta);

            event.setResult(result);
        }
    }

    /**
     * Possibly drop Charged Membrane when a Phantom is struck by lightning.
     *
     * @param event Entity damage event.
     */
    @EventHandler(ignoreCancelled=true)
    public void handleLightningStrike(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof LightningStrike &&
            event.getEntity() instanceof Phantom) {
            if (roll(membraneDropChance)) {
                event.getEntity().getWorld().dropItemNaturally(
                    event.getEntity().getLocation(), CHARGED_MEMBRANE);
            }
        }
    }

    /**
     * Whether `item` is an Adamantine Relic.
     *
     * @param item The item to check.
     * @return Whether it is a relic.
     */
    private boolean isRelic(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta.getPersistentDataContainer().has(relicKey))
            return true;

        return item.getType() == relic.getType()
            && Component.EQUALS.test(meta.displayName(),
                relic.getItemMeta().displayName());
    }
}
