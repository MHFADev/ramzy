package id.vyrja.fokusi;

import android.animation.ValueAnimator;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Halaman & container fitur v4.18.0. Semua teks baru tr3 ID/EN/ES, target
 * sentuh kontrol baru >=48dp, teks responsif (wrap/ellipsize, tanpa tumpuk),
 * warna dari token Ui agar terang/gelap/glass konsisten.
 */
public final class FeaturePages {
    private FeaturePages() {}

    // ================= Helper umum =================

    static TextView bigButton(MainActivity a, String label, int bg, int fg) {
        TextView b = Ui.pillButton(a, label, bg, fg, 13.5f);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(Ui.dp(a, 48));
        b.setPadding(Ui.dp(a, 16), Ui.dp(a, 12), Ui.dp(a, 16), Ui.dp(a, 12));
        return b;
    }

    static LinearLayout.LayoutParams fullWidth(MainActivity a, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(a, topDp), 0, 0);
        return lp;
    }

    static TextView note(MainActivity a, String s) {
        TextView t = Ui.text(a, s, 12, Ui.SUB, false);
        t.setPadding(0, Ui.dp(a, 8), 0, 0);
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    /**
     * Container grup yang bisa dibuka-tutup (permintaan Hilmi): ketuk header,
     * isi turun dengan animasi halus, chevron berputar, ikon besar di tengah
     * atas area terbuka, fitur mengalir di bawahnya.
     * @return layout isi untuk diisi pemanggil
     */
    static LinearLayout expandable(MainActivity a, LinearLayout page, String icon,
                                   int tint, int fg, String title, String subtitle,
                                   boolean initiallyOpen, boolean dark,
                                   java.util.function.Consumer<Boolean> onToggle) {
        LinearLayout wrap = Ui.col(a);
        wrap.setBackground(dark ? Ui.darkCard(a, 22) : Ui.card(a, 22));
        Ui.applyGlassShadow(wrap, 4f, Ui.INK);
        wrap.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Ui.margins(wrap, a, 0, 0, 0, 14);
        wrap.setClipToOutline(true);

        LinearLayout header = Ui.row(a);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(Ui.dp(a, 64));
        header.setPadding(Ui.dp(a, 16), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
        header.setClickable(true);
        header.setFocusable(true);
        header.setContentDescription(title);
        Ui.touchScale(header);
        header.addView(a.iconTile(icon, tint, fg, 46));
        LinearLayout col = Ui.col(a);
        col.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 8), 0);
        TextView t = Ui.textW(a, title, 15.5f, dark ? Color.WHITE : Ui.INK, 800);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(t);
        TextView sub = Ui.text(a, subtitle, 12, dark ? Ui.DARK_SUB : Ui.SUB, false);
        sub.setMaxLines(2);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(sub);
        header.addView(col, Ui.lpWeight(1));
        final Ui.IconView chev = Ui.icon(a, Ui.I_CHEV_R, dark ? Ui.DARK_SUB : Ui.FAINT, 22);
        chev.setRotation(initiallyOpen ? 90f : 0f);
        header.addView(chev);
        wrap.addView(header);

        final LinearLayout body = Ui.col(a);
        body.setPadding(Ui.dp(a, 16), Ui.dp(a, 4), Ui.dp(a, 16), Ui.dp(a, 16));
        // Ikon besar di tengah atas area terbuka.
        LinearLayout heroIcon = Ui.col(a);
        heroIcon.setGravity(Gravity.CENTER);
        heroIcon.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 12));
        LinearLayout circle = Ui.col(a);
        circle.setGravity(Gravity.CENTER);
        circle.setBackground(Ui.rounded(tint, 999, a));
        circle.setLayoutParams(Ui.lp(Ui.dp(a, 72), Ui.dp(a, 72)));
        circle.addView(Ui.icon(a, icon, fg, 36));
        heroIcon.addView(circle);
        body.addView(heroIcon);
        wrap.addView(body);
        body.setVisibility(initiallyOpen ? View.VISIBLE : View.GONE);

        final boolean[] open = {initiallyOpen};
        header.setOnClickListener(v -> {
            open[0] = !open[0];
            if (onToggle != null) onToggle.accept(open[0]);
            chev.animate().rotation(open[0] ? 90f : 0f).setDuration(220)
                    .setInterpolator(Ui.easeOut()).start();
            animateExpand(a, body, open[0]);
        });
        page.addView(wrap);
        return body;
    }

    private static void animateExpand(MainActivity a, final View body, boolean open) {
        if (Ui.isReducedMotion(a)) {
            body.setVisibility(open ? View.VISIBLE : View.GONE);
            body.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
            body.requestLayout();
            return;
        }
        if (open) {
            body.setVisibility(View.VISIBLE);
            body.measure(
                    View.MeasureSpec.makeMeasureSpec(
                            ((View) body.getParent()).getWidth(), View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            final int target = body.getMeasuredHeight();
            body.getLayoutParams().height = 0;
            body.requestLayout();
            ValueAnimator anim = ValueAnimator.ofInt(0, target);
            anim.setDuration(280);
            anim.setInterpolator(Ui.easeOut());
            anim.addUpdateListener(an -> {
                body.getLayoutParams().height = (int) an.getAnimatedValue();
                body.requestLayout();
            });
            anim.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator animation) {
                    body.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
                    body.requestLayout();
                }
            });
            anim.start();
        } else {
            final int start = body.getHeight();
            ValueAnimator anim = ValueAnimator.ofInt(start, 0);
            anim.setDuration(240);
            anim.setInterpolator(Ui.easeOut());
            anim.addUpdateListener(an -> {
                body.getLayoutParams().height = (int) an.getAnimatedValue();
                body.requestLayout();
            });
            anim.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator animation) {
                    body.setVisibility(View.GONE);
                    body.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
                    body.requestLayout();
                }
            });
            anim.start();
        }
    }

    static void pickTime(MainActivity a, int initialMin,
                         java.util.function.Consumer<Integer> onPick) {
        Dialogs.time(a, a.tr3("Pilih jam", "Pick a time", "Elige la hora"), initialMin,
                a.tr3("Simpan", "Save", "Guardar"),
                a.tr3("Batal", "Cancel", "Cancelar"), onPick);
    }

    static TextView timeChip(MainActivity a, String label, int min, Runnable onTap) {
        TextView chip = Ui.pillButton(a, label + "  " + Sched.fmtMin(min),
                Ui.TINT_GREY, Ui.INK, 13f);
        chip.setMinHeight(Ui.dp(a, 48));
        chip.setPadding(Ui.dp(a, 16), Ui.dp(a, 12), Ui.dp(a, 16), Ui.dp(a, 12));
        chip.setContentDescription(label + " " + Sched.fmtMin(min));
        chip.setOnClickListener(v -> onTap.run());
        return chip;
    }

    // ================= Sesi Fokus Terjadwal + Jadwal Boost =================

    static void buildSessionBody(final MainActivity a, LinearLayout body) {
        final Prefs p = a.prefs;
        boolean active = Sched.sessionActive(p);
        if (active) {
            long remainMs = Sched.sessionUntil(p) - System.currentTimeMillis();
            int remainMin = (int) Math.max(1, remainMs / 60_000L);
            LinearLayout status = Ui.col(a);
            status.setBackground(Ui.rounded(Ui.TINT_MINT, 16, a));
            status.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
            status.addView(Ui.textW(a, a.tr3(
                    "Sesi berjalan — sisa " + remainMin + " menit (berakhir "
                            + Sched.fmtClock(Sched.sessionUntil(p)) + ")",
                    "Session running — " + remainMin + " min left (ends "
                            + Sched.fmtClock(Sched.sessionUntil(p)) + ")",
                    "Sesion en curso — quedan " + remainMin + " min (termina "
                            + Sched.fmtClock(Sched.sessionUntil(p)) + ")"),
                    14, Ui.INK, 800));
            status.addView(note(a, a.tr3(
                    "Aplikasi fokus dan whitelist tetap aman. Boost ringan berkala: maks 8 app latar ≥140MB.",
                    "Focus and whitelist apps stay safe. Periodic light boost: up to 8 background apps ≥140MB.",
                    "Apps de enfoque y lista blanca seguras. Boost ligero periodico: hasta 8 apps de fondo ≥140MB.")));
            body.addView(status);
            TextView stop = bigButton(a, a.tr3("Akhiri Sesi Sekarang",
                    "End Session Now", "Terminar sesion ahora"), Ui.RED, Color.WHITE);
            stop.setOnClickListener(v -> {
                Sched.endSession(a, false);
                a.toast(a.tr3("Sesi Fokus diakhiri.", "Focus Session ended.",
                        "Sesion de enfoque terminada."));
                a.showTab(MainActivity.TAB_FOCUS);
            });
            body.addView(stop, fullWidth(a, 12));
        } else {
            body.addView(Ui.textW(a, a.tr3("Durasi sesi", "Session duration",
                    "Duracion de la sesion"), 13.5f, Ui.INK, 700));
            final int[] dur = {Sched.durMin(p)};
            String unit = a.tr3(" mnt", " min", " min");
            String[] labels = {"30" + unit, "60" + unit, "90" + unit, "120" + unit,
                    a.tr3("Lainnya", "Custom", "Otra")};
            final LinearLayout durHolder = Ui.col(a);
            body.addView(durHolder);
            Runnable[] renderDur = new Runnable[1];
            renderDur[0] = () -> {
                durHolder.removeAllViews();
                String now = dur[0] == 30 || dur[0] == 60 || dur[0] == 90
                        || dur[0] == 120 ? dur[0] + unit : labels[4];
                durHolder.addView(a.chipRow(labels, now, name -> {
                    if (name.equals(labels[4])) {
                        EditText input = Ui.input(a, a.tr3("Menit (5-720)",
                                "Minutes (5-720)", "Minutos (5-720)"));
                        input.setInputType(InputType.TYPE_CLASS_NUMBER);
                        input.setText(String.valueOf(dur[0]));
                        Dialogs.input(a, a.tr3("Durasi sesi (menit)",
                                        "Session duration (minutes)",
                                        "Duracion de la sesion (minutos)"), input,
                                a.tr3("Simpan", "Save", "Guardar"), () -> {
                                    try {
                                        int v = Integer.parseInt(input.getText().toString().trim());
                                        dur[0] = Math.max(5, Math.min(720, v));
                                        p.setInt("session_dur_min", dur[0]);
                                    } catch (Throwable ignored) { }
                                    renderDur[0].run();
                                },
                                a.tr3("Batal", "Cancel", "Cancelar"));
                    } else {
                        dur[0] = Integer.parseInt(name.replaceAll("[^0-9]", ""));
                        p.setInt("session_dur_min", dur[0]);
                        renderDur[0].run();
                    }
                }));
                TextView durNote = note(a, a.tr3(
                        "Sesi " + dur[0] + " menit. Fokus + whitelist aman; ringan maks 8 app latar ≥140MB.",
                        dur[0] + "-minute session. Focus + whitelist safe; light, up to 8 background apps ≥140MB.",
                        "Sesion de " + dur[0] + " minutos. Enfoque + lista blanca seguras; ligero, hasta 8 apps ≥140MB."));
                durNote.setPadding(0, 0, 0, Ui.dp(a, 4));
                durHolder.addView(durNote);
            };
            renderDur[0].run();

            TextView start = bigButton(a, a.tr3("Mulai Sesi Fokus",
                    "Start Focus Session", "Iniciar sesion de enfoque"),
                    Ui.YELLOW, Ui.ON_YELLOW);
            start.setOnClickListener(v -> confirmSessionStart(a, () -> {
                Sched.startSession(a, Sched.durMin(p), false);
                a.toast(a.tr3("Sesi Fokus dimulai.", "Focus Session started.",
                        "Sesion de enfoque iniciada."));
                a.showTab(MainActivity.TAB_FOCUS);
            }));
            body.addView(start, fullWidth(a, 8));
        }

        // Jendela jadwal harian: optimalkan dari jam X sampai jam Y.
        body.addView(a.toggleRow(
                a.tr3("Jadwal sesi harian", "Daily session schedule", "Horario diario de sesion"),
                a.tr3("Sesi mulai sendiri pada jam yang dipilih, mis. pagi hari.",
                        "Session starts by itself at your chosen time, e.g. mornings.",
                        "La sesion empieza sola a la hora elegida, ej. por la manana."),
                Sched.windowOn(p), v -> {
                    if (v && !p.get("session_warn_ack", false)) {
                        confirmSessionStart(a, () -> {
                            p.set("session_window_on", true);
                            Sched.scheduleAll(a);
                            a.showTab(MainActivity.TAB_FOCUS);
                        });
                        a.showTab(MainActivity.TAB_FOCUS);
                        return;
                    }
                    p.set("session_window_on", v);
                    Sched.scheduleAll(a);
                    a.toast(v ? a.tr3("Jadwal sesi aktif.", "Session schedule on.",
                                    "Horario de sesion activo.")
                            : a.tr3("Jadwal sesi mati.", "Session schedule off.",
                                    "Horario de sesion desactivado."));
                }));
        LinearLayout times = Ui.row(a);
        times.setPadding(0, Ui.dp(a, 4), 0, 0);
        TextView startChip = timeChip(a, a.tr3("Mulai", "Start", "Inicio"),
                Sched.winStartMin(p), () -> pickTime(a, Sched.winStartMin(p), min -> {
                    p.setInt("session_start_min", min);
                    Sched.scheduleAll(a);
                    a.showTab(MainActivity.TAB_FOCUS);
                }));
        times.addView(startChip, Ui.lpWeight(1));
        View gap = new View(a);
        gap.setLayoutParams(Ui.lp(Ui.dp(a, 10), 1));
        times.addView(gap);
        TextView endChip = timeChip(a, a.tr3("Selesai", "End", "Fin"),
                Sched.winEndMin(p), () -> pickTime(a, Sched.winEndMin(p), min -> {
                    p.setInt("session_end_min", min);
                    Sched.scheduleAll(a);
                    a.showTab(MainActivity.TAB_FOCUS);
                }));
        times.addView(endChip, Ui.lpWeight(1));
        body.addView(times);
        body.addView(note(a, a.tr3(
                "Sesi berhenti di jam selesai atau setelah durasi, mana yang lebih dulu.",
                "The session stops at the end time or after the duration, whichever comes first.",
                "La sesion se detiene a la hora final o tras la duracion, lo primero que ocurra.")));

        // Peringatan permanen singkat.
        LinearLayout warn = Ui.row(a);
        warn.setGravity(Gravity.CENTER_VERTICAL);
        warn.setBackground(Ui.rounded(Ui.TINT_PEACH, 14, a));
        warn.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
        Ui.margins(warn, a, 0, 12, 0, 0);
        warn.addView(Ui.icon(a, Ui.I_ALERT, Ui.AMBER, 20));
        TextView warnText = Ui.text(a, a.tr3(
                "Boost ringan sesi: maks 8 app latar ≥140MB bisa dihentikan. Simpan dulu pekerjaanmu di sana.",
                "Session light boost: up to 8 background apps ≥140MB may be stopped. Save your work there first.",
                "Boost ligero de sesion: hasta 8 apps de fondo ≥140MB pueden detenerse. Guarda tu trabajo antes."),
                12, Ui.INK, false);
        warnText.setPadding(Ui.dp(a, 12), 0, 0, 0);
        warn.addView(warnText, Ui.lpWeight(1));
        body.addView(warn);

        buildScheduleBoost(a, body);
    }

    /** Peringatan singkat sebelum pertama kali mengaktifkan Sesi Fokus. */
    static void confirmSessionStart(MainActivity a, Runnable onYes) {
        if (a.prefs.get("session_warn_ack", false)) {
            onYes.run();
            return;
        }
        Dialogs.confirm(a, a.tr3("Sebelum mulai", "Before you start", "Antes de empezar"),
                a.tr3(
                        "Boost ringan sesi: maks 8 app latar ≥140MB bisa dihentikan.\n"
                                + "Pekerjaan yang belum disimpan di sana bisa hilang.\n"
                                + "Aplikasi fokus + whitelist tetap aman.",
                        "Session light boost: up to 8 background apps ≥140MB may be stopped.\n"
                                + "Unsaved work there may be lost.\n"
                                + "Focus + whitelist apps stay safe.",
                        "Boost ligero de sesion: hasta 8 apps de fondo ≥140MB pueden detenerse.\n"
                                + "El trabajo sin guardar puede perderse.\n"
                                + "Enfoque + lista blanca estan seguras."),
                a.tr3("Aktifkan", "Enable", "Activar"), () -> {
                    a.prefs.set("session_warn_ack", true);
                    onYes.run();
                },
                a.tr3("Batal", "Cancel", "Cancelar"));
    }

    static void buildScheduleBoost(final MainActivity a, LinearLayout body) {
        final Prefs p = a.prefs;
        TextView title = Ui.textW(a, a.tr3("Jadwal Boost", "Scheduled Boost",
                "Boost programado"), 13.5f, Ui.INK, 700);
        title.setPadding(0, Ui.dp(a, 16), 0, 0);
        body.addView(title);
        body.addView(a.toggleRow(
                a.tr3("Boost terjadwal pagi & malam", "Morning & night scheduled Boost",
                        "Boost programado manana y noche"),
                a.tr3("Bersihkan RAM sendiri pada jam pilihan. Hasil terukur dikirim via notifikasi.",
                        "Clears RAM by itself at your times. Measured result arrives by notification.",
                        "Limpia la RAM solo a tus horas. El resultado medido llega por notificacion."),
                Sched.boostSchedOn(p), v -> {
                    p.set("sched_boost_on", v);
                    Sched.scheduleAll(a);
                    a.toast(v ? a.tr3("Jadwal Boost aktif.", "Scheduled Boost on.",
                                    "Boost programado activo.")
                            : a.tr3("Jadwal Boost mati.", "Scheduled Boost off.",
                                    "Boost programado desactivado."));
                }));
        LinearLayout times = Ui.row(a);
        times.setPadding(0, Ui.dp(a, 4), 0, 0);
        times.addView(timeChip(a, a.tr3("Pagi", "Morning", "Manana"), Sched.amMin(p),
                () -> pickTime(a, Sched.amMin(p), min -> {
                    p.setInt("sched_am_min", min);
                    Sched.scheduleAll(a);
                    a.showTab(MainActivity.TAB_FOCUS);
                })), Ui.lpWeight(1));
        View gap = new View(a);
        gap.setLayoutParams(Ui.lp(Ui.dp(a, 10), 1));
        times.addView(gap);
        times.addView(timeChip(a, a.tr3("Malam", "Night", "Noche"), Sched.pmMin(p),
                () -> pickTime(a, Sched.pmMin(p), min -> {
                    p.setInt("sched_pm_min", min);
                    Sched.scheduleAll(a);
                    a.showTab(MainActivity.TAB_FOCUS);
                })), Ui.lpWeight(1));
        body.addView(times);
    }

    // ================= Profil otomatis per aplikasi =================

    static void buildProfilesBody(final MainActivity a, LinearLayout body) {
        final Prefs p = a.prefs;
        TextView title = Ui.textW(a, a.tr3("Profil otomatis per aplikasi",
                "Automatic per-app profiles", "Perfiles automaticos por app"),
                13.5f, Ui.INK, 700);
        title.setPadding(0, Ui.dp(a, 12), 0, 0);
        body.addView(title);
        body.addView(note(a, a.tr3(
                "Buka aplikasi fokus: DND/kecerahan diterapkan. Keluar: kembali seperti semula.",
                "Open a focus app: DND/brightness apply. Leave: everything returns to normal.",
                "Abre una app de enfoque: DND/brillo se aplican. Al salir, todo vuelve a la normalidad.")));
        if (!Profiles.canDnd(a) || !Profiles.canBright(a)) {
            body.addView(note(a, a.tr3(
                    "Sebagian profil butuh Shizuku atau izin sistem. Yang tidak bisa diubah akan dilewati, bukan dipaksa.",
                    "Some profiles need Shizuku or system permission. What cannot change is skipped, never forced.",
                    "Algunos perfiles necesitan Shizuku o permiso del sistema. Lo que no se puede cambiar se omite.")));
        }
        Set<String> focus = p.focusApps();
        if (focus.isEmpty()) {
            body.addView(note(a, a.tr3(
                    "Tambahkan aplikasi fokus dulu di daftar bawah.",
                    "Add focus apps first in the list below.",
                    "Agrega primero apps de enfoque en la lista de abajo.")));
            return;
        }
        List<String> pkgs = new ArrayList<>(focus);
        pkgs.sort((x, y) -> Apps.labelOf(a, x).compareToIgnoreCase(Apps.labelOf(a, y)));
        int shown = 0;
        for (String pkg : pkgs) {
            if (shown++ >= 20) break;
            final String fp = pkg;
            LinearLayout card = Ui.col(a);
            card.setBackground(Ui.rounded(Ui.TINT_GREY, 16, a));
            card.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
            Ui.margins(card, a, 0, 10, 0, 0);
            TextView name = Ui.textW(a, Apps.labelOf(a, fp), 13.5f, Ui.INK, 700);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            card.addView(name);
            card.addView(a.toggleRow(
                    a.tr3("Jangan Ganggu (DND)", "Do Not Disturb (DND)", "No molestar (DND)"),
                    a.tr3("Notifikasi ditahan selama aplikasi ini tampil.",
                            "Notifications held while this app is on screen.",
                            "Notificaciones retenidas mientras esta app esta en pantalla."),
                    Profiles.dndOn(p, fp), v -> {
                        Profiles.setDnd(p, fp, v);
                        a.safeBg(() -> Profiles.reapplyIfActive(a, p, fp));
                    }));
            String[] brightLabels = {a.tr3("Kecerahan: mati", "Brightness: off", "Brillo: no"),
                    "30%", "60%", "100%"};
            int cur = Profiles.brightPct(p, fp);
            String curLabel = cur < 0 ? brightLabels[0] : cur + "%";
            card.addView(a.chipRow(brightLabels, curLabel, name2 -> {
                int pct = name2.equals(brightLabels[0]) ? -1
                        : Integer.parseInt(name2.replace("%", ""));
                Profiles.setBright(p, fp, pct);
                a.safeBg(() -> Profiles.reapplyIfActive(a, p, fp));
            }));
            body.addView(card);
        }
    }

    // ================= Riwayat per aplikasi (3.1) =================

    static void buildHistoryPage(final MainActivity a, LinearLayout page) {
        // Halaman Riwayat dibuka: baru sekarang alarm sampling per jam
        // dipasang (v4.19.2), bukan sejak install.
        if (!a.prefs.get("history_page_opened", false)) {
            a.prefs.set("history_page_opened", true);
            Sched.scheduleAll(a);
        }
        page.addView(a.screenTitle(a.tr3("Riwayat", "History", "Historial")));
        LinearLayout chartCard = a.card(page, 20);
        chartCard.addView(Ui.textW(a, a.tr3("RAM & suhu 24 jam",
                "RAM & temperature, 24 hours", "RAM y temperatura, 24 horas"),
                15, Ui.INK, 800));
        chartCard.addView(note(a, a.tr3(
                "Garis aksen: RAM persen. Garis merah: suhu baterai (°C). Dicatat per jam, disimpan lokal 7 hari.",
                "Accent line: RAM percent. Red line: battery temperature (°C). Recorded hourly, kept locally for 7 days.",
                "Linea de acento: porcentaje de RAM. Linea roja: temperatura de bateria (°C). Cada hora, guardado local 7 dias.")));
        final History.ChartView chart = new History.ChartView(a);
        chart.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 170)));
        chartCard.addView(chart);
        final TextView summary = note(a, "");
        chartCard.addView(summary);

        LinearLayout rankCard = a.card(page, 20);
        rankCard.addView(Ui.textW(a, a.tr3("Paling sering tampil (7 hari)",
                "Most on screen (7 days)", "Mas en pantalla (7 dias)"),
                15, Ui.INK, 800));
        rankCard.addView(note(a, a.tr3(
                "Waktu tampil dari Usage Access (nyata). RAM adalah ukuran sekarang. Baterai per aplikasi adalah perkiraan dari waktu tampil, bukan angka presisi.",
                "On-screen time from Usage Access (real). RAM is the current size. Per-app battery is an estimate from screen time, not a precise figure.",
                "Tiempo en pantalla de Usage Access (real). La RAM es el tamano actual. La bateria por app es una estimacion, no una cifra precisa.")));
        final LinearLayout rankBox = Ui.col(a);
        rankBox.addView(note(a, a.tr3("Memuat…", "Loading…", "Cargando…")));
        rankCard.addView(rankBox);

        a.safeBg(() -> {
            History.sample(a);
            final List<History.Sample> samples = History.readAll(a);
            if (!a.appsLoaded) {
                List<Apps.App> loaded = Apps.loadAllCached(a, false);
                Apps.fillRam(a, loaded);
                a.apps = loaded;
                a.appsLoaded = true;
            }
            final List<History.AppUse> rank = History.ranking(a, a.apps);
            a.ui.post(() -> {
                if (a.tab != MainActivity.TAB_MORE) return;
                chart.setData(samples);
                if (samples.isEmpty()) {
                    summary.setText(a.tr3(
                            "Belum ada data riwayat. Ramzy mencatat per jam mulai sekarang.",
                            "No history yet. Ramzy records hourly from now on.",
                            "Aun sin historial. Ramzy registra cada hora desde ahora."));
                }
                if (!samples.isEmpty()) {
                    History.Sample last = samples.get(samples.size() - 1);
                    summary.setText(a.tr3(
                            "Terakhir: RAM " + last.ramPct + "% • bebas " + last.availMb
                                    + " MB" + (last.tempC > 0
                                    ? " • suhu " + String.format(Locale.US, "%.1f", last.tempC) + "°C" : ""),
                            "Latest: RAM " + last.ramPct + "% • free " + last.availMb
                                    + " MB" + (last.tempC > 0
                                    ? " • temp " + String.format(Locale.US, "%.1f", last.tempC) + "°C" : ""),
                            "Ultimo: RAM " + last.ramPct + "% • libre " + last.availMb
                                    + " MB" + (last.tempC > 0
                                    ? " • temp " + String.format(Locale.US, "%.1f", last.tempC) + "°C" : "")));
                }
                rankBox.removeAllViews();
                if (rank.isEmpty()) {
                    rankBox.addView(note(a, Apps.hasUsageAccess(a)
                            ? a.tr3("Belum ada data pemakaian. Pakai HP seperti biasa, cek lagi nanti.",
                                    "No usage data yet. Use your phone as usual and check back.",
                                    "Aun no hay datos. Usa tu telefono y vuelve luego.")
                            : a.tr3("Aktifkan Usage Access agar Ramzy bisa membaca waktu tampil aplikasi.",
                                    "Enable Usage Access so Ramzy can read app screen time.",
                                    "Activa Usage Access para que Ramzy lea el tiempo en pantalla.")));
                    if (!Apps.hasUsageAccess(a)) {
                        TextView btn = bigButton(a, a.tr3("Buka Usage Access",
                                "Open Usage Access", "Abrir Usage Access"),
                                Ui.YELLOW, Ui.ON_YELLOW);
                        btn.setOnClickListener(v -> {
                            try {
                                a.startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
                            } catch (Throwable ignored) { }
                        });
                        rankBox.addView(btn, fullWidth(a, 10));
                    }
                    return;
                }
                long totalMs = 0;
                for (History.AppUse u : rank) totalMs += u.fgMs;
                int shown = 0;
                for (History.AppUse u : rank) {
                    if (shown++ >= 15) break;
                    rankBox.addView(historyRow(a, u, totalMs));
                }
            });
        });
    }

    private static LinearLayout historyRow(MainActivity a, History.AppUse u, long totalMs) {
        LinearLayout row = Ui.row(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(a, 52));
        row.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 8));
        LinearLayout col = Ui.col(a);
        TextView name = Ui.textW(a, u.label, 13.5f, Ui.INK, 700);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(name);
        long mins = u.fgMs / 60_000L;
        String time = mins >= 60 ? (mins / 60) + "j " + (mins % 60) + "m" : mins + "m";
        int share = totalMs > 0 ? (int) Math.round(u.fgMs * 100.0 / totalMs) : 0;
        col.addView(Ui.text(a, time + " • " + share + "%"
                + (u.ramKb > 0 ? " • RAM " + Ram.mb(u.ramKb) : ""),
                12, Ui.SUB, false));
        row.addView(col, Ui.lpWeight(1));
        TextView est = Ui.badge(a, a.tr3("baterai ~" + share + "%",
                "battery ~" + share + "%", "bateria ~" + share + "%"),
                Ui.TINT_PEACH, Ui.AMBER);
        row.addView(est);
        return row;
    }

    // ================= Grup Bekukan (3.4) =================

    private static String groupSearch = "";

    static void buildGroupsPage(final MainActivity a, LinearLayout page) {
        page.addView(a.screenTitle(a.tr3("Grup Bekukan", "Freeze Groups",
                "Grupos de congelacion")));
        LinearLayout info = a.card(page, 18);
        info.addView(Ui.text(a, a.tr3(
                "Bekukan banyak aplikasi sekaligus per grup, mis. Kerja, Game, Sosmed. Aplikasi terlindungi (whitelist, keyboard, launcher, Shizuku) tidak bisa dimasukkan.",
                "Freeze many apps at once per group, e.g. Work, Games, Social. Protected apps (whitelist, keyboard, launcher, Shizuku) cannot be added.",
                "Congela muchas apps a la vez por grupo, ej. Trabajo, Juegos, Social. Las apps protegidas no se pueden agregar."),
                12.5f, Ui.SUB, false));
        if (!Priv.fullControl(a)) {
            info.addView(note(a, a.tr3(
                    "Membekukan butuh Shizuku/root. Tanpa itu, grup hanya bisa dihentikan paksa (force-stop).",
                    "Freezing needs Shizuku/root. Without it, a group can only be force-stopped.",
                    "Congelar necesita Shizuku/root. Sin eso, el grupo solo puede forzarse a cerrar.")));
        }
        TextView create = bigButton(a, a.tr3("Buat Grup Baru", "Create New Group",
                "Crear grupo nuevo"), Ui.YELLOW, Ui.ON_YELLOW);
        create.setOnClickListener(v -> {
            EditText input = Ui.input(a, a.tr3("Nama grup", "Group name", "Nombre del grupo"));
            Dialogs.input(a, a.tr3("Nama grup", "Group name", "Nombre del grupo"), input,
                    a.tr3("Buat", "Create", "Crear"), () -> {
                        String name = input.getText().toString().trim();
                        if (name.isEmpty()) return;
                        List<Groups.Group> gs = Groups.load(a.prefs);
                        Groups.Group g = new Groups.Group();
                        g.name = name;
                        gs.add(g);
                        Groups.save(a.prefs, gs);
                        a.showTab(MainActivity.TAB_MORE);
                    },
                    a.tr3("Batal", "Cancel", "Cancelar"));
        });
        page.addView(create, fullWidth(a, 2));
        View sp = Ui.spacer(a, 14);
        page.addView(sp);

        List<Groups.Group> groups = Groups.load(a.prefs);
        if (groups.isEmpty()) {
            page.addView(a.emptyState(
                    a.tr3("Belum ada grup", "No groups yet", "Aun no hay grupos"),
                    a.tr3("Buat grup pertama, lalu tambahkan aplikasi ke dalamnya.",
                            "Create your first group, then add apps to it.",
                            "Crea tu primer grupo y agrega apps.")));
            return;
        }
        for (int gi = 0; gi < groups.size(); gi++) {
            final int idx = gi;
            Groups.Group g = groups.get(gi);
            LinearLayout card = a.card(page, 20);
            LinearLayout head = Ui.row(a);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(a.iconTile(Ui.I_FREEZE, Ui.TINT_SKY, Ui.INDIGO_DEEP, 44));
            LinearLayout hcol = Ui.col(a);
            hcol.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 8), 0);
            TextView gname = Ui.textW(a, g.name, 15, Ui.INK, 800);
            gname.setSingleLine(true);
            gname.setEllipsize(android.text.TextUtils.TruncateAt.END);
            hcol.addView(gname);
            hcol.addView(Ui.text(a, g.pkgs.size() + " " + a.tr3("aplikasi",
                    "apps", "apps"), 12, Ui.SUB, false));
            head.addView(hcol, Ui.lpWeight(1));
            card.addView(head);
            if (!g.pkgs.isEmpty()) {
                StringBuilder names = new StringBuilder();
                for (int i = 0; i < Math.min(6, g.pkgs.size()); i++) {
                    if (i > 0) names.append(", ");
                    names.append(Apps.labelOf(a, g.pkgs.get(i)));
                }
                if (g.pkgs.size() > 6) names.append(" +").append(g.pkgs.size() - 6);
                TextView members = Ui.text(a, names.toString(), 12, Ui.SUB, false);
                members.setPadding(0, Ui.dp(a, 8), 0, 0);
                members.setMaxLines(2);
                members.setEllipsize(android.text.TextUtils.TruncateAt.END);
                card.addView(members);
            }
            LinearLayout actions = Ui.row(a);
            actions.setPadding(0, Ui.dp(a, 12), 0, 0);
            TextView freeze = bigButton(a, a.tr3("Bekukan", "Freeze", "Congelar"),
                    Ui.YELLOW, Ui.ON_YELLOW);
            freeze.setOnClickListener(v -> runGroupFreeze(a, idx, true));
            actions.addView(freeze, Ui.lpWeight(1));
            View gap1 = new View(a);
            gap1.setLayoutParams(Ui.lp(Ui.dp(a, 8), 1));
            actions.addView(gap1);
            TextView unfreeze = bigButton(a, a.tr3("Cairkan", "Unfreeze", "Descongelar"),
                    Ui.TINT_GREY, Ui.INK);
            unfreeze.setOnClickListener(v -> runGroupFreeze(a, idx, false));
            actions.addView(unfreeze, Ui.lpWeight(1));
            card.addView(actions);
            LinearLayout actions2 = Ui.row(a);
            actions2.setPadding(0, Ui.dp(a, 8), 0, 0);
            TextView edit = bigButton(a, a.tr3("Atur Anggota", "Edit Members",
                    "Editar miembros"), Ui.TINT_GREY, Ui.INK);
            edit.setOnClickListener(v -> buildGroupMembers(a, idx));
            actions2.addView(edit, Ui.lpWeight(1));
            View gap2 = new View(a);
            gap2.setLayoutParams(Ui.lp(Ui.dp(a, 8), 1));
            actions2.addView(gap2);
            TextView del = bigButton(a, a.tr3("Hapus Grup", "Delete Group",
                    "Eliminar grupo"), Ui.TINT_GREY, Ui.RED);
            del.setOnClickListener(v -> a.confirm(
                    a.tr3("Hapus grup?", "Delete group?", "Eliminar grupo?"),
                    a.tr3("Grup dihapus. Aplikasi di dalamnya tidak berubah.",
                            "The group is deleted. Apps inside stay unchanged.",
                            "El grupo se elimina. Las apps no cambian."),
                    () -> {
                        List<Groups.Group> gs = Groups.load(a.prefs);
                        if (idx < gs.size()) gs.remove(idx);
                        Groups.save(a.prefs, gs);
                        a.showTab(MainActivity.TAB_MORE);
                    }));
            actions2.addView(del, Ui.lpWeight(1));
            card.addView(actions2);
        }
    }

    private static void runGroupFreeze(MainActivity a, int idx, boolean freeze) {
        List<Groups.Group> gs = Groups.load(a.prefs);
        if (idx >= gs.size()) return;
        Groups.Group g = gs.get(idx);
        if (g.pkgs.isEmpty()) {
            a.toast(a.tr3("Grup masih kosong.", "Group is empty.", "El grupo esta vacio."));
            return;
        }
        List<String> sensitive = new ArrayList<>();
        if (freeze) {
            for (String pkg : g.pkgs) {
                if (Groups.isSensitive(pkg, Apps.labelOf(a, pkg))) {
                    sensitive.add(Apps.labelOf(a, pkg));
                }
            }
        }
        Runnable go = () -> {
            Dialogs.Progress progress = Dialogs.progress(a,
                    freeze ? a.tr3("Membekukan…", "Freezing…", "Congelando…")
                            : a.tr3("Mencairkan…", "Unfreezing…", "Descongelando…"),
                    "0/" + g.pkgs.size());
            a.safeBg(() -> {
                int done = 0;
                Set<String> keep = Apps.protectedPkgs(a, a.prefs, null);
                for (String pkg : new ArrayList<>(g.pkgs)) {
                    if (keep.contains(pkg) || Priv.isProtectedPkg(a, pkg)) continue;
                    boolean ok;
                    if (Priv.fullControl(a)) {
                        ok = Priv.freeze(a, pkg, freeze);
                    } else if (freeze) {
                        ok = Priv.forceStop(a, java.util.Collections.singletonList(pkg)) > 0;
                    } else {
                        ok = false;
                    }
                    if (ok) done++;
                    final int dNow = done;
                    a.ui.post(() -> progress.setMessage(dNow + "/" + g.pkgs.size()));
                }
                final int doneF = done;
                a.ui.post(() -> {
                    progress.dismiss();
                    a.toast(freeze
                            ? a.tr3(doneF + " aplikasi dibekukan/dihentikan.",
                                    doneF + " apps frozen/stopped.",
                                    doneF + " apps congeladas/cerradas.")
                            : a.tr3(doneF + " aplikasi dicairkan.",
                                    doneF + " apps unfrozen.",
                                    doneF + " apps descongeladas."));
                    Apps.invalidateCache();
                    a.reloadApps(true);
                    a.showTab(MainActivity.TAB_MORE);
                });
            });
        };
        if (!sensitive.isEmpty()) {
            a.confirm(a.tr3("Ada aplikasi chat/alarm", "Chat/alarm apps inside",
                            "Hay apps de chat/alarma"),
                    a.tr3("Grup ini berisi: " + String.join(", ", sensitive)
                                    + ". Dibekukan = notifikasi/alarmnya berhenti. Lanjut?",
                            "This group contains: " + String.join(", ", sensitive)
                                    + ". Frozen = their notifications/alarms stop. Continue?",
                            "Este grupo contiene: " + String.join(", ", sensitive)
                                    + ". Congeladas = sin notificaciones/alarmas. Continuar?"),
                    go);
        } else {
            go.run();
        }
    }

    private static void buildGroupMembers(final MainActivity a, final int idx) {
        // Halaman anggota memakai ulang tab Lainnya: ganti isi lewat dialog daftar.
        List<Groups.Group> gs = Groups.load(a.prefs);
        if (idx >= gs.size()) return;
        final Groups.Group g = gs.get(idx);
        LinearLayout box = Ui.col(a);
        box.setBackground(Dialogs.sheetBg(a));
        box.setPadding(Ui.dp(a, 24), Ui.dp(a, 16), Ui.dp(a, 24), Ui.dp(a, 16));
        box.addView(Dialogs.title(a, g.name));
        final LinearLayout listBox = Ui.col(a);
        android.widget.ScrollView scroll = new android.widget.ScrollView(a);
        scroll.addView(listBox);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 420)));
        box.addView(a.searchField(a.tr3("Cari aplikasi…", "Search apps…", "Buscar apps…"),
                groupSearch, q -> {
                    groupSearch = q;
                    populateGroupMembers(a, listBox, idx);
                }));
        box.addView(scroll);
        populateGroupMembers(a, listBox, idx);
        Dialogs.customButtons(a, box,
                new Dialogs.Btn(a.tr3("Selesai", "Done", "Listo"), Dialogs.PRIMARY,
                        () -> a.showTab(MainActivity.TAB_MORE)));
    }

    private static void populateGroupMembers(MainActivity a, LinearLayout box, int idx) {
        box.removeAllViews();
        List<Groups.Group> gs = Groups.load(a.prefs);
        if (idx >= gs.size()) return;
        Groups.Group g = gs.get(idx);
        Set<String> keep = Apps.protectedPkgs(a, a.prefs, null);
        String q = groupSearch.toLowerCase(Locale.ROOT);
        int shown = 0;
        for (Apps.App app : a.apps) {
            if (shown >= 60) break;
            if (app.system || !app.hasLauncher) continue;
            if (keep.contains(app.pkg) || Priv.isProtectedPkg(a, app.pkg)) continue;
            if (!q.isEmpty() && !app.label.toLowerCase(Locale.ROOT).contains(q)) continue;
            shown++;
            final Apps.App fa = app;
            boolean member = g.pkgs.contains(fa.pkg);
            LinearLayout row = Ui.row(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(a, 52));
            row.setPadding(0, Ui.dp(a, 4), 0, Ui.dp(a, 4));
            row.setClickable(true);
            row.addView(a.appIconView(fa, Ui.TINT_SKY));
            LinearLayout col = Ui.col(a);
            col.setPadding(Ui.dp(a, 11), 0, Ui.dp(a, 8), 0);
            TextView name = Ui.textW(a, fa.label, 13.5f, Ui.INK, 600);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            col.addView(name);
            if (Groups.isSensitive(fa.pkg, fa.label)) {
                col.addView(Ui.text(a, a.tr3("chat/alarm — hati-hati dibekukan",
                        "chat/alarm — freeze with care",
                        "chat/alarma — congela con cuidado"), 11, Ui.AMBER, false));
            }
            row.addView(col, Ui.lpWeight(1));
            TextView state = Ui.badge(a, member
                    ? a.tr3("Anggota", "Member", "Miembro")
                    : a.tr3("Tambah", "Add", "Agregar"),
                    member ? Ui.DARK_CARD : Ui.TINT_GREY,
                    member ? Ui.ACCENT_ON_DARK : Ui.SUB);
            state.setMinHeight(Ui.dp(a, 32));
            state.setGravity(Gravity.CENTER);
            row.addView(state);
            row.setOnClickListener(v -> {
                List<Groups.Group> cur = Groups.load(a.prefs);
                if (idx >= cur.size()) return;
                Groups.Group cg = cur.get(idx);
                if (cg.pkgs.contains(fa.pkg)) cg.pkgs.remove(fa.pkg);
                else cg.pkgs.add(fa.pkg);
                Groups.save(a.prefs, cur);
                populateGroupMembers(a, box, idx);
            });
            box.addView(row);
        }
        if (shown == 0) {
            box.addView(note(a, a.tr3("Tidak ada aplikasi yang cocok.",
                    "No matching apps.", "Sin apps coincidentes.")));
        }
    }

    // ================= Penyimpanan & Data per aplikasi (3.7 + 3.8) =================

    static void buildStoragePage(final MainActivity a, LinearLayout page) {
        page.addView(a.screenTitle(a.tr3("Penyimpanan & Data",
                "Storage & Data", "Almacenamiento y datos")));
        LinearLayout info = a.card(page, 18);
        info.addView(Ui.text(a, a.tr3(
                "Ukuran aplikasi, data, dan cache per aplikasi + pemakaian Wi-Fi vs data seluler. Ini penganalisis, bukan pengelola berkas: Ramzy tidak menelusuri atau menghapus berkasmu.",
                "App, data, and cache size per app + Wi-Fi vs mobile data use. This is an analyzer, not a file manager: Ramzy never browses or deletes your files.",
                "Tamano de app, datos y cache por app + uso Wi-Fi vs datos moviles. Es un analizador, no un gestor de archivos."),
                12.5f, Ui.SUB, false));
        TextView trim = bigButton(a, a.tr3("Bersihkan Cache Semua Aplikasi",
                "Clear All App Caches", "Limpiar cache de todas las apps"),
                Ui.YELLOW, Ui.ON_YELLOW);
        trim.setOnClickListener(v -> {
            if (!Priv.fullControl(a)) {
                a.toast(a.tr3("Butuh Shizuku/root untuk membersihkan cache massal.",
                        "Needs Shizuku/root to clear caches in bulk.",
                        "Necesita Shizuku/root para limpiar cache en masa."));
                return;
            }
            a.confirm(a.tr3("Bersihkan cache?", "Clear caches?", "Limpiar cache?"),
                    a.tr3("Cache semua aplikasi dipangkas. Data login dan berkasmu tidak disentuh.",
                            "All app caches are trimmed. Login data and your files stay untouched.",
                            "Se limpia el cache de todas las apps. Tus datos y archivos no se tocan."),
                    () -> a.safeBg(() -> {
                        boolean ok = Priv.trimCaches(a);
                        a.ui.post(() -> {
                            a.toast(ok ? a.tr3("Cache dibersihkan.", "Caches cleared.",
                                            "Cache limpio.")
                                    : a.tr3("Gagal membersihkan cache.", "Cache clear failed.",
                                            "Fallo al limpiar cache."));
                            a.showTab(MainActivity.TAB_MORE);
                        });
                    }));
        });
        info.addView(trim, fullWidth(a, 12));

        LinearLayout listCard = a.card(page, 20);
        listCard.addView(Ui.textW(a, a.tr3("Terbesar di penyimpanan",
                "Biggest on storage", "Mas grandes en almacenamiento"),
                15, Ui.INK, 800));
        final LinearLayout listBox = Ui.col(a);
        listBox.addView(note(a, a.tr3("Menghitung…", "Calculating…", "Calculando…")));
        listCard.addView(listBox);

        a.safeBg(() -> {
            final List<String[]> rows = storageRows(a);
            a.ui.post(() -> {
                if (a.tab != MainActivity.TAB_MORE) return;
                listBox.removeAllViews();
                if (rows.isEmpty()) {
                    listBox.addView(note(a, Apps.hasUsageAccess(a)
                            ? a.tr3("Data penyimpanan belum tersedia.",
                                    "Storage data not available yet.",
                                    "Datos de almacenamiento no disponibles.")
                            : a.tr3("Aktifkan Usage Access agar ukuran per aplikasi bisa dibaca.",
                                    "Enable Usage Access so per-app sizes can be read.",
                                    "Activa Usage Access para leer tamanos por app.")));
                    return;
                }
                for (String[] r : rows) {
                    listBox.addView(storageRow(a, r));
                }
            });
        });
    }

    /** @return baris {label, pkg, totalBytes, cacheBytes, wifiBytes, mobileBytes} */
    private static List<String[]> storageRows(MainActivity a) {
        List<String[]> rows = new ArrayList<>();
        try {
            if (!a.appsLoaded) {
                a.apps = Apps.loadAllCached(a, false);
                a.appsLoaded = true;
            }
            android.app.usage.StorageStatsManager ssm = (android.app.usage.StorageStatsManager)
                    a.getSystemService(android.content.Context.STORAGE_STATS_SERVICE);
            android.app.usage.NetworkStatsManager nsm = (android.app.usage.NetworkStatsManager)
                    a.getSystemService(android.content.Context.NETWORK_STATS_SERVICE);
            long now = System.currentTimeMillis();
            long monthAgo = now - 30L * 24 * 3600_000L;
            List<Object[]> raw = new ArrayList<>();
            for (Apps.App app : a.apps) {
                if (app.system || !app.hasLauncher) continue;
                long total = 0, cache = 0;
                try {
                    android.content.pm.ApplicationInfo ai =
                            a.getPackageManager().getApplicationInfo(app.pkg, 0);
                    android.app.usage.StorageStats st = ssm.queryStatsForPackage(
                            ai.storageUuid, app.pkg, android.os.Process.myUserHandle());
                    total = st.getAppBytes() + st.getDataBytes() + st.getCacheBytes();
                    cache = st.getCacheBytes();
                } catch (Throwable ignored) { }
                long wifi = 0, mobile = 0;
                try {
                    int uid = a.getPackageManager().getApplicationInfo(app.pkg, 0).uid;
                    wifi = netBytes(nsm, android.net.ConnectivityManager.TYPE_WIFI,
                            uid, monthAgo, now);
                    mobile = netBytes(nsm, android.net.ConnectivityManager.TYPE_MOBILE,
                            uid, monthAgo, now);
                } catch (Throwable ignored) { }
                if (total <= 0 && wifi <= 0 && mobile <= 0) continue;
                raw.add(new Object[]{app.label, app.pkg, total, cache, wifi, mobile});
            }
            raw.sort((x, y) -> Long.compare((Long) y[2], (Long) x[2]));
            for (int i = 0; i < Math.min(25, raw.size()); i++) {
                Object[] r = raw.get(i);
                rows.add(new String[]{(String) r[0], (String) r[1],
                        String.valueOf(r[2]), String.valueOf(r[3]),
                        String.valueOf(r[4]), String.valueOf(r[5])});
            }
        } catch (Throwable ignored) { }
        return rows;
    }

    private static long netBytes(android.app.usage.NetworkStatsManager nsm, int type,
                                 int uid, long from, long to) {
        long sum = 0;
        try {
            android.app.usage.NetworkStats stats =
                    nsm.queryDetailsForUid(type, null, from, to, uid);
            android.app.usage.NetworkStats.Bucket bucket =
                    new android.app.usage.NetworkStats.Bucket();
            while (stats.hasNextBucket()) {
                stats.getNextBucket(bucket);
                sum += bucket.getRxBytes() + bucket.getTxBytes();
            }
            stats.close();
        } catch (Throwable ignored) { }
        return sum;
    }

    private static String fmtBytes(long bytes) {
        if (bytes >= 1073741824L) {
            return String.format(Locale.US, "%.2f GB", bytes / 1073741824.0);
        }
        if (bytes >= 1048576L) {
            return String.format(Locale.US, "%.0f MB", bytes / 1048576.0);
        }
        return Math.max(0, bytes / 1024) + " KB";
    }

    private static LinearLayout storageRow(MainActivity a, String[] r) {
        LinearLayout row = Ui.row(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(a, 56));
        row.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 8));
        row.setClickable(true);
        row.setOnClickListener(v -> a.openAppInfo(r[1]));
        LinearLayout col = Ui.col(a);
        TextView name = Ui.textW(a, r[0], 13.5f, Ui.INK, 700);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(name);
        long total = Long.parseLong(r[2]);
        long cache = Long.parseLong(r[3]);
        long wifi = Long.parseLong(r[4]);
        long mobile = Long.parseLong(r[5]);
        col.addView(Ui.text(a, fmtBytes(total)
                + " • cache " + fmtBytes(cache)
                + " • Wi-Fi " + fmtBytes(wifi)
                + " • " + a.tr3("seluler ", "mobile ", "movil ") + fmtBytes(mobile),
                11.5f, Ui.SUB, false));
        row.addView(col, Ui.lpWeight(1));
        row.addView(Ui.icon(a, Ui.I_CHEV_R, Ui.FAINT, 20));
        return row;
    }

    // ================= Standby Bucket & AppOps (3.5) =================

    private static String bucketSearch = "";

    static void buildBucketPage(final MainActivity a, LinearLayout page) {
        page.addView(a.screenTitle(a.tr3("Bucket & AppOps", "Bucket & AppOps",
                "Bucket y AppOps")));
        LinearLayout info = a.card(page, 18);
        info.addView(Ui.text(a, a.tr3(
                "Kontrol halus ala power user: paksa aplikasi jarang bangun (bucket rare/restricted) dan matikan izin latar tertentu. Salah set bisa membuat notifikasi telat — selalu ada tombol pulihkan.",
                "Fine power-user control: force apps to wake rarely (rare/restricted bucket) and switch off certain background permissions. Wrong settings can delay notifications — restore is always available.",
                "Control fino: fuerza a las apps a despertar poco (rare/restricted) y apaga permisos de fondo. Un mal ajuste retrasa notificaciones — siempre puedes restaurar."),
                12.5f, Ui.SUB, false));
        if (!Priv.fullControl(a)) {
            info.addView(note(a, a.tr3(
                    "Fitur ini butuh Shizuku/root. Hubungkan Shizuku dulu di halaman Setup.",
                    "This needs Shizuku/root. Connect Shizuku first on the Setup page.",
                    "Esto necesita Shizuku/root. Conecta Shizuku en la pagina de configuracion.")));
        }
        TextView restoreAll = bigButton(a, a.tr3("Pulihkan Semua Efek Ramzy",
                "Restore All Ramzy Effects", "Restaurar todos los efectos"),
                Ui.TINT_ROSE, Ui.RED);
        restoreAll.setOnClickListener(v -> confirmRestoreAll(a));
        info.addView(restoreAll, fullWidth(a, 12));

        List<PrivTools.Change> changes = PrivTools.changes(a.prefs);
        if (!changes.isEmpty()) {
            LinearLayout chCard = a.card(page, 18);
            chCard.addView(Ui.textW(a, a.tr3("Perubahan yang pernah dibuat",
                    "Changes you made", "Cambios realizados"), 14, Ui.INK, 800));
            int shown = 0;
            for (int i = changes.size() - 1; i >= 0 && shown < 15; i--, shown++) {
                PrivTools.Change c = changes.get(i);
                TextView line = Ui.text(a, Apps.labelOf(a, c.pkg) + " — "
                        + c.type + ": " + c.detail, 12, Ui.SUB, false);
                line.setPadding(0, Ui.dp(a, 4), 0, 0);
                line.setSingleLine(true);
                line.setEllipsize(android.text.TextUtils.TruncateAt.END);
                chCard.addView(line);
            }
        }

        page.addView(a.searchField(a.tr3("Cari aplikasi…", "Search apps…", "Buscar apps…"),
                bucketSearch, q -> {
                    bucketSearch = q;
                    a.showTab(MainActivity.TAB_MORE);
                }));
        Set<String> keep = Apps.protectedPkgs(a, a.prefs, null);
        String q = bucketSearch.toLowerCase(Locale.ROOT);
        int shown = 0;
        for (Apps.App app : a.apps) {
            if (shown >= 60) break;
            if (app.system || !app.hasLauncher) continue;
            if (keep.contains(app.pkg) || Priv.isProtectedPkg(a, app.pkg)) continue;
            if (!q.isEmpty() && !app.label.toLowerCase(Locale.ROOT).contains(q)) continue;
            shown++;
            final Apps.App fa = app;
            LinearLayout row = Ui.row(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(Ui.card(a, 18));
            row.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
            row.setMinimumHeight(Ui.dp(a, 64));
            Ui.margins(row, a, 0, 0, 0, 10);
            row.setClickable(true);
            row.addView(a.appIconView(fa, Ui.TINT_LAV));
            LinearLayout col = Ui.col(a);
            col.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 8), 0);
            TextView name = Ui.textW(a, fa.label, 13.5f, Ui.INK, 700);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            col.addView(name);
            col.addView(Ui.text(a, fa.pkg, 11, Ui.FAINT, false));
            row.addView(col, Ui.lpWeight(1));
            row.addView(Ui.icon(a, Ui.I_CHEV_R, Ui.FAINT, 20));
            row.setOnClickListener(v -> showBucketDialog(a, fa));
            page.addView(row);
        }
        if (shown == 0) {
            page.addView(note(a, a.tr3("Tidak ada aplikasi yang cocok.",
                    "No matching apps.", "Sin apps coincidentes.")));
        }
    }

    private static void showBucketDialog(final MainActivity a, final Apps.App app) {
        LinearLayout box = Ui.col(a);
        box.setBackground(Dialogs.sheetBg(a));
        box.setPadding(Ui.dp(a, 24), Ui.dp(a, 16), Ui.dp(a, 24), Ui.dp(a, 16));
        box.addView(Dialogs.title(a, app.label));
        box.addView(Ui.textW(a, a.tr3("Standby bucket", "Standby bucket",
                "Bucket de espera"), 13.5f, Ui.INK, 700));
        box.addView(note(a, a.tr3(
                "Active: normal. Rare/restricted: jarang bangun, notifikasi bisa telat.",
                "Active: normal. Rare/restricted: wakes rarely, notifications may be delayed.",
                "Active: normal. Rare/restricted: despierta poco, notificaciones pueden tardar.")));
        final LinearLayout bucketHolder = Ui.col(a);
        box.addView(bucketHolder);
        Runnable[] renderBucket = new Runnable[1];
        renderBucket[0] = () -> {
            bucketHolder.removeAllViews();
            String cur = "";
            for (PrivTools.Change c : PrivTools.changes(a.prefs)) {
                if (c.pkg.equals(app.pkg) && c.type.equals("bucket")) cur = c.detail;
            }
            bucketHolder.addView(a.chipRow(PrivTools.BUCKETS, cur, name -> {
                a.safeBg(() -> {
                    boolean ok = PrivTools.setBucket(a, a.prefs, app.pkg, name);
                    a.ui.post(() -> {
                        a.toast(ok ? app.label + " → " + name
                                : a.tr3("Gagal. Butuh Shizuku/root.",
                                        "Failed. Needs Shizuku/root.",
                                        "Fallo. Necesita Shizuku/root."));
                        renderBucket[0].run();
                    });
                });
            }));
        };
        renderBucket[0].run();
        box.addView(a.toggleRow(
                a.tr3("Blokir jalan di latar", "Block background running",
                        "Bloquear ejecucion en fondo"),
                "RUN_IN_BACKGROUND = ignore",
                hasAppOpIgnore(a, app.pkg, "RUN_IN_BACKGROUND"), v -> a.safeBg(() -> {
                    boolean ok = PrivTools.setAppOp(a, a.prefs, app.pkg,
                            "RUN_IN_BACKGROUND", v ? "ignore" : "default");
                    if (ok) {
                        PrivTools.setAppOp(a, a.prefs, app.pkg,
                                "RUN_ANY_IN_BACKGROUND", v ? "ignore" : "default");
                    }
                    a.ui.post(() -> a.toast(ok
                            ? a.tr3("AppOps diperbarui.", "AppOps updated.", "AppOps actualizado.")
                            : a.tr3("Gagal. Butuh Shizuku/root.", "Failed. Needs Shizuku/root.",
                                    "Fallo. Necesita Shizuku/root.")));
                })));
        box.addView(a.toggleRow(
                a.tr3("Blokir wakelock", "Block wakelock", "Bloquear wakelock"),
                "WAKE_LOCK = ignore",
                hasAppOpIgnore(a, app.pkg, "WAKE_LOCK"), v -> a.safeBg(() -> {
                    boolean ok = PrivTools.setAppOp(a, a.prefs, app.pkg,
                            "WAKE_LOCK", v ? "ignore" : "default");
                    a.ui.post(() -> a.toast(ok
                            ? a.tr3("AppOps diperbarui.", "AppOps updated.", "AppOps actualizado.")
                            : a.tr3("Gagal. Butuh Shizuku/root.", "Failed. Needs Shizuku/root.",
                                    "Fallo. Necesita Shizuku/root.")));
                })));
        TextView restore = bigButton(a, a.tr3("Pulihkan Aplikasi Ini",
                "Restore This App", "Restaurar esta app"), Ui.TINT_MINT, Ui.GREEN);
        restore.setOnClickListener(v -> a.safeBg(() -> {
            boolean ok = PrivTools.restoreApp(a, a.prefs, app.pkg);
            a.ui.post(() -> {
                a.toast(ok ? a.tr3("Dipulihkan ke normal.", "Restored to normal.",
                                "Restaurado a normal.")
                        : a.tr3("Gagal. Butuh Shizuku/root.", "Failed. Needs Shizuku/root.",
                                "Fallo. Necesita Shizuku/root."));
                renderBucket[0].run();
            });
        }));
        box.addView(restore, fullWidth(a, 10));
        Dialogs.customButtons(a, box,
                new Dialogs.Btn(a.tr3("Selesai", "Done", "Listo"), Dialogs.PRIMARY,
                        () -> a.showTab(MainActivity.TAB_MORE)));
    }

    private static boolean hasAppOpIgnore(MainActivity a, String pkg, String op) {
        for (PrivTools.Change c : PrivTools.changes(a.prefs)) {
            if (c.pkg.equals(pkg) && c.type.equals("appops")
                    && c.detail.equals(op + ":ignore")) return true;
        }
        return false;
    }

    static void confirmRestoreAll(MainActivity a) {
        a.confirm(a.tr3("Pulihkan semua efek?", "Restore all effects?",
                        "Restaurar todos los efectos?"),
                a.tr3("Bucket semua aplikasi kembali aktif, izin latar kembali default, profil DND/kecerahan dikembalikan. Whitelist dan daftar fokus tidak berubah.",
                        "All app buckets return to active, background permissions return to default, DND/brightness profiles are restored. Whitelist and focus list stay unchanged.",
                        "Todos los buckets vuelven a active, permisos de fondo a default, perfiles DND/brillo restaurados. Lista blanca y enfoque no cambian."),
                () -> a.safeBg(() -> {
                    int n = PrivTools.restoreAllEffects(a, a.prefs);
                    a.ui.post(() -> {
                        a.toast(n > 0
                                ? a.tr3(n + " aplikasi dipulihkan ke normal.",
                                        n + " apps restored to normal.",
                                        n + " apps restauradas a normal.")
                                : a.tr3("Profil dikembalikan. Bucket/appops butuh Shizuku/root.",
                                        "Profiles restored. Bucket/appops need Shizuku/root.",
                                        "Perfiles restaurados. Bucket/appops necesitan Shizuku/root."));
                        a.showTab(MainActivity.TAB_MORE);
                    });
                }));
    }

    // ================= Setup 3 langkah (perbaikan 2) =================

    static void buildSetupPage(final MainActivity a, LinearLayout page) {
        page.addView(a.screenTitle(a.tr3("Setup & Izin", "Setup & Permissions",
                "Configuracion y permisos")));
        LinearLayout info = a.card(page, 18);
        info.addView(Ui.text(a, a.tr3(
                "Tiga langkah agar semua fitur Ramzy terbuka. Status di bawah adalah keadaan sebenarnya di HP ini.",
                "Three steps to unlock every Ramzy feature. The status below is the real state on this phone.",
                "Tres pasos para desbloquear todo Ramzy. El estado abajo es el real en este telefono."),
                12.5f, Ui.SUB, false));

        boolean shizukuOk = Priv.fullControl(a);
        boolean usageOk = Apps.hasUsageAccess(a);
        boolean overlayOk = Settings.canDrawOverlays(a);
        page.addView(setupStep(a, 1,
                a.tr3("Shizuku / Root", "Shizuku / Root", "Shizuku / Root"),
                a.tr3("Kontrol penuh: bekukan, debloat, bucket, cabut izin. Tanpa ini Ramzy tetap jalan mode terbatas.",
                        "Full control: freeze, debloat, buckets, revoke permissions. Without it Ramzy still works in limited mode.",
                        "Control total: congelar, debloat, buckets, revocar permisos. Sin esto Ramzy funciona en modo limitado."),
                shizukuOk, () -> {
                    String sp = Priv.shizukuPackage(a);
                    if (sp != null) {
                        Intent i = a.getPackageManager().getLaunchIntentForPackage(sp);
                        if (i != null) {
                            a.startActivity(i);
                            return;
                        }
                    }
                    a.toast(a.tr3("Shizuku belum terpasang. Pasang Shizuku/Next lalu jalankan layanannya.",
                            "Shizuku is not installed. Install Shizuku/Next and start its service.",
                            "Shizuku no esta instalado. Instala Shizuku/Next e inicia su servicio."));
                }));
        page.addView(setupStep(a, 2,
                a.tr3("Usage Access", "Usage Access", "Usage Access"),
                a.tr3("Ramzy tahu aplikasi yang tampil untuk Focus Mode, riwayat, dan ukuran penyimpanan.",
                        "Ramzy knows which app is on screen for Focus Mode, history, and storage sizes.",
                        "Ramzy sabe que app esta en pantalla para Enfoque, historial y tamanos."),
                usageOk, () -> {
                    try {
                        a.startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
                    } catch (Throwable ignored) { }
                }));
        page.addView(setupStep(a, 3,
                a.tr3("Tampil di Atas Aplikasi Lain", "Display Over Other Apps",
                        "Mostrar sobre otras apps"),
                a.tr3("Untuk kapsul Overlay RAM + Ping saat Focus Mode aktif.",
                        "For the RAM + Ping overlay capsule during Focus Mode.",
                        "Para la capsula RAM + Ping durante el Modo Enfoque."),
                overlayOk, () -> {
                    try {
                        a.startActivity(new Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + a.getPackageName())));
                    } catch (Throwable ignored) { }
                }));

        LinearLayout restore = a.card(page, 18);
        restore.addView(Ui.textW(a, a.tr3("Pulihkan Semua Efek Ramzy",
                "Restore All Ramzy Effects", "Restaurar todos los efectos"),
                15, Ui.INK, 800));
        restore.addView(note(a, a.tr3(
                "Balikkan standby bucket, izin latar, dan profil yang pernah Ramzy ubah. Pengaturan dan daftar kamu tidak dihapus.",
                "Undo standby buckets, background permissions, and profiles Ramzy changed. Your settings and lists are not deleted.",
                "Revierte buckets, permisos de fondo y perfiles que Ramzy cambio. Tus ajustes y listas no se borran.")));
        TextView btn = bigButton(a, a.tr3("Pulihkan Sekarang", "Restore Now",
                "Restaurar ahora"), Ui.TINT_ROSE, Ui.RED);
        btn.setOnClickListener(v -> confirmRestoreAll(a));
        restore.addView(btn, fullWidth(a, 12));
    }

    private static LinearLayout setupStep(MainActivity a, int num, String title,
                                          String desc, boolean ok, Runnable onFix) {
        LinearLayout card = Ui.col(a);
        card.setBackground(Ui.card(a, 20));
        Ui.applyGlassShadow(card, 4f, Ui.INK);
        card.setPadding(Ui.dp(a, 16), Ui.dp(a, 12), Ui.dp(a, 16), Ui.dp(a, 12));
        Ui.margins(card, a, 0, 0, 0, 12);
        LinearLayout head = Ui.row(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout circle = Ui.col(a);
        circle.setGravity(Gravity.CENTER);
        circle.setBackground(Ui.rounded(ok ? Ui.TINT_MINT : Ui.TINT_PEACH, 999, a));
        circle.setLayoutParams(Ui.lp(Ui.dp(a, 46), Ui.dp(a, 46)));
        circle.addView(ok ? Ui.icon(a, Ui.I_CHECK, Ui.GREEN, 22)
                : Ui.textW(a, String.valueOf(num), 16, Ui.AMBER, 800));
        head.addView(circle);
        LinearLayout col = Ui.col(a);
        col.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 8), 0);
        col.addView(Ui.textW(a, title, 15, Ui.INK, 800));
        col.addView(Ui.text(a, ok
                ? a.tr3("Sudah aktif", "Already on", "Ya activo")
                : a.tr3("Belum aktif", "Not on yet", "Aun no activo"),
                12, ok ? Ui.GREEN : Ui.AMBER, true));
        head.addView(col, Ui.lpWeight(1));
        card.addView(head);
        TextView d = Ui.text(a, desc, 12.5f, Ui.SUB, false);
        d.setPadding(0, Ui.dp(a, 12), 0, 0);
        d.setLineSpacing(0, 1.15f);
        card.addView(d);
        if (!ok) {
            TextView fix = bigButton(a, a.tr3("Atur Sekarang", "Set Up Now",
                    "Configurar ahora"), Ui.YELLOW, Ui.ON_YELLOW);
            fix.setOnClickListener(v -> onFix.run());
            card.addView(fix, fullWidth(a, 12));
        }
        return card;
    }
}
