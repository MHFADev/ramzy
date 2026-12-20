package id.vyrja.fokusi;

/** Definisi statis satu aplikasi web di katalog Bubble Apps Ramzy. */
public final class WebAppDef {
    public final String id;
    public final String label;
    public final String url;
    public final boolean desktop;
    public final int color;
    public final String letter;
    public final int iconRes;
    public final String loginUrl;
    public final String focusCss;
    public final float renderWidthFactor;

    public WebAppDef(String id, String label, String url, boolean desktop,
                     int color, String letter, int iconRes,
                     String loginUrl, String focusCss, float renderWidthFactor) {
        this.id = id;
        this.label = label;
        this.url = url;
        this.desktop = desktop;
        this.color = color;
        this.letter = letter;
        this.iconRes = iconRes;
        this.loginUrl = loginUrl;
        this.focusCss = focusCss;
        this.renderWidthFactor = renderWidthFactor <= 0f ? 1.0f : renderWidthFactor;
    }
}
