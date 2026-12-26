package com.levelup.receipts.app;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.Arrays;
import java.util.Comparator;

/** 카드사·페이 앱의 결제 알림을 읽어 PayCenter로 넘긴다. 알림창에 남아 있는 지난 알림도 다시 읽을 수 있다. */
public class PayNotifListener extends NotificationListenerService {
    private static PayNotifListener instance;

    @Override public void onListenerConnected() { instance = this; }
    @Override public void onListenerDisconnected() { instance = null; }
    @Override public void onDestroy() { instance = null; super.onDestroy(); }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        feed(sbn, false);
    }

    /** 결제 알림이면 확인 대기 목록에 넣고 true. quiet면 "추가할까요?" 알림은 띄우지 않는다. */
    private boolean feed(StatusBarNotification sbn, boolean quiet) {
        if (sbn == null || getPackageName().equals(sbn.getPackageName())) return false;
        Notification n = sbn.getNotification();
        if (n == null || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return false;
        Bundle x = n.extras;
        if (x == null) return false;
        CharSequence title = x.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence big = x.getCharSequence(Notification.EXTRA_BIG_TEXT);
        CharSequence text = big != null ? big : x.getCharSequence(Notification.EXTRA_TEXT);
        if (text == null) return false;
        return PayCenter.handle(getApplicationContext(), (title == null ? "" : title + " ") + text, "notif", sbn.getPackageName(), sbn.getPostTime(), quiet);
    }

    /** 알림창에 남아 있는 알림을 오래된 것부터 읽는다. 새로 넣은 건수, 아직 연결 전이면 -1. */
    static int scanActive(Context ctx) {
        PayNotifListener l = instance;
        if (l != null) {
            try {
                StatusBarNotification[] all = l.getActiveNotifications();
                if (all != null) {
                    Arrays.sort(all, Comparator.comparingLong(StatusBarNotification::getPostTime));
                    int added = 0;
                    for (StatusBarNotification s : all) if (l.feed(s, true)) added++;
                    return added;
                }
            } catch (SecurityException ignored) { }
        }
        if (Build.VERSION.SDK_INT >= 24) requestRebind(new ComponentName(ctx, PayNotifListener.class));
        return -1;
    }
}
