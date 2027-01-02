package com.taimo.timeflow7;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

import java.util.Calendar;

/**
 * 2×2(정사각) · 4×1(가로 띠) 위젯의 화면을 만든다.
 */
final class Widgets {

    static final String EXTRA_QUICK_ADD = "quick_add";
    private static final String ACTION_OPEN = "com.taimo.timeflow7.action.OPEN";
    private static final String ACTION_QUICK_ADD = "com.taimo.timeflow7.action.QUICK_ADD";

    private Widgets() {
    }

    static void updateAll(Context ctx) {
        Context app = ctx.getApplicationContext();
        Snapshot snap = Snapshot.parse(SnapshotStore.loadRaw(app));
        AppWidgetManager mgr = AppWidgetManager.getInstance(app);

        int[] smallIds = mgr.getAppWidgetIds(new ComponentName(app, TaimoWidgetSmallProvider.class));
        if (smallIds != null) {
            for (int id : smallIds) {
                mgr.updateAppWidget(id, buildSmall(app, snap));
            }
        }
        int[] barIds = mgr.getAppWidgetIds(new ComponentName(app, TaimoWidgetBarProvider.class));
        if (barIds != null) {
            for (int id : barIds) {
                mgr.updateAppWidget(id, buildBar(app, snap));
            }
        }
    }

    static RemoteViews buildSmall(Context ctx, Snapshot snap) {
        Calendar now = Calendar.getInstance();
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_small);
        int secondary = ctx.getColor(R.color.widget_text_secondary);

        rv.setTextViewText(R.id.w_small_pdone, snap.todayPrincipleCount(now) + "/7");
        rv.setOnClickPendingIntent(R.id.widget_small_root, openApp(ctx, false));

        if (!snap.hasData) {
            rv.setTextViewText(R.id.w_small_sched_label, "타이모");
            rv.setTextColor(R.id.w_small_sched_label, secondary);
            rv.setTextViewText(R.id.w_small_sched_title, "탭해서 타이모 열기");
            rv.setTextViewText(R.id.w_small_task, "일정·할 일이 여기에 보여요");
            rv.setTextColor(R.id.w_small_task, secondary);
            return rv;
        }

        Snapshot.Schedule sc = snap.compute(now);
        int todayDow = now.get(Calendar.DAY_OF_WEEK) - 1;

        if (sc.current != null) {
            rv.setTextViewText(R.id.w_small_sched_label,
                    "지금 · " + typeName(sc.current.type) + " · " + fmtMin(sc.minutesLeft) + " 남음");
            rv.setTextColor(R.id.w_small_sched_label, typeColor(ctx, sc.current.type));
            rv.setTextViewText(R.id.w_small_sched_title, emptyOr(sc.current.title, "타임블록"));
        } else if (sc.next != null) {
            rv.setTextViewText(R.id.w_small_sched_label,
                    whenLabel("다음", sc.nextDayOffset, todayDow) + " · " + sc.next.start);
            rv.setTextColor(R.id.w_small_sched_label, typeColor(ctx, sc.next.type));
            rv.setTextViewText(R.id.w_small_sched_title, emptyOr(sc.next.title, "타임블록"));
        } else {
            rv.setTextViewText(R.id.w_small_sched_label, "타임블록");
            rv.setTextColor(R.id.w_small_sched_label, secondary);
            rv.setTextViewText(R.id.w_small_sched_title, noScheduleText());
        }

        if (!snap.tasks.isEmpty()) {
            Snapshot.TaskItem t = snap.tasks.get(0);
            rv.setTextViewText(R.id.w_small_task, "○ " + (t.core ? "핵심 · " : "") + t.text);
            rv.setTextColor(R.id.w_small_task, t.core ? ctx.getColor(R.color.type_core) : secondary);
        } else {
            rv.setTextViewText(R.id.w_small_task, "남은 할 일이 없어요");
            rv.setTextColor(R.id.w_small_task, secondary);
        }
        return rv;
    }

    static RemoteViews buildBar(Context ctx, Snapshot snap) {
        Calendar now = Calendar.getInstance();
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_bar);
        int secondary = ctx.getColor(R.color.widget_text_secondary);

        rv.setTextViewText(R.id.w_bar_pdone, snap.todayPrincipleCount(now) + "/7");
        rv.setOnClickPendingIntent(R.id.widget_bar_root, openApp(ctx, false));
        rv.setOnClickPendingIntent(R.id.w_bar_add, openApp(ctx, true));

        if (!snap.hasData) {
            rv.setTextViewText(R.id.w_bar_label, "타이모");
            rv.setTextColor(R.id.w_bar_label, secondary);
            rv.setTextViewText(R.id.w_bar_title, "탭해서 타이모 열기");
            return rv;
        }

        Snapshot.Schedule sc = snap.compute(now);
        int todayDow = now.get(Calendar.DAY_OF_WEEK) - 1;

        if (sc.current != null) {
            rv.setTextViewText(R.id.w_bar_label,
                    "지금 · " + typeName(sc.current.type) + " " + range(sc.current));
            rv.setTextColor(R.id.w_bar_label, typeColor(ctx, sc.current.type));
            rv.setTextViewText(R.id.w_bar_title, emptyOr(sc.current.title, "타임블록"));
        } else if (sc.next != null) {
            rv.setTextViewText(R.id.w_bar_label,
                    whenLabel("다음", sc.nextDayOffset, todayDow) + " · " + typeName(sc.next.type) + " " + range(sc.next));
            rv.setTextColor(R.id.w_bar_label, typeColor(ctx, sc.next.type));
            rv.setTextViewText(R.id.w_bar_title, emptyOr(sc.next.title, "타임블록"));
        } else {
            rv.setTextViewText(R.id.w_bar_label, "타임블록");
            rv.setTextColor(R.id.w_bar_label, secondary);
            rv.setTextViewText(R.id.w_bar_title, noScheduleText());
        }
        return rv;
    }

    private static String noScheduleText() {
        return "예정된 타임블록이 없어요";
    }

    private static String range(Snapshot.Block b) {
        String s = b.start == null ? "" : b.start;
        String e = b.end == null ? "" : b.end;
        if (e.isEmpty()) return s;
        return s + "–" + e;
    }

    private static String whenLabel(String prefix, int off, int todayDow) {
        if (off <= 0) return prefix;
        if ("다음".equals(prefix)) {
            if (off == 1) return "내일";
            String day = Snapshot.DAY_NAMES[(todayDow + off) % 7] + "요일";
            if (off == 7) return "다음 주 " + day;
            return day;
        }
        return prefix;
    }

    private static String emptyOr(String s, String fallback) {
        return (s == null || s.trim().isEmpty()) ? fallback : s;
    }

    static String typeName(String type) {
        if ("batch".equals(type)) return "배칭(묶음)";
        if ("buffer".equals(type)) return "여유 버퍼";
        if ("delegate".equals(type)) return "위임·AI";
        return "핵심(원씽)";
    }

    private static int typeColor(Context ctx, String type) {
        if ("batch".equals(type)) return ctx.getColor(R.color.type_batch);
        if ("buffer".equals(type)) return ctx.getColor(R.color.type_buffer);
        if ("delegate".equals(type)) return ctx.getColor(R.color.type_delegate);
        return ctx.getColor(R.color.type_core);
    }

    static String fmtMin(int mins) {
        mins = Math.max(0, mins);
        int h = mins / 60;
        int m = mins % 60;
        if (h > 0 && m > 0) return h + "시간 " + m + "분";
        if (h > 0) return h + "시간";
        return m + "분";
    }

    private static PendingIntent openApp(Context ctx, boolean quickAdd) {
        Intent i = new Intent(ctx, MainActivity.class);
        i.setAction(quickAdd ? ACTION_QUICK_ADD : ACTION_OPEN);
        if (quickAdd) i.putExtra(EXTRA_QUICK_ADD, true);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getActivity(ctx, quickAdd ? 0x7102 : 0x7101, i, flags);
    }
}
