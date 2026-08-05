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
package net.wandermc.socketenhancements;

import java.io.File;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.ServicesManager;
import org.bukkit.plugin.java.JavaPlugin;

import net.wandermc.socketenhancements.binding.OrbOfBindingManager;
import net.wandermc.socketenhancements.commands.*;
import net.wandermc.socketenhancements.enhancement.*;
import net.wandermc.socketenhancements.item.EnhancedItemForge;
import net.wandermc.socketenhancements.manager.*;

/**
 * SocketEnhancements: a gear enhancement plugin for PaperMC servers.
 */
public class SocketEnhancements extends JavaPlugin implements Listener {
    private EnhancementManager enhancementManager;
    private EnhancedItemForge enhancedItemForge;

    private OrbOfBindingManager orbOfBindingManager;
    private EnhancementTableManager enhancementTableManager;
    private EnhancementGemManager enhancementGemManager;
    private AdamantineRelicManager adamantineRelicManager;

    // Stored here so `postLoadSetup()` can access it.
    private YamlConfiguration enhancementsConfig;

    public void onEnable() {
        File socketsFile = new File(getDataFolder(), "sockets.yml");
        if (!socketsFile.exists())
            saveResource("sockets.yml", false);
        YamlConfiguration socketsConfig = YamlConfiguration
            .loadConfiguration(socketsFile);

        File enhancementsFile = new File(getDataFolder(), "enhancements.yml");
        if (!enhancementsFile.exists())
            saveResource("enhancements.yml", false);
        this.enhancementsConfig = YamlConfiguration.loadConfiguration(
            enhancementsFile);

        this.enhancementManager = new EnhancementManager(this,
            new EmptySocket(socketsConfig));
        this.enhancedItemForge = new EnhancedItemForge(this,
            enhancementManager, socketsConfig);

        ServicesManager servicesManager = getServer().getServicesManager();
        servicesManager.register(EnhancementManager.class, enhancementManager,
            this, ServicePriority.Highest);
        servicesManager.register(EnhancedItemForge.class, enhancedItemForge,
            this, ServicePriority.Highest);

        getCommand("sea").setExecutor(
            new SeaCommand(enhancementManager, enhancedItemForge));

        registerEnhancements(nsConfig(enhancementsConfig
            .getConfigurationSection("enhancements")),
                nsConfig(enhancementsConfig
                .getConfigurationSection("adamantine_relics")));

        ConfigurationSection orbsConfig = nsConfig(socketsConfig
            .getConfigurationSection("orbs_of_binding"));
        if (orbsConfig.getBoolean("enabled", true))
            this.orbOfBindingManager = new OrbOfBindingManager(this,
                enhancedItemForge, orbsConfig);

        ConfigurationSection gemConfig = nsConfig(enhancementsConfig
            .getConfigurationSection("enhancement_gems"));
        if (gemConfig.getBoolean("enabled", true))
            this.enhancementGemManager = new EnhancementGemManager(this,
                enhancedItemForge, gemConfig);

        getServer().getPluginManager().registerEvents(this, this);
    }

    /**
     * Setup tasks that must be run after other plugins have loaded.
     *
     * @param event The event.
     */
    @EventHandler
    public void postLoadSetup(ServerLoadEvent event) {
        // Enhancement tables must be setup after dependent plugins have loaded,
        // otherwise any enhancements they register with the enhancement manager
        // will not be added to its pools.
        ConfigurationSection tablesConfig = nsConfig(enhancementsConfig
            .getConfigurationSection("enhancement_tables"));
        if (tablesConfig.getBoolean("enabled", true))
            this.enhancementTableManager = new EnhancementTableManager(this,
                enhancementManager, enhancedItemForge, tablesConfig);
    }

    /**
     * Register all SocketEnhancements core enhancements.
     *
     * @param config Enhancements configuration section.
     * @param relicConfig Adamantine Relics configuration section.
     */
    private void registerEnhancements(ConfigurationSection config,
        ConfigurationSection relicConfig) {
        ConfigurationSection protectedConfig = nsConfig(config
            .getConfigurationSection("protected"));
        if (protectedConfig.getBoolean("enabled", true))
            enhancementManager.register(
                new ProtectedEnhancement(enhancedItemForge));

        ConfigurationSection blinkConfig = nsConfig(config
            .getConfigurationSection("blink"));
        if (blinkConfig.getBoolean("enabled", true))
            enhancementManager.register(
                new BlinkEnhancement(enhancedItemForge, blinkConfig));

        ConfigurationSection boostConfig = nsConfig(config
            .getConfigurationSection("boost"));
        if (boostConfig.getBoolean("enabled", true))
            enhancementManager.register(
                new BoostEnhancement(enhancedItemForge, boostConfig));

        ConfigurationSection cushioningConfig = nsConfig(config
            .getConfigurationSection("cushioning"));
        if (cushioningConfig.getBoolean("enabled", true))
            enhancementManager.register(
                new CushioningEnhancement(enhancedItemForge, cushioningConfig));

        ConfigurationSection directingConfig = nsConfig(config
            .getConfigurationSection("directing"));
        if (directingConfig.getBoolean("enabled", true))
            enhancementManager.register(
                new DirectingEnhancement(enhancedItemForge, directingConfig));

        ConfigurationSection explosiveConfig = nsConfig(config
            .getConfigurationSection("explosive"));
        if (explosiveConfig.getBoolean("enabled", true))
            enhancementManager.register(
                new ExplosiveEnhancement(enhancedItemForge, explosiveConfig));

        ConfigurationSection capturingConfig = nsConfig(config
            .getConfigurationSection("capturing"));
        if (capturingConfig.getBoolean("enabled", true))
            enhancementManager.register(
                new CapturingEnhancement(enhancedItemForge, capturingConfig));

        ConfigurationSection scorchingConfig = nsConfig(config
            .getConfigurationSection("scorching"));
        if (scorchingConfig.getBoolean("enabled", true))
            enhancementManager.register(
                new ScorchingEnhancement(enhancedItemForge, scorchingConfig));

        ConfigurationSection lifestealConfig = nsConfig(config
            .getConfigurationSection("lifesteal"));
        if (lifestealConfig.getBoolean("enabled", true))
            enhancementManager.register(
                new LifestealEnhancement(enhancedItemForge, lifestealConfig));

        ConfigurationSection witheringConfig = nsConfig(config
            .getConfigurationSection("withering"));
        if (witheringConfig.getBoolean("enabled", true))
            enhancementManager.register(
                new WitheringEnhancement(enhancedItemForge, witheringConfig));

        ConfigurationSection undyingConfig = nsConfig(config
            .getConfigurationSection("undying"));
        if (undyingConfig.getBoolean("enabled", true))
            enhancementManager.register(
                new UndyingEnhancement(enhancedItemForge, undyingConfig));

        ConfigurationSection harvestingConfig = nsConfig(config
            .getConfigurationSection("harvesting"));
        if (harvestingConfig.getBoolean("enabled", true))
            enhancementManager.register(
                new HarvestingEnhancement(enhancedItemForge, harvestingConfig));

        ReboundEnhancement rebound = null;
        SurpassingEnhancement surpassing = null;

        ConfigurationSection reboundConfig = nsConfig(config
            .getConfigurationSection("rebound"));
        if (reboundConfig.getBoolean("enabled", true)) {
            rebound = new ReboundEnhancement(this, enhancedItemForge,
                reboundConfig);
            enhancementManager.register(rebound);
        }

        ConfigurationSection surpassingConfig = nsConfig(config
            .getConfigurationSection("surpassing"));
        if (surpassingConfig.getBoolean("enabled", true)) {
            surpassing = new SurpassingEnhancement(this, enhancedItemForge,
                surpassingConfig);
            enhancementManager.register(surpassing);
        }

        // Only setup Adamantine Relics if Rebound and Surpassing are both
        // enabled.
        if (rebound != null && surpassing != null) {
            if (relicConfig.getBoolean("enabled", true)) {
                this.adamantineRelicManager = new AdamantineRelicManager(this,
                    enhancedItemForge, rebound, surpassing, relicConfig);
            }
        }

        ConfigurationSection grappleConfig = nsConfig(config
            .getConfigurationSection("grapple"));
        if (grappleConfig.getBoolean("enabled", true))
            enhancementManager.register(
                new GrappleEnhancement(enhancedItemForge, grappleConfig));

        ConfigurationSection beheadingConfig = nsConfig(config
            .getConfigurationSection("beheading"));
        if (beheadingConfig.getBoolean("enabled", true))
            enhancementManager.register(
                new BeheadingEnhancement(enhancedItemForge, beheadingConfig));

        ConfigurationSection soulboundConfig = nsConfig(config
            .getConfigurationSection("soulbound"));
        if (soulboundConfig.getBoolean("enabled", false))
            enhancementManager.register(
                new SoulboundEnhancement(enhancedItemForge, soulboundConfig));

        ConfigurationSection glowingConfig = nsConfig(config
            .getConfigurationSection("glowing"));
        if (glowingConfig.getBoolean("enabled", true))
            enhancementManager.register(
                new GlowingEnhancement(enhancedItemForge));

        ConfigurationSection gainConfig = nsConfig(config
            .getConfigurationSection("gain"));
        if (gainConfig.getBoolean("enabled", true))
            enhancementManager.register(
                new GainEnhancement(enhancedItemForge, gainConfig));
    }

    /**
     * Replace `config` with an empty section if null.
     *
     * @param config Configuration section to check.
     * @return Null-safe config.
     */
    private ConfigurationSection nsConfig(ConfigurationSection config) {
        // YamlConfiguration appears to be the only extension of
        // ConfigurationSection with an accessible blank constructor.
        if (config == null)
            return new YamlConfiguration();

        return config;
    }
}
