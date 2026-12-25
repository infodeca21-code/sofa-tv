package tv.sofa.app.core;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.Charset;
import java.security.SecureRandom;
import java.util.Locale;

/** Página de configuración para el móvil. Solo vive mientras el QR está en pantalla. */
public final class SetupServer implements Closeable {
    public interface Handler {
        JSONObject state() throws Exception;
        /** Lanza IllegalArgumentException con un texto para el usuario si algo no es válido. */
        void save(JSONObject data) throws Exception;
    }

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int MAX_BODY = 2 << 20;

    private final ServerSocket socket;
    private final String token, page;
    private final Handler handler;

    public SetupServer(String page, Handler handler) throws IOException {
        this.page = page;
        this.handler = handler;
        byte[] t = new byte[6];
        new SecureRandom().nextBytes(t);
        StringBuilder s = new StringBuilder();
        for (byte b : t) s.append(Character.forDigit((b >> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
        token = s.toString();
        socket = new ServerSocket(0);
        Thread th = new Thread(new Runnable() { @Override public void run() { loop(); } }, "setup");
        th.setDaemon(true);
        th.start();
    }

    public String path() { return ":" + socket.getLocalPort() + "/" + token; }

    @Override public void close() throws IOException { socket.close(); }

    private void loop() {
        while (!socket.isClosed()) {
            try (Socket s = socket.accept()) {
                s.setSoTimeout(8000);
                serve(s);
            } catch (Exception e) {
                // Conexión cortada o servidor cerrado: se atiende la siguiente.
            }
        }
    }

    private void serve(Socket s) throws Exception {
        InputStream in = s.getInputStream();
        String[] req = line(in).split(" ");
        int length = 0;
        for (String h; !(h = line(in)).isEmpty(); ) {
            if (h.toLowerCase(Locale.ROOT).startsWith("content-length:")) length = Integer.parseInt(h.substring(15).trim());
        }
        OutputStream out = s.getOutputStream();
        String base = "/" + token;
        if (req.length < 2 || !(req[1].equals(base) || req[1].startsWith(base + "/"))) {
            reply(out, "404 Not Found", "text/plain", "No encontrado");
        } else if (req[0].equals("GET") && req[1].equals(base)) {
            reply(out, "200 OK", "text/html", page);
        } else if (req[0].equals("GET") && req[1].equals(base + "/state")) {
            reply(out, "200 OK", "application/json", handler.state().toString());
        } else if (req[0].equals("POST") && req[1].equals(base + "/save") && length > 0 && length <= MAX_BODY) {
            byte[] body = new byte[length];
            for (int n = 0, r; n < length; n += r) if ((r = in.read(body, n, length - n)) < 0) return;
            JSONObject res = new JSONObject();
            try {
                handler.save(new JSONObject(new String(body, UTF8)));
                res.put("ok", true);
            } catch (IllegalArgumentException e) {
                res.put("ok", false).put("error", e.getMessage());
            } catch (Exception e) {
                res.put("ok", false).put("error", "No se ha podido guardar");
            }
            reply(out, "200 OK", "application/json", res.toString());
        } else {
            reply(out, "400 Bad Request", "text/plain", "Petición no válida");
        }
    }

    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        for (int c; (c = in.read()) >= 0 && c != '\n'; ) {
            if (c != '\r') b.write(c);
            if (b.size() > 8192) throw new IOException("Cabecera demasiado larga");
        }
        return new String(b.toByteArray(), UTF8);
    }

    private static void reply(OutputStream out, String status, String type, String body) throws IOException {
        byte[] b = body.getBytes(UTF8);
        out.write(("HTTP/1.1 " + status + "\r\nContent-Type: " + type + "; charset=utf-8\r\nContent-Length: " + b.length
                + "\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n").getBytes(UTF8));
        out.write(b);
        out.flush();
    }
}
