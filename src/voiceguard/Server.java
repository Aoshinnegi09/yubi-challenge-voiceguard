package voiceguard;

import com.sun.net.httpserver.*;
import java.io.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.Executors;

/** REST API and reviewer page on the JDK's built-in HTTP server. No authentication: bind to localhost. */
public final class Server implements AutoCloseable {
    private static final int MAX_BODY = 200_000;
    private final HttpServer http;
    private final Pipeline pipeline;

    public Server(Pipeline pipeline, String host, int port) throws IOException {
        this.pipeline = pipeline;
        http = HttpServer.create(new InetSocketAddress(host, port), 128);
        http.createContext("/", this::handle);
        http.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        http.start();
    }

    public int port() { return http.getAddress().getPort(); }

    private void handle(HttpExchange x) throws IOException {
        try (x) {
            String path = x.getRequestURI().getPath(), method = x.getRequestMethod();
            if (method.equals("POST") && path.equals("/calls")) submit(x);
            else if (method.equals("POST") && path.matches("/agents/[A-Za-z0-9_.-]+/release")) {
                pipeline.release(path.split("/")[2]);
                json(x, 200, Json.obj("released", true));
            } else if (!method.equals("GET")) json(x, 405, error("method not allowed"));
            else if (path.startsWith("/verdicts/")) {
                var v = pipeline.verdict(path.substring(10));
                if (v.isPresent()) json(x, 200, v.get().toJson());
                else json(x, pipeline.verdictFuture(path.substring(10)) != null ? 202 : 404, error("no verdict yet or unknown call"));
            } else if (path.equals("/review")) json(x, 200, queue(Verdict.HUMAN_REVIEW).stream().map(Verdict.Result::toJson).toList());
            else if (path.equals("/metrics")) json(x, 200, pipeline.metrics());
            else if (path.equals("/health")) json(x, pipeline.healthy() ? 200 : 503, Json.obj("healthy", pipeline.healthy()));
            else if (path.equals("/")) send(x, 200, "text/html; charset=utf-8", Dashboard.render(pipeline.metrics(), queue(Verdict.HUMAN_REVIEW), queue(Verdict.VIOLATION)));
            else json(x, 404, error("not found"));
        } catch (RuntimeException e) {
            System.err.println("request failed error=" + e.getClass().getSimpleName());
            json(x, 503, error("unavailable"));
        }
    }

    private List<Verdict.Result> queue(Verdict v) {
        return pipeline.results().stream().filter(r -> r.verdict() == v).sorted(Comparator.comparing(Verdict.Result::callId)).limit(100).toList();
    }

    private void submit(HttpExchange x) throws IOException {
        byte[] body = x.getRequestBody().readNBytes(MAX_BODY + 1);
        if (body.length > MAX_BODY) {
            // Drain a bounded remainder: closing with unread bytes resets the connection and loses the 413.
            byte[] sink = new byte[8192];
            for (long left = 10_000_000, n; left > 0 && (n = x.getRequestBody().read(sink)) >= 0; left -= n) {}
            json(x, 413, error("payload too large"));
            return;
        }
        try {
            Call call = Call.fromJson(new String(body, StandardCharsets.UTF_8));
            Pipeline.Status s = pipeline.submit(call, 200);
            int code = switch (s) { case ACCEPTED -> 202; case DUPLICATE -> 200; case CONFLICT -> 409; case BUSY -> 429; };
            json(x, code, Json.obj("call_id", call.callId(), "status", s.name()));
        } catch (Call.InvalidCall e) {
            json(x, 400, error(e.getMessage()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            json(x, 503, error("interrupted"));
        }
    }

    private static Map<String, Object> error(String m) { return Json.obj("error", m); }
    private static void json(HttpExchange x, int code, Object body) throws IOException { send(x, code, "application/json", Json.write(body)); }

    private static void send(HttpExchange x, int code, String type, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().set("Content-Type", type);
        x.getResponseHeaders().set("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'");
        x.sendResponseHeaders(code, b.length);
        x.getResponseBody().write(b);
    }

    @Override public void close() { http.stop(0); }
}
