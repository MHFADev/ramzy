package id.vyrja.fokusi;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Katalog 7 aplikasi web mengambang untuk Bubble Apps Ramzy. */
public final class WebApps {
    public static final String UA_DESKTOP =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Safari/537.36";
    public static final String UA_MOBILE =
            "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36";

    private static final String TIKTOK_FOCUS_CSS =
            "#app-header{display:none!important}\n"
            + "[class*=\"DivSideNav\"]{display:none!important}\n"
            + "#main-content-homepage_hot{margin:0!important;left:0!important;width:100vw!important;max-width:100vw!important}\n"
            + "[class*=\"BaseBodyContainer\"]{padding:0!important}\n"
            + "[class*=\"ArticleItemContainer\"]{width:100vw!important;max-width:100vw!important;margin:0!important}\n"
            + "html,body{overflow-x:hidden!important;overscroll-behavior:none!important;background:#000!important;margin:0!important;max-width:100vw!important}";

    public static final List<WebAppDef> ALL = Collections.unmodifiableList(Arrays.asList(
            new WebAppDef("tiktok", "TikTok", "https://www.tiktok.com/foryou", true,
                    0xFF111319, "T", R.drawable.ic_bubble_tiktok,
                    "https://www.tiktok.com/login/phone-or-email/email", TIKTOK_FOCUS_CSS, 1.0f),
            new WebAppDef("youtube", "YouTube", "https://m.youtube.com", false,
                    0xFFFF0000, "Y", R.drawable.ic_bubble_youtube,
                    "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fm.youtube.com%2F", null, 1.0f),
            new WebAppDef("whatsapp", "WhatsApp", "https://web.whatsapp.com/", true,
                    0xFF25D366, "W", R.drawable.ic_bubble_whatsapp,
                    null, null, 1.0f),
            new WebAppDef("telegram", "Telegram", "https://web.telegram.org/k/", false,
                    0xFF29A9EB, "TG", R.drawable.ic_bubble_telegram,
                    null, null, 1.0f),
            new WebAppDef("instagram", "Instagram", "https://www.instagram.com/", false,
                    0xFFE4405F, "IG", R.drawable.ic_bubble_instagram,
                    "https://www.instagram.com/accounts/login/", null, 1.0f),
            new WebAppDef("x", "X", "https://x.com/home", false,
                    0xFF000000, "X", R.drawable.ic_bubble_x,
                    "https://x.com/login", null, 1.0f),
            new WebAppDef("facebook", "Facebook", "https://m.facebook.com/", false,
                    0xFF1877F2, "f", R.drawable.ic_bubble_facebook,
                    "https://m.facebook.com/login/", null, 1.0f)
    ));

    private WebApps() { }

    public static WebAppDef byId(String id) {
        if (id == null) return null;
        for (int i = 0; i < ALL.size(); i++) {
            WebAppDef def = ALL.get(i);
            if (id.equals(def.id)) return def;
        }
        return null;
    }
}
