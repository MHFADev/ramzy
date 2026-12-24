package id.vyrja.fokusi;

import android.content.Context;
import android.os.RemoteException;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;

/**
 * UserService Shizuku: proses ini dijalankan oleh Shizuku/Shizuku+ dengan
 * identitas shell (uid 2000), sehingga bisa menjalankan `am force-stop`
 * dan `ps`/`dumpsys` tanpa root. Cara resmi pengganti Shizuku.newProcess
 * yang sudah dihapus di API 13.
 * Timeout ditegakkan nyata sesuai pemanggil (v4.19.3, dulu selalu 60 detik).
 */
public class PrivService extends IPrivService.Stub {
    public PrivService() { }

    public PrivService(Context context) { }

    @Override
    public String exec(String cmd, int timeoutSec) throws RemoteException {
        int timeout = Math.max(1, Math.min(120, timeoutSec));
        StringBuilder sb = new StringBuilder();
        try {
            Process p = new ProcessBuilder("sh", "-c", cmd)
                    .redirectErrorStream(true).start();
            Thread reader = new Thread(() -> {
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(p.getInputStream()))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        synchronized (sb) { sb.append(line).append('\n'); }
                    }
                } catch (Exception ignored) { }
            });
            reader.setDaemon(true);
            reader.start();
            if (!p.waitFor(timeout, TimeUnit.SECONDS)) {
                try { p.destroy(); } catch (Exception ignored) { }
                try {
                    if (!p.waitFor(2, TimeUnit.SECONDS)) p.destroyForcibly();
                } catch (Exception ignored) { }
            }
            reader.join(2000);
        } catch (Exception e) {
            synchronized (sb) { sb.append("FOKUSI_ERR: ").append(e.getMessage()); }
        }
        synchronized (sb) { return sb.toString(); }
    }

    @Override
    public void destroy() throws RemoteException {
        System.exit(0);
    }
}
