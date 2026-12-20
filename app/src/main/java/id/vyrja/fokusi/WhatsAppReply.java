package id.vyrja.fokusi;

import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;

/** Pengirim balasan WhatsApp resmi via android.app.RemoteInput (tanpa AndroidX/accessibility). */
public final class WhatsAppReply {
    private WhatsAppReply() { }

    public static boolean send(Context ctx, ChatConversation conv, String text) {
        if (ctx == null || conv == null || text == null) return false;
        String trimmed = text.trim();
        if (trimmed.isEmpty()) return false;
        PendingIntent pi = conv.replyIntent;
        RemoteInput ri = conv.remoteInput;
        if (pi == null || ri == null) return false;
        try {
            Intent fill = new Intent();
            Bundle bundle = new Bundle();
            bundle.putCharSequence(ri.getResultKey(), trimmed);
            RemoteInput.addResultsToIntent(new RemoteInput[]{ri}, fill, bundle);
            if (Build.VERSION.SDK_INT >= 28) {
                RemoteInput.setResultsSource(fill, RemoteInput.SOURCE_FREE_FORM_INPUT);
            }
            pi.send(ctx, 0, fill);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
