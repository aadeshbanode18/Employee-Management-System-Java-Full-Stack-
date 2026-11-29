package com.aadesh.ems.web;

import com.aadesh.ems.json.Json;
import com.aadesh.ems.service.ApiException;
import com.aadesh.ems.service.EmsService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The REST API under /api/. */
class ApiHandler implements HttpHandler {
    private static final int MAX_BODY_BYTES = 100_000;
    private static final Pattern ROUTE = Pattern.compile("/api/(employees|leaves|dashboard)(?:/(\\d{1,18}))?");

    private final EmsService service;

    ApiHandler(EmsService service) {
        this.service = service;
    }

    private record Response(int status, Object body) {
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            Response response;
            try {
                response = route(exchange);
            } catch (ApiException e) {
                Map<String, Object> error = new LinkedHashMap<>();
                error.put("message", e.getMessage());
                error.put("fields", e.fields());
                response = new Response(e.status(), error);
            } catch (RuntimeException e) {
                e.printStackTrace();
                response = new Response(500, Map.of("message", "Something went wrong on the server."));
            }
            byte[] body = response.status() == 204 ? null
                    : Json.write(response.body()).getBytes(StandardCharsets.UTF_8);
            Http.send(exchange, response.status(),
                    body == null ? null : "application/json; charset=utf-8", body);
        }
    }

    private Response route(HttpExchange exchange) throws IOException {
        if (!Http.isLocalHost(exchange)) {
            throw new ApiException(403, "Open the application using localhost.");
        }
        Matcher match = ROUTE.matcher(exchange.getRequestURI().getPath());
        if (!match.matches()) {
            throw new ApiException(404, "Not found.");
        }
        String resource = match.group(1);
        Long id = match.group(2) == null ? null : Long.valueOf(match.group(2));
        String method = exchange.getRequestMethod();
        Map<String, String> query = query(exchange.getRequestURI().getRawQuery());

        if (resource.equals("dashboard")) {
            if (id != null) {
                throw new ApiException(404, "Not found.");
            }
            if (method.equals("GET")) {
                return new Response(200, service.dashboard());
            }
            return notAllowed(exchange, "GET");
        }
        if (resource.equals("employees")) {
            if (id == null) {
                return switch (method) {
                    case "GET" -> new Response(200, service.listEmployees(
                            query.get("q"), query.get("department"), query.get("status")));
                    case "POST" -> new Response(201, service.createEmployee(body(exchange)));
                    default -> notAllowed(exchange, "GET, POST");
                };
            }
            return switch (method) {
                case "GET" -> new Response(200, service.getEmployee(id));
                case "PUT" -> new Response(200, service.updateEmployee(id, body(exchange)));
                case "DELETE" -> {
                    service.deleteEmployee(id);
                    yield new Response(204, null);
                }
                default -> notAllowed(exchange, "GET, PUT, DELETE");
            };
        }
        if (id == null) {
            return switch (method) {
                case "GET" -> new Response(200, service.listLeaves(query.get("status")));
                case "POST" -> new Response(201, service.createLeave(body(exchange)));
                default -> notAllowed(exchange, "GET, POST");
            };
        }
        if (method.equals("PATCH")) {
            return new Response(200, service.decideLeave(id, body(exchange)));
        }
        return notAllowed(exchange, "PATCH");
    }

    private static Response notAllowed(HttpExchange exchange, String allowed) {
        exchange.getResponseHeaders().set("Allow", allowed);
        return new Response(405, Map.of("message", "Method not allowed."));
    }

    private static Map<?, ?> body(HttpExchange exchange) throws IOException {
        // Requiring JSON means a plain HTML form on another website cannot change data.
        String type = exchange.getRequestHeaders().getFirst("Content-Type");
        if (type == null || !type.toLowerCase(Locale.ROOT).startsWith("application/json")) {
            throw new ApiException(415, "Send the request as application/json.");
        }
        byte[] bytes;
        try (InputStream in = exchange.getRequestBody()) {
            bytes = in.readNBytes(MAX_BODY_BYTES + 1);
        }
        if (bytes.length > MAX_BODY_BYTES) {
            throw new ApiException(413, "The request is too large.");
        }
        Object value;
        try {
            value = Json.parse(new String(bytes, StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            throw new ApiException(400, "The request is not valid JSON.");
        }
        if (value instanceof Map<?, ?> map) {
            return map;
        }
        throw new ApiException(400, "The request must be a JSON object.");
    }

    private static Map<String, String> query(String raw) {
        Map<String, String> result = new HashMap<>();
        if (raw == null) {
            return result;
        }
        for (String pair : raw.split("&")) {
            String[] parts = pair.split("=", 2);
            try {
                result.put(URLDecoder.decode(parts[0], StandardCharsets.UTF_8),
                        parts.length > 1 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "");
            } catch (IllegalArgumentException e) {
                throw new ApiException(400, "The address contains an invalid query.");
            }
        }
        return result;
    }
}
