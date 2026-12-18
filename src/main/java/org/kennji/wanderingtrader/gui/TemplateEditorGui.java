package org.kennji.wanderingtrader.gui;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.kennji.wanderingtrader.config.PluginSettings;
import org.kennji.wanderingtrader.model.BehaviorProfile;
import org.kennji.wanderingtrader.model.OfferPoolMode;
import org.kennji.wanderingtrader.model.RarityTier;
import org.kennji.wanderingtrader.model.TradeMode;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.model.VisualProfile;
import org.kennji.wanderingtrader.service.SpawnLocationFinder;
import org.kennji.wanderingtrader.service.TraderLifecycleService;
import org.kennji.wanderingtrader.service.TraderVisualService;
import org.kennji.wanderingtrader.util.IdMatcher;
import org.kennji.wanderingtrader.util.Permissions;
import org.kennji.wanderingtrader.util.TaskScheduler;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.ObjIntConsumer;

public final class TemplateEditorGui {
    private static final DecimalFormat PCT_FMT = new DecimalFormat("0");

    private final GuiTheme theme;
    private final PluginSettings settings;
    private final TaskScheduler scheduler;
    private final TraderLifecycleService lifecycle;
    private final TraderVisualService visualService;
    private final TemplateListGui listGui;
    private final InstancesMonitorGui instancesGui;
    private TradeOfferListGui offerListGui;

    public TemplateEditorGui(
            GuiTheme theme,
            PluginSettings settings,
            TaskScheduler scheduler,
            TraderLifecycleService lifecycle,
            TraderVisualService visualService,
            TemplateListGui listGui,
            InstancesMonitorGui instancesGui
    ) {
        this.theme = Objects.requireNonNull(theme, "theme");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.visualService = Objects.requireNonNull(visualService, "visualService");
        this.listGui = Objects.requireNonNull(listGui, "listGui");
        this.instancesGui = Objects.requireNonNull(instancesGui, "instancesGui");
    }

    public void attachOfferListGui(TradeOfferListGui offerListGui) {
        this.offerListGui = offerListGui;
    }

    public void open(Player player, UUID templateId) {
        TraderTemplate template = lifecycle.template(templateId).orElse(null);
        if (template == null) {
            theme.messages().send(player, "common.invalid-id", Map.of("id", String.valueOf(templateId)));
            return;
        }
        String title = theme.formatTitle("editor.title", Map.of("name", template.displayName()));
        GuiSpec.Builder spec = theme.newScreen(title, theme.rows("editor"), false).permission(Permissions.EDIT);

        addRowTwoVisualAndMode(spec, template);
        addRowThreeBehaviorAndSchedule(spec, template);
        addRowFourLimitsAndActions(spec, template);
        addFooterRow(spec, template);

        theme.guiManager().open(player, spec.build(), Map.of("templateId", template.id().toString()));
    }

    private void addRowTwoVisualAndMode(GuiSpec.Builder spec, TraderTemplate t) {
        spec.dynamic(theme.slot("editor.info.slot", 4), s -> theme.renderItem("editor.info", Map.of(
                "slug", t.slug(),
                "id", IdMatcher.shortId(t.id()),
                "revision", Long.toString(t.revision()),
                "instances", Integer.toString(lifecycle.instanceCountForTemplate(t.id()))
        ), Map.of()), null);

        spec.dynamic(theme.slot("editor.rename.slot", 10),
                s -> theme.renderItem("editor.rename", Map.of(), Map.of("name", theme.messages().parse(t.displayName()))),
                click -> promptRename(click.player(), t.id()));

        spec.dynamic(theme.slot("editor.rarity.slot", 11),
                s -> theme.renderItem("editor.rarity", Map.of(), Map.of("rarity", theme.rarityComponent(t.rarity()))),
                click -> mutateAndSave(click.player(), t.id(), copy -> {
                    RarityTier[] all = RarityTier.values();
                    copy.rarity(all[(copy.rarity().ordinal() + 1) % all.length]);
                }));

        spec.dynamic(theme.slot("editor.hologram.slot", 12),
                s -> theme.renderItem("editor.hologram",
                        Map.of("lines", Integer.toString(t.visualProfile().hologramLines().size())), Map.of()),
                click -> promptHologramLines(click.player(), t));

        spec.dynamic(theme.slot("editor.glow.slot", 13),
                s -> theme.renderItem("editor.glow", Map.of(),
                        Map.of("state", theme.toggleComponent(t.visualProfile().glowing()))),
                click -> mutateAndSave(click.player(), t.id(), copy -> {
                    VisualProfile vp = copy.visualProfile();
                    copy.visualProfile(new VisualProfile(vp.hologramLines(), vp.hologramHeightOffset(),
                            vp.arrivalEffect(), vp.auraEffect(), vp.tradeEffect(), vp.departureEffect(),
                            vp.spawnSound(), vp.tradeSound(), vp.despawnSound(), !vp.glowing()));
                }));

        spec.dynamic(theme.slot("editor.trade-mode.slot", 14),
                s -> theme.renderItem("editor.trade-mode", Map.of("mode", t.tradeMode().name()), Map.of()),
                click -> mutateAndSave(click.player(), t.id(), copy -> {
                    TradeMode[] all = TradeMode.values();
                    copy.tradeMode(all[(copy.tradeMode().ordinal() + 1) % all.length]);
                }));

        spec.dynamic(theme.slot("editor.offers.slot", 15),
                s -> theme.renderItem("editor.offers",
                        Map.of("count", Integer.toString(t.offers().size())), Map.of()),
                click -> {
                    if (offerListGui != null) {
                        offerListGui.open(click.player(), t.id(), 1);
                    }
                });

        spec.dynamic(theme.slot("editor.offer-pool.slot", 16),
                s -> theme.renderItem("editor.offer-pool", Map.of(
                        "pool_mode", t.offerPoolMode().name(),
                        "pool_size", t.offerPoolSize() <= 0
                                ? theme.messages().getRaw("common.all", "ALL")
                                : Integer.toString(t.offerPoolSize())
                ), Map.of()),
                click -> mutateAndSave(click.player(), t.id(), copy -> {
                    if (click.isLeftClick() && !click.isShiftClick()) {
                        copy.offerPoolMode(copy.offerPoolMode() == OfferPoolMode.FIXED
                                ? OfferPoolMode.RANDOM_WEIGHTED : OfferPoolMode.FIXED);
                    } else if (click.isShiftClick()) {
                        copy.offerPoolSize(Math.max(0, copy.offerPoolSize() - 1));
                    } else {
                        copy.offerPoolSize(Math.min(54, copy.offerPoolSize() + 1));
                    }
                }));
    }

    private void addRowThreeBehaviorAndSchedule(GuiSpec.Builder spec, TraderTemplate t) {
        spec.dynamic(theme.slot("editor.ai.slot", 19),
                s -> theme.renderItem("editor.ai", Map.of(), Map.of("state", theme.toggleComponent(t.aiEnabled()))),
                click -> mutateAndSave(click.player(), t.id(), copy -> copy.aiEnabled(!copy.aiEnabled())));

        spec.dynamic(theme.slot("editor.behavior.slot", 20),
                s -> theme.renderItem("editor.behavior", Map.of(
                        "behavior", t.behaviorProfile().name(),
                        "waypoints", Integer.toString(t.waypoints().size())
                ), Map.of()),
                click -> mutateAndSave(click.player(), t.id(), copy -> {
                    BehaviorProfile[] all = BehaviorProfile.values();
                    copy.behaviorProfile(all[(copy.behaviorProfile().ordinal() + 1) % all.length]);
                }));

        int radiusStep = theme.config().getInt("editor.radius.step", 2);
        spec.dynamic(theme.slot("editor.radius.slot", 21),
                s -> theme.renderItem("editor.radius", Map.of(
                        "radius", Integer.toString(t.wanderRadius()),
                        "step", Integer.toString(radiusStep)
                ), Map.of()),
                click -> mutateAndSave(click.player(), t.id(), copy -> {
                    int delta = click.isRightClick() ? -radiusStep : radiusStep;
                    copy.wanderRadius(Math.max(0, Math.min(128, copy.wanderRadius() + delta)));
                }));

        spec.dynamic(theme.slot("editor.escort.slot", 22),
                s -> theme.renderItem("editor.escort", Map.of(), Map.of("state", theme.toggleComponent(t.escortLlamas()))),
                click -> mutateAndSave(click.player(), t.id(), copy -> copy.escortLlamas(!copy.escortLlamas())));

        addRandomButton(spec, t);
        addMinutesStepper(spec, "editor.lifetime", 24, t.id(), t.lifetimeMinutes(), TraderTemplate::lifetimeMinutes);
        addMinutesStepper(spec, "editor.restock", 25, t.id(), t.restockIntervalMinutes(), TraderTemplate::restockIntervalMinutes);
    }

    private void addRandomButton(GuiSpec.Builder spec, TraderTemplate t) {
        PluginSettings.Snapshot cfg = settings.get();
        double chanceStep = theme.config().getDouble("editor.random.chance-step", 0.10);
        int intervalStep = theme.config().getInt("editor.random.interval-step-seconds", 300);
        int intervalMin = theme.config().getInt("editor.random.interval-min-seconds", 5);
        int intervalMax = theme.config().getInt("editor.random.interval-max-seconds", 86400);

        spec.dynamic(theme.slot("editor.random.slot", 23), s -> {
            int effInterval = t.randomIntervalSeconds() > 0 ? t.randomIntervalSeconds() : cfg.defaultRandomIntervalSeconds();
            double effChance = t.randomChance() >= 0.0 ? t.randomChance() : cfg.defaultRandomChance();
            return theme.renderItem("editor.random", Map.of(
                    "interval", Integer.toString(effInterval),
                    "chance", PCT_FMT.format(effChance * 100.0),
                    "chance_step", PCT_FMT.format(chanceStep * 100.0),
                    "interval_step", Integer.toString(intervalStep)
            ), Map.of("state", theme.toggleComponent(t.randomSpawnEnabled())));
        }, click -> mutateAndSave(click.player(), t.id(), copy -> {
            if (click.clickType() == ClickType.DROP || click.clickType() == ClickType.CONTROL_DROP) {
                copy.randomChance(-1.0);
                copy.randomIntervalSeconds(0);
            } else if (click.isShiftClick()) {
                int cur = copy.randomIntervalSeconds() > 0 ? copy.randomIntervalSeconds() : cfg.defaultRandomIntervalSeconds();
                int next = click.isRightClick() ? cur + intervalStep : cur - intervalStep;
                copy.randomIntervalSeconds(Math.max(intervalMin, Math.min(intervalMax, next)));
            } else if (click.isRightClick()) {
                double base = copy.randomChance() < 0.0 ? cfg.defaultRandomChance() : copy.randomChance();
                double next = base + chanceStep;
                copy.randomChance(next > 1.001 ? chanceStep : Math.min(1.0, next));
            } else {
                copy.randomSpawnEnabled(!copy.randomSpawnEnabled());
            }
        }));
    }

    private void addMinutesStepper(
            GuiSpec.Builder spec,
            String section,
            int fallbackSlot,
            UUID templateId,
            int currentMinutes,
            ObjIntConsumer<TraderTemplate> setter
    ) {
        int step = theme.config().getInt(section + ".step-minutes", 5);
        spec.dynamic(theme.slot(section + ".slot", fallbackSlot), s -> {
            String valueText = currentMinutes <= 0
                    ? theme.str("common.inherit", "Inherit")
                    : theme.str("common.minutes", "{value} min").replace("{value}", Integer.toString(currentMinutes));
            return theme.renderItem(section, Map.of("value", valueText, "step", Integer.toString(step)), Map.of());
        }, click -> mutateAndSave(click.player(), templateId, copy -> {
            if (click.isShiftClick() && click.isLeftClick()) {
                setter.accept(copy, 0);
            } else {
                int delta = click.isRightClick() ? -step : step;
                setter.accept(copy, Math.max(0, currentMinutes + delta));
            }
        }));
    }

    private void addRowFourLimitsAndActions(GuiSpec.Builder spec, TraderTemplate t) {
        int gStep = theme.config().getInt("editor.limits.global-step", 10);
        int pStep = theme.config().getInt("editor.limits.player-step", 5);
        spec.dynamic(theme.slot("editor.limits.slot", 28), s -> theme.renderItem("editor.limits", Map.of(
                "global", t.globalMaxTrades() <= 0 ? "∞" : Integer.toString(t.globalMaxTrades()),
                "player", t.playerMaxTrades() <= 0 ? "∞" : Integer.toString(t.playerMaxTrades()),
                "global_step", Integer.toString(gStep),
                "player_step", Integer.toString(pStep)
        ), Map.of()), click -> mutateAndSave(click.player(), t.id(), copy -> {
            if (click.isShiftClick()) {
                int delta = click.isRightClick() ? -pStep : pStep;
                copy.playerMaxTrades(Math.max(0, copy.playerMaxTrades() + delta));
            } else {
                int delta = click.isRightClick() ? -gStep : gStep;
                copy.globalMaxTrades(Math.max(0, copy.globalMaxTrades() + delta));
            }
        }));

        int xpStep = theme.config().getInt("editor.experience.step", 1);
        spec.dynamic(theme.slot("editor.experience.slot", 29),
                s -> theme.renderItem("editor.experience", Map.of("value", Integer.toString(t.experiencePerTrade())), Map.of()),
                click -> mutateAndSave(click.player(), t.id(), copy -> {
                    int delta = click.isRightClick() ? -xpStep : xpStep;
                    copy.experiencePerTrade(Math.max(0, copy.experiencePerTrade() + delta));
                }));

        spec.dynamic(theme.slot("editor.dynamic-pricing.slot", 30),
                s -> theme.renderItem("editor.dynamic-pricing", Map.of(), Map.of("state", theme.toggleComponent(t.dynamicPricingEnabled()))),
                click -> mutateAndSave(click.player(), t.id(), copy -> copy.dynamicPricingEnabled(!copy.dynamicPricingEnabled())));

        spec.dynamic(theme.slot("editor.broadcast.slot", 31),
                s -> theme.renderItem("editor.broadcast", Map.of(), Map.of("state", theme.toggleComponent(t.broadcastOnSpawn()))),
                click -> mutateAndSave(click.player(), t.id(), copy -> copy.broadcastOnSpawn(!copy.broadcastOnSpawn())));

        spec.dynamic(theme.slot("editor.instances.slot", 32),
                s -> theme.renderItem("editor.instances",
                        Map.of("count", Integer.toString(lifecycle.instanceCountForTemplate(t.id()))), Map.of()),
                click -> instancesGui.open(click.player(), 1));

        spec.slot(theme.slot("editor.spawn.slot", 33),
                s -> theme.renderItem("editor.spawn", Map.of(), Map.of()),
                click -> spawnAtAdmin(click.player(), t),
                Permissions.SPAWN, 500L);

        spec.dynamic(theme.slot("editor.test-fx.slot", 34),
                s -> theme.renderItem("editor.test-fx", Map.of(), Map.of()),
                click -> {
                    String arrival = t.visualProfile().arrivalEffect();
                    if (arrival != null && !arrival.isBlank() && visualService.hasEffect(arrival)) {
                        visualService.playEffect(arrival, () -> click.player().getLocation(), click.player());
                    }
                    visualService.playTradeFeedback(click.player(), t, click.player());
                });
    }

    private void addFooterRow(GuiSpec.Builder spec, TraderTemplate t) {
        theme.addBackButton(spec, "editor", 45, p -> listGui.open(p, 1, TemplateListGui.FilterMode.ALL));

        spec.dynamic(theme.slot("editor.export-yaml.slot", 48),
                s -> theme.renderItem("editor.export-yaml", Map.of("slug", t.slug()), Map.of()),
                click -> {
                    lifecycle.exportTemplateYaml(t);
                    theme.messages().send(click.player(), "command.exported",
                            Map.of("file", t.slug()),
                            Map.of("name", theme.messages().parse(t.displayName())));
                });

        spec.dynamic(theme.slot("editor.delete.slot", 50),
                s -> s.boolOr("confirmDelete", false)
                        ? theme.confirmItem("editor.delete", Material.TNT)
                        : theme.staticItem("editor.delete", Material.TNT),
                click -> {
                    if (!click.player().hasPermission(Permissions.REMOVE)) {
                        theme.messages().send(click.player(), "common.no-permission");
                        return;
                    }
                    if (!click.session().boolOr("confirmDelete", false)) {
                        click.session().setData("confirmDelete", true);
                        return;
                    }
                    lifecycle.deleteTemplate(t).thenAccept(ok -> scheduler.runSync(() -> {
                        if (Boolean.TRUE.equals(ok)) {
                            theme.messages().send(click.player(), "command.deleted", Map.of(),
                                    Map.of("name", theme.messages().parse(t.displayName())));
                        } else {
                            theme.messages().send(click.player(), "common.stale-data");
                        }
                        listGui.open(click.player(), 1, TemplateListGui.FilterMode.ALL);
                    }));
                });

        theme.addCloseButton(spec, "editor", 53);
    }

    private void promptRename(Player player, UUID templateId) {
        TraderTemplate current = lifecycle.template(templateId).orElse(null);
        if (current == null) {
            return;
        }
        theme.guiManager().promptChat(player, "editor.chat-prompt", Map.of(), raw -> {
            String trimmed = raw == null ? "" : raw.trim();
            if (trimmed.isEmpty() || trimmed.length() > 255) {
                theme.messages().send(player, "editor.rename-invalid");
                open(player, templateId);
                return;
            }
            mutateAndSave(player, templateId, copy -> copy.displayName(trimmed));
        }, () -> open(player, templateId));
    }

    private void promptHologramLines(Player player, TraderTemplate t) {
        theme.guiManager().promptChat(player, "editor.chat-prompt", Map.of(), raw -> {
            String[] parts = raw.split("\\|");
            List<String> clean = new ArrayList<>();
            for (String line : parts) {
                if (line != null && !line.isBlank()) {
                    clean.add(line.trim());
                }
            }
            mutateAndSave(player, t.id(), copy -> {
                VisualProfile vp = copy.visualProfile();
                copy.visualProfile(new VisualProfile(clean, vp.hologramHeightOffset(),
                        vp.arrivalEffect(), vp.auraEffect(), vp.tradeEffect(), vp.departureEffect(),
                        vp.spawnSound(), vp.tradeSound(), vp.despawnSound(), vp.glowing()));
                theme.messages().send(player, "editor.hologram-updated", Map.of(),
                        Map.of("name", theme.messages().parse(copy.displayName())));
            });
        }, () -> open(player, t.id()));
    }

    private void spawnAtAdmin(Player player, TraderTemplate t) {
        PluginSettings.Snapshot cfg = settings.get();
        Location safe = SpawnLocationFinder.findSafeManualLocation(player.getLocation(), cfg.manualSearchRadius(), cfg);
        if (safe == null) {
            theme.messages().send(player, "command.spawn-failed");
            return;
        }
        lifecycle.spawnInternal(t, safe, TraderInstance.SpawnSource.MANUAL, cfg.manualSpawnsUseLifetime())
                .thenAccept(inst -> scheduler.runSync(() -> {
                    if (inst == null) {
                        theme.messages().send(player, "command.spawn-failed");
                    } else {
                        theme.messages().send(player, "command.spawned",
                                Map.of("entity", IdMatcher.shortId(inst.entityId())),
                                Map.of("name", theme.messages().parse(t.displayName())));
                    }
                }));
    }

    private void mutateAndSave(Player player, UUID templateId, Consumer<TraderTemplate> mutator) {
        TraderTemplate live = lifecycle.template(templateId).orElse(null);
        if (live == null) {
            theme.messages().send(player, "common.invalid-id", Map.of("id", String.valueOf(templateId)));
            return;
        }
        long expectedRevision = live.revision();
        TraderTemplate copy = live.copy();
        mutator.accept(copy);
        lifecycle.saveTemplate(copy, expectedRevision).thenAccept(ok -> scheduler.runSync(() -> {
            if (Boolean.TRUE.equals(ok)) {
                theme.messages().send(player, "editor.saved", Map.of(),
                        Map.of("name", theme.messages().parse(copy.displayName())));
            } else {
                theme.messages().send(player, "common.stale-data");
            }
            open(player, templateId);
        }));
    }
}
