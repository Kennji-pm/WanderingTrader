package org.kennji.wanderingtrader.service;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.WanderingTrader;
import org.junit.jupiter.api.Test;
import org.kennji.wanderingtrader.config.MessageService;
import org.kennji.wanderingtrader.config.PluginSettings;
import org.kennji.wanderingtrader.model.BehaviorProfile;
import org.kennji.wanderingtrader.model.OfferPoolMode;
import org.kennji.wanderingtrader.model.RarityTier;
import org.kennji.wanderingtrader.model.SpawnRules;
import org.kennji.wanderingtrader.model.TradeMode;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.model.VisualProfile;
import org.mockito.Mockito;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TraderEntitySpawnerTest {
    @Test
    void applyEntityPropertiesAlwaysSetsInvulnerableFalse() {
        MessageService messages = Mockito.mock(MessageService.class);
        StockUsageService usageService = Mockito.mock(StockUsageService.class);
        when(messages.parse(anyString())).thenReturn(Component.text("Alchemist"));

        TraderEntitySpawner spawner = new TraderEntitySpawner(messages, usageService);
        WanderingTrader trader = Mockito.mock(WanderingTrader.class);
        when(trader.isValid()).thenReturn(true);

        TraderTemplate template = new TraderTemplate(
                UUID.randomUUID(), "alchemist", "Alchemist",
                RarityTier.RARE, TradeMode.CUSTOM_GUI, BehaviorProfile.WANDER_ANCHORED,
                OfferPoolMode.FIXED, 0, true, 16, false, true,
                false, 60, -1.0, 15, 0, 0, 0, 5, false,
                SpawnRules.defaults(), VisualProfile.defaultsFor(RarityTier.RARE), List.of(), List.of(),
                1L, 1_000L, 1_000L
        );

        PluginSettings.Snapshot cfg = Mockito.mock(PluginSettings.Snapshot.class);
        when(cfg.silent()).thenReturn(true);
        when(cfg.removeWhenFarAway()).thenReturn(false);

        spawner.applyEntityProperties(trader, template, List.of(), cfg);

        verify(trader).setInvulnerable(false);
        verify(trader).setDespawnDelay(0);
    }
}
