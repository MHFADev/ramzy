package id.vyrja.fokusi;

/** Layanan istimewa yang dijalankan Shizuku/Shizuku+ sebagai shell (uid 2000). */
interface IPrivService {
    String exec(String cmd) = 1;
    // Kode transaksi khusus Shizuku untuk menghentikan proses UserService.
    void destroy() = 16777114;
}
