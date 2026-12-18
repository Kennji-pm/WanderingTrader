package org.kennji.wanderingtrader;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import org.kennji.wanderingtrader.api.GlobalTraderAnnouncementEvent;
import org.kennji.wanderingtrader.api.TraderDespawnEvent;
import org.kennji.wanderingtrader.api.WanderingTraderAPI;
import org.kennji.wanderingtrader.command.AdminTemplateCommands;
import org.kennji.wanderingtrader.command.AdminWorldCommands;
import org.kennji.wanderingtrader.command.PlayerCommandNodes;
import org.kennji.wanderingtrader.command.TraderCommandTree;
import org.kennji.wanderingtrader.config.MessageService;
import org.kennji.wanderingtrader.config.PluginSettings;
import org.kennji.wanderingtrader.config.TemplateYamlCodec;
import org.kennji.wanderingtrader.database.DatabaseManager;
import org.kennji.wanderingtrader.database.ScheduleRepository;
import org.kennji.wanderingtrader.database.StockUsageRepository;
import org.kennji.wanderingtrader.database.TraderRepository;
import org.kennji.wanderingtrader.economy.EconomyGateway;
import org.kennji.wanderingtrader.economy.SoftEconomyBridge;
import org.kennji.wanderingtrader.gui.ActiveTradersDirectoryGui;
import org.kennji.wanderingtrader.gui.AdminHubGui;
import org.kennji.wanderingtrader.gui.GuiManager;
import org.kennji.wanderingtrader.gui.GuiTheme;
import org.kennji.wanderingtrader.gui.InstancesMonitorGui;
import org.kennji.wanderingtrader.gui.ScheduleEditorGui;
import org.kennji.wanderingtrader.gui.TemplateEditorGui;
import org.kennji.wanderingtrader.gui.TemplateListGui;
import org.kennji.wanderingtrader.gui.TradeConfirmGui;
import org.kennji.wanderingtrader.gui.TradeOfferDetailGui;
import org.kennji.wanderingtrader.gui.TradeOfferListGui;
import org.kennji.wanderingtrader.gui.TraderShopGui;
import org.kennji.wanderingtrader.gui.YamlPresetsGui;
import org.kennji.wanderingtrader.integration.PlaceholderRegistrar;
import org.kennji.wanderingtrader.listener.PlayerSessionListener;
import org.kennji.wanderingtrader.listener.TraderEntityListener;
import org.kennji.wanderingtrader.listener.VanillaMerchantListener;
import org.kennji.wanderingtrader.listener.WorldReconcileListener;
import org.kennji.wanderingtrader.model.RarityTier;
import org.kennji.wanderingtrader.service.OfferPoolSelector;
import org.kennji.wanderingtrader.service.SpawnWaveEngine;
import org.kennji.wanderingtrader.service.StockUsageService;
import org.kennji.wanderingtrader.service.TradeTransactionService;
import org.kennji.wanderingtrader.service.TraderBrainController;
import org.kennji.wanderingtrader.service.TraderEntitySpawner;
import org.kennji.wanderingtrader.service.TraderLifecycleService;
import org.kennji.wanderingtrader.service.TraderRadarService;
import org.kennji.wanderingtrader.service.TraderVisualService;
import org.kennji.wanderingtrader.util.Permissions;
import org.kennji.wanderingtrader.util.TaskScheduler;

import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

public final class WanderingTraderPlugin extends JavaPlugin implements Listener {
    private static final List<String> DEFAULT_RESOURCES = List.of(
            "config.yml",
            "messages.yml",
            "gui.yml",
            "schedules.yml",
            "traders/traveling_alchemist.yml",
            "traders/astral_collector.yml",
            "effects/trader_arrival.yml",
            "effects/trader_aura.yml",
            "effects/trader_trade_burst.yml",
            "effects/trader_departure.yml"
    );

    private DatabaseManager databaseManager;
    private PluginSettings settings;
    private MessageService messages;
    private TaskScheduler scheduler;
    private GuiManager guiManager;
    private GuiTheme theme;
    private StockUsageRepository stockRepository;
    private TraderLifecycleService lifecycleService;
    private StockUsageService usageService;
    private SpawnWaveEngine spawnEngine;
    private TraderBrainController brainController;
    private TraderVisualService visualService;
    private TraderRadarService radarService;
    private PlaceholderRegistrar placeholderRegistrar;

    @Override
    public void onEnable() {
        extractDefaultResources();

        this.settings = new PluginSettings(this);
        this.settings.load();
        this.messages = new MessageService(this);
        this.scheduler = new TaskScheduler(this);
        Permissions.register();

        this.databaseManager = new DatabaseManager(getDataFolder(), getLogger());

        EconomyGateway economy = new SoftEconomyBridge(
                () -> settings.get().defaultCurrency(),
                () -> settings.get().preferExcellentEconomy()
        );
        TemplateYamlCodec yamlCodec = new TemplateYamlCodec(messages);
        OfferPoolSelector poolSelector = new OfferPoolSelector();

        TraderRepository traderRepository = new TraderRepository(databaseManager);
        this.stockRepository = new StockUsageRepository(databaseManager);
        ScheduleRepository scheduleRepository = new ScheduleRepository(databaseManager);

        this.usageService = new StockUsageService(stockRepository, getLogger());
        this.visualService = new TraderVisualService(settings, messages, scheduler, getLogger());
        this.visualService.reloadEffects(new File(getDataFolder(), "effects"));

        TraderEntitySpawner entitySpawner = new TraderEntitySpawner(messages, usageService);
        this.lifecycleService = new TraderLifecycleService(
                this,
                settings,
                messages,
                scheduler,
                traderRepository,
                usageService,
                yamlCodec,
                poolSelector,
                entitySpawner,
                visualService,
                getLogger()
        );
        TradeTransactionService tradeService = new TradeTransactionService(
                settings,
                messages,
                economy,
                usageService,
                lifecycleService,
                entitySpawner,
                visualService,
                poolSelector,
                getLogger()
        );
        this.spawnEngine = new SpawnWaveEngine(
                settings,
                messages,
                scheduler,
                lifecycleService,
                scheduleRepository,
                visualService,
                getLogger()
        );
        this.brainController = new TraderBrainController(lifecycleService, settings, scheduler);
        this.radarService = new TraderRadarService(settings, messages, scheduler, lifecycleService);

        this.guiManager = new GuiManager(messages, scheduler);
        this.theme = new GuiTheme(this, messages, guiManager);

        TraderShopGui shopGui = new TraderShopGui(
                theme, settings, lifecycleService, usageService, poolSelector, entitySpawner, economy, tradeService
        );
        TradeConfirmGui confirmGui = new TradeConfirmGui(
                theme, settings, lifecycleService, usageService, poolSelector, entitySpawner, economy, tradeService, shopGui
        );
        shopGui.attachConfirmGui(confirmGui);

        ActiveTradersDirectoryGui directoryGui = new ActiveTradersDirectoryGui(theme, lifecycleService, radarService);
        AdminHubGui adminHubGui = new AdminHubGui(
                this, theme, lifecycleService, spawnEngine, visualService, brainController, economy, this::safeReload
        );
        TemplateListGui templateListGui = new TemplateListGui(theme, scheduler, lifecycleService, adminHubGui);
        InstancesMonitorGui instancesGui = new InstancesMonitorGui(theme, scheduler, lifecycleService, adminHubGui);
        ScheduleEditorGui scheduleGui = new ScheduleEditorGui(theme, scheduler, spawnEngine, adminHubGui);
        YamlPresetsGui presetsGui = new YamlPresetsGui(this, theme, scheduler, lifecycleService, yamlCodec, adminHubGui);
        TemplateEditorGui editorGui = new TemplateEditorGui(
                theme, settings, scheduler, lifecycleService, visualService, templateListGui, instancesGui
        );
        templateListGui.attachEditorGui(editorGui);
        TradeOfferListGui offerListGui = new TradeOfferListGui(
                theme, settings, scheduler, lifecycleService, entitySpawner, editorGui
        );
        editorGui.attachOfferListGui(offerListGui);
        TradeOfferDetailGui offerDetailGui = new TradeOfferDetailGui(
                theme, scheduler, lifecycleService, offerListGui
        );
        offerListGui.attachDetailGui(offerDetailGui);
        adminHubGui.attachSubMenus(templateListGui, instancesGui, scheduleGui, presetsGui);

        registerListeners(guiManager, entitySpawner, poolSelector, shopGui, tradeService);
        registerCommands(directoryGui, adminHubGui, templateListGui, editorGui, offerListGui, instancesGui, economy);
        registerPlaceholderApi();
        registerPublicApi(lifecycleService);

        hydrateRuntimeState(traderRepository, true);
    }

    @Override
    public void onDisable() {
        unregisterPublicApi();
        if (placeholderRegistrar != null) {
            placeholderRegistrar.unregister();
            placeholderRegistrar = null;
        }
        if (guiManager != null) {
            guiManager.shutdown();
        }
        if (radarService != null) {
            radarService.stop();
        }
        if (brainController != null) {
            brainController.stop();
        }
        if (spawnEngine != null) {
            spawnEngine.stopTasks();
        }
        if (lifecycleService != null) {
            lifecycleService.setReady(false);
            lifecycleService.shutdownCleanup();
        }
        if (databaseManager != null) {
            databaseManager.close();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onTraderDespawn(TraderDespawnEvent event) {
        radarService.onTraderDespawn(event.instance().entityId());
        brainController.clearState(event.instance().entityId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onGlobalAnnouncement(GlobalTraderAnnouncementEvent event) {
        if (event.originServer().equalsIgnoreCase(Bukkit.getServer().getName())) {
            return;
        }
        RarityTier rarity = RarityTier.parse(event.rarity(), RarityTier.RARE);
        Component msg = messages.getMessage("spawn.cross-server-broadcast", Map.of(
                "server", event.originServer(),
                "world", event.worldName()
        ), Map.of(
                "name", messages.parse(event.displayName()),
                "rarity", messages.getMessage("rarity." + rarity.name().toLowerCase(Locale.ROOT))
        ));
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendMessage(msg);
        }
    }

    private void safeReload() {
        settings.reload();
        messages.reload();
        theme.reload();
        visualService.reloadEffects(new File(getDataFolder(), "effects"));
        spawnEngine.loadSchedules(loadSchedulesConfig()).whenComplete((v, err) -> {
            if (err != null) {
                getLogger().log(Level.SEVERE, "Failed reloading schedules", err);
                return;
            }
            scheduler.runSync(() -> {
                spawnEngine.startTasks();
                brainController.start();
                radarService.start();
            });
        });
    }

    private void hydrateRuntimeState(TraderRepository traderRepository, boolean syncDiskPresets) {
        lifecycleService.loadAndSyncPresets(syncDiskPresets)
                .thenCompose(v -> CompletableFuture.allOf(
                        stockRepository.loadAllStocks().thenCombine(
                                stockRepository.loadAllUsage(),
                                (stocks, usages) -> {
                                    usageService.replaceCache(stocks, usages);
                                    return null;
                                }
                        ),
                        traderRepository.loadInstances().thenAccept(lifecycleService::replaceInstancesCache),
                        spawnEngine.loadSchedules(loadSchedulesConfig())
                ))
                .whenComplete((v, err) -> {
                    if (err != null) {
                        lifecycleService.setReady(false);
                        getLogger().log(Level.SEVERE, "WanderingTrader failed database hydration and stays locked", err);
                        return;
                    }
                    scheduler.runSync(() -> {
                        lifecycleService.setReady(true);
                        lifecycleService.reconcileLoadedWorlds();
                        spawnEngine.startTasks();
                        brainController.start();
                        radarService.start();
                        getLogger().info("WanderingTrader v" + getPluginMeta().getVersion() + " ready ("
                                + lifecycleService.templates().size() + " templates, "
                                + lifecycleService.instances().size() + " live instances, "
                                + spawnEngine.schedules().size() + " schedules)");
                    });
                });
    }

    private YamlConfiguration loadSchedulesConfig() {
        File file = new File(getDataFolder(), "schedules.yml");
        if (!file.exists()) {
            saveResource("schedules.yml", false);
        }
        return YamlConfiguration.loadConfiguration(file);
    }

    private void registerListeners(
            GuiManager guiManager,
            TraderEntitySpawner entitySpawner,
            OfferPoolSelector poolSelector,
            TraderShopGui shopGui,
            TradeTransactionService tradeService
    ) {
        PluginManager pm = Bukkit.getPluginManager();
        pm.registerEvents(this, this);
        pm.registerEvents(guiManager, this);
        pm.registerEvents(new TraderEntityListener(messages, lifecycleService, entitySpawner, poolSelector, shopGui), this);
        pm.registerEvents(new VanillaMerchantListener(lifecycleService, tradeService), this);
        pm.registerEvents(new WorldReconcileListener(lifecycleService, entitySpawner, visualService, brainController, radarService), this);
        pm.registerEvents(new PlayerSessionListener(radarService), this);
    }

    private void registerCommands(
            ActiveTradersDirectoryGui directoryGui,
            AdminHubGui adminHubGui,
            TemplateListGui templateListGui,
            TemplateEditorGui editorGui,
            TradeOfferListGui offerListGui,
            InstancesMonitorGui instancesGui,
            EconomyGateway economy
    ) {
        PlayerCommandNodes playerNodes = new PlayerCommandNodes(
                settings, messages, scheduler, lifecycleService, usageService, radarService, directoryGui
        );
        AdminTemplateCommands templateNodes = new AdminTemplateCommands(
                this, settings, messages, scheduler, lifecycleService, usageService,
                adminHubGui, templateListGui, editorGui, offerListGui
        );
        AdminWorldCommands worldNodes = new AdminWorldCommands(
                settings, messages, scheduler, lifecycleService, spawnEngine,
                visualService, brainController, radarService, economy, instancesGui, this::safeReload
        );
        TraderCommandTree tree = new TraderCommandTree(messages, playerNodes, templateNodes, worldNodes);
        PluginCommand command = getCommand("wanderingtrader");
        if (command != null) {
            command.setExecutor(tree);
            command.setTabCompleter(tree);
        }
    }

    private void registerPlaceholderApi() {
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            this.placeholderRegistrar = new PlaceholderRegistrar(
                    this, messages, lifecycleService, usageService, spawnEngine, radarService
            );
            this.placeholderRegistrar.register();
        }
    }

    private void extractDefaultResources() {
        for (String path : DEFAULT_RESOURCES) {
            File target = new File(getDataFolder(), path);
            if (!target.exists()) {
                saveResource(path, false);
            }
        }
    }

    private void registerPublicApi(WanderingTraderAPI api) {
        Bukkit.getServicesManager().register(WanderingTraderAPI.class, api, this, ServicePriority.Normal);
    }

    private void unregisterPublicApi() {
        Bukkit.getServicesManager().unregisterAll(this);
    }
}
