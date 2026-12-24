package id.vyrja.fokusi;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/**
 * Satu sistem popup custom Ramzy (v4.18.1) — pengganti SEMUA AlertDialog
 * bawaan yang putih kaku dan tidak terbaca di mode gelap.
 *
 * Aturan desain (skill Liquid Glass):
 * - Dialog = lapisan fungsional melayang, jadi boleh kaca (Regular, lebih
 *   opak dari kartu biasa: lapisan solid CARD di bawah LiquidGlassDrawable
 *   agar teks tetap kontras >= 4.5:1 di latar terburuk). Glass mati =
 *   permukaan solid token tema. Tidak ada glass-di-atas-glass: isi dialog
 *   memakai fill solid, bukan material kaca kedua.
 * - Semua warna dibaca dari token Ui SAAT dialog dibuka (INK/SUB/CARD/
 *   YELLOW=aksen tema/ON_YELLOW/RED), jadi ganti palet, terang/gelap, atau
 *   toggle glass langsung mengubah popup berikutnya. Nol warna hardcoded.
 * - Tombol primer = aksen tema saat ini + teks ON_YELLOW; sekunder ghost
 *   outline; destruktif merah tema (Ui.RED). Target sentuh >= 48dp.
 * - Animasi masuk fade + scale halus, hormati Reduce Motion.
 */
public final class Dialogs {

    private Dialogs() {}

    public static final int PRIMARY = 0;
    public static final int SECONDARY = 1;
    public static final int DESTRUCTIVE = 2;
    public static final int NEUTRAL = 3;

    public static final class Btn {
        final String label;
        final int style;
        final Runnable action;

        public Btn(String label, int style, Runnable action) {
            this.label = label;
            this.style = style;
            this.action = action;
        }
    }

    public interface OnPick { void pick(int which); }

    /** Callback dialog hanya jalan bila activity masih hidup (v4.19.4):
     *  ketukan sesudah finishing/destroyed tidak menjalankan aksi basi. */
    static boolean alive(Activity a) {
        return a != null && !a.isFinishing() && !a.isDestroyed();
    }

    // ---------- Fondasi ----------

    /** Permukaan dialog: kaca Regular lebih opak bila glass aktif, solid bila mati. */
    static Drawable sheetBg(Context c) {
        if (!Ui.GLASS_STYLE) {
            GradientDrawable face = Ui.rounded(Ui.CARD, 28, c);
            face.setStroke(Math.max(1, Ui.dp(c, 1f)), Ui.HAIRLINE);
            return face;
        }
        // Lapisan solid di bawah kaca: sheet di atas konten = Regular lebih
        // opak, teks terbaca di latar terang/ramai sekalipun.
        Drawable solid = Ui.rounded(Ui.CARD, 28, c);
        Drawable glass = Ui.card(c, 28);
        return new LayerDrawable(new Drawable[]{solid, glass});
    }

    /** Kolom isi dialog standar (judul/isi/tombol ditambah pemanggil). */
    public static LinearLayout sheet(Activity a) {
        LinearLayout box = Ui.col(a);
        box.setBackground(sheetBg(a));
        box.setPadding(Ui.dp(a, 24), Ui.dp(a, 24), Ui.dp(a, 24), Ui.dp(a, 16));
        Ui.applyGlassShadow(box, 8f, Ui.YELLOW);
        return box;
    }

    /**
     * Tampilkan konten apa pun sebagai dialog custom: jendela transparan,
     * scrim redup, lebar maks 420dp dengan margin layar 20dp, animasi masuk.
     * Konten yang sudah punya kartu sendiri (whats-new, update) tetap utuh.
     */
    public static Dialog showCustom(Activity a, View content, boolean cancelable) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return null;
        Dialog dlg = new Dialog(a);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setContentView(content);
        dlg.setCancelable(cancelable);
        dlg.setCanceledOnTouchOutside(cancelable);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(Ui.GLASS_STYLE ? 0.45f : 0.55f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            int screenW = a.getResources().getDisplayMetrics().widthPixels;
            int width = Math.min(screenW - Ui.dp(a, 40), Ui.dp(a, 420));
            w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        animateEnter(a, content);
        if (a.isFinishing() || a.isDestroyed()) return null;
        try {
            dlg.show();
        } catch (Throwable ignored) {
            return null;
        }
        return dlg;
    }

    static void animateEnter(Activity a, View v) {
        if (Ui.isReducedMotion(a)) {
            v.setAlpha(0f);
            v.animate().alpha(1f).setDuration(140).start();
            return;
        }
        v.setAlpha(0f);
        v.setScaleX(0.94f);
        v.setScaleY(0.94f);
        v.setTranslationY(Ui.dp(a, 12));
        v.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                .setDuration(260).setInterpolator(Ui.springRelease()).start();
    }

    // ---------- Potongan UI ----------

    static TextView title(Activity a, String s) {
        TextView t = Ui.textW(a, s, 17.5f, Ui.INK, 800);
        t.setPadding(0, 0, 0, Ui.dp(a, 8));
        return t;
    }

    static TextView body(Activity a, String s) {
        TextView t = Ui.text(a, s, 13.5f, Ui.SUB, false);
        t.setLineSpacing(Ui.dp(a, 3f), 1.15f);
        return t;
    }

    /** Tombol dialog 52dp: primer aksen tema, sekunder ghost, destruktif merah. */
    static TextView button(Activity a, Btn b, Dialog[] holder) {
        int bg;
        int fg;
        int stroke = 0;
        switch (b.style) {
            case PRIMARY:
                bg = Ui.YELLOW;
                fg = Ui.ON_YELLOW;
                break;
            case DESTRUCTIVE:
                bg = Ui.RED;
                fg = Color.WHITE;
                break;
            case NEUTRAL:
                bg = Ui.TINT_GREY;
                fg = Ui.INK;
                break;
            default: // SECONDARY ghost outline
                bg = Color.TRANSPARENT;
                fg = Ui.INK;
                stroke = Ui.HAIRLINE;
                break;
        }
        TextView t = Ui.textW(a, b.label, 14, fg, 800);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setMinHeight(Ui.dp(a, 52));
        t.setPadding(Ui.dp(a, 16), Ui.dp(a, 12), Ui.dp(a, 16), Ui.dp(a, 12));
        GradientDrawable d = Ui.rounded(bg, 999, a);
        if (stroke != 0) d.setStroke(Math.max(1, Ui.dp(a, 1.2f)), stroke);
        t.setBackground(d);
        t.setClickable(true);
        t.setContentDescription(b.label);
        Ui.touchScale(t);
        t.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
            if (b.action != null && alive(a)) b.action.run();
        });
        return t;
    }

    /** Baris tombol: 1-2 sejajar, 3+ bertumpuk (primer paling atas). */
    static void addButtons(Activity a, LinearLayout box, Dialog[] holder, Btn... btns) {
        if (btns.length == 0) return;
        if (btns.length <= 2) {
            LinearLayout row = Ui.row(a);
            Ui.margins(row, a, 0, 18, 0, 0);
            for (int i = 0; i < btns.length; i++) {
                if (i > 0) {
                    View gap = new View(a);
                    gap.setLayoutParams(Ui.lp(Ui.dp(a, 10), 1));
                    row.addView(gap);
                }
                // Tombol terakhir (aksi utama) sedikit lebih lebar.
                float weight = btns.length == 2 && i == 1 ? 1.25f : 1f;
                row.addView(button(a, btns[i], holder), Ui.lpWeight(weight));
            }
            box.addView(row);
        } else {
            for (int i = 0; i < btns.length; i++) {
                TextView t = button(a, btns[i], holder);
                Ui.margins(t, a, 0, i == 0 ? 18 : 10, 0, 0);
                box.addView(t, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        }
    }

    /** Gaya input bertema: fill TINT_GREY, stroke aksen saat fokus, kursor aksen. */
    public static void styleInput(Activity a, EditText et) {
        et.setTextColor(Ui.INK);
        et.setHintTextColor(Ui.FAINT);
        et.setHighlightColor(Ui.withAlpha(Ui.YELLOW, 90));
        et.setMinHeight(Ui.dp(a, 52));
        et.setPadding(Ui.dp(a, 16), Ui.dp(a, 12), Ui.dp(a, 16), Ui.dp(a, 12));
        Runnable paint = () -> {
            boolean focused = et.isFocused();
            GradientDrawable d = Ui.rounded(Ui.TINT_GREY, 16, a);
            d.setStroke(Math.max(1, Ui.dp(a, focused ? 1.6f : 1f)),
                    focused ? Ui.YELLOW : Ui.HAIRLINE);
            et.setBackground(d);
        };
        paint.run();
        et.setOnFocusChangeListener((v, has) -> paint.run());
        if (Build.VERSION.SDK_INT >= 29) {
            GradientDrawable cursor = new GradientDrawable();
            cursor.setColor(Ui.YELLOW);
            cursor.setSize(Math.max(2, Ui.dp(a, 2f)), Ui.dp(a, 20));
            et.setTextCursorDrawable(cursor);
        }
    }

    // ---------- Dialog siap pakai ----------

    /** Judul + pesan + tombol-tombol (pengganti AlertDialog title/message/buttons). */
    public static Dialog message(Activity a, String title, String msg, Btn... btns) {
        LinearLayout box = sheet(a);
        if (title != null && !title.isEmpty()) box.addView(title(a, title));
        if (msg != null && !msg.isEmpty()) {
            ScrollView scroll = new ScrollView(a);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.addView(body(a, msg));
            int maxH = a.getResources().getDisplayMetrics().heightPixels / 2;
            scroll.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            scroll.post(() -> {
                if (scroll.getHeight() > maxH) {
                    ViewGroup.LayoutParams lp = scroll.getLayoutParams();
                    lp.height = maxH;
                    scroll.setLayoutParams(lp);
                }
            });
            box.addView(scroll);
        }
        Dialog[] holder = new Dialog[1];
        addButtons(a, box, holder, btns);
        holder[0] = showCustom(a, box, true);
        return holder[0];
    }

    /**
     * Konten custom (sudah berpermukaan sheetBg/card) + baris tombol standar.
     * Dipakai dialog About, anggota grup, bucket/appops.
     */
    public static Dialog customButtons(Activity a, LinearLayout box, Btn... btns) {
        Dialog[] holder = new Dialog[1];
        addButtons(a, box, holder, btns);
        holder[0] = showCustom(a, box, true);
        return holder[0];
    }

    /** Konfirmasi dua tombol: Batal (ghost) + aksi utama (aksen tema). */
    public static Dialog confirm(Activity a, String title, String msg,
                                 String positiveLabel, Runnable onYes,
                                 String negativeLabel) {
        return message(a, title, msg,
                new Btn(negativeLabel, SECONDARY, null),
                new Btn(positiveLabel, PRIMARY, onYes));
    }

    /** Dialog input teks: fokus + keyboard otomatis, Enter = tombol utama. */
    public static Dialog input(Activity a, String title, EditText input,
                               String positiveLabel, Runnable onPositive,
                               String negativeLabel) {
        LinearLayout box = sheet(a);
        if (title != null && !title.isEmpty()) box.addView(title(a, title));
        styleInput(a, input);
        Ui.margins(input, a, 0, 4, 0, 0);
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        Dialog[] holder = new Dialog[1];
        Btn positive = new Btn(positiveLabel, PRIMARY, onPositive);
        addButtons(a, box, holder, new Btn(negativeLabel, SECONDARY, null), positive);
        Dialog dlg = showCustom(a, box, true);
        holder[0] = dlg;
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                if (dlg != null) dlg.dismiss();
                if (onPositive != null && alive(a)) onPositive.run();
                return true;
            }
            return false;
        });
        input.postDelayed(() -> {
            if (!alive(a)) return;
            input.requestFocus();
            if (input.getText() != null && input.getText().length() > 0) {
                input.setSelection(input.getText().length());
            }
            InputMethodManager imm = (InputMethodManager)
                    a.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
        }, 180);
        return dlg;
    }

    /** Dialog daftar pilihan (pengganti setItems), baris 52dp bertema. */
    public static Dialog items(Activity a, String title, String msg,
                               String[] options, OnPick onPick) {
        LinearLayout box = sheet(a);
        if (title != null && !title.isEmpty()) box.addView(title(a, title));
        if (msg != null && !msg.isEmpty()) {
            TextView m = body(a, msg);
            Ui.margins(m, a, 0, 0, 0, 10);
            box.addView(m);
        }
        Dialog[] holder = new Dialog[1];
        for (int i = 0; i < options.length; i++) {
            final int which = i;
            LinearLayout row = Ui.row(a);
            row.setMinimumHeight(Ui.dp(a, 52));
            row.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
            row.setBackground(Ui.rounded(Ui.TINT_GREY, 16, a));
            row.setClickable(true);
            row.setContentDescription(options[i]);
            Ui.touchScale(row);
            TextView label = Ui.textW(a, options[i], 13.5f, Ui.INK, 700);
            row.addView(label, Ui.lpWeight(1));
            row.addView(Ui.icon(a, Ui.I_CHEV_R, Ui.FAINT, 18));
            Ui.margins(row, a, 0, i == 0 ? 4 : 8, 0, 0);
            row.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                if (onPick != null && alive(a)) onPick.pick(which);
            });
            box.addView(row);
        }
        holder[0] = showCustom(a, box, true);
        return holder[0];
    }

    /** Pegangan dialog progres yang pesannya bisa diperbarui. */
    public static final class Progress {
        private final Dialog dlg;
        private final TextView msgView;

        Progress(Dialog dlg, TextView msgView) {
            this.dlg = dlg;
            this.msgView = msgView;
        }

        public void setMessage(String s) { msgView.setText(s); }
        public void dismiss() { if (dlg != null) dlg.dismiss(); }
    }

    /** Dialog progres tak bisa dibatalkan: spinner aksen tema + judul + pesan. */
    public static Progress progress(Activity a, String title, String msg) {
        LinearLayout box = sheet(a);
        LinearLayout row = Ui.row(a);
        ProgressBar spin = new ProgressBar(a);
        spin.setIndeterminate(true);
        spin.setIndeterminateTintList(ColorStateList.valueOf(Ui.YELLOW));
        row.addView(spin, Ui.lp(Ui.dp(a, 28), Ui.dp(a, 28)));
        LinearLayout col = Ui.col(a);
        col.setPadding(Ui.dp(a, 12), 0, 0, 0);
        col.addView(Ui.textW(a, title, 15.5f, Ui.INK, 800));
        TextView msgView = Ui.text(a, msg, 13, Ui.SUB, false);
        msgView.setPadding(0, Ui.dp(a, 4), 0, 0);
        col.addView(msgView);
        row.addView(col, Ui.lpWeight(1));
        box.addView(row);
        Dialog dlg = showCustom(a, box, false);
        return new Progress(dlg, msgView);
    }

    // ---------- Pemilih jam custom (pengganti TimePickerDialog bawaan) ----------

    private static final String CHEV_UP = "M6 14.5l6-6 6 6";
    private static final String CHEV_DOWN = "M6 9.5l6 6 6-6";

    /**
     * Pemilih jam 24 jam bertema penuh: stepper jam/menit besar warna aksen,
     * tombol chevron 48dp. Perilaku sama dengan TimePickerDialog lama
     * (pilih jam+menit, Simpan/Batal), tampilan mengikuti tema/glass.
     */
    public static Dialog time(Activity a, String title, int initialMin,
                              String positiveLabel, String negativeLabel,
                              java.util.function.Consumer<Integer> onPick) {
        final int[] hour = {(initialMin / 60) % 24};
        final int[] minute = {initialMin % 60};

        LinearLayout box = sheet(a);
        if (title != null && !title.isEmpty()) {
            TextView t = title(a, title);
            t.setGravity(Gravity.CENTER);
            box.addView(t);
        }

        LinearLayout cols = Ui.row(a);
        cols.setGravity(Gravity.CENTER);
        Ui.margins(cols, a, 0, 6, 0, 2);

        TextView hourView = Ui.textW(a, "", 44, Ui.INK, 800);
        hourView.setGravity(Gravity.CENTER);
        TextView minView = Ui.textW(a, "", 44, Ui.INK, 800);
        minView.setGravity(Gravity.CENTER);
        Runnable render = () -> {
            hourView.setText(String.format(Locale.ROOT, "%02d", hour[0]));
            minView.setText(String.format(Locale.ROOT, "%02d", minute[0]));
        };

        cols.addView(stepperCol(a, hourView, () -> {
            hour[0] = (hour[0] + 1) % 24;
            render.run();
        }, () -> {
            hour[0] = (hour[0] + 23) % 24;
            render.run();
        }));
        TextView colon = Ui.textW(a, ":", 40, Ui.YELLOW, 800);
        colon.setPadding(Ui.dp(a, 8), 0, Ui.dp(a, 8), 0);
        cols.addView(colon);
        cols.addView(stepperCol(a, minView, () -> {
            minute[0] = (minute[0] + 5) % 60;
            render.run();
        }, () -> {
            minute[0] = (minute[0] + 55) % 60;
            render.run();
        }));
        render.run();
        box.addView(cols);

        Dialog[] holder = new Dialog[1];
        addButtons(a, box, holder,
                new Btn(negativeLabel, SECONDARY, null),
                new Btn(positiveLabel, PRIMARY,
                        () -> onPick.accept(hour[0] * 60 + minute[0])));
        holder[0] = showCustom(a, box, true);
        return holder[0];
    }

    private static LinearLayout stepperCol(Activity a, TextView value,
                                           Runnable onUp, Runnable onDown) {
        LinearLayout col = Ui.col(a);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setBackground(Ui.rounded(Ui.TINT_GREY, 20, a));
        col.setPadding(Ui.dp(a, 12), Ui.dp(a, 8), Ui.dp(a, 12), Ui.dp(a, 8));
        col.addView(chevButton(a, CHEV_UP, onUp));
        value.setMinWidth(Ui.dp(a, 76));
        col.addView(value);
        col.addView(chevButton(a, CHEV_DOWN, onDown));
        return col;
    }

    private static LinearLayout chevButton(Activity a, String path, Runnable onTap) {
        LinearLayout b = Ui.row(a);
        b.setGravity(Gravity.CENTER);
        b.setMinimumWidth(Ui.dp(a, 64));
        b.setMinimumHeight(Ui.dp(a, 48));
        b.setClickable(true);
        Ui.touchScale(b);
        b.addView(Ui.icon(a, path, Ui.YELLOW, 26));
        b.setOnClickListener(v -> onTap.run());
        return b;
    }
}
