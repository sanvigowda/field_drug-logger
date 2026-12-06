package com.fielddruglogger;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * A stand-in for the Python CV service, for backend tests: a tiny HTTP server
 * on a free local port. Tests switch it between UP (answers with a chosen
 * result), DOWN (503) and REJECT (422), and can read what it was sent.
 */
public final class FakeCvService {

    public enum Mode { UP, DOWN, REJECT }

    public static final String POSITIVE = """
            {"card_id":"FDL-CARD-1","card_version":1,"card_detected":true,"markers_found":[0,1,2,3],
             "calibration_residual_dE":0.56,"calibration_max_dE":1.52,
             "roi_lab":[30.12,40.5,-38.25],"corrected_hex":"#5B2B86",
             "distances":[{"result":"POSITIVE","class":"DEMO-PURPLE","dE":0.19},{"result":"NEGATIVE","dE":70.52}],
             "panels":null,"result":"POSITIVE","class":"DEMO-PURPLE","confidence":0.99,"reason_code":null}""";

    private final HttpServer server;
    private volatile Mode mode = Mode.UP;
    private volatile String response = POSITIVE;
    private volatile String lastRequest;
    private final AtomicInteger calls = new AtomicInteger();

    public FakeCvService() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.createContext("/analyze", this::handle);
        server.start();
    }

    public String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public void reset() {
        mode = Mode.UP;
        response = POSITIVE;
        lastRequest = null;
        calls.set(0);
    }

    public void mode(Mode m) {
        mode = m;
    }

    public void respondWith(String json) {
        response = json;
    }

    public String lastRequest() {
        return lastRequest;
    }

    public int calls() {
        return calls.get();
    }

    private void handle(HttpExchange ex) throws IOException {
        calls.incrementAndGet();
        lastRequest = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        switch (mode) {
            case UP -> send(ex, 200, response);
            case DOWN -> send(ex, 503, "{\"detail\":\"service unavailable\"}");
            case REJECT -> send(ex, 422, "{\"detail\":\"STRIP mode needs roi_hint\"}");
        }
    }

    private static void send(HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }
}
