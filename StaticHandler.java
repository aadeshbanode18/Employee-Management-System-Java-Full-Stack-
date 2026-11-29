package com.aadesh.ems.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Serves the web pages. Only the files listed here can be requested. */
class StaticHandler implements HttpHandler {
    private static final Map<String, String> TYPES = Map.of(
            "index.html", "text/html; charset=utf-8",
            "styles.css", "text/css; charset=utf-8",
            "api.js", "text/javascript; charset=utf-8",
            "app.js", "text/javascript; charset=utf-8");

    private final Path root;

    StaticHandler(Path root) {
        this.root = root;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String method = exchange.getRequestMethod();
            if (!Http.isLocalHost(exchange)) {
                text(exchange, 403, "Open the application using localhost.");
                return;
            }
            if (!method.equals("GET") && !method.equals("HEAD")) {
                exchange.getResponseHeaders().set("Allow", "GET, HEAD");
                text(exchange, 405, "Method not allowed.");
                return;
            }
            String path = exchange.getRequestURI().getPath();
            String name = path.equals("/") ? "index.html" : path.substring(1);
            String type = TYPES.get(name);
            if (type == null || !Files.isRegularFile(root.resolve(name))) {
                text(exchange, 404, "Not found.");
                return;
            }
            exchange.getResponseHeaders().set("Content-Security-Policy",
                    "default-src 'self'; img-src 'self' data:; frame-ancestors 'none'; form-action 'self'");
            Http.send(exchange, 200, type, Files.readAllBytes(root.resolve(name)));
        }
    }

    private static void text(HttpExchange exchange, int status, String message) throws IOException {
        Http.send(exchange, status, "text/plain; charset=utf-8", message.getBytes(StandardCharsets.UTF_8));
    }
}
