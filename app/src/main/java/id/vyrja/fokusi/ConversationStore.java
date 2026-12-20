package id.vyrja.fokusi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Penyimpanan percakapan in-memory singleton (LRU maks 30 percakapan, nol disk). */
public final class ConversationStore {
    public static final int MAX_CONVERSATIONS = 30;
    private static final Map<String, ChatConversation> MAP = new LinkedHashMap<>(16, 0.75f, true);

    private ConversationStore() { }

    public static synchronized ChatConversation getOrCreate(String id) {
        ChatConversation c = MAP.get(id);
        if (c == null) {
            c = new ChatConversation(id);
            MAP.put(id, c);
            trimLocked();
        }
        return c;
    }

    public static synchronized ChatConversation get(String id) {
        if (id == null) return null;
        return MAP.get(id);
    }

    public static synchronized List<ChatConversation> allSorted() {
        List<ChatConversation> list = new ArrayList<>(MAP.values());
        Collections.sort(list, new Comparator<ChatConversation>() {
            @Override public int compare(ChatConversation a, ChatConversation b) {
                return Long.compare(b.lastTime, a.lastTime);
            }
        });
        return list;
    }

    public static synchronized ChatConversation mostRecent() {
        ChatConversation best = null;
        for (ChatConversation c : MAP.values()) {
            if (best == null || c.lastTime > best.lastTime) best = c;
        }
        return best;
    }

    public static synchronized int totalUnread() {
        int sum = 0;
        for (ChatConversation c : MAP.values()) {
            sum += Math.max(0, c.unreadCount);
        }
        return sum;
    }

    public static synchronized int count() {
        return MAP.size();
    }

    public static synchronized void clear() {
        for (ChatConversation c : MAP.values()) c.recycleAvatar();
        MAP.clear();
    }

    public static synchronized void clearHistories() {
        for (ChatConversation c : MAP.values()) c.clearHistory();
    }

    /** Perbaikan bug PRD #8: hanya hapus percakapan grup tanpa menghapus chat pribadi. */
    public static synchronized List<String> clearGroupsOnly() {
        List<String> removed = new ArrayList<>();
        Iterator<Map.Entry<String, ChatConversation>> it = MAP.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, ChatConversation> e = it.next();
            if (e.getValue().isGroup) {
                e.getValue().recycleAvatar();
                removed.add(e.getKey());
                it.remove();
            }
        }
        return removed;
    }

    public static synchronized String idByNotifKey(String notifKey) {
        if (notifKey == null) return null;
        for (Map.Entry<String, ChatConversation> e : MAP.entrySet())
            if (notifKey.equals(e.getValue().lastNotifKey)) return e.getKey();
        return null;
    }

    /** Perbaikan bug PRD #4: hapus percakapan saat notifikasi WA dibuang dari shade. */
    public static synchronized String removeByNotifKey(String notifKey) {
        if (notifKey == null) return null;
        Iterator<Map.Entry<String, ChatConversation>> it = MAP.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, ChatConversation> e = it.next();
            if (notifKey.equals(e.getValue().lastNotifKey)) {
                String id = e.getKey();
                e.getValue().recycleAvatar();
                it.remove();
                return id;
            }
        }
        return null;
    }

    public static synchronized void trimBitmaps() {
        for (ChatConversation c : MAP.values()) {
            c.recycleAvatar();
        }
    }

    private static void trimLocked() {
        if (MAP.size() <= MAX_CONVERSATIONS) return;
        List<ChatConversation> sorted = allSorted();
        while (sorted.size() > MAX_CONVERSATIONS) {
            ChatConversation oldest = sorted.remove(sorted.size() - 1);
            oldest.recycleAvatar();
            MAP.remove(oldest.id);
        }
    }
}
