package id.vyrja.fokusi;

import android.content.Context;
import android.os.RemoteException;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;

/**
 * UserService Shizuku: proses ini dijalankan oleh Shizuku/Shizuku+ dengan
 * identitas shell (uid 2000), sehingga bisa menjalankan `am force-stop`
 * dan `dumpsys meminfo` tanpa root. Cara resmi pengganti Shizuku.newProcess
 * yang sudah dihapus di API 13.
 */
public class PrivService extends IPrivService.Stub {
    public PrivService() { }

    public PrivService(Context context) { }

    @Override
    public String exec(String cmd) throws RemoteException {
        StringBuilder sb = new StringBuilder();
        try {
            Process p = new ProcessBuilder("sh", "-c", cmd)
                    .redirectErrorStream(true).start();
            Thread reader = new Thread(() -> {
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(p.getInputStream()))) {
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line).append('\n');
                } catch (Exception ignored) { }
            });
            reader.setDaemon(true);
            reader.start();
            if (!p.waitFor(60, TimeUnit.SECONDS)) {
                try { p.destroy(); } catch (Exception ignored) { }
            }
            reader.join(2000);
        } catch (Exception e) {
            sb.append("FOKUSI_ERR: ").append(e.getMessage());
        }
        return sb.toString();
    }

    @Override
    public void destroy() throws RemoteException {
        System.exit(0);
    }
}
