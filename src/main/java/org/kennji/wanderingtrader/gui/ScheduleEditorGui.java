package org.kennji.wanderingtrader.gui;

import org.bukkit.entity.Player;
import org.kennji.wanderingtrader.model.TraderSchedule;
import org.kennji.wanderingtrader.service.SpawnWaveEngine;
import org.kennji.wanderingtrader.util.Permissions;
import org.kennji.wanderingtrader.util.TaskScheduler;

import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class ScheduleEditorGui {
    private final GuiTheme theme;
    private final TaskScheduler scheduler;
    private final SpawnWaveEngine spawnEngine;
    private final AdminHubGui adminHub;

    public ScheduleEditorGui(
            GuiTheme theme,
            TaskScheduler scheduler,
            SpawnWaveEngine spawnEngine,
            AdminHubGui adminHub
    ) {
        this.theme = Objects.requireNonNull(theme, "theme");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.spawnEngine = Objects.requireNonNull(spawnEngine, "spawnEngine");
        this.adminHub = Objects.requireNonNull(adminHub, "adminHub");
    }

    public void open(Player player, int requestedPage) {
        List<TraderSchedule> list = spawnEngine.schedules();
        int[] contentSlots = theme.contentSlots("schedules");
        int pages = GuiTheme.totalPages(list.size(), contentSlots.length);
        int page = Math.max(1, Math.min(pages, requestedPage));

        String title = theme.formatTitle("schedules.title",
                Map.of("page", Integer.toString(page), "pages", Integer.toString(pages)));
        GuiSpec.Builder spec = theme.newScreen(title, theme.rows("schedules"), true).permission(Permissions.SCHEDULE);

        int start = (page - 1) * contentSlots.length;
        for (int i = 0; i < contentSlots.length; i++) {
            int idx = start + i;
            if (idx >= list.size()) {
                break;
            }
            TraderSchedule sched = list.get(idx);
            spec.dynamic(contentSlots[i],
                    s -> theme.renderItem("schedules.entry", Map.of(
                            "id", sched.scheduleId(),
                            "template", sched.templateSlug(),
                            "type", sched.scheduleType().name(),
                            "expression", sched.expression()
                    ), Map.of("state", theme.toggleComponent(sched.enabled()))),
                    click -> {
                        if (click.isRightClick()) {
                            int count = spawnEngine.triggerWaveNow(sched.scheduleId());
                            theme.messages().send(click.player(), "command.wave-triggered", Map.of(
                                    "target", sched.scheduleId(),
                                    "count", Integer.toString(count)
                            ));
                            open(click.player(), page);
                            return;
                        }
                        spawnEngine.toggleSchedule(sched.scheduleId())
                                .thenRun(() -> scheduler.runSync(() -> open(click.player(), page)));
                    });
        }

        theme.addBackButton(spec, "schedules", 46, adminHub::open);
        spec.dynamic(theme.slot("schedules.refresh.slot", 49),
                s -> theme.renderItem("schedules.refresh", Map.of(), Map.of()),
                click -> open(click.player(), page));
        theme.addCloseButton(spec, "schedules", 50);
        theme.addPagination(spec, "schedules", page, pages, next -> open(player, next));
        theme.guiManager().open(player, spec.build(), Map.of("page", page));
    }
}
