package id.vyrja.fokusi;

import android.app.Notification;
import android.app.Person;
import android.app.RemoteInput;
import android.content.ComponentName;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * NotificationListenerService murni framework Android (tanpa AndroidX)
 * untuk membaca notifikasi WhatsApp & WA Business menjadi Smart Chat Bubble Ramzy.
 */
public class ChatNotificationListener extends NotificationListenerService {
    private static final int AVATAR_PX = 144;
    private static final Set<String> WA_PKGS = new HashSet<>(Arrays.asList(
            "com.whatsapp", "com.whatsapp.w4b"
    ));

    private static volatile ChatNotificationListener instance;
    private ChatBubbleSettings settings;
    private ChatBubbleManager manager;

    public static ChatNotificationListener getInstance() {
        return instance;
    }

    public static void requestRebindSafe(Context ctx) {
        try {
            if (Build.VERSION.SDK_INT >= 24) {
                requestRebind(new ComponentName(ctx, ChatNotificationListener.class));
            }
        } catch (Throwable ignored) { }
    }

    public static void notifySettingsChanged() {
        ChatNotificationListener l = instance;
        if (l != null) l.onSettingsChanged();
    }

    public static void notifyGameFocusChanged(boolean gameFocused) {
        ChatNotificationListener l = instance;
        if (l != null && l.manager != null) {
            l.manager.onGameFocusChanged(gameFocused);
        }
    }

    public static void clearAll() {
        ChatNotificationListener l = instance;
        if (l != null) {
            l.clearData();
        } else {
            ConversationStore.clear();
        }
    }

    public static void clearGroupsOnly() {
        java.util.List<String> removed = ConversationStore.clearGroupsOnly();
        ChatNotificationListener l = instance;
        if (l != null && l.manager != null) {
            for (String id : removed) l.manager.removeConversation(id);
        }
    }

    public static boolean openUniversalChat() {
        ChatNotificationListener l = instance;
        return l != null && l.manager != null && l.manager.openMostRecentReply();
    }

    public static boolean openConversation(String convId) {
        ChatNotificationListener l = instance;
        return l != null && l.manager != null && l.manager.openConversation(convId);
    }

    @Override public void onCreate() {
        super.onCreate();
        settings = new ChatBubbleSettings(this);
    }

    @Override public void onListenerConnected() {
        super.onListenerConnected();
        instance = this;
        if (settings == null) settings = new ChatBubbleSettings(this);
        if (manager == null) manager = new ChatBubbleManager(this, settings);
        reprocessActive();
    }

    @Override public void onListenerDisconnected() {
        if (manager != null) manager.tearDownAll();
        super.onListenerDisconnected();
    }

    @Override public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (manager != null) manager.onScreenChanged();
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            ConversationStore.trimBitmaps();
        }
    }

    @Override public void onDestroy() {
        if (manager != null) manager.tearDownAll();
        if (instance == this) instance = null;
        super.onDestroy();
    }

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            handle(sbn);
        } catch (Throwable ignored) { }
    }

    @Override public void onNotificationRemoved(StatusBarNotification sbn) {
        // Perbaikan bug PRD #4: buang chat head saat notifikasi WA dibersihkan dari shade
        if (sbn == null) return;
        try {
            String removedId = ConversationStore.idByNotifKey(sbn.getKey());
            if (removedId != null && manager != null) {
                manager.onNotificationCleared(removedId);
            }
        } catch (Throwable ignored) { }
    }

    public void onSettingsChanged() {
        if (settings == null) settings = new ChatBubbleSettings(this);
        if (!settings.anyActive()) {
            if (manager != null) manager.tearDownAll();
            ConversationStore.clear();
            return;
        }
        if (!settings.universalChat()) {
            ConversationStore.clearHistories();
        }
        if (manager != null) manager.onSettingsChanged();
        reprocessActive();
    }

    public void clearData() {
        if (manager != null) manager.tearDownAll();
        ConversationStore.clear();
    }

    private void reprocessActive() {
        if (settings == null || !settings.anyActive()) return;
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active != null) {
                for (int i = 0; i < active.length; i++) {
                    handle(active[i]);
                }
            }
        } catch (Throwable ignored) { }
    }

    private void handle(StatusBarNotification sbn) {
        if (sbn == null || settings == null || !settings.anyActive()) return;
        String pkg = sbn.getPackageName();
        if (!WA_PKGS.contains(pkg)) return;

        Notification n = sbn.getNotification();
        if (n == null) return;
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        if ((n.flags & Notification.FLAG_ONGOING_EVENT) != 0) return;

        String cat = n.category;
        if (Notification.CATEGORY_CALL.equals(cat)
                || Notification.CATEGORY_SYSTEM.equals(cat)
                || Notification.CATEGORY_SERVICE.equals(cat)
                || Notification.CATEGORY_TRANSPORT.equals(cat)
                || Notification.CATEGORY_PROGRESS.equals(cat)) {
            return;
        }

        Bundle extras = n.extras;
        if (extras == null) return;
        Parcelable[] rawMsgs = extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (rawMsgs == null || rawMsgs.length == 0) return;

        boolean isGroup = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false);
        if (isGroup && settings.excludeGroups()) return;

        CharSequence convTitleCs = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
        CharSequence titleCs = extras.getCharSequence(Notification.EXTRA_TITLE);
        String title = !TextUtils.isEmpty(convTitleCs) ? convTitleCs.toString()
                : (!TextUtils.isEmpty(titleCs) ? titleCs.toString() : "WhatsApp");

        String convId = null;
        if (Build.VERSION.SDK_INT >= 26 && !TextUtils.isEmpty(n.getShortcutId())) {
            convId = n.getShortcutId();
        } else if (!TextUtils.isEmpty(sbn.getTag())) {
            convId = sbn.getTag();
        } else if (!TextUtils.isEmpty(title)) {
            convId = "wa:" + pkg + ":" + title;
        } else {
            convId = sbn.getKey();
        }

        ChatConversation conv = ConversationStore.getOrCreate(convId);
        conv.title = title;
        conv.isGroup = isGroup;
        conv.packageName = pkg;
        conv.lastNotifKey = sbn.getKey();
        conv.contentIntent = n.contentIntent;

        // Ambil jalur balas RemoteInput
        if (n.actions != null) {
            for (int i = 0; i < n.actions.length; i++) {
                Notification.Action act = n.actions[i];
                if (act == null || act.getRemoteInputs() == null) continue;
                for (int j = 0; j < act.getRemoteInputs().length; j++) {
                    RemoteInput ri = act.getRemoteInputs()[j];
                    if (ri != null && ri.getAllowFreeFormInput()) {
                        conv.replyIntent = act.actionIntent;
                        conv.remoteInput = ri;
                        conv.replyLabel = act.title != null ? act.title.toString() : "Balas";
                        break;
                    }
                }
                if (conv.replyIntent != null) break;
            }
        }

        // Ambil avatar bila belum ada atau masih kosong
        Bitmap av = loadAvatar(n);
        if (av != null) conv.avatar = av;

        boolean keepHistory = settings.universalChat();
        boolean countUnread = settings.anyActive();
        boolean anyNewIncoming = false;
        ChatMessage latest = null;

        for (int i = 0; i < rawMsgs.length; i++) {
            if (!(rawMsgs[i] instanceof Bundle)) continue;
            Bundle mb = (Bundle) rawMsgs[i];
            CharSequence txtCs = mb.getCharSequence("text");
            if (TextUtils.isEmpty(txtCs)) continue;
            long time = mb.getLong("time", System.currentTimeMillis());
            String sender = extractSender(mb);
            ChatMessage cm = new ChatMessage(txtCs.toString(), time, sender, false);
            boolean isNew = conv.addMessage(cm, countUnread, keepHistory);
            if (isNew && (latest == null || cm.time >= latest.time)) {
                latest = cm;
                anyNewIncoming = true;
            }
        }

        if (manager != null) {
            manager.onConversationUpdated(conv, latest, anyNewIncoming);
        }
    }

    private String extractSender(Bundle mb) {
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                Person p = mb.getParcelable("sender_person");
                if (p != null && !TextUtils.isEmpty(p.getName())) {
                    return p.getName().toString();
                }
            } catch (Throwable ignored) { }
        }
        CharSequence s = mb.getCharSequence("sender");
        return TextUtils.isEmpty(s) ? null : s.toString();
    }

    private Bitmap loadAvatar(Notification n) {
        try {
            Icon large = n.getLargeIcon();
            if (large == null) return null;
            Drawable d = large.loadDrawable(this);
            if (d == null) return null;
            Bitmap bmp = Bitmap.createBitmap(AVATAR_PX, AVATAR_PX, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            d.setBounds(0, 0, AVATAR_PX, AVATAR_PX);
            d.draw(c);
            return bmp;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
