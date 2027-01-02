package com.taimo.timeflow7;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 위젯이 그리는 데 필요한 요약 데이터.
 * MainActivity의 WebView가 주입한 스크립트가 만든 JSON을 파싱하고,
 * 위젯이 갱신될 때 현재 시각 기준으로 "지금/다음" 타임블록을 다시 계산한다.
 */
final class Snapshot {
    static final String[] DAY_NAMES = {"일", "월", "화", "수", "목", "금", "토"};

    static final class Block {
        int day;
        String start = "";
        String end = "";
        String type = "core";
        String title = "";
    }

    static final class TaskItem {
        String text = "";
        boolean core;
    }

    static final class Schedule {
        Block current;
        Block next;
        int nextDayOffset;
        int minutesLeft;
    }

    String date = "";
    int pDone = 0;
    int openCount = 0;
    int coreCount = 0;
    boolean hasData = false;
    final List<Block> blocks = new ArrayList<>();
    final List<TaskItem> tasks = new ArrayList<>();

    static Snapshot parse(String raw) {
        Snapshot s = new Snapshot();
        if (raw == null || raw.trim().isEmpty()) return s;
        try {
            JSONObject o = new JSONObject(raw);
            s.date = o.optString("date", "");
            s.pDone = o.optInt("pDone", 0);
            s.openCount = o.optInt("openCount", 0);
            s.coreCount = o.optInt("coreCount", 0);
            JSONArray ba = o.optJSONArray("blocks");
            if (ba != null) {
                for (int i = 0; i < ba.length(); i++) {
                    JSONObject b = ba.optJSONObject(i);
                    if (b == null) continue;
                    Block bl = new Block();
                    bl.day = b.optInt("day", 0);
                    bl.start = b.optString("start", "");
                    bl.end = b.optString("end", "");
                    bl.type = b.optString("type", "core");
                    bl.title = b.optString("title", "");
                    if (!bl.start.isEmpty() || !bl.title.isEmpty()) s.blocks.add(bl);
                }
            }
            JSONArray ta = o.optJSONArray("tasks");
            if (ta != null) {
                for (int i = 0; i < ta.length(); i++) {
                    JSONObject t = ta.optJSONObject(i);
                    if (t == null) continue;
                    TaskItem ti = new TaskItem();
                    ti.text = t.optString("text", "");
                    ti.core = t.optBoolean("core", false);
                    if (!ti.text.isEmpty()) s.tasks.add(ti);
                }
            }
            s.hasData = true;
        } catch (Exception e) {
            s = new Snapshot();
        }
        return s;
    }

    int todayPrincipleCount(Calendar now) {
        if (!dateKey(now).equals(date)) return 0;
        if (pDone < 0) return 0;
        return Math.min(pDone, 7);
    }

    Schedule compute(Calendar now) {
        Schedule out = new Schedule();
        int todayDow = now.get(Calendar.DAY_OF_WEEK) - 1;
        int nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);

        List<Block> todays = new ArrayList<>();
        for (Block b : blocks) {
            if (b.day == todayDow) todays.add(b);
        }
        sortByStart(todays);

        for (Block b : todays) {
            int st = parseMinutes(b.start);
            int en = parseMinutes(b.end);
            if (st <= nowMin && nowMin < en) {
                out.current = b;
                out.minutesLeft = Math.max(0, en - nowMin);
                break;
            }
        }

        Block next = null;
        for (Block b : todays) {
            if (parseMinutes(b.start) > nowMin) {
                next = b;
                break;
            }
        }
        if (next == null) {
            for (int off = 1; off <= 7 && next == null; off++) {
                int dow = (todayDow + off) % 7;
                List<Block> list = new ArrayList<>();
                for (Block b : blocks) {
                    if (b.day == dow) list.add(b);
                }
                if (!list.isEmpty()) {
                    sortByStart(list);
                    next = list.get(0);
                    out.nextDayOffset = off;
                }
            }
        }
        out.next = next;
        return out;
    }

    static void sortByStart(List<Block> list) {
        Collections.sort(list, new Comparator<Block>() {
            @Override
            public int compare(Block a, Block b) {
                int d = parseMinutes(a.start) - parseMinutes(b.start);
                if (d != 0) return d;
                return parseMinutes(a.end) - parseMinutes(b.end);
            }
        });
    }

    static int parseMinutes(String hhmm) {
        if (hhmm == null || hhmm.indexOf(':') < 0) return 0;
        String[] p = hhmm.split(":");
        int h = 0;
        int m = 0;
        try {
            h = Integer.parseInt(p[0].trim());
        } catch (Exception ignored) {
        }
        if (p.length > 1) {
            try {
                m = Integer.parseInt(p[1].trim());
            } catch (Exception ignored) {
            }
        }
        return h * 60 + m;
    }

    static String dateKey(Calendar c) {
        return c.get(Calendar.YEAR) + "-" + pad2(c.get(Calendar.MONTH) + 1) + "-" + pad2(c.get(Calendar.DAY_OF_MONTH));
    }

    static String pad2(int n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }
}
