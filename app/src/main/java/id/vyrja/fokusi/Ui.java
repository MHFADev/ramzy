package id.vyrja.fokusi;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.animation.ArgbEvaluator;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.RenderEffect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.EditText;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Design system Ramzy: Playful Bento & Liquid Glass.
 * Semua visual dan ikon pack digambar vektor presisi (Canvas/Path) tanpa raster berat.
 */
public final class Ui {
    public static boolean DARK = false;
    public static boolean GLASS_STYLE = false;
    public static float SCALE = 1f;
    public static int THEME_ID = 0;

    public static final String[] THEME_NAMES = {
            "Banana", "Indigo", "Mint", "Sakura", "Ocean", "Mono",
            "Crimson", "Amber", "Cyber", "Violet", "Teal", "Coral"
    };
    public static final int[] THEME_ACCENTS = {
            0xFFFFC400, 0xFF6366F1, 0xFF10B981, 0xFFEC4899, 0xFF0EA5E9, 0xFF111111,
            0xFFEF4444, 0xFFF59E0B, 0xFF84CC16, 0xFF8B5CF6, 0xFF14B8A6, 0xFFF97316
    };

    public static int BG, CARD, DARK_CARD, BORDER, HAIRLINE, INK, SUB, FAINT, TINT_GREY;
    public static int TINT_LAV, TINT_MINT, TINT_PEACH, TINT_SKY, TINT_ROSE, TINT_CREAM;
    public static int INDIGO_DEEP, AMBER, GREEN, RED;
    public static int ON_YELLOW, ACCENT_ON_DARK, DARK_SUB, DARK_PILL, DARK_PILL_ALT, NAV_IDLE;
    public static int ORANGE = Color.parseColor("#FFC400");
    public static final int CORAL = Color.parseColor("#FF8A3D");
    public static final int PURPLE = Color.parseColor("#111111");
    public static final int PINK = Color.parseColor("#EC4899");
    public static final int INDIGO = Color.parseColor("#2A2118");
    public static int YELLOW = Color.parseColor("#FFC400");
    public static final int BLACK = Color.parseColor("#111111");

    static { applyTheme(false); }

    private static boolean isLightColor(int color) {
        double lum = (0.299 * Color.red(color)
                + 0.587 * Color.green(color)
                + 0.114 * Color.blue(color));
        return lum >= 150.0;
    }

    /** Terapkan tema terang/gelap dan 12 palet warna dengan kontras WCAG AA terjaga. */
    public static void applyTheme(boolean dark) {
        DARK = dark;
        if (!dark) {
            BG = Color.parseColor("#FFFBEB");
            CARD = Color.WHITE;
            DARK_CARD = Color.parseColor("#111111");
            BORDER = Color.parseColor("#111111");
            HAIRLINE = Color.parseColor("#EFE7D0");
            INK = Color.parseColor("#111111");
            SUB = Color.parseColor("#5F5748");
            FAINT = Color.parseColor("#6E6450");
            TINT_GREY = Color.parseColor("#F1EAD8");
            TINT_LAV = Color.parseColor("#FFE9A8");
            TINT_MINT = Color.parseColor("#ECFDF5");
            TINT_PEACH = Color.parseColor("#FFF7D6");
            TINT_SKY = Color.parseColor("#FFF3C4");
            TINT_ROSE = Color.parseColor("#FEF2F2");
            TINT_CREAM = Color.parseColor("#FFF3C4");
            INDIGO_DEEP = Color.parseColor("#92400E");
            AMBER = Color.parseColor("#B45309");
            GREEN = Color.parseColor("#047857");
            RED = Color.parseColor("#B91C1C");
            DARK_SUB = Color.parseColor("#D2C9B3");
            DARK_PILL = Color.parseColor("#1E1C16");
            DARK_PILL_ALT = Color.parseColor("#2B2820");
            NAV_IDLE = Color.parseColor("#6E6450");
        } else {
            BG = Color.parseColor("#0D0D0D");
            CARD = Color.parseColor("#1C1A15");
            DARK_CARD = Color.parseColor("#14130F");
            BORDER = Color.parseColor("#3A3524");
            HAIRLINE = Color.parseColor("#2E2A1F");
            INK = Color.parseColor("#FFF8E1");
            SUB = Color.parseColor("#C9BFA3");
            FAINT = Color.parseColor("#A79B7E");
            TINT_GREY = Color.parseColor("#2A271E");
            TINT_LAV = Color.parseColor("#3A2F10");
            TINT_MINT = Color.parseColor("#0E2A1E");
            TINT_PEACH = Color.parseColor("#33270E");
            TINT_SKY = Color.parseColor("#33270E");
            TINT_ROSE = Color.parseColor("#33161A");
            TINT_CREAM = Color.parseColor("#33270E");
            INDIGO_DEEP = Color.parseColor("#FFC400");
            AMBER = Color.parseColor("#FBBF24");
            GREEN = Color.parseColor("#34D399");
            RED = Color.parseColor("#F87171");
            DARK_SUB = Color.parseColor("#C9BFA3");
            DARK_PILL = Color.parseColor("#211F18");
            DARK_PILL_ALT = Color.parseColor("#2F2C22");
            NAV_IDLE = Color.parseColor("#9C927B");
        }

        switch (THEME_ID) {
            case 1: // Indigo
                YELLOW = Color.parseColor("#6366F1");
                ORANGE = YELLOW;
                if (!dark) {
                    BG = Color.parseColor("#F4F5FB");
                    TINT_CREAM = Color.parseColor("#EEF2FF");
                    TINT_LAV = TINT_CREAM;
                    TINT_SKY = Color.parseColor("#E0E7FF");
                    TINT_GREY = Color.parseColor("#EAECF7");
                    HAIRLINE = Color.parseColor("#E2E5F5");
                    INDIGO_DEEP = Color.parseColor("#4338CA");
                    DARK_CARD = Color.parseColor("#131426");
                    DARK_PILL = Color.parseColor("#1E203B");
                    DARK_PILL_ALT = Color.parseColor("#292C4F");
                    DARK_SUB = Color.parseColor("#BFC3E6");
                    NAV_IDLE = Color.parseColor("#9DA3CC");
                } else {
                    BG = Color.parseColor("#0B0B18");
                    CARD = Color.parseColor("#17172A");
                    DARK_CARD = Color.parseColor("#111122");
                    BORDER = Color.parseColor("#2E2E52");
                    HAIRLINE = Color.parseColor("#252542");
                    TINT_GREY = Color.parseColor("#22223D");
                    TINT_CREAM = Color.parseColor("#212242");
                    TINT_LAV = TINT_CREAM;
                    TINT_SKY = Color.parseColor("#1D2345");
                    INDIGO_DEEP = Color.parseColor("#A5B4FC");
                    DARK_PILL = Color.parseColor("#1B1C36");
                    DARK_PILL_ALT = Color.parseColor("#26284D");
                    DARK_SUB = Color.parseColor("#B8BCE0");
                    NAV_IDLE = Color.parseColor("#9498BA");
                }
                break;
            case 2: // Mint
                YELLOW = Color.parseColor("#10B981");
                ORANGE = YELLOW;
                if (!dark) {
                    BG = Color.parseColor("#F0FBF6");
                    TINT_CREAM = Color.parseColor("#D1FAE5");
                    TINT_LAV = TINT_CREAM;
                    TINT_SKY = Color.parseColor("#CCFBF1");
                    TINT_GREY = Color.parseColor("#E3F2EB");
                    HAIRLINE = Color.parseColor("#D5EFE2");
                    INDIGO_DEEP = Color.parseColor("#047857");
                    DARK_CARD = Color.parseColor("#0B1F18");
                    DARK_PILL = Color.parseColor("#143025");
                    DARK_PILL_ALT = Color.parseColor("#1D4234");
                    DARK_SUB = Color.parseColor("#B5DBC9");
                    NAV_IDLE = Color.parseColor("#8DB8A5");
                } else {
                    BG = Color.parseColor("#07130E");
                    CARD = Color.parseColor("#10201A");
                    DARK_CARD = Color.parseColor("#0B1712");
                    BORDER = Color.parseColor("#1F4032");
                    HAIRLINE = Color.parseColor("#183328");
                    TINT_GREY = Color.parseColor("#193026");
                    TINT_CREAM = Color.parseColor("#133326");
                    TINT_LAV = TINT_CREAM;
                    INDIGO_DEEP = Color.parseColor("#34D399");
                    DARK_PILL = Color.parseColor("#132920");
                    DARK_PILL_ALT = Color.parseColor("#1C3B2E");
                    DARK_SUB = Color.parseColor("#A7CFC0");
                    NAV_IDLE = Color.parseColor("#86B0A0");
                }
                break;
            case 3: // Sakura
                YELLOW = Color.parseColor("#EC4899");
                ORANGE = YELLOW;
                if (!dark) {
                    BG = Color.parseColor("#FFF4F8");
                    TINT_CREAM = Color.parseColor("#FCE7F3");
                    TINT_LAV = TINT_CREAM;
                    TINT_SKY = Color.parseColor("#FBCFE8");
                    TINT_GREY = Color.parseColor("#F5E6EE");
                    HAIRLINE = Color.parseColor("#F5DCE8");
                    INDIGO_DEEP = Color.parseColor("#BE185D");
                    DARK_CARD = Color.parseColor("#240D19");
                    DARK_PILL = Color.parseColor("#361526");
                    DARK_PILL_ALT = Color.parseColor("#471D33");
                    DARK_SUB = Color.parseColor("#E5BDD0");
                    NAV_IDLE = Color.parseColor("#BA95A7");
                } else {
                    BG = Color.parseColor("#180A12");
                    CARD = Color.parseColor("#26121E");
                    DARK_CARD = Color.parseColor("#1C0C16");
                    BORDER = Color.parseColor("#4A2138");
                    HAIRLINE = Color.parseColor("#38192B");
                    TINT_GREY = Color.parseColor("#331828");
                    TINT_CREAM = Color.parseColor("#3D182D");
                    TINT_LAV = TINT_CREAM;
                    INDIGO_DEEP = Color.parseColor("#F472B6");
                    DARK_PILL = Color.parseColor("#2B1321");
                    DARK_PILL_ALT = Color.parseColor("#3B1B2E");
                    DARK_SUB = Color.parseColor("#DEB6CB");
                    NAV_IDLE = Color.parseColor("#B0889D");
                }
                break;
            case 4: // Ocean
                YELLOW = Color.parseColor("#0EA5E9");
                ORANGE = YELLOW;
                if (!dark) {
                    BG = Color.parseColor("#EEF8FF");
                    TINT_CREAM = Color.parseColor("#E0F2FE");
                    TINT_LAV = TINT_CREAM;
                    TINT_SKY = Color.parseColor("#BAE6FD");
                    TINT_GREY = Color.parseColor("#E3EEF7");
                    HAIRLINE = Color.parseColor("#D6EAF8");
                    INDIGO_DEEP = Color.parseColor("#0369A1");
                    DARK_CARD = Color.parseColor("#0A1B29");
                    DARK_PILL = Color.parseColor("#122B40");
                    DARK_PILL_ALT = Color.parseColor("#1B3B57");
                    DARK_SUB = Color.parseColor("#B5D3EB");
                    NAV_IDLE = Color.parseColor("#8BAEC9");
                } else {
                    BG = Color.parseColor("#06121C");
                    CARD = Color.parseColor("#0E2233");
                    DARK_CARD = Color.parseColor("#091724");
                    BORDER = Color.parseColor("#1C425E");
                    HAIRLINE = Color.parseColor("#163247");
                    TINT_GREY = Color.parseColor("#152E42");
                    TINT_CREAM = Color.parseColor("#11314A");
                    TINT_LAV = TINT_CREAM;
                    INDIGO_DEEP = Color.parseColor("#38BDF8");
                    DARK_PILL = Color.parseColor("#12283B");
                    DARK_PILL_ALT = Color.parseColor("#1B3954");
                    DARK_SUB = Color.parseColor("#A8CAE3");
                    NAV_IDLE = Color.parseColor("#83A7C2");
                }
                break;
            case 5: // Mono
                YELLOW = dark ? Color.parseColor("#F5F5F5") : Color.parseColor("#111111");
                ORANGE = YELLOW;
                if (!dark) {
                    BG = Color.parseColor("#F7F7F7");
                    TINT_CREAM = Color.parseColor("#EAEAEA");
                    TINT_LAV = TINT_CREAM;
                    TINT_SKY = Color.parseColor("#E5E5E5");
                    TINT_GREY = Color.parseColor("#E8E8E8");
                    HAIRLINE = Color.parseColor("#E0E0E0");
                    INDIGO_DEEP = Color.parseColor("#111111");
                    SUB = Color.parseColor("#525252");
                    DARK_CARD = Color.parseColor("#111111");
                    DARK_PILL = Color.parseColor("#222222");
                    DARK_PILL_ALT = Color.parseColor("#2E2E2E");
                    DARK_SUB = Color.parseColor("#CCCCCC");
                    NAV_IDLE = Color.parseColor("#9A9A9A");
                } else {
                    BG = Color.parseColor("#000000");
                    CARD = Color.parseColor("#161616");
                    DARK_CARD = Color.parseColor("#111111");
                    BORDER = Color.parseColor("#333333");
                    HAIRLINE = Color.parseColor("#262626");
                    TINT_GREY = Color.parseColor("#242424");
                    TINT_CREAM = Color.parseColor("#262626");
                    TINT_LAV = TINT_CREAM;
                    INK = Color.parseColor("#F5F5F5");
                    SUB = Color.parseColor("#B3B3B3");
                    INDIGO_DEEP = Color.parseColor("#F5F5F5");
                    DARK_PILL = Color.parseColor("#1F1F1F");
                    DARK_PILL_ALT = Color.parseColor("#2C2C2C");
                    DARK_SUB = Color.parseColor("#BDBDBD");
                    NAV_IDLE = Color.parseColor("#8F8F8F");
                }
                break;
            case 6: // Crimson
                YELLOW = Color.parseColor("#EF4444");
                ORANGE = YELLOW;
                if (!dark) {
                    BG = Color.parseColor("#FEF2F2");
                    TINT_CREAM = Color.parseColor("#FEE2E2");
                    TINT_LAV = TINT_CREAM;
                    TINT_SKY = Color.parseColor("#FECACA");
                    TINT_GREY = Color.parseColor("#F5E4E4");
                    HAIRLINE = Color.parseColor("#F7D8D8");
                    INDIGO_DEEP = Color.parseColor("#B91C1C");
                    DARK_CARD = Color.parseColor("#240B0B");
                    DARK_PILL = Color.parseColor("#381414");
                    DARK_PILL_ALT = Color.parseColor("#4A1C1C");
                    DARK_SUB = Color.parseColor("#E6BABA");
                    NAV_IDLE = Color.parseColor("#BA9393");
                } else {
                    BG = Color.parseColor("#180909");
                    CARD = Color.parseColor("#281212");
                    DARK_CARD = Color.parseColor("#1E0C0C");
                    BORDER = Color.parseColor("#4C1F1F");
                    HAIRLINE = Color.parseColor("#3A1818");
                    TINT_GREY = Color.parseColor("#361818");
                    TINT_CREAM = Color.parseColor("#3F1818");
                    TINT_LAV = TINT_CREAM;
                    INDIGO_DEEP = Color.parseColor("#FCA5A5");
                    DARK_PILL = Color.parseColor("#2E1414");
                    DARK_PILL_ALT = Color.parseColor("#3F1C1C");
                    DARK_SUB = Color.parseColor("#E0B4B4");
                    NAV_IDLE = Color.parseColor("#B08888");
                }
                break;
            case 7: // Amber
                YELLOW = Color.parseColor("#F59E0B");
                ORANGE = YELLOW;
                if (!dark) {
                    BG = Color.parseColor("#FFF9EB");
                    TINT_CREAM = Color.parseColor("#FEF3C7");
                    TINT_LAV = TINT_CREAM;
                    HAIRLINE = Color.parseColor("#F2E5C4");
                } else {
                    BG = Color.parseColor("#141007");
                    CARD = Color.parseColor("#241C0D");
                    BORDER = Color.parseColor("#453517");
                    HAIRLINE = Color.parseColor("#332711");
                    INDIGO_DEEP = Color.parseColor("#FBBF24");
                }
                break;
            case 8: // Cyber
                YELLOW = Color.parseColor("#84CC16");
                ORANGE = YELLOW;
                if (!dark) {
                    BG = Color.parseColor("#F6FEEB");
                    TINT_CREAM = Color.parseColor("#ECFCCB");
                    TINT_LAV = TINT_CREAM;
                    TINT_GREY = Color.parseColor("#E8F2D8");
                    HAIRLINE = Color.parseColor("#DFEEC0");
                    INDIGO_DEEP = Color.parseColor("#4D7C0F");
                    DARK_CARD = Color.parseColor("#111C07");
                    DARK_PILL = Color.parseColor("#1C2E0C");
                    DARK_PILL_ALT = Color.parseColor("#263D12");
                    DARK_SUB = Color.parseColor("#C5DBA9");
                    NAV_IDLE = Color.parseColor("#94AB78");
                } else {
                    BG = Color.parseColor("#0C1406");
                    CARD = Color.parseColor("#17240E");
                    DARK_CARD = Color.parseColor("#101909");
                    BORDER = Color.parseColor("#2F481B");
                    HAIRLINE = Color.parseColor("#233614");
                    TINT_GREY = Color.parseColor("#203312");
                    TINT_CREAM = Color.parseColor("#243B13");
                    TINT_LAV = TINT_CREAM;
                    INDIGO_DEEP = Color.parseColor("#BEF264");
                    DARK_PILL = Color.parseColor("#1A290F");
                    DARK_PILL_ALT = Color.parseColor("#253B16");
                    DARK_SUB = Color.parseColor("#BED4A5");
                    NAV_IDLE = Color.parseColor("#8FA876");
                }
                break;
            case 9: // Violet
                YELLOW = Color.parseColor("#8B5CF6");
                ORANGE = YELLOW;
                if (!dark) {
                    BG = Color.parseColor("#F5F3FF");
                    TINT_CREAM = Color.parseColor("#EDE9FE");
                    TINT_LAV = TINT_CREAM;
                    TINT_SKY = Color.parseColor("#DDD6FE");
                    TINT_GREY = Color.parseColor("#ECE8F7");
                    HAIRLINE = Color.parseColor("#E3DCF7");
                    INDIGO_DEEP = Color.parseColor("#6D28D9");
                    DARK_CARD = Color.parseColor("#160E29");
                    DARK_PILL = Color.parseColor("#241842");
                    DARK_PILL_ALT = Color.parseColor("#312159");
                    DARK_SUB = Color.parseColor("#CBBFE6");
                    NAV_IDLE = Color.parseColor("#9E92BA");
                } else {
                    BG = Color.parseColor("#0E091A");
                    CARD = Color.parseColor("#1B122E");
                    DARK_CARD = Color.parseColor("#130C21");
                    BORDER = Color.parseColor("#352459");
                    HAIRLINE = Color.parseColor("#281B42");
                    TINT_GREY = Color.parseColor("#25193D");
                    TINT_CREAM = Color.parseColor("#281B45");
                    TINT_LAV = TINT_CREAM;
                    INDIGO_DEEP = Color.parseColor("#C4B5FD");
                    DARK_PILL = Color.parseColor("#1F1536");
                    DARK_PILL_ALT = Color.parseColor("#2C1E4C");
                    DARK_SUB = Color.parseColor("#C1B5DE");
                    NAV_IDLE = Color.parseColor("#9386B3");
                }
                break;
            case 10: // Teal
                YELLOW = Color.parseColor("#14B8A6");
                ORANGE = YELLOW;
                if (!dark) {
                    BG = Color.parseColor("#EFFDFB");
                    TINT_CREAM = Color.parseColor("#CCFBF1");
                    TINT_LAV = TINT_CREAM;
                    TINT_SKY = Color.parseColor("#99F6E4");
                    TINT_GREY = Color.parseColor("#E0F2EF");
                    HAIRLINE = Color.parseColor("#CFEFE9");
                    INDIGO_DEEP = Color.parseColor("#0F766E");
                    DARK_CARD = Color.parseColor("#091F1E");
                    DARK_PILL = Color.parseColor("#113330");
                    DARK_PILL_ALT = Color.parseColor("#194743");
                    DARK_SUB = Color.parseColor("#B3DBD7");
                    NAV_IDLE = Color.parseColor("#86B5B0");
                } else {
                    BG = Color.parseColor("#061413");
                    CARD = Color.parseColor("#0E2422");
                    DARK_CARD = Color.parseColor("#091A18");
                    BORDER = Color.parseColor("#1C4541");
                    HAIRLINE = Color.parseColor("#143330");
                    TINT_GREY = Color.parseColor("#15302E");
                    TINT_CREAM = Color.parseColor("#133835");
                    TINT_LAV = TINT_CREAM;
                    INDIGO_DEEP = Color.parseColor("#5EEAD4");
                    DARK_PILL = Color.parseColor("#112B29");
                    DARK_PILL_ALT = Color.parseColor("#193D3A");
                    DARK_SUB = Color.parseColor("#A8D4CF");
                    NAV_IDLE = Color.parseColor("#81ADA8");
                }
                break;
            case 11: // Coral
                YELLOW = Color.parseColor("#F97316");
                ORANGE = YELLOW;
                if (!dark) {
                    BG = Color.parseColor("#FFF6EE");
                    TINT_CREAM = Color.parseColor("#FFEDD5");
                    TINT_LAV = TINT_CREAM;
                    HAIRLINE = Color.parseColor("#F5DFC9");
                    INDIGO_DEEP = Color.parseColor("#C2410C");
                } else {
                    BG = Color.parseColor("#170C06");
                    CARD = Color.parseColor("#27160C");
                    BORDER = Color.parseColor("#4B2A16");
                    HAIRLINE = Color.parseColor("#381F10");
                    INDIGO_DEEP = Color.parseColor("#FB923C");
                }
                break;
            default:
                YELLOW = Color.parseColor("#FFC400");
                ORANGE = YELLOW;
                break;
        }

        // Neutral modern surfaces (calm on the eyes, zero dizzying tinted/muddy backgrounds!)
        // Every one of the 12 themes keeps its signature accent (YELLOW/INDIGO_DEEP) cleanly.
        if (!dark) {
            BG = Color.parseColor("#F5F6F8");
            CARD = Color.WHITE;
            DARK_CARD = Color.parseColor("#12141A");
            BORDER = Color.parseColor("#D6DAE3");
            HAIRLINE = Color.parseColor("#E6E9F0");
            INK = Color.parseColor("#111318");
            SUB = Color.parseColor("#5A6272");
            FAINT = Color.parseColor("#8A92A3");
            TINT_GREY = Color.parseColor("#ECEFF4");
            TINT_MINT = Color.parseColor("#EAF8F1");
            TINT_PEACH = Color.parseColor("#FEF6E7");
            TINT_ROSE = Color.parseColor("#FDEEEF");
            DARK_SUB = Color.parseColor("#C2C8D6");
            DARK_PILL = Color.parseColor("#1B1F29");
            DARK_PILL_ALT = Color.parseColor("#262B38");
            NAV_IDLE = Color.parseColor("#8E96A8");
            AMBER = Color.parseColor("#C77700");
            GREEN = Color.parseColor("#0D9468");
            RED = Color.parseColor("#DC2626");
            int softAccent = blendColors(Color.WHITE, YELLOW, 0.12f);
            TINT_CREAM = softAccent;
            TINT_LAV = softAccent;
            TINT_SKY = blendColors(Color.WHITE, YELLOW, 0.09f);
        } else {
            BG = Color.parseColor("#0B0D11");
            CARD = Color.parseColor("#141821");
            DARK_CARD = Color.parseColor("#191E2A");
            BORDER = Color.parseColor("#272E3D");
            HAIRLINE = Color.parseColor("#202633");
            INK = Color.parseColor("#F3F4F6");
            SUB = Color.parseColor("#9DA5B4");
            FAINT = Color.parseColor("#6B7385");
            TINT_GREY = Color.parseColor("#1E232F");
            TINT_MINT = Color.parseColor("#102920");
            TINT_PEACH = Color.parseColor("#2A2212");
            TINT_ROSE = Color.parseColor("#2B1518");
            DARK_SUB = Color.parseColor("#A7B0C0");
            DARK_PILL = Color.parseColor("#1F2533");
            DARK_PILL_ALT = Color.parseColor("#2A3244");
            NAV_IDLE = Color.parseColor("#7F889B");
            AMBER = Color.parseColor("#F59E0B");
            GREEN = Color.parseColor("#34D399");
            RED = Color.parseColor("#F87171");
            int softDarkAccent = blendColors(CARD, YELLOW, 0.16f);
            TINT_CREAM = softDarkAccent;
            TINT_LAV = softDarkAccent;
            TINT_SKY = blendColors(CARD, YELLOW, 0.12f);
        }

        // Nav pill selalu gelap: label idle wajib terang (kontras AA).
        NAV_IDLE = DARK_SUB;
        ON_YELLOW = isLightColor(YELLOW) ? BLACK : Color.WHITE;
        // Pada kartu gelap (DARK_CARD), pastikan teks aksen selalu terang & terbaca.
        ACCENT_ON_DARK = (THEME_ID == 5) ? Color.parseColor("#F3F4F6") : YELLOW;
    }


    /** Sinkronkan palet tema & mode terang/gelap dari Prefs (dipakai Service/Overlay juga). */
    public static void syncThemeFromPrefs(Context c, Prefs prefs) {
        if (c == null || prefs == null) return;
        int mode = prefs.themeMode();
        boolean systemDark = (c.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        boolean dark = mode == 2 || (mode == 0 && systemDark);
        THEME_ID = prefs.themeId();
        GLASS_STYLE = prefs.glassStyle();
        SCALE = prefs.uiScale();
        applyTheme(dark);
    }

    /** Bahasa aktif aplikasi (id / en / es) mengikuti Prefs atau region perangkat. */
    public static String appLang(Prefs prefs) {
        String pref = prefs != null ? prefs.getStr("lang", "auto") : "auto";
        if (!"auto".equals(pref) && (pref.equals("id") || pref.equals("en") || pref.equals("es"))) {
            return pref;
        }
        java.util.Locale loc = java.util.Locale.getDefault();
        String lang = loc.getLanguage();
        if ("id".equalsIgnoreCase(lang) || "in".equalsIgnoreCase(lang)
                || "ID".equalsIgnoreCase(loc.getCountry())) return "id";
        if ("es".equalsIgnoreCase(lang)) return "es";
        return "en";
    }

    public static String tr3(Prefs prefs, String id, String en, String es) {
        String l = appLang(prefs);
        return "id".equals(l) ? id : ("es".equals(l) ? es : en);
    }

    private Ui() {}

    public static int dp(Context c, float v) {
        return Math.round(v * SCALE * c.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable rounded(int color, float radiusDp, Context c) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    public static GradientDrawable roundedStroke(int fillColor, int strokeColor,
                                                 float strokeDp, float radiusDp, Context c) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(dp(c, radiusDp));
        d.setStroke(Math.max(1, dp(c, strokeDp)), strokeColor);
        return d;
    }

    public static int withAlpha(int color, int alpha) {
        return Color.argb(Math.max(0, Math.min(255, alpha)),
                Color.red(color), Color.green(color), Color.blue(color));
    }

    // ================= Motion & Accessibility Tokens (Apple HIG / Emil) =================

    public static Interpolator easeOut() {
        return new PathInterpolator(0.23f, 1f, 0.32f, 1f);
    }

    public static Interpolator easeInOut() {
        return new PathInterpolator(0.77f, 0f, 0.175f, 1f);
    }

    public static Interpolator easeDrawer() {
        return new PathInterpolator(0.32f, 0.72f, 0f, 1f);
    }

    public static Interpolator springRelease() {
        return new PathInterpolator(0.22f, 1.12f, 0.36f, 1f);
    }

    public static boolean isReducedMotion(Context c) {
        try {
            return Settings.Global.getFloat(
                    c.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Terapkan blur native (Android 12+ API 31+) bila didukung perangkat. */
    public static void applyBlurIfSupported(View v, float radiusPx) {
        if (Build.VERSION.SDK_INT >= 31 && radiusPx > 0.5f) {
            v.setRenderEffect(RenderEffect.createBlurEffect(
                    radiusPx, radiusPx, Shader.TileMode.CLAMP));
        }
    }

    /** Bayangan lembut berwarna (ambient + spot shadow API 28+) agar kartu kaca terasa melayang. */
    public static void applyGlassShadow(View v, float elevationDp, int tintColor) {
        float e = GLASS_STYLE ? Math.min(8f, elevationDp * 1.15f)
                : Math.min(4f, elevationDp * 0.35f);
        v.setElevation(dp(v.getContext(), e));
    }

    // ================= Optical Liquid Glass Drawable (iPhone-Grade) =================

    /**
     * Drawable kaca optik berlapis ala iPhone (iOS 26 Liquid Glass):
     * 1. Lapisan dasar translusen agar warna atmosferik di belakang membias alami.
     * 2. Caustic / inner sheen diagonal untuk kesan lensa melengkung.
     * 3. 360° Directional Specular Rim (terang di sudut kiri-atas & kanan-bawah, redup di sisi).
     * 4. Interactive press bloom saat disentuh jari.
     */
    public static final class LiquidGlassDrawable extends Drawable {
        private final float radiusPx;
        private final float strokePx;
        private final boolean darkSurface;
        private final boolean smoked;
        private final int baseColor;
        private final int accentGlow;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint accentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final RectF strokeRect = new RectF();
        private int lastW = -1, lastH = -1;
        private float pressAlpha = 0f;
        private float hotX = -1f, hotY = -1f;
        private ValueAnimator pressAnim;

        public LiquidGlassDrawable(Context c, int baseColor, float radiusDp,
                                   boolean darkSurface, boolean smoked, int accentGlow) {
            this.radiusPx = dp(c, radiusDp);
            this.strokePx = Math.max(1.5f, dp(c, 1.15f));
            this.baseColor = baseColor;
            this.darkSurface = darkSurface;
            this.smoked = smoked;
            this.accentGlow = accentGlow;
            this.rimPaint.setStyle(Paint.Style.STROKE);
            this.rimPaint.setStrokeWidth(strokePx);
        }

        public void setPressedGlow(boolean pressed, float x, float y) {
            if (x >= 0f && y >= 0f) {
                hotX = x;
                hotY = y;
            }
            if (pressAnim != null) pressAnim.cancel();
            pressAnim = ValueAnimator.ofFloat(pressAlpha, pressed ? 1f : 0f);
            pressAnim.setDuration(pressed ? 90 : 220);
            pressAnim.setInterpolator(easeOut());
            pressAnim.addUpdateListener(a -> {
                pressAlpha = (float) a.getAnimatedValue();
                invalidateSelf();
            });
            pressAnim.start();
        }

        private void rebuildShaders(int w, int h) {
            lastW = w;
            lastH = h;
            if (w <= 0 || h <= 0) return;

            int base = smoked ? blendColors(baseColor, Color.BLACK, 0.06f) : baseColor;
            int alphaTop = darkSurface ? 212 : 198;
            int alphaBot = darkSurface ? 190 : 188;
            int top = withAlpha(blendColors(base, Color.WHITE, darkSurface ? 0.16f : 0.30f), alphaTop);
            int bot = withAlpha(blendColors(base, Color.BLACK, darkSurface ? 0.10f : 0.03f), alphaBot);
            fillPaint.setShader(new LinearGradient(0, 0, w * 0.35f, h, top, bot, Shader.TileMode.CLAMP));

            int sheenTop = Color.argb(darkSurface ? 34 : 86, 255, 255, 255);
            sheenPaint.setShader(new LinearGradient(0, 0, w * 0.55f, h * 0.65f,
                    sheenTop, withAlpha(Color.WHITE, 0), Shader.TileMode.CLAMP));

            int rimA = Color.argb(darkSurface ? 96 : 190, 255, 255, 255);
            int rimB = Color.argb(darkSurface ? 30 : 70, 255, 255, 255);
            rimPaint.setShader(new LinearGradient(0, 0, w, h, rimA, rimB, Shader.TileMode.CLAMP));

            accentPaint.setShader(new RadialGradient(w * 0.82f, h * 0.12f,
                    Math.max(24f, Math.max(w, h) * 0.55f),
                    withAlpha(accentGlow, darkSurface ? 46 : 64), withAlpha(accentGlow, 0),
                    Shader.TileMode.CLAMP));
        }

        @Override public void draw(Canvas canvas) {
            android.graphics.Rect b = getBounds();
            int w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;
            if (w != lastW || h != lastH) rebuildShaders(w, h);

            float r = Math.min(radiusPx, Math.min(w, h) / 2f);
            rect.set(b.left, b.top, b.right, b.bottom);
            canvas.drawRoundRect(rect, r, r, fillPaint);
            canvas.drawRoundRect(rect, r, r, accentPaint);
            canvas.drawRoundRect(rect, r, r, sheenPaint);

            if (pressAlpha > 0.01f) {
                float cx = hotX >= 0f ? hotX : w * 0.5f;
                float cy = hotY >= 0f ? hotY : h * 0.5f;
                float rad = Math.max(w, h) * 0.65f;
                int glowCol = Color.argb((int) (pressAlpha * (smoked || darkSurface ? 46 : 85)), 255, 255, 255);
                pressPaint.setShader(new RadialGradient(
                        cx, cy, Math.max(16f, rad),
                        glowCol, withAlpha(Color.WHITE, 0), Shader.TileMode.CLAMP));
                canvas.drawRoundRect(rect, r, r, pressPaint);
            }

            float half = strokePx / 2f;
            strokeRect.set(b.left + half, b.top + half, b.right - half, b.bottom - half);
            canvas.drawRoundRect(strokeRect, Math.max(0f, r - half), Math.max(0f, r - half), rimPaint);
        }

        @Override public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            sheenPaint.setAlpha(alpha);
            rimPaint.setAlpha(alpha);
            accentPaint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override public void setColorFilter(ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

        @Override public void getOutline(Outline outline) {
            android.graphics.Rect b = getBounds();
            float r = Math.min(radiusPx, Math.min(b.width(), b.height()) / 2f);
            outline.setRoundRect(b, r);
        }
    }

    public static int blendColors(int c1, int c2, float ratio) {
        float ir = 1f - ratio;
        return Color.argb(
                Math.round(Color.alpha(c1) * ir + Color.alpha(c2) * ratio),
                Math.round(Color.red(c1) * ir + Color.red(c2) * ratio),
                Math.round(Color.green(c1) * ir + Color.green(c2) * ratio),
                Math.round(Color.blue(c1) * ir + Color.blue(c2) * ratio));
    }

    private static Drawable glassSurface(Context c, float radiusDp, int baseColor,
                                         boolean darkSurface, boolean smoked) {
        return new LiquidGlassDrawable(c, baseColor, radiusDp, darkSurface, smoked, YELLOW);
    }

    /**
     * Kartu utama: Optical Liquid Glass sekelas iPhone atau Flat Bento bersih.
     */
    /** Radius kartu tunggal 20dp (mobile-ui-rapi); nilai >= 100 = pill. */
    private static float cardRadius(float radiusDp) {
        return radiusDp >= 100 ? radiusDp : 20f;
    }

    public static Drawable card(Context c, float radiusDp) {
        radiusDp = cardRadius(radiusDp);
        if (GLASS_STYLE) return glassSurface(c, radiusDp, CARD, DARK, false);
        GradientDrawable face = rounded(CARD, radiusDp, c);
        face.setStroke(Math.max(1, dp(c, 1f)), HAIRLINE);
        return face;
    }

    /** Kartu aksen gelap kontras tinggi. */
    public static Drawable darkCard(Context c, float radiusDp) {
        radiusDp = cardRadius(radiusDp);
        if (GLASS_STYLE) return glassSurface(c, radiusDp, DARK_CARD, true, true);
        GradientDrawable d = rounded(DARK_CARD, radiusDp, c);
        d.setStroke(Math.max(1, dp(c, 1f)), DARK ? BORDER : Color.argb(30, 255, 255, 255));
        return d;
    }

    /** Kartu berwarna lembut (tint) solid bersih. */
    public static Drawable tintedCard(int color, float radiusDp, Context c) {
        radiusDp = cardRadius(radiusDp);
        if (GLASS_STYLE) return glassSurface(c, radiusDp, color, DARK, false);
        GradientDrawable d = rounded(color, radiusDp, c);
        d.setStroke(Math.max(1, dp(c, 1f)), withAlpha(HAIRLINE, 180));
        return d;
    }

    /** Kapsul navigasi bawah solid modern. */
    public static Drawable navGlass(Context c) {
        if (GLASS_STYLE) return glassSurface(c, 28, DARK_CARD, true, true);
        GradientDrawable d = rounded(DARK_CARD, 28, c);
        d.setStroke(Math.max(1, dp(c, 1f)), DARK ? BORDER : Color.argb(36, 255, 255, 255));
        return d;
    }

    /** Chip filter & tombol ikon bulat solid bersih. */
    public static Drawable glassChip(Context c, boolean active, float radiusDp) {
        if (GLASS_STYLE) {
            return active ? glassSurface(c, radiusDp, DARK_CARD, true, true)
                    : glassSurface(c, radiusDp, TINT_GREY, DARK, false);
        }
        GradientDrawable d = rounded(active ? DARK_CARD : TINT_GREY, radiusDp, c);
        if (!active) d.setStroke(Math.max(1, dp(c, 1f)), HAIRLINE);
        return d;
    }

    /** Efek tekan taktil halus ala iOS Liquid Glass: micro-scale + specular glow. */
    public static void touchScale(View v) {
        v.setOnTouchListener((view, ev) -> {
            int act = ev.getActionMasked();
            Drawable bg = view.getBackground();
            if (act == MotionEvent.ACTION_DOWN) {
                view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                if (bg instanceof LiquidGlassDrawable) {
                    ((LiquidGlassDrawable) bg).setPressedGlow(true, ev.getX(), ev.getY());
                }
                if (!isReducedMotion(view.getContext())) {
                    view.animate().cancel();
                    view.animate().scaleX(0.972f).scaleY(0.972f).alpha(0.95f)
                            .setDuration(85).setInterpolator(easeOut()).start();
                }
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                if (bg instanceof LiquidGlassDrawable) {
                    ((LiquidGlassDrawable) bg).setPressedGlow(false, -1f, -1f);
                }
                if (!isReducedMotion(view.getContext())) {
                    view.animate().cancel();
                    view.animate().scaleX(1f).scaleY(1f).alpha(1f)
                            .setDuration(210).setInterpolator(springRelease()).start();
                }
            }
            return false;
        });
    }

    /** Animasi masuk halus (fade + micro-rise) konsisten di semua tema, menghormati Reduced Motion. */
    public static void animateIn(View v, int delayMs) {
        if (isReducedMotion(v.getContext())) {
            v.setAlpha(0f);
            v.setTranslationY(0f);
            v.animate().alpha(1f).setStartDelay(Math.min(delayMs, 60))
                    .setDuration(140).setInterpolator(easeOut()).start();
            return;
        }
        v.setAlpha(0f);
        v.setTranslationY(dp(v.getContext(), 10));
        v.animate().alpha(1f).translationY(0f)
                .setStartDelay(delayMs)
                .setDuration(200)
                .setInterpolator(easeOut())
                .start();
    }

    /** Stagger anak-anak kontainer: konsisten, cepat (<300ms), dan tidak patah-patah. */
    public static void animateChildren(ViewGroup parent) {
        int n = Math.min(parent.getChildCount(), 8);
        for (int i = 0; i < n; i++) {
            animateIn(parent.getChildAt(i), i * 26);
        }
    }

    /** Angka menghitung naik (count-up) untuk statistik/hero. */
    public static void countUp(final android.widget.TextView tv, final int to,
                               final String suffix) {
        android.animation.ValueAnimator va = android.animation.ValueAnimator.ofInt(0, to);
        va.setDuration(650);
        va.setInterpolator(new DecelerateInterpolator(1.8f));
        va.addUpdateListener(a -> tv.setText(a.getAnimatedValue() + suffix));
        va.start();
    }

    /** Elemen kecil flat (badge, pil, tile) dengan stroke halus. */
    public static GradientDrawable sticker(int color, float radiusDp, Context c) {
        GradientDrawable d = rounded(color, radiusDp, c);
        if (color == CARD || color == Color.WHITE) {
            d.setStroke(Math.max(1, dp(c, 1f)), HAIRLINE);
        }
        return d;
    }

    public static GradientDrawable gradient(Context c, int[] colors, float radiusDp) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, colors);
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    public static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private static final java.util.Map<Integer, Typeface> FONT_CACHE = new java.util.HashMap<>();

    /** Plus Jakarta Sans ter-embed (res/font). */
    public static Typeface font(Context c, int weight) {
        Typeface tf = FONT_CACHE.get(weight);
        if (tf == null) {
            int res = weight >= 800 ? R.font.plus_jakarta_sans_800
                    : weight >= 700 ? R.font.plus_jakarta_sans_700
                    : weight >= 600 ? R.font.plus_jakarta_sans_600
                    : R.font.plus_jakarta_sans_500;
            try { tf = c.getResources().getFont(res); }
            catch (Exception e) { tf = Typeface.DEFAULT; }
            FONT_CACHE.put(weight, tf);
        }
        return tf;
    }

    public static void setScaledText(TextView t, Context c, float sp) {
        t.setTextSize(sp * SCALE);
    }

    public static TextView text(Context c, String s, float sp, int color, boolean bold) {
        return textW(c, s, sp, color, bold ? 700 : 500);
    }

    /** Skala teks mobile-ui-rapi: 12.5 caption, 14 isi, 16 item, 18 seksi, 28 judul. */
    public static float snapText(float sp) {
        if (sp >= 28f) return sp;
        if (sp >= 21f) return 28f;
        if (sp >= 17f) return 18f;
        if (sp >= 15f) return 16f;
        if (sp >= 13.5f) return 14f;
        return 12.5f;
    }

    public static TextView textW(Context c, String s, float sp, int color, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(snapText(sp) * SCALE);
        t.setTextColor(color);
        t.setTypeface(font(c, weight));
        t.setFontFeatureSettings("tnum");
        t.setIncludeFontPadding(false);
        t.setLineSpacing(dp(c, 2f), 1.08f);
        return t;
    }

    /** Input teks terstandar dengan font Plus Jakarta Sans dan skala UI. */
    public static EditText input(Context c, String hint) {
        EditText et = new EditText(c);
        et.setHint(hint);
        et.setTextSize(14f * SCALE);
        et.setTextColor(INK);
        et.setHintTextColor(FAINT);
        et.setTypeface(font(c, 500));
        et.setBackground(sticker(CARD, 14, c));
        et.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
        return et;
    }

    public static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    public static LinearLayout.LayoutParams lpWeight(float weight) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
    }

    /** Snap spacing ke skala 4/8/12/16/24/32 (mobile-ui-rapi §3). */
    public static int snapSpace(int v) {
        if (v <= 0) return 0;
        int[] scale = {4, 8, 12, 16, 24, 32, 48, 64, 96, 108};
        int best = scale[0];
        for (int x : scale) if (Math.abs(x - v) <= Math.abs(best - v)) best = x;
        return best;
    }

    public static void margins(View v, Context c, int l, int t, int r, int b) {
        ViewGroup.LayoutParams p = v.getLayoutParams();
        if (p instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) p).setMargins(dp(c, snapSpace(l)),
                    dp(c, snapSpace(t)), dp(c, snapSpace(r)), dp(c, snapSpace(b)));
            v.setLayoutParams(p);
        }
    }

    public static View spacer(Context c, int hDp) {
        View v = new View(c);
        v.setLayoutParams(lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, snapSpace(hDp))));
        return v;
    }

    /** Chip/badge pil kecil. */
    public static TextView badge(Context c, String s, int bg, int fg) {
        TextView t = textW(c, s, 11, fg, 700);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setBackground(rounded(bg, 999, c));
        t.setPadding(dp(c, 12), dp(c, 4), dp(c, 12), dp(c, 4));
        return t;
    }

    /** Tombol pil modern dengan ellipsize aman untuk layar sempit. */
    public static TextView pillButton(Context c, String s, int bg, int fg) {
        return pillButton(c, s, bg, fg, 13);
    }

    public static TextView pillButton(Context c, String s, int bg, int fg, float sp) {
        TextView t = textW(c, s, sp, fg, 700);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER);
        t.setBackground(rounded(bg, 999, c));
        t.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
        t.setMinHeight(dp(c, 48));
        t.setClickable(true);
        touchScale(t);
        return t;
    }

    public static TextView gradientButton(Context c, String s) {
        TextView t = textW(c, s, 14, ON_YELLOW, 800);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER);
        t.setBackground(rounded(YELLOW, 999, c));
        t.setPadding(dp(c, 24), dp(c, 12), dp(c, 24), dp(c, 12));
        t.setMinHeight(dp(c, 52));
        t.setClickable(true);
        touchScale(t);
        return t;
    }

    // ================= Ikon vektor (path SVG 24x24, Ramzy Clean Duotone) =================

    /**
     * Ikon vektor "Ramzy Clean Duotone":
     * - Grid 24x24 dengan padding optik 1 unit (kotak 26x26) agar stroke tidak terpotong.
     * - Stroke seragam 1.95f dengan ujung & sudut membulat.
     * - Duotone fill hanya menggambar kontur tertutup ('Z') agar ikon garis terbuka
     *   (seperti WiFi, Chart, Chevron, Freeze) tetap bersih tanpa artefak fill.
     */
    public static final class IconView extends View {
        private final Path strokePath;
        private final Path fillPath;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint duotone = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint highlight = new Paint(Paint.ANTI_ALIAS_FLAG);

        public IconView(Context c, String svgPath, int color) {
            super(c);
            SvgPath.Parsed p = SvgPath.parseDetailed(svgPath);
            strokePath = p.stroke;
            fillPath = p.closedFill;

            // Stroke tebal membulat bergaya kartun 2D semi-3D bersih
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.15f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);

            // Isi duotone sedikit lebih padat agar terasa timbul
            duotone.setColor(withAlpha(color, 72));
            duotone.setStyle(Paint.Style.FILL);

            // Bayangan lembut offset bawah-kanan (efek semi-3D)
            int shCol = Color.argb(DARK ? 95 : 44, 0, 0, 0);
            shadowFill.setColor(shCol);
            shadowFill.setStyle(Paint.Style.FILL);
            shadowStroke.setColor(shCol);
            shadowStroke.setStyle(Paint.Style.STROKE);
            shadowStroke.setStrokeWidth(2.2f);
            shadowStroke.setStrokeCap(Paint.Cap.ROUND);
            shadowStroke.setStrokeJoin(Paint.Join.ROUND);

            // Kilau lembut atas-kiri agar permukaan ikon terasa berdimensi
            highlight.setColor(Color.argb(DARK ? 36 : 70, 255, 255, 255));
            highlight.setStyle(Paint.Style.FILL);
        }

        public void setTint(int color) {
            paint.setColor(color);
            duotone.setColor(withAlpha(color, 72));
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float s = Math.min(w, h) / 26.5f;
            canvas.save();
            canvas.translate((w - 24f * s) / 2f, (h - 24f * s) / 2f);
            canvas.scale(s, s);

            // Lapisan 1: bayangan lembut bawah-kanan
            canvas.save();
            canvas.translate(0.55f, 1.05f);
            if (!fillPath.isEmpty()) canvas.drawPath(fillPath, shadowFill);
            canvas.drawPath(strokePath, shadowStroke);
            canvas.restore();

            // Lapisan 2: isi duotone semi-3D
            if (!fillPath.isEmpty()) {
                canvas.drawPath(fillPath, duotone);
                canvas.save();
                canvas.translate(-0.25f, -0.35f);
                canvas.drawPath(fillPath, highlight);
                canvas.restore();
            }

            // Lapisan 3: outline rounded bersih
            canvas.drawPath(strokePath, paint);
            canvas.restore();
        }
    }

    /** Logo Saweria vektor 2D semi-3D dengan bayangan lembut (badge kuning-amber khas Saweria). */
    public static final class SaweriaLogoView extends View {
        private final Paint pBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pMark = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pHi = new Paint(Paint.ANTI_ALIAS_FLAG);

        public SaweriaLogoView(Context c) {
            super(c);
            pShadow.setColor(Color.argb(60, 0, 0, 0));
            pBg.setColor(Color.parseColor("#FAAD14"));
            pStroke.setStyle(Paint.Style.STROKE);
            pStroke.setColor(Color.parseColor("#1A1A1A"));
            pStroke.setStrokeJoin(Paint.Join.ROUND);
            pStroke.setStrokeCap(Paint.Cap.ROUND);
            pMark.setStyle(Paint.Style.FILL);
            pMark.setColor(Color.parseColor("#1A1A1A"));
            pHi.setColor(Color.argb(90, 255, 255, 255));
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float size = Math.min(w, h);
            float pad = size * 0.08f;
            float r = size * 0.28f;
            canvas.save();
            canvas.translate((w - size) / 2f, (h - size) / 2f);

            // Bayangan bawah badge
            canvas.drawRoundRect(new RectF(pad + size * 0.03f, pad + size * 0.08f,
                    size - pad + size * 0.03f, size - pad + size * 0.06f), r, r, pShadow);

            // Badge utama kuning-amber Saweria
            RectF box = new RectF(pad, pad, size - pad, size - pad * 1.15f);
            canvas.drawRoundRect(box, r, r, pBg);
            pStroke.setStrokeWidth(Math.max(1.5f, size * 0.055f));
            canvas.drawRoundRect(box, r, r, pStroke);

            // Kilau atas halus
            canvas.drawRoundRect(new RectF(box.left + size * 0.14f, box.top + size * 0.10f,
                    box.right - size * 0.14f, box.top + size * 0.24f),
                    size * 0.08f, size * 0.08f, pHi);

            // Simbol S / koin pita khas Saweria di tengah
            Paint sPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            sPaint.setColor(Color.parseColor("#1A1A1A"));
            sPaint.setStyle(Paint.Style.STROKE);
            sPaint.setStrokeWidth(Math.max(2f, size * 0.125f));
            sPaint.setStrokeCap(Paint.Cap.ROUND);
            sPaint.setStrokeJoin(Paint.Join.ROUND);
            Path sPath = new Path();
            float cx = box.centerX(), cy = box.centerY();
            float rw = size * 0.19f, rh = size * 0.20f;
            sPath.moveTo(cx + rw * 0.78f, cy - rh * 0.52f);
            sPath.cubicTo(cx + rw * 0.65f, cy - rh * 1.1f, cx - rw * 0.95f, cy - rh * 0.95f, cx - rw * 0.78f, cy - rh * 0.22f);
            sPath.cubicTo(cx - rw * 0.62f, cy + rh * 0.3f, cx + rw * 0.92f, cy - rh * 0.05f, cx + rw * 0.76f, cy + rh * 0.45f);
            sPath.cubicTo(cx + rw * 0.58f, cy + rh * 1.05f, cx - rw * 0.85f, cy + rh * 0.95f, cx - rw * 0.78f, cy + rh * 0.42f);
            canvas.drawPath(sPath, sPaint);
            canvas.restore();
        }
    }

    public static IconView icon(Context c, String path, int color, int sizeDp) {
        IconView v = new IconView(c, path, color);
        v.setLayoutParams(lp(dp(c, sizeDp), dp(c, sizeDp)));
        return v;
    }

    // Icon pack Ramzy v3.4.1 — Grid 24x24 proporsional, ujung membulat, bentuk tegas & bersih
    public static final String I_GRID =
            "M4 5.5A1.5 1.5 0 0 1 5.5 4h3.5A1.5 1.5 0 0 1 10.5 5.5v3.5A1.5 1.5 0 0 1 9 10.5H5.5A1.5 1.5 0 0 1 4 9Z "
          + "M13.5 5.5A1.5 1.5 0 0 1 15 4h3.5A1.5 1.5 0 0 1 20 5.5v3.5A1.5 1.5 0 0 1 18.5 10.5H15A1.5 1.5 0 0 1 13.5 9Z "
          + "M4 15A1.5 1.5 0 0 1 5.5 13.5H9A1.5 1.5 0 0 1 10.5 15v3.5A1.5 1.5 0 0 1 9 20H5.5A1.5 1.5 0 0 1 4 18.5Z "
          + "M13.5 15A1.5 1.5 0 0 1 15 13.5h3.5A1.5 1.5 0 0 1 20 15v3.5A1.5 1.5 0 0 1 18.5 20H15A1.5 1.5 0 0 1 13.5 18.5Z";

    public static final String I_LAYERS =
            "M12 3.5L20.5 8L12 12.5L3.5 8Z M4 12.5L12 16.8L20 12.5 M4 16.5L12 20.8L20 16.5";

    public static final String I_TARGET =
            "M12 4A8 8 0 1 0 20 12 "
          + "M12 8.2A3.8 3.8 0 1 0 15.8 12 "
          + "M12 12L19.5 4.5 M16.5 4.5H19.5V7.5";

    public static final String I_GAMEPAD =
            "M6.5 7.5h11a4.5 4.5 0 0 1 4.4 5.4l-.6 3a2.8 2.8 0 0 1-4.8 1.4L14.5 15.2h-5l-2 2.1a2.8 2.8 0 0 1-4.8-1.4l-.6-3A4.5 4.5 0 0 1 6.5 7.5Z "
          + "M7.5 10.2v3.6 M5.7 12h3.6 M15.8 11h.01 M17.8 13h.01";

    public static final String I_SHIELD =
            "M12 2.8L19.2 5.6V11.2C19.2 15.9 16.1 19.5 12 21.2C7.9 19.5 4.8 15.9 4.8 11.2V5.6Z "
          + "M9 12L11.1 14.1L15.4 9.7";

    public static final String I_BOLT =
            "M13.5 2.5L5.2 13.2H11.4L10.1 21.5L18.8 10.4H12.6Z";

    public static final String I_SCAN =
            "M4 8V5.5A1.5 1.5 0 0 1 5.5 4H8 M16 4h2.5A1.5 1.5 0 0 1 20 5.5V8 "
          + "M20 16v2.5a1.5 1.5 0 0 1-1.5 1.5H16 M8 20H5.5A1.5 1.5 0 0 1 4 18.5V16 M5 12h14";

    public static final String I_OVERLAY =
            "M4 6A2 2 0 0 1 6 4h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2Z "
          + "M12 13A1 1 0 0 1 13 12h4a1 1 0 0 1 1 1v3a1 1 0 0 1-1 1h-4a1 1 0 0 1-1-1Z";

    public static final String I_LOCK =
            "M6.5 10.5h11a1.5 1.5 0 0 1 1.5 1.5v7a1.5 1.5 0 0 1-1.5 1.5h-11A1.5 1.5 0 0 1 5 19v-7a1.5 1.5 0 0 1 1.5-1.5Z "
          + "M8.5 10.5V7.8a3.5 3.5 0 0 1 7 0v2.7 M12 15.2v1.2";

    public static final String I_STAR =
            "M12 3.5l2.5 5.1 5.6.8-4 3.9.9 5.6L12 16.3 7 18.9l.9-5.6-4-3.9 5.6-.8Z";

    public static final String I_STAR2 = I_STAR;

    public static final String I_CHECK =
            "M12 3.5A8.5 8.5 0 1 0 12 20.5A8.5 8.5 0 1 0 12 3.5Z M8.5 12.2l2.4 2.4 4.8-5";

    public static final String I_ALERT =
            "M10.7 4.4L3.6 17.2A1.5 1.5 0 0 0 4.9 19.5h14.2a1.5 1.5 0 0 0 1.3-2.3L13.3 4.4a1.5 1.5 0 0 0-2.6 0Z M12 9.5v4.2 M12 16.6h.01";

    public static final String I_PLAY =
            "M7.5 5.2L18.5 12L7.5 18.8Z";

    public static final String I_STOP =
            "M6.5 6.5h11v11h-11Z";

    public static final String I_REFRESH =
            "M19.5 12a7.5 7.5 0 1 1-2.2-5.3 M19.5 4v4.5H15";

    public static final String I_SEARCH =
            "M10.8 4.5a6.3 6.3 0 1 0 0 12.6a6.3 6.3 0 1 0 0-12.6Z M15.5 15.5l4.5 4.5";

    public static final String I_X =
            "M6.5 6.5l11 11 M17.5 6.5l-11 11";

    public static final String I_INFO =
            "M12 3.5A8.5 8.5 0 1 0 12 20.5A8.5 8.5 0 1 0 12 3.5Z M12 11.2v4.6 M12 8.2h.01";

    public static final String I_FOCUS =
            "M4 8V5.5A1.5 1.5 0 0 1 5.5 4H8 M16 4h2.5A1.5 1.5 0 0 1 20 5.5V8 "
          + "M20 16v2.5a1.5 1.5 0 0 1-1.5 1.5H16 M8 20H5.5A1.5 1.5 0 0 1 4 18.5V16 "
          + "M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6Z";

    public static final String I_CHART =
            "M5 19.5V12.5 M9.7 19.5V6.5 M14.3 19.5V10.5 M19 19.5V5";

    public static final String I_PHONE =
            "M7.5 3.5h9A1.5 1.5 0 0 1 18 5v14a1.5 1.5 0 0 1-1.5 1.5h-9A1.5 1.5 0 0 1 6 19V5a1.5 1.5 0 0 1 1.5-1.5Z M10.5 17.5h3";

    public static final String I_FREEZE =
            "M12 3.5v17 M4.6 7.8l14.8 8.4 M19.4 7.8L4.6 16.2 M9.8 5.2L12 7l2.2-1.8 M9.8 18.8L12 17l2.2 1.8";

    public static final String I_TRIM =
            "M10.2 3.5l1.6 4.4 4.4 1.6-4.4 1.6-1.6 4.4-1.6-4.4-4.4-1.6 4.4-1.6Z "
          + "M17.5 14l.9 2.4 2.4.9-2.4.9-.9 2.4-.9-2.4-2.4-.9 2.4-.9Z";

    public static final String I_SPARK = I_TRIM;

    public static final String I_BOOK =
            "M5 5A1.5 1.5 0 0 1 6.5 3.5H19v14.5H6.5A1.5 1.5 0 0 0 5 19.5Z M5 18a1.5 1.5 0 0 1 1.5-1.5H19v4H6.5A1.5 1.5 0 0 1 5 19.5Z";

    public static final String I_THERMO =
            "M10 5a2 2 0 0 1 4 0v8.5a3.8 3.8 0 1 1-4 0Z M12 9.5v6.5 M12 17.5h.01";

    public static final String I_DISPLAY =
            "M3.5 5.5A1.5 1.5 0 0 1 5 4h14a1.5 1.5 0 0 1 1.5 1.5v9A1.5 1.5 0 0 1 19 16H5a1.5 1.5 0 0 1-1.5-1.5Z M8.5 20h7 M12 16v4";

    public static final String I_RULER =
            "M4 16L16 4l4 4L8 20Z M8.5 15.5l1.5 1.5 M11.5 12.5l1.5 1.5 M14.5 9.5l1.5 1.5";

    public static final String I_BOOKMARK =
            "M6.5 4h11v16.5L12 16.8l-5.5 3.7Z";

    public static final String I_HISTORY =
            "M4.5 12a7.5 7.5 0 1 1 2.2 5.3 M4.5 19.5V15H9 M12 8.2V12l2.8 1.8";

    public static final String I_WIFI =
            "M3.5 9.8a12.5 12.5 0 0 1 17 0 M6.8 13.2a8 8 0 0 1 10.4 0 M10 16.5a3.8 3.8 0 0 1 4 0 M12 19.5h.01";

    public static final String I_BATTERY =
            "M3.5 8h14a1.8 1.8 0 0 1 1.8 1.8v4.4a1.8 1.8 0 0 1-1.8 1.8h-14A1.8 1.8 0 0 1 2 14.2V9.8A1.8 1.8 0 0 1 3.5 8Z M21.2 10.5v3 M6.5 10.5v3 M10.2 10.5v3";

    public static final String I_CPU =
            "M7 7h10v10H7Z M10.2 10.2h3.6v3.6h-3.6Z M10 3.5V7 M14 3.5V7 M10 17v3.5 M14 17v3.5 M3.5 10H7 M3.5 14H7 M17 10h3.5 M17 14h3.5";

    public static final String I_STORAGE =
            "M12 4c4.2 0 7.5.9 7.5 2s-3.3 2-7.5 2-7.5-.9-7.5-2 3.3-2 7.5-2Z M4.5 6v12c0 1.1 3.3 2 7.5 2s7.5-.9 7.5-2V6 M4.5 12c0 1.1 3.3 2 7.5 2s7.5-.9 7.5-2";

    public static final String I_TRASH =
            "M4.5 6.5h15 M9.5 6.5V4.5h5v2 M6.8 6.5l.9 13h8.6l.9-13 M10.2 10.5v5.5 M13.8 10.5v5.5";

    public static final String I_GEAR =
            "M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6Z "
          + "M10.4 3.5h3.2l.5 2a6.5 6.5 0 0 1 1.7.7l1.8-1 2.2 2.2-1 1.8c.3.5.5 1.1.7 1.7l2 .5v3.2l-2 .5a6.5 6.5 0 0 1-.7 1.7l1 1.8-2.2 2.2-1.8-1a6.5 6.5 0 0 1-1.7.7l-.5 2h-3.2l-.5-2a6.5 6.5 0 0 1-1.7-.7l-1.8 1-2.2-2.2 1-1.8a6.5 6.5 0 0 1-.7-1.7l-2-.5v-3.2l2-.5a6.5 6.5 0 0 1 .7-1.7l-1-1.8 2.2-2.2 1.8 1a6.5 6.5 0 0 1 1.7-.7Z";

    public static final String I_DOWNLOAD =
            "M12 4.5v10.5 M7.5 11l4.5 4.5 4.5-4.5 M5 19.5h14";

    public static final String I_CHEV_R = "M9.5 6l6 6-6 6";
    public static final String I_CHEV_L = "M14.5 6l-6 6 6 6";

    public static final String I_FOLDER =
            "M4 6.8A1.8 1.8 0 0 1 5.8 5h3.5l1.7 2h7.2A1.8 1.8 0 0 1 20 8.8v8.4A1.8 1.8 0 0 1 18.2 19H5.8A1.8 1.8 0 0 1 4 17.2Z";

    public static final String I_FILE =
            "M7 3.5h6.5L18 8v12.5H7Z M13.5 3.5V8H18 M10 12.5h4.5 M10 16h4.5";

    public static final String I_IMAGE =
            "M4 5.5A1.5 1.5 0 0 1 5.5 4h13A1.5 1.5 0 0 1 20 5.5v13a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 18.5Z "
          + "M4.5 16l4.5-4.5 3.5 3.5 2.8-2.8 4.2 3.8 M9 9h.01";

    public static final String I_VIDEO =
            "M4 7A1.5 1.5 0 0 1 5.5 5.5h10A1.5 1.5 0 0 1 17 7v10a1.5 1.5 0 0 1-1.5 1.5h-10A1.5 1.5 0 0 1 4 17Z "
          + "M17 10l4-2.5v9L17 14 M9.5 9.5l3.8 2.5-3.8 2.5Z";

    public static final String I_MUSIC =
            "M9 17.5V6.2l9.5-2v10.5 M6.8 15.2a2.3 2.3 0 1 0 0 4.6a2.3 2.3 0 1 0 0-4.6Z "
          + "M16.2 12.8a2.3 2.3 0 1 0 0 4.6a2.3 2.3 0 1 0 0-4.6Z";

    public static final String I_ARCHIVE =
            "M4.5 5.5h15v3.5h-15Z M5.5 9v10h13V9 M10 13h4";

    public static final String I_GLOBE =
            "M12 3.5A8.5 8.5 0 1 0 12 20.5A8.5 8.5 0 1 0 12 3.5Z "
          + "M3.8 12h16.4 M12 3.5c2.4 2.5 3.6 5.4 3.6 8.5s-1.2 6-3.6 8.5c-2.4-2.5-3.6-5.4-3.6-8.5s1.2-6 3.6-8.5Z";

    public static final String I_PLUG =
            "M9 4v4.5 M15 4v4.5 M6.5 8.5h11v3a5.5 5.5 0 0 1-11 0Z M12 17v3.5";

    public static final String I_COPY =
            "M9 9h10.5v10.5H9Z M5.5 15H4.5V4.5H15v1";

    public static final String I_SCISSORS =
            "M6.5 6.5a2.3 2.3 0 1 0 0 4.6a2.3 2.3 0 1 0 0-4.6Z "
          + "M6.5 13a2.3 2.3 0 1 0 0 4.6a2.3 2.3 0 1 0 0-4.6Z M8.5 8.5l11 9 M8.5 15.5l11-9";

    public static final String I_PLUS = "M12 5v14 M5 12h14";

    public static final String I_SUN =
            "M12 8.2a3.8 3.8 0 1 0 0 7.6a3.8 3.8 0 1 0 0-7.6Z "
          + "M12 3v2 M12 19v2 M3 12h2 M19 12h2 M5.6 5.6l1.5 1.5 M16.9 16.9l1.5 1.5 M18.4 5.6l-1.5 1.5 M7.1 16.9l-1.5 1.5";

    public static final String I_MOON =
            "M19.5 14.2A7.8 7.8 0 1 1 9.8 4.5a6.5 6.5 0 0 0 9.7 9.7Z";

    public static final String I_KEY =
            "M14.5 10.5a4.8 4.8 0 1 0-4.9 4.8L4.5 20.5v-3.5h3.5v-3.5h3.2l1.4-1.4a4.8 4.8 0 0 0 1.9-1.6Z M15.8 7.8h.01";

    public static final String I_CAMERA =
            "M4 8.5h3l1.8-2.5h6.4L17 8.5h3v10.5H4Z M12 16.8a3.3 3.3 0 1 0 0-6.6a3.3 3.3 0 1 0 0 6.6Z";

    public static final String I_MIC =
            "M12 4a2.8 2.8 0 0 1 2.8 2.8v4.8a2.8 2.8 0 0 1-5.6 0V6.8A2.8 2.8 0 0 1 12 4Z M6 11.5a6 6 0 0 0 12 0 M12 17.5V20.5";

    public static final String I_PIN =
            "M12 20.5s-6-5-6-9.5a6 6 0 0 1 12 0c0 4.5-6 9.5-6 9.5Z M12 13.2a2.2 2.2 0 1 0 0-4.4a2.2 2.2 0 1 0 0 4.4Z";

    public static final String I_EYE =
            "M3 12s3.5-6 9-6 9 6 9 6-3.5 6-9 6-9-6-9-6Z M12 14.8a2.8 2.8 0 1 0 0-5.6a2.8 2.8 0 1 0 0 5.6Z";

    public static final String I_BELL =
            "M6.5 15.5v-4.5a5.5 5.5 0 0 1 11 0v4.5l1.5 2.5h-14Z M10 20a2 2 0 0 0 4 0";

    /** Parser path SVG presisi: M L H V C Q T A Z (absolut & relatif) + pemisah kontur tertutup. */
    public static final class SvgPath {
        public static final class Parsed {
            public final Path stroke = new Path();
            public final Path closedFill = new Path();
        }

        public static Path parse(String d) {
            return parseDetailed(d).stroke;
        }

        public static Parsed parseDetailed(String d) {
            Parsed out = new Parsed();
            Path cur = new Path();
            List<Object> tok = tokenize(d);
            float cx = 0, cy = 0, sx = 0, sy = 0;
            float qx = 0, qy = 0, c2x = 0, c2y = 0;
            boolean lastQuad = false, lastCubic = false;
            boolean hasSub = false;
            char cmd = 0;
            int i = 0;
            while (i < tok.size()) {
                Object t = tok.get(i);
                if (t instanceof Character) { cmd = (Character) t; i++; }
                boolean rel = Character.isLowerCase(cmd);
                char ucmd = Character.toUpperCase(cmd);
                if (ucmd != 'Q' && ucmd != 'T') lastQuad = false;
                if (ucmd != 'C' && ucmd != 'S') lastCubic = false;
                switch (ucmd) {
                    case 'M': {
                        if (hasSub) {
                            out.stroke.addPath(cur);
                            cur.reset();
                        }
                        float x = num(tok, i++), y = num(tok, i++);
                        if (rel) { x += cx; y += cy; }
                        cur.moveTo(x, y);
                        cx = sx = x; cy = sy = y;
                        hasSub = true;
                        cmd = rel ? 'l' : 'L';
                        break;
                    }
                    case 'L': {
                        float x = num(tok, i++), y = num(tok, i++);
                        if (rel) { x += cx; y += cy; }
                        cur.lineTo(x, y);
                        cx = x; cy = y;
                        break;
                    }
                    case 'H': {
                        float x = num(tok, i++);
                        if (rel) x += cx;
                        cur.lineTo(x, cy);
                        cx = x;
                        break;
                    }
                    case 'V': {
                        float y = num(tok, i++);
                        if (rel) y += cy;
                        cur.lineTo(cx, y);
                        cy = y;
                        break;
                    }
                    case 'C': {
                        float x1 = num(tok, i++), y1 = num(tok, i++);
                        float x2 = num(tok, i++), y2 = num(tok, i++);
                        float x = num(tok, i++), y = num(tok, i++);
                        if (rel) { x1 += cx; y1 += cy; x2 += cx; y2 += cy; x += cx; y += cy; }
                        cur.cubicTo(x1, y1, x2, y2, x, y);
                        c2x = x2; c2y = y2; lastCubic = true;
                        cx = x; cy = y;
                        break;
                    }
                    case 'S': {
                        float x2 = num(tok, i++), y2 = num(tok, i++);
                        float x = num(tok, i++), y = num(tok, i++);
                        if (rel) { x2 += cx; y2 += cy; x += cx; y += cy; }
                        float x1 = lastCubic ? 2 * cx - c2x : cx;
                        float y1 = lastCubic ? 2 * cy - c2y : cy;
                        cur.cubicTo(x1, y1, x2, y2, x, y);
                        c2x = x2; c2y = y2; lastCubic = true;
                        cx = x; cy = y;
                        break;
                    }
                    case 'Q': {
                        float x1 = num(tok, i++), y1 = num(tok, i++);
                        float x = num(tok, i++), y = num(tok, i++);
                        if (rel) { x1 += cx; y1 += cy; x += cx; y += cy; }
                        cur.quadTo(x1, y1, x, y);
                        qx = x1; qy = y1; lastQuad = true;
                        cx = x; cy = y;
                        break;
                    }
                    case 'T': {
                        float x = num(tok, i++), y = num(tok, i++);
                        if (rel) { x += cx; y += cy; }
                        float x1 = lastQuad ? 2 * cx - qx : cx;
                        float y1 = lastQuad ? 2 * cy - qy : cy;
                        cur.quadTo(x1, y1, x, y);
                        qx = x1; qy = y1; lastQuad = true;
                        cx = x; cy = y;
                        break;
                    }
                    case 'A': {
                        float rx = num(tok, i++), ry = num(tok, i++);
                        float xAxisRot = num(tok, i++);
                        float largeArc = num(tok, i++), sweep = num(tok, i++);
                        float x = num(tok, i++), y = num(tok, i++);
                        if (rel) { x += cx; y += cy; }
                        svgArcTo(cur, cx, cy, x, y, rx, ry, xAxisRot, largeArc != 0, sweep != 0);
                        cx = x; cy = y;
                        break;
                    }
                    case 'Z':
                        cur.close();
                        out.stroke.addPath(cur);
                        out.closedFill.addPath(cur);
                        cur.reset();
                        hasSub = false;
                        cx = sx; cy = sy;
                        break;
                    default:
                        i++;
                        break;
                }
            }
            if (hasSub) out.stroke.addPath(cur);
            return out;
        }

        /** Implementasi W3C SVG elliptical arc parameterization -> Android arcTo. */
        private static void svgArcTo(Path p, float x0, float y0, float x, float y,
                                     float rx, float ry, float thetaDeg,
                                     boolean largeArc, boolean sweep) {
            if (x0 == x && y0 == y) return;
            rx = Math.abs(rx);
            ry = Math.abs(ry);
            if (rx == 0 || ry == 0) { p.lineTo(x, y); return; }

            double rad = Math.toRadians(thetaDeg);
            double cosT = Math.cos(rad), sinT = Math.sin(rad);
            double dx2 = (x0 - x) / 2.0;
            double dy2 = (y0 - y) / 2.0;
            double x1p = cosT * dx2 + sinT * dy2;
            double y1p = -sinT * dx2 + cosT * dy2;

            double rxSq = rx * rx, rySq = ry * ry;
            double x1pSq = x1p * x1p, y1pSq = y1p * y1p;
            double lambda = x1pSq / rxSq + y1pSq / rySq;
            if (lambda > 1.0) {
                double s = Math.sqrt(lambda);
                rx *= (float) s;
                ry *= (float) s;
                rxSq = rx * rx;
                rySq = ry * ry;
            }

            double num = Math.max(0.0, rxSq * rySq - rxSq * y1pSq - rySq * x1pSq);
            double den = rxSq * y1pSq + rySq * x1pSq;
            double factor = den == 0.0 ? 0.0 : Math.sqrt(num / den);
            if (largeArc == sweep) factor = -factor;

            double cxp = factor * (rx * y1p) / ry;
            double cyp = factor * -(ry * x1p) / rx;

            double cx = cosT * cxp - sinT * cyp + (x0 + x) / 2.0;
            double cy = sinT * cxp + cosT * cyp + (y0 + y) / 2.0;

            double ux = (x1p - cxp) / rx;
            double uy = (y1p - cyp) / ry;
            double vx = (-x1p - cxp) / rx;
            double vy = (-y1p - cyp) / ry;

            double startAngle = Math.toDegrees(Math.atan2(uy, ux));
            double dot = ux * vx + uy * vy;
            double len = Math.sqrt((ux * ux + uy * uy) * (vx * vx + vy * vy));
            double ratio = len == 0.0 ? 1.0 : Math.max(-1.0, Math.min(1.0, dot / len));
            double sweepAngle = Math.toDegrees(Math.acos(ratio));
            if (ux * vy - uy * vx < 0) sweepAngle = -sweepAngle;
            if (!sweep && sweepAngle > 0) sweepAngle -= 360.0;
            if (sweep && sweepAngle < 0) sweepAngle += 360.0;

            RectF oval = new RectF((float) (cx - rx), (float) (cy - ry),
                    (float) (cx + rx), (float) (cy + ry));
            p.arcTo(oval, (float) startAngle, (float) sweepAngle, false);
        }

        private static float num(List<Object> tok, int i) {
            if (i >= tok.size() || !(tok.get(i) instanceof Float)) return 0;
            return (Float) tok.get(i);
        }

        private static List<Object> tokenize(String d) {
            List<Object> out = new ArrayList<>();
            int i = 0, n = d.length();
            while (i < n) {
                char ch = d.charAt(i);
                if (Character.isLetter(ch)) { out.add(ch); i++; }
                else if (ch == '-' || ch == '+' || ch == '.' || Character.isDigit(ch)) {
                    int j = i + 1;
                    boolean dot = ch == '.';
                    while (j < n) {
                        char c2 = d.charAt(j);
                        if (Character.isDigit(c2)) j++;
                        else if (c2 == '.' && !dot) { dot = true; j++; }
                        else break;
                    }
                    try { out.add(Float.parseFloat(d.substring(i, j))); }
                    catch (Exception ignored) { }
                    i = j;
                } else i++;
            }
            return out;
        }
    }

    // ================= Komponen visual khusus =================

    /** Bar RAM gradien mengikuti persen dengan animasi halus. */
    public static final class RamBar extends View {
        private float frac = 0f;
        private ValueAnimator anim;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public RamBar(Context c) { super(c); }

        public void setPercent(int pct) {
            float target = Math.max(0, Math.min(1, pct / 100f));
            if (Math.abs(target - frac) < 0.005f) { frac = target; invalidate(); return; }
            if (anim != null) anim.cancel();
            anim = ValueAnimator.ofFloat(frac, target);
            anim.setDuration(350);
            anim.setInterpolator(new DecelerateInterpolator());
            anim.addUpdateListener(a -> { frac = (float) a.getAnimatedValue(); invalidate(); });
            anim.start();
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight(), r = h / 2f;
            paint.setShader(null);
            paint.setColor(Color.argb(55, 255, 255, 255));
            canvas.drawRoundRect(new RectF(0, 0, w, h), r, r, paint);
            if (frac > 0.01f) {
                int start = ACCENT_ON_DARK;
                int end = frac < 0.55f ? ACCENT_ON_DARK : (frac < 0.8f ? CORAL : RED);
                paint.setShader(new LinearGradient(0, 0, Math.max(h, w * frac), 0,
                        start, end, Shader.TileMode.CLAMP));
                canvas.drawRoundRect(new RectF(0, 0, Math.max(h, w * frac), h), r, r, paint);
                paint.setShader(null);
            }
        }
    }

    /** Sparkline riwayat RAM dengan area gradien sesuai tema aktif. */
    public static final class Spark extends View {
        private final List<Float> points = new ArrayList<>();
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

        public Spark(Context c) {
            super(c);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(dp(c, 2.5f));
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
            line.setColor(THEME_ID == 0 ? CORAL : YELLOW);
            fill.setStyle(Paint.Style.FILL);
        }

        public void setPoints(List<Float> pts) {
            points.clear();
            points.addAll(pts);
            invalidate();
        }

        public float peak() {
            float p = 0;
            for (float v : points) p = Math.max(p, v);
            return p;
        }

        @Override protected void onDraw(Canvas canvas) {
            if (points.size() < 2) return;
            float w = getWidth(), h = getHeight();
            float pad = dp(getContext(), 6);
            Path path = new Path();
            for (int i = 0; i < points.size(); i++) {
                float x = pad + (w - 2 * pad) * i / (points.size() - 1);
                float y = h - pad - (h - 2 * pad) * Math.max(0, Math.min(1, points.get(i)));
                if (i == 0) path.moveTo(x, y);
                else {
                    float px = pad + (w - 2 * pad) * (i - 1) / (points.size() - 1);
                    float py = h - pad - (h - 2 * pad) * Math.max(0, Math.min(1, points.get(i - 1)));
                    path.quadTo(px, py, (px + x) / 2, (py + y) / 2);
                    if (i == points.size() - 1) path.lineTo(x, y);
                }
            }
            Path area = new Path(path);
            area.lineTo(w - pad, h);
            area.lineTo(pad, h);
            area.close();
            fill.setShader(new LinearGradient(0, 0, 0, h,
                    withAlpha(YELLOW, 80), withAlpha(YELLOW, 0),
                    Shader.TileMode.CLAMP));
            canvas.drawPath(area, fill);
            canvas.drawPath(path, line);
        }
    }

    /** Switch pil animasi halus dengan kontras tinggi pada semua tema. */
    public static final class Toggle extends View {
        private boolean on;
        private float pos;
        private ValueAnimator anim;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        public interface Listener { void onChange(boolean on); }
        private Listener listener;

        public Toggle(Context c, boolean initial) {
            super(c);
            on = initial;
            pos = initial ? 1f : 0f;
            setLayoutParams(lp(dp(c, 56), dp(c, 48))); // target sentuh >= 48dp
            setClickable(true);
            setOnClickListener(v -> {
                setOn(!on);
                if (listener != null) listener.onChange(on);
            });
        }

        public void setListener(Listener l) { listener = l; }
        public boolean isOn() { return on; }
        public void setOn(boolean v) {
            on = v;
            float target = v ? 1f : 0f;
            if (anim != null) anim.cancel();
            if (isReducedMotion(getContext())) {
                pos = target;
                invalidate();
                return;
            }
            anim = ValueAnimator.ofFloat(pos, target);
            anim.setDuration(210);
            anim.setInterpolator(easeOut());
            anim.addUpdateListener(a -> { pos = (float) a.getAnimatedValue(); invalidate(); });
            anim.start();
        }

        @Override protected void onDraw(Canvas canvas) {
            // Track 32dp di tengah target sentuh 48dp (mobile-ui-rapi).
            // save/restore WAJIB berpasangan di method yang sama: restore
            // tanpa save = IllegalStateException saat draw (crash v4.19.0).
            float trackH = Math.min(getHeight(), dp(getContext(), 32));
            canvas.save();
            canvas.translate(0, (getHeight() - trackH) / 2f);
            float w = getWidth(), h = trackH, r = h / 2f;
            int offBg = DARK ? TINT_GREY : HAIRLINE;
            paint.setShader(null);
            paint.setColor(blendColors(offBg, YELLOW, pos));
            canvas.drawRoundRect(new RectF(0, 0, w, h), r, r, paint);
            if (GLASS_STYLE) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1f, dp(getContext(), 1f)));
                paint.setColor(Color.argb(DARK ? 44 : 140, 255, 255, 255));
                canvas.drawRoundRect(new RectF(1f, 1f, w - 1f, h - 1f), r, r, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            // Liquid capsule stretch di tengah perjalanan transisi
            float stretch = 1f + 0.24f * (float) Math.sin(pos * Math.PI);
            float thumbR = r - dp(getContext(), 3);
            float cx = r + (w - 2 * r) * pos;
            float halfW = thumbR * stretch;
            paint.setColor(pos > 0.5f ? ON_YELLOW : Color.WHITE);
            canvas.drawRoundRect(new RectF(cx - halfW, r - thumbR, cx + halfW, r + thumbR),
                    thumbR, thumbR, paint);
            canvas.restore();
        }
    }

    /**
     * Latar atmosferik 3-orb bercahaya + scroll-linked parallax agar efek
     * refraksi Liquid Glass terlihat dalam & hidup sekelas iPhone.
     */
    public static final class AmbientBgView extends View {
        private final Paint orbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public AmbientBgView(Context c) { super(c); }

        public void setScrollOffset(float scrollY) {
        }

        private void orb(Canvas canvas, float cx, float cy, float radius, int color) {
            orbPaint.setShader(new RadialGradient(cx, cy, Math.max(1f, radius),
                    color, withAlpha(color, 0), Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, radius, orbPaint);
        }

        @Override protected void onDraw(Canvas canvas) {
            canvas.drawColor(BG);
            if (!GLASS_STYLE) return;
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float base = Math.max(w, h);
            orb(canvas, w * 0.10f, h * 0.08f, base * 0.62f,
                    withAlpha(YELLOW, DARK ? 58 : 84));
            orb(canvas, w * 0.94f, h * 0.30f, base * 0.50f,
                    withAlpha(GREEN, DARK ? 42 : 56));
            orb(canvas, w * 0.52f, h * 0.92f, base * 0.58f,
                    withAlpha(CORAL, DARK ? 34 : 48));
        }
    }

    /** Garis gelombang halus dekoratif. */
    public static final class WaveView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        public WaveView(Context c) { super(c); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(dp(c, 2)); paint.setColor(withAlpha(SUB, 110)); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), mid = h / 2f, amp = h * 0.32f;
            Path path = new Path();
            path.moveTo(0, mid);
            for (float x = 0; x <= w; x += 8) {
                float y = mid + (float) Math.sin(x / w * Math.PI * 4) * amp;
                path.lineTo(x, y);
            }
            cv.drawPath(path, paint);
        }
    }

    public static final class LiquidNavBar extends FrameLayout {
        public interface OnTabSelect { void onSelect(int index); }

        private final View activePill;
        private final LinearLayout row;
        private final List<LinearLayout> tabViews = new ArrayList<>();
        private final List<IconView> icons = new ArrayList<>();
        private final List<TextView> labels = new ArrayList<>();
        private int activeIdx = 0;
        private float pillPos = 0f;
        private ValueAnimator pillAnim;
        private Runnable onCenterClick;
        private Runnable onCenterLongClick;
        private final boolean hasCenterSlot;

        public LiquidNavBar(Context c, String[][] items, int initialIdx, OnTabSelect listener) {
            this(c, items, initialIdx, listener, null, null);
        }

        public LiquidNavBar(Context c, String[][] items, int initialIdx,
                            OnTabSelect listener, Runnable onCenterClick, Runnable onCenterLongClick) {
            super(c);
            this.hasCenterSlot = (items.length == 4 && onCenterClick != null);
            this.onCenterClick = onCenterClick;
            this.onCenterLongClick = onCenterLongClick;
            this.activeIdx = Math.max(0, Math.min(items.length - 1, initialIdx));
            this.pillPos = this.activeIdx;

            setBackground(navGlass(c));
            int padH = dp(c, 8);
            int padV = dp(c, 6);
            setPadding(padH, padV, padH, padV);
            setElevation(dp(c, 8));
            setClipToPadding(false);

            activePill = new View(c);
            activePill.setBackground(rounded(YELLOW, 22, c));
            addView(activePill, new LayoutParams(0, dp(c, 56)));

            row = row(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            for (int i = 0; i < items.length; i++) {
                if (hasCenterSlot && i == 2) {
                    LinearLayout centerWrap = col(c);
                    centerWrap.setGravity(Gravity.CENTER);
                    centerWrap.setContentDescription("Boost RAM");
                    centerWrap.setClickable(true);
                    centerWrap.setFocusable(true);
                    touchScale(centerWrap);
                    centerWrap.setOnClickListener(v -> {
                        if (this.onCenterClick != null) this.onCenterClick.run();
                    });
                    centerWrap.setOnLongClickListener(v -> {
                        if (this.onCenterLongClick != null) {
                            this.onCenterLongClick.run();
                            return true;
                        }
                        return false;
                    });
                    LinearLayout circle = col(c);
                    circle.setGravity(Gravity.CENTER);
                    circle.setBackground(roundedStroke(YELLOW, Color.argb(40, 0, 0, 0), 1f, 999, c));
                    circle.setLayoutParams(lp(dp(c, 48), dp(c, 48)));
                    circle.addView(icon(c, I_BOLT, ON_YELLOW, 22));
                    centerWrap.addView(circle);
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(c, 60), dp(c, 56));
                    clp.setMargins(dp(c, 4), 0, dp(c, 4), 0);
                    row.addView(centerWrap, clp);
                }

                final int idx = i;
                boolean on = (i == this.activeIdx);
                LinearLayout item = col(c);
                item.setGravity(Gravity.CENTER);
                item.setPadding(dp(c, 2), dp(c, 6), dp(c, 2), dp(c, 6));
                item.setMinimumHeight(dp(c, 48));
                item.setContentDescription(items[i][0]);
                item.setClickable(true);
                item.setFocusable(true);
                touchScale(item);
                item.setOnClickListener(v -> {
                    if (activeIdx != idx) {
                        setActiveIndex(idx, true);
                        listener.onSelect(idx);
                    }
                });
                IconView ic = icon(c, items[i][1], on ? ON_YELLOW : NAV_IDLE, 19);
                icons.add(ic);
                item.addView(ic);
                TextView lbl = textW(c, items[i][0], 10f, on ? ON_YELLOW : NAV_IDLE, on ? 700 : 600);
                lbl.setSingleLine(true);
                lbl.setEllipsize(TextUtils.TruncateAt.END);
                lbl.setGravity(Gravity.CENTER);
                lbl.setPadding(0, dp(c, 2), 0, 0);
                labels.add(lbl);
                item.addView(lbl);
                tabViews.add(item);
                row.addView(item, new LinearLayout.LayoutParams(0, dp(c, 56), 1f));
            }
            addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }

        public void setActiveIndex(int newIdx, boolean animate) {
            if (newIdx < 0 || newIdx >= icons.size()) return;
            activeIdx = newIdx;
            if (!animate || isReducedMotion(getContext())) {
                pillPos = newIdx;
                updateVisuals();
                return;
            }
            if (pillAnim != null) pillAnim.cancel();
            final float startPos = pillPos;
            pillAnim = ValueAnimator.ofFloat(0f, 1f);
            pillAnim.setDuration(220);
            pillAnim.setInterpolator(easeOut());
            pillAnim.addUpdateListener(a -> {
                float f = (float) a.getAnimatedValue();
                pillPos = startPos + (newIdx - startPos) * f;
                updateVisuals();
            });
            pillAnim.start();
        }

        private float xForTab(float idx) {
            int count = tabViews.size();
            if (count == 0) return 0f;
            int low = Math.max(0, Math.min(count - 1, (int) Math.floor(idx)));
            int high = Math.max(0, Math.min(count - 1, (int) Math.ceil(idx)));
            float frac = idx - low;
            float xLow = tabViews.get(low).getLeft();
            float xHigh = tabViews.get(high).getLeft();
            return xLow + (xHigh - xLow) * frac;
        }

        private void updateVisuals() {
            int count = tabViews.size();
            if (count == 0) return;
            View sample = tabViews.get(0);
            int w = sample.getWidth();
            int h = sample.getHeight();
            if (w > 0 && h > 0) {
                LayoutParams lp = (LayoutParams) activePill.getLayoutParams();
                if (lp.width != w || lp.height != h) {
                    lp.width = w;
                    lp.height = h;
                    activePill.setLayoutParams(lp);
                }
                activePill.setTranslationX(xForTab(pillPos));
                activePill.setTranslationY(sample.getTop());
            }
            for (int i = 0; i < count; i++) {
                float dist = Math.max(0f, 1f - Math.abs(pillPos - i));
                int col = blendColors(NAV_IDLE, ON_YELLOW, dist);
                icons.get(i).setTint(col);
                labels.get(i).setTextColor(col);
                labels.get(i).setTypeface(font(getContext(), dist > 0.5f ? 700 : 600));
            }
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            updateVisuals();
        }
    }

    /** Bar progres horizontal ringkas. */
    /** Cincin progres RAM animasi (sweep halus). */
    public static final class RingView extends View {
        private float frac = 0f, shown = 0f;
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        public RingView(Context c) {
            super(c);
            track.setStyle(Paint.Style.STROKE); track.setStrokeCap(Paint.Cap.ROUND);
            track.setColor(0x33FFFFFF);
            arc.setStyle(Paint.Style.STROKE); arc.setStrokeCap(Paint.Cap.ROUND);
            arc.setColor(YELLOW);
        }
        public void setFrac(float f) {
            frac = Math.max(0f, Math.min(1f, f));
            android.animation.ValueAnimator va =
                    android.animation.ValueAnimator.ofFloat(shown, frac);
            va.setDuration(650);
            va.setInterpolator(new android.view.animation.DecelerateInterpolator());
            va.addUpdateListener(a -> { shown = (float) a.getAnimatedValue(); invalidate(); });
            va.start();
        }
        @Override protected void onDraw(Canvas cv) {
            float sw = dp(getContext(), 7);
            track.setStrokeWidth(sw); arc.setStrokeWidth(sw);
            arc.setColor(shown > 0.85f ? RED : shown > 0.7f ? ORANGE : YELLOW);
            float pad = sw / 2 + 2;
            android.graphics.RectF r = new android.graphics.RectF(
                    pad, pad, getWidth() - pad, getHeight() - pad);
            cv.drawArc(r, -90, 360, false, track);
            cv.drawArc(r, -90, 360 * shown, false, arc);
        }
    }

    /** Ledakan confetti pisang saat Boost berhasil. */
    public static final class ConfettiView extends View {
        private final float[] x = new float[70], y = new float[70],
                vx = new float[70], vy = new float[70], rot = new float[70];
        private final int[] col = new int[70];
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private long start = 0;
        public ConfettiView(Context c) {
            super(c);
            int[] palette = {YELLOW, ORANGE, GREEN, CORAL, 0xFFFFFFFF};
            java.util.Random rnd = new java.util.Random();
            for (int i = 0; i < 70; i++) {
                x[i] = 0.5f; y[i] = 0.35f;
                vx[i] = (rnd.nextFloat() - 0.5f) * 0.9f;
                vy[i] = -(0.35f + rnd.nextFloat() * 0.55f);
                rot[i] = rnd.nextFloat() * 360;
                col[i] = palette[i % palette.length];
            }
        }
        @Override protected void onDraw(Canvas cv) {
            if (start == 0) start = System.currentTimeMillis();
            float t = (System.currentTimeMillis() - start) / 1000f;
            if (t > 1.4f) { setVisibility(GONE); return; }
            float w = getWidth(), h = getHeight();
            for (int i = 0; i < 70; i++) {
                float px = (x[i] + vx[i] * t) * w;
                float py = (y[i] + vy[i] * t + 0.55f * t * t) * h;
                paint.setColor(col[i]);
                paint.setAlpha((int) (255 * Math.max(0, 1 - t / 1.4f)));
                cv.save(); cv.translate(px, py); cv.rotate(rot[i] + t * 240);
                cv.drawRoundRect(-dp(getContext(), 4), -dp(getContext(), 2),
                        dp(getContext(), 4), dp(getContext(), 2), 3, 3, paint);
                cv.restore();
            }
            postInvalidateOnAnimation();
        }
    }

    /** Pastikan maskot tetap tenang & presisi tanpa animasi loop yang berisiko glitch. */
    public static void floatAnim(View v) {
        if (v == null) return;
        v.animate().cancel();
        v.setTranslationY(0f);
    }

    public static final class MiniBar extends View {
        private final float frac;
        private final int fillColor;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public MiniBar(Context c, float frac, int fillColor) {
            super(c);
            this.frac = Math.max(0.05f, Math.min(1f, frac));
            this.fillColor = fillColor;
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight(), r = h / 2f;
            paint.setColor(TINT_GREY);
            canvas.drawRoundRect(new RectF(0, 0, w, h), r, r, paint);
            paint.setColor(fillColor);
            canvas.drawRoundRect(new RectF(0, 0, Math.max(h, w * frac), h), r, r, paint);
        }
    }
}
