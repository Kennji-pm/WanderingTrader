package org.kennji.wanderingtrader.gui;

import org.bukkit.entity.Player;
import org.kennji.wanderingtrader.model.TraderTemplate;
import org.kennji.wanderingtrader.service.TraderLifecycleService;
import org.kennji.wanderingtrader.util.IdMatcher;
import org.kennji.wanderingtrader.util.Permissions;
import org.kennji.wanderingtrader.util.TaskScheduler;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class TemplateListGui {
    public enum FilterMode {
        ALL,
        RANDOM_ENABLED,
        HAS_OFFERS;

        public FilterMode next() {
            FilterMode[] values = values();
            return values[(ordinal() + 1) % values.length];
        }
    }

    private final GuiTheme theme;
    private final TaskScheduler scheduler;
    private final TraderLifecycleService lifecycle;
    private final AdminHubGui adminHub;
    private TemplateEditorGui editorGui;

    public TemplateListGui(
            GuiTheme theme,
            TaskScheduler scheduler,
            TraderLifecycleService lifecycle,
            AdminHubGui adminHub
    ) {
        this.theme = Objects.requireNonNull(theme, "theme");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.lifecycle = Objects.requireNonNull(lifecycle, "lifecycle");
        this.adminHub = Objects.requireNonNull(adminHub, "adminHub");
    }

    public void attachEditorGui(TemplateEditorGui editorGui) {
        this.editorGui = editorGui;
    }

    public void open(Player player, int requestedPage, FilterMode requestedFilter) {
        FilterMode filter = Objects.requireNonNullElse(requestedFilter, FilterMode.ALL);
        List<TraderTemplate> all = lifecycle.templates();
        List<TraderTemplate> filtered = applyFilter(all, filter);
        int[] contentSlots = theme.contentSlots("list");
        int pages = GuiTheme.totalPages(filtered.size(), contentSlots.length);
        int page = Math.max(1, Math.min(pages, requestedPage));

        String title = theme.formatTitle("list.title",
                Map.of("page", Integer.toString(page), "pages", Integer.toString(pages)));
        GuiSpec.Builder spec = theme.newScreen(title, theme.rows("list"), true).permission(Permissions.EDIT);

        int start = (page - 1) * contentSlots.length;
        for (int i = 0; i < contentSlots.length; i++) {
            int idx = start + i;
            if (idx >= filtered.size()) {
                break;
            }
            TraderTemplate t = filtered.get(idx);
            spec.dynamic(contentSlots[i],
                    s -> theme.renderItem("list.template-item", Map.of(
                            "slug", t.slug(),
                            "id", IdMatcher.shortId(t.id()),
                            "mode", t.tradeMode().name(),
                            "offers", Integer.toString(t.offers().size()),
                            "instances", Integer.toString(lifecycle.instanceCountForTemplate(t.id()))
                    ), Map.of(
                            "name", theme.messages().parse(t.displayName()),
                            "rarity", theme.rarityComponent(t.rarity()),
                            "random", theme.toggleComponent(t.randomSpawnEnabled())
                    )),
                    click -> {
                        if (editorGui != null) {
                            editorGui.open(click.player(), t.id());
                        }
                    });
        }

        String filterLabel = theme.str("list.filter-labels." + filter.name().toLowerCase(Locale.ROOT), filter.name());
        spec.dynamic(theme.slot("list.filter.slot", 48),
                s -> theme.renderItem("list.filter", Map.of("filter", filterLabel), Map.of()),
                click -> open(click.player(), 1, filter.next()));

        spec.slot(theme.slot("list.create.slot", 49),
                s -> theme.renderItem("list.create", Map.of(), Map.of()),
                click -> promptCreate(click.player(), page, filter),
                Permissions.CREATE, 500L);

        theme.addBackButton(spec, "list", 46, adminHub::open);
        theme.addCloseButton(spec, "list", 50);
        theme.addPagination(spec, "list", page, pages, next -> open(player, next, filter));
        theme.guiManager().open(player, spec.build(), Map.of("page", page));
    }

    private void promptCreate(Player player, int page, FilterMode filter) {
        theme.guiManager().promptChat(player, "editor.chat-prompt", Map.of(), raw -> {
            String slug = TraderTemplate.normalizeSlug(raw);
            if (slug.isEmpty()) {
                theme.messages().send(player, "common.invalid-slug");
                open(player, page, filter);
                return;
            }
            lifecycle.createTemplate(slug, null).thenAccept(created -> scheduler.runSync(() -> {
                if (created.isEmpty()) {
                    theme.messages().send(player, "command.duplicate-slug", Map.of("slug", slug));
                    open(player, page, filter);
                    return;
                }
                TraderTemplate t = created.get();
                theme.messages().send(player, "command.created", Map.of(
                        "slug", t.slug(),
                        "id", IdMatcher.shortId(t.id())
                ), Map.of("name", theme.messages().parse(t.displayName())));
                if (editorGui != null) {
                    editorGui.open(player, t.id());
                } else {
                    open(player, page, filter);
                }
            }));
        }, () -> open(player, page, filter));
    }

    private static List<TraderTemplate> applyFilter(List<TraderTemplate> all, FilterMode filter) {
        return switch (filter) {
            case ALL -> all;
            case RANDOM_ENABLED -> all.stream().filter(TraderTemplate::randomSpawnEnabled).toList();
            case HAS_OFFERS -> all.stream().filter(t -> !t.offers().isEmpty()).toList();
        };
    }
}
