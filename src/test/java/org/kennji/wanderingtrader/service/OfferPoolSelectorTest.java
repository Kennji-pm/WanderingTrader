package org.kennji.wanderingtrader.service;

import org.junit.jupiter.api.Test;
import org.kennji.wanderingtrader.model.BehaviorProfile;
import org.kennji.wanderingtrader.model.InstanceOfferStock;
import org.kennji.wanderingtrader.model.OfferPoolMode;
import org.kennji.wanderingtrader.model.RarityTier;
import org.kennji.wanderingtrader.model.SpawnRules;
import org.kennji.wanderingtrader.model.TradeMode;
import org.kennji.wanderingtrader.model.TraderInstance;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.model.VisualProfile;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OfferPoolSelectorTest {
    private TraderTemplate createEmptyTemplate(OfferPoolMode mode, int poolSize) {
        return new TraderTemplate(
                UUID.randomUUID(), "alchemist", "Alchemist",
                RarityTier.RARE, TradeMode.CUSTOM_GUI, BehaviorProfile.WANDER_ANCHORED,
                mode, poolSize, true, 16, false, true,
                false, 60, -1.0, 15, 0, 0, 0, 5, true,
                SpawnRules.defaults(), VisualProfile.defaultsFor(RarityTier.RARE), List.of(), List.of(),
                1L, 1_000L, 1_000L
        );
    }

    @Test
    void emptyTemplateReturnsEmptyActiveOffers() {
        OfferPoolSelector selector = new OfferPoolSelector();
        TraderTemplate template = createEmptyTemplate(OfferPoolMode.RANDOM_WEIGHTED, 3);
        assertTrue(selector.selectActiveOfferIds(template, new Random(42L)).isEmpty());

        TraderInstance instance = new TraderInstance(
                UUID.randomUUID(), template.id(), "world", 0.0, 64.0, 0.0,
                0.0, 64.0, 0.0, TraderInstance.SpawnSource.MANUAL, List.of(),
                1_000L, 0L, 0L, false, TraderInstance.InstanceState.ACTIVE
        );
        assertTrue(selector.resolveActiveOffers(template, instance).isEmpty());
    }

    @Test
    void effectiveDemandDecaysOverTimeAndClampsAtZero() {
        OfferPoolSelector selector = new OfferPoolSelector();
        InstanceOfferStock stock = new InstanceOfferStock(UUID.randomUUID(), UUID.randomUUID(), 1, 2.0, 0L);

        assertEquals(1.0, selector.effectiveDemand(stock, 0.5, 120_000L), 0.0001);
        assertEquals(0.0, selector.effectiveDemand(stock, 0.5, 600_000L), 0.0001);
        assertEquals(0.0, selector.effectiveDemand(null, 0.5, 120_000L), 0.0001);
    }
}
