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
package net.wandermc.socketenhancements.enhancement;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.AbstractWindCharge;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import static io.papermc.paper.tag.BaseTag.ITEMS_FOOT_ARMOR;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.minimessage.MiniMessage;

import net.wandermc.socketenhancements.item.EnhancedItemForge.EnhancedItem;
import net.wandermc.socketenhancements.item.EnhancedItemForge;
import net.wandermc.socketenhancements.util.cost.CostExperiencePoints;
import net.wandermc.socketenhancements.util.event.BlockableAction;
import net.wandermc.socketenhancements.util.event.ItemEventBlocker;

import static net.wandermc.socketenhancements.util.Dice.roll;

/**
 * Rebound enhancement.
 *
 * Launches player upwards via a wind charge if they take lava or void damage
 * and cancels damage.
 *
 * Costs experience points (configurable).
 */
public class ReboundEnhancement implements ActiveEnhancement {
    private static final TextComponent socketMessage = (TextComponent)
        MiniMessage.miniMessage()
        .deserialize("<!italic><white><<dark_purple>Rebound<white>>");

    private static final TextComponent ESSENCE_NAME = (TextComponent)
        MiniMessage.miniMessage().deserialize(
            "<!italic><aqua>Void Essence");

    // Applied when the enhancement is activated, primarily to avoid spawning
    // multiple wind charges when, say, the player comes into contact with
    // multiple lava blocks at once.
    private static final PotionEffect potion = new PotionEffect(
        PotionEffectType.LEVITATION, 10, 1, false, false, false);

    /**
     * Create a Void Essence item.
     *
     * @param key The NamespacedKey identifying essence items.
     * @param mat Material type of the item.
     * @return Some essence.
     */
    private static ItemStack createEssence(NamespacedKey key, Material mat) {
        ItemStack essence = new ItemStack(mat);

        ItemMeta meta = essence.getItemMeta();

        meta.displayName(ESSENCE_NAME);
        meta.getPersistentDataContainer()
            .set(key, PersistentDataType.BOOLEAN, true);

        essence.setItemMeta(meta);

        return essence;
    }

    private final EnhancedItemForge forge;
    private final ItemEventBlocker eventBlocker;

    private final CostExperiencePoints cost;

    private final NamespacedKey essenceKey;
    private final ItemStack essence;

    private final boolean essenceEnabled;
    private final double essenceDropChance;

    /**
     * Create a ReboundEnhancement.
     *
     * `config` defaults:
     * cost_amount: 8
     * essence:
     *   enabled: true
     *   material: "SCULK_VEIN"
     *   drop_chance: 0.2
     *
     * @param plugin The plugin this is running under.
     * @param forge The current EnhancedItemForge.
     * @param config Configuration options.
     */
    public ReboundEnhancement(JavaPlugin plugin, EnhancedItemForge forge,
        ConfigurationSection config) {
        this.forge = forge;

        this.cost = new CostExperiencePoints(config.getInt("cost_amount", 8));

        ConfigurationSection essenceConfig = config
            .getConfigurationSection("essence");
        if (essenceConfig == null)
            essenceConfig = new YamlConfiguration();

        this.essenceEnabled = essenceConfig.getBoolean("enabled", true);

        this.essenceKey = new NamespacedKey(plugin, "is_essence");

        Material essenceType = Material.getMaterial(essenceConfig
            .getString("material", "SCULK_VEIN"));
        if (essenceType == null || essenceType == Material.AIR)
            essenceType = Material.SCULK_VEIN;

        this.essence = createEssence(this.essenceKey, essenceType);

        BlockableAction[] a = {};
        this.eventBlocker = new ItemEventBlocker(plugin,
            item -> isEssence(item),
            BlockableAction.getValidActions(essenceType).toArray(a));

        double dropChance = essenceConfig.getDouble("drop_chance", 0.2);
        if (dropChance <= 0)
            dropChance = 0.2;

        this.essenceDropChance = dropChance;
    }

    @EventHandler(ignoreCancelled=true)
    public void run(EntityDamageEvent context) {
        if (context.getCause() != DamageCause.VOID
            && context.getCause() != DamageCause.LAVA)
            return;

        if (context.getEntity() instanceof Player player) {
            if (!cost.met(player))
                return;

            ItemStack boots = player.getInventory().getBoots();

            if (boots.isEmpty() || !forge.has(boots, this))
                return;

            // Prevent any damage from being taken
            context.setCancelled(true);
            if (player.getFireTicks() > 0)
                player.setFireTicks(0);

            // Only boost player once per 'rebound'.
            if (player.getPotionEffect(potion.getType()) == null) {
                player.addPotionEffect(potion);

                // Reset player's downwards velocity. Otherwise, if they are
                // falling too fast this will be ineffective
                player.setVelocity(new Vector(player.getVelocity().getX(), 0,
                    player.getVelocity().getZ()));

                AbstractWindCharge windCharge = (AbstractWindCharge)
                    player.getWorld().spawnEntity(player.getLocation(),
                        EntityType.BREEZE_WIND_CHARGE);

                windCharge.explode();

                // Possibly give player some void essence
                if (context.getCause() == DamageCause.VOID && essenceEnabled &&
                    roll(essenceDropChance))
                    player.give(essence);

                cost.take(player);
            }

        }
    }

    /**
     * Get a reference Void Essence ItemStack.
     *
     * @return Reference Void Essence.
     */
    public ItemStack getEssence() {
        return essence;
    }

    /**
     * Whether `item` is Void Essence.
     *
     * @param item The item to check.
     * @return Whether it is Essence.
     */
    public boolean isEssence(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta.getPersistentDataContainer().has(essenceKey))
            return true;

        return item.getType() == essence.getType()
            && Component.EQUALS.test(meta.displayName(),
                essence.getItemMeta().displayName());
    }

    public String name() {
        return "rebound";
    }

    public TextComponent socketMessage() {
        return socketMessage;
    }

    public EnhancementRarity rarity() {
        return EnhancementRarity.III;
    }

    public boolean isValidItem(EnhancedItem item) {
        return ITEMS_FOOT_ARMOR.isTagged(item.itemStack().getType());
    }
}
