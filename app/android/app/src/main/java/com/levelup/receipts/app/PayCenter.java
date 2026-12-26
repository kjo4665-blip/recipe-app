package com.levelup.receipts.app;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.NumberFormat;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** 결제 문자·알림을 받아 확인 대기 목록에 쌓고 "추가할까요?" 알림을 띄운다. 원문은 저장하지 않는다. */
public final class PayCenter {
    static final String PREFS = "pay";
    static final String CHANNEL = "pay";
    static final String EXTRA_ID = "payId";
    static final String ACTION_IGNORE = "com.levelup.receipts.app.PAY_IGNORE";
    static final String ACTION_MUTE = "com.levelup.receipts.app.PAY_MUTE";

    private PayCenter() {}

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    static synchronized void handle(Context ctx, String text, String source) { handle(ctx, text, source, ""); }

    static synchronized void handle(Context ctx, String text, String source, String pkg) {
        handle(ctx, text, source, pkg, System.currentTimeMillis(), false);
    }

    /** at = 알림·문자를 받은 시각. 새 항목을 만들었으면 true. */
    static synchronized boolean handle(Context ctx, String text, String source, String pkg, long at, boolean quiet) {
        SharedPreferences p = prefs(ctx);
        if ("sms".equals(source) && !p.getBoolean("sms_on", false)) return false;
        if ("notif".equals(source) && !p.getBoolean("notif_on", false)) return false;
        java.util.Calendar when = java.util.Calendar.getInstance();
        when.setTimeInMillis(at);
        PayParser.Info i = PayParser.parse(text, when, pkg);
        if (i == null) return false;
        String cardKey = (i.company + " " + i.card).trim();
        if (!i.card.isEmpty() && p.getStringSet("ignored", new HashSet<>()).contains(cardKey)) return false;
        try {
            JSONArray recent = new JSONArray(p.getString("recent", "[]"));
            String key = i.key();
            for (int k = 0; k < recent.length(); k++) if (key.equals(recent.optString(k))) return false;
            recent.put(key);
            while (recent.length() > 300) recent.remove(0);

            // 같은 결제가 다른 앱 알림으로 또 오면 하나로 합친다.
            // 같은 금액·날짜·종류, 5분 안, 카드 번호가 서로 다르지 않고,
            // 둘 다 정확한 시각이 있으면 시각도 같아야 한다. 짝은 한 번만 맺는다.
            long nowMs = at;
            JSONArray rp = new JSONArray(p.getString("recentPay", "[]")), rpOut = new JSONArray();
            JSONObject mate = null;
            for (int k = 0; k < rp.length(); k++) {
                JSONObject r = rp.optJSONObject(k); if (r == null || nowMs - r.optLong("at") > 30 * 60 * 1000L) continue;
                rpOut.put(r);
                if (mate != null || r.optBoolean("paired")) continue;
                if (r.optLong("amount") != i.amount || !i.date.equals(r.optString("date")) || !i.kind.equals(r.optString("kind"))) continue;
                if (Math.abs(nowMs - r.optLong("at")) > 5 * 60 * 1000L) continue;
                String rc = r.optString("card"), rco = r.optString("company");
                if (!rc.isEmpty() && !i.card.isEmpty() && !rc.equals(i.card)) continue;
                if (!rco.isEmpty() && !i.company.isEmpty() && !rco.equals(i.company)) continue;
                if (!r.optBoolean("noDate") && !i.noDate && !i.time.equals(r.optString("time"))) continue;
                mate = r;
            }
            if (mate != null) {
                mate.put("paired", true);
                JSONArray pend0 = new JSONArray(p.getString("pending", "[]"));
                for (int k = 0; k < pend0.length(); k++) {
                    JSONObject q = pend0.optJSONObject(k);
                    if (q == null || !mate.optString("id").equals(q.optString("id"))) continue;
                    boolean changed = false;
                    if (!i.place.isEmpty() && (q.optString("place").isEmpty() || (q.optBoolean("noDate") == false && i.noDate && i.place.length() > q.optString("place").length()))) { q.put("place", i.place); changed = true; }
                    if (q.optString("card").isEmpty() && !i.card.isEmpty()) { q.put("card", i.card); changed = true; }
                    if (q.optString("company").isEmpty() && !i.company.isEmpty()) { q.put("company", i.company); changed = true; }
                    if (q.optString("install").isEmpty() && !i.install.isEmpty()) { q.put("install", i.install); changed = true; }
                    if (q.optBoolean("noDate") && !i.noDate) { q.put("time", i.time); q.put("noDate", false); changed = true; }
                    if (changed && !quiet) notifyItem(ctx, q);
                    p.edit().putString("pending", pend0.toString()).apply();
                    break;
                }
                p.edit().putString("recent", recent.toString()).putString("recentPay", rpOut.toString()).apply();
                return false;
            }
            String newId = UUID.randomUUID().toString().substring(0, 12);
            JSONObject rr = new JSONObject();
            rr.put("id", newId); rr.put("amount", i.amount); rr.put("date", i.date); rr.put("kind", i.kind);
            rr.put("company", i.company); rr.put("card", i.card); rr.put("time", i.time); rr.put("noDate", i.noDate); rr.put("at", nowMs);
            rpOut.put(rr);
            p.edit().putString("recentPay", rpOut.toString()).apply();

            JSONObject o = new JSONObject();
            o.put("id", newId);
            o.put("noDate", i.noDate);
            o.put("kind", i.kind); o.put("company", i.company); o.put("card", i.card);
            o.put("amount", i.amount); o.put("date", i.date); o.put("time", i.time);
            o.put("place", i.place); o.put("install", i.install); o.put("source", source);
            o.put("at", at);
            JSONArray pend = new JSONArray(p.getString("pending", "[]"));
            pend.put(o);
            while (pend.length() > 100) pend.remove(0);
            p.edit().putString("recent", recent.toString()).putString("pending", pend.toString()).apply();
            if (!quiet) notifyItem(ctx, o);
            return true;
        } catch (Exception ignored) { return false; }
    }

    static synchronized JSONArray pending(Context ctx) {
        try { return new JSONArray(prefs(ctx).getString("pending", "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    static synchronized void remove(Context ctx, String id) {
        JSONArray pend = pending(ctx), out = new JSONArray();
        for (int k = 0; k < pend.length(); k++) { JSONObject o = pend.optJSONObject(k); if (o != null && !id.equals(o.optString("id"))) out.put(o); }
        prefs(ctx).edit().putString("pending", out.toString()).apply();
        NotificationManagerCompat.from(ctx).cancel(id.hashCode());
    }

    static synchronized void mute(Context ctx, String id) {
        JSONArray pend = pending(ctx);
        String cardKey = null;
        for (int k = 0; k < pend.length(); k++) { JSONObject o = pend.optJSONObject(k); if (o != null && id.equals(o.optString("id"))) cardKey = (o.optString("company") + " " + o.optString("card")).trim(); }
        if (cardKey == null || cardKey.isEmpty()) { remove(ctx, id); return; }
        Set<String> ig = new HashSet<>(prefs(ctx).getStringSet("ignored", new HashSet<>()));
        ig.add(cardKey);
        JSONArray out = new JSONArray();
        for (int k = 0; k < pend.length(); k++) {
            JSONObject o = pend.optJSONObject(k); if (o == null) continue;
            String ck = (o.optString("company") + " " + o.optString("card")).trim();
            if (cardKey.equals(ck)) NotificationManagerCompat.from(ctx).cancel(o.optString("id").hashCode()); else out.put(o);
        }
        prefs(ctx).edit().putStringSet("ignored", ig).putString("pending", out.toString()).apply();
    }

    static void ensureChannel(Context ctx) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "결제 알림", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("카드 결제를 가계부에 추가할지 물어봐요");
            ctx.getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
    }

    private static void notifyItem(Context ctx, JSONObject o) {
        ensureChannel(ctx);
        String id = o.optString("id");
        int nid = id.hashCode();
        String won = NumberFormat.getNumberInstance(Locale.KOREA).format(o.optLong("amount")) + "원";
        String place = o.optString("place");
        String kind = o.optString("kind");
        boolean cancel = "cancel".equals(kind), dep = "deposit".equals(kind), wd = "withdraw".equals(kind), bank = dep || wd;
        String title = bank ? (dep ? "입금 +" : "출금 −") + won + (place.isEmpty() ? "" : " · " + place)
                            : (cancel ? "결제 취소 · " : "") + (place.isEmpty() ? "카드 결제" : place) + " " + won;
        String card = (o.optString("company") + " " + o.optString("card")).trim();
        String when = o.optString("date").length() >= 10 ? o.optString("date").substring(5).replace('-', '/') + " " + o.optString("time") : "";
        String body = (bank ? "통장 내역에 추가할까요?" : cancel ? "가계부에서 찾아 정리할까요?" : "가계부에 추가할까요?") + "  " + card + (when.isEmpty() ? "" : " · " + when);

        int fl = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        Intent open = new Intent(ctx, MainActivity.class).putExtra(EXTRA_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent piOpen = PendingIntent.getActivity(ctx, nid, open, fl);
        PendingIntent piIgnore = PendingIntent.getBroadcast(ctx, nid + 1, new Intent(ctx, PayActionReceiver.class).setAction(ACTION_IGNORE).putExtra(EXTRA_ID, id), fl);
        PendingIntent piMute = PendingIntent.getBroadcast(ctx, nid + 2, new Intent(ctx, PayActionReceiver.class).setAction(ACTION_MUTE).putExtra(EXTRA_ID, id), fl);

        NotificationCompat.Builder b = new NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pay)
            .setColor(0xFFF76707)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(piOpen)
            .setAutoCancel(true)
            .addAction(0, cancel ? "열기" : "추가", piOpen)
            .addAction(0, "무시", piIgnore);
        if (!card.isEmpty() && !o.optString("card").isEmpty()) b.addAction(0, bank ? "이 계좌는 묻지 않기" : "이 카드는 묻지 않기", piMute);
        try { NotificationManagerCompat.from(ctx).notify(nid, b.build()); } catch (SecurityException ignored) { }
    }
}
