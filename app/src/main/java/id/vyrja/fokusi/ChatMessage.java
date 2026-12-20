package id.vyrja.fokusi;

/** Satu pesan singkat in-memory untuk Smart Chat Bubble. */
public final class ChatMessage {
    public final String text;
    public final long time;
    public final String sender;
    public final boolean fromMe;

    public ChatMessage(String text, long time, String sender, boolean fromMe) {
        this.text = text == null ? "" : text;
        this.time = time;
        this.sender = sender;
        this.fromMe = fromMe;
    }

    public String dedupKey() {
        return time + "|" + (sender == null ? "" : sender) + "|" + text;
    }
}
