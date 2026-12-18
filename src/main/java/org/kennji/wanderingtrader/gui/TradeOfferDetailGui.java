package org.kennji.wanderingtrader.gui;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;
import org.kennji.wanderingtrader.model.TradeOffer;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.service.TraderLifecycleService;
import org.kennji.wanderingtrader.util.Permissions;
import org.kennji.wanderingtrader.util.TaskScheduler;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

public final class TradeOfferDetailGui {
    private static final DecimalFormat NUM_FMT = new DecimalFormat("0.##");

    private final GuiTheme theme;
    private final TaskScheduler scheduler;
    private final TraderLifecycleService lifecycle;
    private final TradeOfferListGui listGui;

    public TradeOfferDetailGui(
            GuiTheme theme,
            TaskScheduler scheduler,
            TraderLifecycleService lifecycle,
            TradeOfferListGui listGui
    ) {
        this.theme = Objects.requireNonNull(theme, "theme");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.listGui = Objects.requireNonNull(listGui, "listGui");
    }

    public void openExisting(Player player, UUID templateId, int offerIndex, int returnPage) {
        TraderTemplate template = lifecycle.template(templateId).orElse(null);
        if (template == null || offerIndex < 0 || offerIndex >= template.offers().size()) {
            listGui.open(player, templateId, returnPage);
            return;
        }
        openDraft(player, templateId, template.offers().get(offerIndex), offerIndex, returnPage);
    }

    public void openDraft(Player player, UUID templateId, TradeOffer initialOffer, int offerIndex, int returnPage) {
        OfferDraft draft = new OfferDraft(templateId, offerIndex, returnPage, initialOffer);
        openDraftSession(player, draft);
    }

    private void openDraftSession(Player player, OfferDraft draft) {
        String title = theme.formatTitle("offer-detail.title", Map.of());
        GuiSpec.Builder spec = theme.newScreen(title, theme.rows("offer-detail"), false).permission(Permissions.EDIT);

        addItemSlots(spec, draft);
        addCostAndPoolControls(spec, draft);
        addFooterActions(spec, draft);

        theme.guiManager().open(player, spec.build(), Map.of("offerId", draft.offerId.toString()));
    }

    private void addItemSlots(GuiSpec.Builder spec, OfferDraft draft) {
        int slotOne = theme.slot("offer-detail.slot-one", 10);
        spec.dynamic(slotOne,
                s -> draft.ingredientOne != null ? draft.ingredientOne.clone()
                        : theme.renderItem("offer-detail.placeholder-one", Map.of(), Map.of()),
                click -> {
                    ItemStack cursor = click.cursor();
                    if (cursor != null && !cursor.getType().isAir()) {
                        draft.ingredientOne = cursor.clone();
                    } else if (click.isRightClick() || click.clickType() == ClickType.DROP) {
                        draft.ingredientOne = null;
                    } else {
                        ItemStack hand = click.player().getInventory().getItemInMainHand();
                        if (!hand.getType().isAir()) {
                            draft.ingredientOne = hand.clone();
                        }
                    }
                    click.session().refreshSlot(slotOne);
                });

        int slotTwo = theme.slot("offer-detail.slot-two", 11);
        spec.dynamic(slotTwo,
                s -> draft.ingredientTwo != null ? draft.ingredientTwo.clone()
                        : theme.renderItem("offer-detail.placeholder-two", Map.of(), Map.of()),
                click -> {
                    ItemStack cursor = click.cursor();
                    if (cursor != null && !cursor.getType().isAir()) {
                        draft.ingredientTwo = cursor.clone();
                    } else if (click.isRightClick() || click.clickType() == ClickType.DROP) {
                        draft.ingredientTwo = null;
                    } else {
                        ItemStack hand = click.player().getInventory().getItemInMainHand();
                        if (!hand.getType().isAir()) {
                            draft.ingredientTwo = hand.clone();
                        }
                    }
                    click.session().refreshSlot(slotTwo);
                });

        int slotRes = theme.slot("offer-detail.slot-result", 13);
        spec.dynamic(slotRes,
                s -> draft.result != null ? draft.result.clone()
                        : theme.renderItem("offer-detail.placeholder-result", Map.of(), Map.of()),
                click -> {
                    ItemStack cursor = click.cursor();
                    if (cursor != null && !cursor.getType().isAir()) {
                        draft.result = cursor.clone();
                    } else {
                        ItemStack hand = click.player().getInventory().getItemInMainHand();
                        if (!hand.getType().isAir()) {
                            draft.result = hand.clone();
                        }
                    }
                    click.session().refreshSlot(slotRes);
                });

        spec.dynamic(theme.slot("offer-detail.commands.slot", 16),
                s -> theme.renderItem("offer-detail.commands",
                        Map.of("count", Integer.toString(draft.commands.size())), Map.of()),
                click -> {
                    if (click.isShiftClick() && click.isRightClick()) {
                        draft.commands.clear();
                        click.session().refreshSlot(click.slot());
                        return;
                    }
                    promptText(click.player(), draft, val -> {
                        if (!val.isBlank()) {
                            draft.commands.add(val.trim());
                        }
                    });
                });
    }

    private void addCostAndPoolControls(GuiSpec.Builder spec, OfferDraft draft) {
        spec.dynamic(theme.slot("offer-detail.money.slot", 19),
                s -> theme.renderItem("offer-detail.money", Map.of(
                        "money", NUM_FMT.format(draft.costMoney),
                        "currency", draft.currencyId == null ? "default" : draft.currencyId
                ), Map.of()),
                click -> {
                    if (click.isRightClick()) {
                        promptText(click.player(), draft, val -> draft.currencyId = val.isBlank() ? null : val.trim());
                    } else {
                        promptText(click.player(), draft, val -> {
                            Double parsed = parseNonNegativeDouble(val);
                            if (parsed == null) {
                                theme.messages().send(click.player(), "editor.anvil-invalid-number");
                            } else {
                                draft.costMoney = parsed;
                            }
                        });
                    }
                });

        spec.dynamic(theme.slot("offer-detail.points.slot", 20),
                s -> theme.renderItem("offer-detail.points", Map.of("points", Integer.toString(draft.costPoints)), Map.of()),
                click -> promptText(click.player(), draft, val -> {
                    Integer parsed = parseNonNegativeInt(val);
                    if (parsed == null) {
                        theme.messages().send(click.player(), "editor.anvil-invalid-number");
                    } else {
                        draft.costPoints = parsed;
                    }
                }));

        spec.dynamic(theme.slot("offer-detail.max-uses.slot", 21),
                s -> theme.renderItem("offer-detail.max-uses", Map.of("value", Integer.toString(draft.maxUses)), Map.of()),
                click -> {
                    if (click.isShiftClick() && click.isLeftClick()) {
                        promptText(click.player(), draft, val -> {
                            Integer parsed = parseNonNegativeInt(val);
                            if (parsed == null || parsed < 1) {
                                theme.messages().send(click.player(), "editor.anvil-invalid-number");
                            } else {
                                draft.maxUses = parsed;
                            }
                        });
                        return;
                    }
                    int delta = click.isRightClick() ? -10 : 10;
                    draft.maxUses = Math.max(1, draft.maxUses + delta);
                    click.session().refreshSlot(click.slot());
                });

        spec.dynamic(theme.slot("offer-detail.player-max-uses.slot", 22),
                s -> theme.renderItem("offer-detail.player-max-uses", Map.of("value", Integer.toString(draft.playerMaxUses)), Map.of()),
                click -> {
                    draft.playerMaxUses = Math.max(0, draft.playerMaxUses + (click.isRightClick() ? -1 : 1));
                    click.session().refreshSlot(click.slot());
                });

        spec.dynamic(theme.slot("offer-detail.cooldown.slot", 23),
                s -> theme.renderItem("offer-detail.cooldown", Map.of("value", Integer.toString(draft.cooldownSeconds)), Map.of()),
                click -> {
                    draft.cooldownSeconds = Math.max(0, draft.cooldownSeconds + (click.isRightClick() ? -30 : 30));
                    click.session().refreshSlot(click.slot());
                });

        spec.dynamic(theme.slot("offer-detail.weight.slot", 24),
                s -> theme.renderItem("offer-detail.weight", Map.of("value", NUM_FMT.format(draft.weight)), Map.of()),
                click -> {
                    draft.weight = Math.max(1.0, draft.weight + (click.isRightClick() ? -5.0 : 5.0));
                    click.session().refreshSlot(click.slot());
                });

        spec.dynamic(theme.slot("offer-detail.price-multiplier.slot", 25),
                s -> theme.renderItem("offer-detail.price-multiplier", Map.of("value", NUM_FMT.format(draft.priceMultiplier)), Map.of()),
                click -> {
                    float next = draft.priceMultiplier + (click.isRightClick() ? -0.05f : 0.05f);
                    draft.priceMultiplier = Math.max(0.0f, Math.round(next * 100.0f) / 100.0f);
                    click.session().refreshSlot(click.slot());
                });

        spec.dynamic(theme.slot("offer-detail.experience-reward.slot", 28),
                s -> theme.renderItem("offer-detail.experience-reward", Map.of(),
                        Map.of("state", theme.toggleComponent(draft.experienceReward))),
                click -> {
                    draft.experienceReward = !draft.experienceReward;
                    click.session().refreshSlot(click.slot());
                });

        String noneText = theme.messages().getRaw("common.none", "None");
        spec.dynamic(theme.slot("offer-detail.permission.slot", 29),
                s -> theme.renderItem("offer-detail.permission",
                        Map.of("value", draft.requiredPermission == null ? noneText : draft.requiredPermission), Map.of()),
                click -> promptText(click.player(), draft,
                        val -> draft.requiredPermission = val.isBlank() ? null : val.trim()));
    }

    private void addFooterActions(GuiSpec.Builder spec, OfferDraft draft) {
        theme.addBackButton(spec, "offer-detail", 36, p -> listGui.open(p, draft.templateId, draft.returnPage));

        spec.dynamic(theme.slot("offer-detail.save.slot", 40),
                s -> theme.renderItem("offer-detail.save", Map.of(), Map.of()),
                click -> saveOfferAndReturn(click.player(), draft));

        spec.dynamic(theme.slot("offer-detail.delete.slot", 44),
                s -> s.boolOr("confirmDelete", false)
                        ? theme.confirmItem("offer-detail.delete", Material.TNT)
                        : theme.staticItem("offer-detail.delete", Material.TNT),
                click -> {
                    if (!click.session().boolOr("confirmDelete", false)) {
                        click.session().setData("confirmDelete", true);
                        return;
                    }
                    deleteOfferAndReturn(click.player(), draft);
                });
    }

    private void saveOfferAndReturn(Player player, OfferDraft draft) {
        if (draft.result == null || draft.result.getType().isAir()
                || (draft.ingredientOne == null && draft.costMoney <= 0.0 && draft.costPoints <= 0)) {
            theme.messages().send(player, "trade.invalid-row");
            return;
        }
        TraderTemplate current = lifecycle.template(draft.templateId).orElse(null);
        if (current == null) {
            listGui.open(player, draft.templateId, draft.returnPage);
            return;
        }
        TradeOffer built = draft.toOffer();
        List<TradeOffer> mutable = new ArrayList<>(current.offers());
        if (draft.offerIndex >= 0 && draft.offerIndex < mutable.size()) {
            mutable.set(draft.offerIndex, built);
        } else {
            mutable.add(built);
        }
        long expectedRev = current.revision();
        TraderTemplate next = current.copy();
        next.offers(mutable);
        lifecycle.saveTemplate(next, expectedRev).thenAccept(ok -> scheduler.runSync(() -> {
            if (Boolean.TRUE.equals(ok)) {
                theme.messages().send(player, "trade.saved",
                        Map.of("count", Integer.toString(mutable.size())),
                        Map.of("name", theme.messages().parse(next.displayName())));
            } else {
                theme.messages().send(player, "common.stale-data");
            }
            listGui.open(player, draft.templateId, draft.returnPage);
        }));
    }

    private void deleteOfferAndReturn(Player player, OfferDraft draft) {
        if (draft.offerIndex < 0) {
            listGui.open(player, draft.templateId, draft.returnPage);
            return;
        }
        TraderTemplate current = lifecycle.template(draft.templateId).orElse(null);
        if (current == null || draft.offerIndex >= current.offers().size()) {
            listGui.open(player, draft.templateId, draft.returnPage);
            return;
        }
        List<TradeOffer> mutable = new ArrayList<>(current.offers());
        mutable.remove(draft.offerIndex);
        long expectedRev = current.revision();
        TraderTemplate next = current.copy();
        next.offers(mutable);
        lifecycle.saveTemplate(next, expectedRev).thenAccept(ok -> scheduler.runSync(() -> {
            theme.messages().send(player, Boolean.TRUE.equals(ok) ? "editor.saved" : "common.stale-data",
                    Map.of(), Map.of("name", theme.messages().parse(next.displayName())));
            listGui.open(player, draft.templateId, draft.returnPage);
        }));
    }

    private void promptText(Player player, OfferDraft draft, Consumer<String> onResult) {
        theme.guiManager().promptChat(player, "editor.chat-prompt", Map.of(), val -> {
            onResult.accept(val);
            openDraftSession(player, draft);
        }, () -> openDraftSession(player, draft));
    }

    private static Double parseNonNegativeDouble(String raw) {
        try {
            double v = Double.parseDouble(raw.trim().replace(",", ""));
            return Double.isFinite(v) && v >= 0.0 ? v : null;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static Integer parseNonNegativeInt(String raw) {
        try {
            int v = Integer.parseInt(raw.trim());
            return v >= 0 ? v : null;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static final class OfferDraft {
        final UUID templateId;
        final int offerIndex;
        final int returnPage;
        final UUID offerId;
        ItemStack ingredientOne;
        ItemStack ingredientTwo;
        ItemStack result;
        final String coreItemResult;
        double costMoney;
        String currencyId;
        int costPoints;
        double weight;
        int maxUses;
        int playerMaxUses;
        int cooldownSeconds;
        boolean experienceReward;
        float priceMultiplier;
        final double minPriceFactor;
        final double maxPriceFactor;
        String requiredPermission;
        final List<String> commands;

        OfferDraft(UUID templateId, int offerIndex, int returnPage, TradeOffer src) {
            this.templateId = templateId;
            this.offerIndex = offerIndex;
            this.returnPage = returnPage;
            this.offerId = src.offerId();
            this.ingredientOne = src.ingredientOne();
            this.ingredientTwo = src.ingredientTwo();
            this.result = src.result();
            this.coreItemResult = src.coreItemResult();
            this.costMoney = src.costMoney();
            this.currencyId = src.currencyId();
            this.costPoints = src.costPoints();
            this.weight = src.weight();
            this.maxUses = src.maxUses();
            this.playerMaxUses = src.playerMaxUses();
            this.cooldownSeconds = src.cooldownSeconds();
            this.experienceReward = src.experienceReward();
            this.priceMultiplier = src.priceMultiplier();
            this.minPriceFactor = src.minPriceFactor();
            this.maxPriceFactor = src.maxPriceFactor();
            this.requiredPermission = src.requiredPermission();
            this.commands = new ArrayList<>(src.commands());
        }

        TradeOffer toOffer() {
            return new TradeOffer(offerId, ingredientOne, ingredientTwo, result, coreItemResult,
                    costMoney, currencyId, costPoints, weight, maxUses, playerMaxUses,
                    cooldownSeconds, experienceReward, priceMultiplier, minPriceFactor, maxPriceFactor,
                    requiredPermission, commands);
        }
    }
}
