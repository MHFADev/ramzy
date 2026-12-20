package id.vyrja.fokusi;

import android.app.PendingIntent;
import android.app.RemoteInput;
import android.graphics.Bitmap;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Model satu percakapan WhatsApp in-memory (maks 20 pesan, tanpa simpan disk). */
public final class ChatConversation {
    public static final int MAX_MESSAGES = 20;

    public final String id;
    public String title;
    public boolean isGroup;
    public String packageName;
    public String lastNotifKey;
    public Bitmap avatar;
    public int unreadCount;
    public String lastText = "";
    public String lastSender;
    public long lastTime;
    public long lastOpenedAt;
    public long highestSeenTime;
    public PendingIntent replyIntent;
    public RemoteInput remoteInput;
    public String replyLabel;
    public PendingIntent contentIntent;

    private final List<ChatMessage> messages = new ArrayList<>();
    private final Set<String> seenKeys = new HashSet<>();

    public ChatConversation(String id) {
        this.id = id;
    }

    public synchronized boolean canReply() {
        return replyIntent != null && remoteInput != null;
    }

    public synchronized List<ChatMessage> snapshotMessages() {
        return new ArrayList<>(messages);
    }

    public synchronized void clearHistory() {
        messages.clear();
        seenKeys.clear();
    }

    public synchronized boolean addMessage(ChatMessage msg, boolean countUnread, boolean keepHistory) {
        if (msg == null) return false;
        boolean isNewTime = msg.time > highestSeenTime;
        String key = msg.dedupKey();
        boolean addedToHistory = false;

        if (keepHistory && !seenKeys.contains(key)) {
            seenKeys.add(key);
            messages.add(msg);
            Collections.sort(messages, new Comparator<ChatMessage>() {
                @Override public int compare(ChatMessage a, ChatMessage b) {
                    return Long.compare(a.time, b.time);
                }
            });
            while (messages.size() > MAX_MESSAGES) {
                ChatMessage old = messages.remove(0);
                seenKeys.remove(old.dedupKey());
            }
            addedToHistory = true;
        }

        if (isNewTime) {
            highestSeenTime = msg.time;
            lastTime = Math.max(lastTime, msg.time);
            lastText = msg.text;
            lastSender = msg.sender;
            if (countUnread && !msg.fromMe && msg.time > lastOpenedAt) {
                unreadCount++;
            }
            return true;
        }
        return addedToHistory;
    }

    public synchronized void markRead() {
        unreadCount = 0;
        lastOpenedAt = Math.max(System.currentTimeMillis(), highestSeenTime);
    }

    public synchronized void recycleAvatar() {
        if (avatar != null && !avatar.isRecycled()) {
            avatar = null;
        }
    }

    public String initials() {
        String s = title == null ? "" : title.trim();
        if (s.isEmpty()) return "W";
        String[] parts = s.split("\\s+");
        if (parts.length >= 2 && !parts[0].isEmpty() && !parts[1].isEmpty()) {
            return ("" + parts[0].charAt(0) + parts[1].charAt(0)).toUpperCase();
        }
        return s.substring(0, Math.min(2, s.length())).toUpperCase();
    }
}
