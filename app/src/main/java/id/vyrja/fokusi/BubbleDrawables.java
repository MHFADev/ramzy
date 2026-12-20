package id.vyrja.fokusi;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;

/**
 * Drawable Bubble Apps ultra-ringan selaras palet tema Ramzy (Light/Dark + 12 tema).
 * Mode Game-Safe: nol shader berat, nol RenderEffect, satu pass raster GPU murah.
 */
public final class BubbleDrawables {
    private BubbleDrawables() { }

    public static GradientDrawable bubbleCircle(Context ctx, int fillColor, int ringColor,
                                                float strokeDp, boolean gameSafe) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fillColor);
        int sw = Math.max(1, Ui.dp(ctx, gameSafe ? Math.max(1f, strokeDp - 0.5f) : strokeDp));
        d.setStroke(sw, ringColor);
        return d;
    }

    public static GradientDrawable webBubbleBg(Context ctx, boolean gameSafe) {
        int bg = gameSafe
                ? Ui.DARK_CARD
                : Ui.withAlpha(Ui.DARK_CARD, 240);
        int ring = Ui.YELLOW;
        return bubbleCircle(ctx, bg, ring, 2f, gameSafe);
    }

    public static GradientDrawable chatHeadBg(Context ctx, boolean gameSafe) {
        int bg = gameSafe
                ? Ui.CARD
                : Ui.withAlpha(Ui.CARD, 246);
        int ring = Ui.YELLOW;
        return bubbleCircle(ctx, bg, ring, 2f, gameSafe);
    }

    public static GradientDrawable windowFrame(Context ctx, boolean gameSafe) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(Ui.dp(ctx, 16));
        d.setColor(gameSafe ? Ui.DARK_CARD : Ui.withAlpha(Ui.DARK_CARD, 246));
        d.setStroke(Ui.dp(ctx, 1.5f), gameSafe ? Ui.BORDER : Ui.withAlpha(Ui.YELLOW, 180));
        return d;
    }

    public static GradientDrawable quickReplyFrame(Context ctx, boolean gameSafe) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(Ui.dp(ctx, 16));
        int bg = gameSafe ? Ui.CARD : Ui.withAlpha(Ui.CARD, 248);
        d.setColor(bg);
        d.setStroke(Ui.dp(ctx, 1.5f), Ui.DARK ? Ui.withAlpha(Ui.YELLOW, 140) : Ui.BORDER);
        return d;
    }

    public static GradientDrawable previewCapsule(Context ctx, boolean gameSafe) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(Ui.dp(ctx, 16));
        d.setColor(gameSafe ? Ui.DARK_CARD : Ui.withAlpha(Ui.DARK_CARD, 242));
        d.setStroke(Ui.dp(ctx, 1.25f), Ui.withAlpha(Ui.YELLOW, 175));
        return d;
    }

    public static GradientDrawable closeTargetBg(Context ctx, boolean highlighted) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(highlighted ? Ui.RED : Ui.withAlpha(0xFF111111, 215));
        d.setStroke(Ui.dp(ctx, highlighted ? 2.5f : 1.5f),
                highlighted ? 0xFFFFFFFF : Ui.withAlpha(0xFFFFFFFF, 140));
        return d;
    }

    public static GradientDrawable unreadBadge(Context ctx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(0xFFFF2D3F);
        d.setStroke(Ui.dp(ctx, 1.5f), 0xFFFFFFFF);
        return d;
    }

    public static GradientDrawable appTileCircle(Context ctx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(Ui.DARK ? Ui.DARK_PILL : Ui.TINT_CREAM);
        d.setStroke(Ui.dp(ctx, 1f), Ui.HAIRLINE);
        return d;
    }
}
