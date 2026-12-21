package id.vyrja.fokusi;

/**
 * Widget Ramzy 2x2 ringkas — gaya yang SAMA PERSIS dengan widget 4x2
 * (banana krem/hitam/kuning, sudut membulat), hanya RAM% + tombol Boost.
 * Semua logika ada di RamzyWidgetProvider agar tidak ada dua gaya/logika.
 */
public class RamzyWidgetCompactProvider extends RamzyWidgetProvider {
    @Override protected int layoutRes() { return R.layout.widget_ramzy_compact; }
    @Override protected boolean compact() { return true; }
}
