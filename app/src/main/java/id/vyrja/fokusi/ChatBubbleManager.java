package id.vyrja.fokusi;

import android.app.KeyguardManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.WindowManager;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pengelola chat WhatsApp untuk orb tunggal (UnifiedBubbleHub).
 * Chat tidak lagi jadi tumpukan chat head: percakapan aktif (maks 8) tampil
 * sebagai baris di dock orb, pesan baru muncul dari orb sebagai preview, dan
 * ketuk chat membuka popup Quick Reply (bukan aplikasi WhatsApp). Mode
 * bubble-saja (Universal Chat mati) tetap membuka WhatsApp Web mengambang.
 */
public final class ChatBubbleManager implements QuickReplyWindow.Listener,
        UnifiedBubbleHub.ChatProvider {
    private static final int MAX_DOCK_CHATS = 8;

    private final Context ctx;
    private final WindowManager wm;
    private final ChatBubbleSettings settings;
    private final Prefs prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private final UnifiedBubbleHub hub;

    /** Percakapan yang tampil di dock orb (urutan masuk, maks 8). */
    private final Set<String> dockIds = new LinkedHashSet<>();
    private final Map<String, QuickReplyWindow> replyWindows = new LinkedHashMap<>();

    public ChatBubbleManager(Context ctx, ChatBubbleSettings settings) {
        this.ctx = ctx;
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        this.settings = settings;
        this.prefs = new Prefs(ctx);
        Ui.syncThemeFromPrefs(ctx, prefs);
        this.hub = UnifiedBubbleHub.get(ctx);
        hub.registerChatProvider(this);
    }

    private String tr(String id, String en, String es) {
        return Ui.tr3(prefs, id, en, es);
    }

    public void onScreenChanged() {
        hub.onScreenChanged();
    }

    public void onSettingsChanged() {
        handler.post(() -> {
            Ui.syncThemeFromPrefs(ctx, prefs);
            hub.registerChatProvider(this);
            if (!settings.bubbleNotif()) {
                dockIds.clear();
                hub.hidePreview();
            }
            if (!settings.universalChat()) {
                closeAllReplies();
            }
            if (!settings.preview()) {
                hub.hidePreview();
            }
            hub.refresh();
        });
    }

    public void onGameFocusChanged(boolean gameFocused) {
        handler.post(() -> {
            if (gameFocused) hub.hidePreview();
            hub.refresh();
        });
    }

    public void onConversationUpdated(final ChatConversation conv, final ChatMessage latestMsg,
                                      final boolean isNewIncoming) {
        handler.post(() -> {
            if (conv == null) return;
            Ui.syncThemeFromPrefs(ctx, prefs);
            hub.registerChatProvider(this);

            // Quick Reply terbuka selalu di-refresh walau Notifikasi Bubble mati.
            QuickReplyWindow openWin = replyWindows.get(conv.id);
            if (openWin != null) {
                conv.markRead();
                openWin.refresh();
            }

            if (!settings.bubbleNotif() || !Settings.canDrawOverlays(ctx)) {
                hub.refresh();
                return;
            }

            if (!dockIds.contains(conv.id)) {
                trimDockIfNeeded();
                dockIds.add(conv.id);
            }
            hub.refresh();

            if (isNewIncoming && openWin == null && !isDeviceLocked()) {
                // Kemunculan WA dari orb: lencana + preview (preview mati =
                // hanya letupan lencana + badge, diatur hub dari pengaturan).
                String body;
                if (settings.hideContent()) {
                    body = tr("Pesan baru", "New message", "Mensaje nuevo");
                } else {
                    String txt = latestMsg != null ? latestMsg.text : conv.lastText;
                    if (conv.isGroup && latestMsg != null && latestMsg.sender != null
                            && !latestMsg.sender.isEmpty()) {
                        body = latestMsg.sender + ": " + txt;
                    } else {
                        body = txt;
                    }
                }
                String time = timeFmt.format(new Date(
                        latestMsg != null ? latestMsg.time : conv.lastTime));
                final String convId = conv.id;
                hub.showChatPreview(conv.title, body, time, () -> openConversation(convId));
            }
        });
    }

    /** Notifikasi dibersihkan: hanya keluar dock + unread bersih, riwayat & Quick Reply tetap. */
    public void onNotificationCleared(final String convId) {
        handler.post(() -> {
            ChatConversation c = ConversationStore.get(convId);
            if (c != null) c.markRead();
            if (!replyWindows.containsKey(convId)) {
                dockIds.remove(convId);
            }
            hub.refresh();
        });
    }

    public void removeConversation(final String convId) {
        handler.post(() -> {
            dockIds.remove(convId);
            QuickReplyWindow w = replyWindows.remove(convId);
            if (w != null) w.dismiss();
            hub.refresh();
        });
    }

    public boolean openConversation(String convId) {
        ChatConversation conv = ConversationStore.get(convId);
        if (conv == null) return false;
        if (!Settings.canDrawOverlays(ctx)) {
            Toast.makeText(ctx, tr(
                    "Izinkan \"Tampil di atas aplikasi lain\" dulu",
                    "Allow \"Display over other apps\" first",
                    "Permite \"Mostrar sobre otras apps\" primero"), Toast.LENGTH_SHORT).show();
            return false;
        }
        hub.hidePreview();
        if (!settings.universalChat()) {
            // Mode hanya Notifikasi Bubble -> buka WhatsApp Web mengambang,
            // bukan aplikasi WhatsApp dan bukan popup Quick Reply.
            conv.markRead();
            hub.refresh();
            BubbleWebService.open(ctx, "whatsapp", false);
            Toast.makeText(ctx, tr(
                    "WhatsApp Web dibuka, pilih chat yang ingin dibalas",
                    "WhatsApp Web opened, choose a conversation",
                    "WhatsApp Web abierto, elige un chat"), Toast.LENGTH_SHORT).show();
            return true;
        }
        conv.markRead();
        if (!settings.multiWindow()) {
            closeAllRepliesExcept(conv.id);
        }
        QuickReplyWindow win = replyWindows.get(conv.id);
        if (win == null) {
            win = new QuickReplyWindow(ctx, wm, settings, conv, replyWindows.size(), this);
            replyWindows.put(conv.id, win);
            if (!win.show()) replyWindows.remove(conv.id);
        } else {
            win.refresh();
        }
        hub.refresh();
        return true;
    }

    public boolean openMostRecentReply() {
        ChatConversation recent = ConversationStore.mostRecent();
        if (recent == null) return false;
        return openConversation(recent.id);
    }

    public void tearDownAll() {
        handler.post(() -> {
            hub.hidePreview();
            closeAllReplies();
            dockIds.clear();
            hub.unregisterChatProvider(this);
        });
    }

    private void closeAllReplies() {
        for (QuickReplyWindow w : new ArrayList<>(replyWindows.values())) w.dismiss();
        replyWindows.clear();
    }

    private void closeAllRepliesExcept(String keepId) {
        for (String id : new ArrayList<>(replyWindows.keySet())) {
            if (!id.equals(keepId)) {
                QuickReplyWindow w = replyWindows.remove(id);
                if (w != null) w.dismiss();
            }
        }
    }

    @Override public void onMinimize(String convId) {
        QuickReplyWindow w = replyWindows.remove(convId);
        if (w != null) w.dismiss();
        hub.refresh();
    }

    @Override public void onClose(String convId) {
        QuickReplyWindow w = replyWindows.remove(convId);
        if (w != null) w.dismiss();
        dockIds.remove(convId);
        hub.refresh();
    }

    private void trimDockIfNeeded() {
        while (dockIds.size() >= MAX_DOCK_CHATS) {
            String oldest = null;
            long oldestTime = Long.MAX_VALUE;
            for (String id : dockIds) {
                if (replyWindows.containsKey(id)) continue;
                ChatConversation c = ConversationStore.get(id);
                long t = c == null ? 0L : c.lastTime;
                if (t < oldestTime) {
                    oldestTime = t;
                    oldest = id;
                }
            }
            if (oldest == null) return;
            dockIds.remove(oldest);
        }
    }

    private boolean isDeviceLocked() {
        try {
            KeyguardManager km = (KeyguardManager) ctx.getSystemService(Context.KEYGUARD_SERVICE);
            return km != null && km.isKeyguardLocked();
        } catch (Throwable ignored) {
            return false;
        }
    }

    // ---------- UnifiedBubbleHub.ChatProvider ----------

    @Override public List<UnifiedBubbleHub.ChatItem> chatItems() {
        List<UnifiedBubbleHub.ChatItem> out = new ArrayList<>();
        for (String id : new ArrayList<>(dockIds)) {
            ChatConversation c = ConversationStore.get(id);
            if (c == null) continue;
            String snippet = c.lastText == null ? "" : c.lastText;
            if (c.isGroup && c.lastSender != null && !c.lastSender.isEmpty()
                    && !snippet.startsWith(c.lastSender)) {
                snippet = c.lastSender + ": " + snippet;
            }
            out.add(new UnifiedBubbleHub.ChatItem(
                    c.id, c.title, snippet, c.initials(), c.avatar,
                    c.unreadCount, c.lastTime));
        }
        return out;
    }

    @Override public void openChat(String id) {
        openConversation(id);
    }

    @Override public void dismissAllChats() {
        // Chat keluar dari dock orb; riwayat & Quick Reply terbuka tidak disentuh.
        for (String id : new ArrayList<>(dockIds)) {
            if (!replyWindows.containsKey(id)) dockIds.remove(id);
        }
        hub.refresh();
    }
}
