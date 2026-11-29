package com.aadesh.ems;

import com.aadesh.ems.json.Json;
import com.aadesh.ems.service.ApiException;
import com.aadesh.ems.service.EmsService;
import com.aadesh.ems.store.DataStore;
import com.aadesh.ems.web.WebServer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

/** Tests without any test library. Run with: java Build.java test */
public final class TestRunner {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-15T10:00:00Z"), ZoneOffset.UTC);
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    private interface Test {
        void run(Path dir) throws Exception;
    }

    public static void main(String[] args) throws Exception {
        test("JSON round trip keeps special characters", dir -> {
            String tricky = "quote \" slash \\ newline \n unicode \u0928 emoji \uD83D\uDE00 control \u0001";
            Object back = Json.parse(Json.write(Map.of("v", tricky)));
            equal(tricky, ((Map<?, ?>) back).get("v"));
        });
        test("JSON rejects invalid text", dir -> {
            for (String bad : new String[]{"", "{", "[1,]", "{\"a\":1,}", "{a:1}", "01", "1.", "tru", "\"abc",
                    "{} x", "\"\\x\"", "\"\\u12\"", "1e9999999999", "[".repeat(100)}) {
                try {
                    Json.parse(bad);
                    throw new AssertionError("accepted: " + bad);
                } catch (IllegalArgumentException expected) {
                    // correct
                }
            }
        });
        test("employee can be created, read, updated and deleted", dir -> {
            EmsService s = service(dir);
            Map<String, Object> created = s.createEmployee(employee("a@example.com"));
            equal(1L, created.get("id"));
            Map<String, Object> change = employee("a@example.com");
            change.put("jobTitle", "Lead");
            equal("Lead", s.updateEmployee(1, change).get("jobTitle"));
            equal("Lead", s.getEmployee(1).get("jobTitle"));
            s.deleteEmployee(1);
            status(404, () -> s.getEmployee(1));
            status(404, () -> s.deleteEmployee(1));
            status(404, () -> s.updateEmployee(1, employee("a@example.com")));
            equal(2L, s.createEmployee(employee("a@example.com")).get("id"));
        });
        test("every employee field is validated", dir -> {
            EmsService s = service(dir);
            try {
                s.createEmployee(Map.of());
                throw new AssertionError("empty input accepted");
            } catch (ApiException e) {
                equal(400, e.status());
                equal(8, e.fields().size());
            }
            Object[][] bad = {
                    {"firstName", "  "}, {"firstName", "x".repeat(51)}, {"lastName", "a\nb"}, {"lastName", new BigDecimal(5)},
                    {"email", "not-an-email"}, {"email", "a@b"}, {"department", "LEGAL"}, {"jobTitle", ""},
                    {"salary", new BigDecimal(-1)}, {"salary", new BigDecimal("10.5")}, {"salary", "100"},
                    {"salary", new BigDecimal("100000001")}, {"salary", new BigDecimal("1e999999")},
                    {"salary", new BigDecimal("1e-999999")}, {"joiningDate", "2026-02-30"},
                    {"joiningDate", "15-06-2026"}, {"joiningDate", "1969-12-31"}, {"joiningDate", "2027-06-16"},
                    {"status", "active"}};
            for (Object[] pair : bad) {
                Map<String, Object> input = employee("v@example.com");
                input.put((String) pair[0], pair[1]);
                try {
                    s.createEmployee(input);
                    throw new AssertionError("accepted " + pair[0] + "=" + pair[1]);
                } catch (ApiException e) {
                    equal(java.util.Set.of(pair[0]), e.fields().keySet());
                }
            }
            equal(0, s.listEmployees(null, null, null).size());
            Map<String, Object> edge = employee("edge@example.com");
            edge.put("salary", new BigDecimal("100000000"));
            edge.put("joiningDate", "2027-06-15");
            edge.put("firstName", "  Padded  ");
            equal("Padded", s.createEmployee(edge).get("firstName"));
        });
        test("email must be unique, ignoring case", dir -> {
            EmsService s = service(dir);
            s.createEmployee(employee("a@example.com"));
            s.createEmployee(employee("b@example.com"));
            status(409, () -> s.createEmployee(employee("A@Example.com")));
            status(409, () -> s.updateEmployee(2, employee("a@example.com")));
            s.updateEmployee(1, employee("A@example.com"));
        });
        test("search and filters", dir -> {
            EmsService s = service(dir);
            Map<String, Object> zoya = employee("z@example.com");
            zoya.put("firstName", "Zoya");
            zoya.put("department", "HR");
            s.createEmployee(zoya);
            Map<String, Object> amit = employee("am@example.com");
            amit.put("firstName", "Amit");
            amit.put("status", "INACTIVE");
            s.createEmployee(amit);
            equal("Amit", s.listEmployees(null, null, null).get(0).get("firstName"));
            equal(1, s.listEmployees("ZOY", null, null).size());
            equal(1, s.listEmployees("am@ex", "", "").size());
            equal(1, s.listEmployees(null, "HR", null).size());
            equal(1, s.listEmployees(null, null, "INACTIVE").size());
            equal(0, s.listEmployees("zoya", "HR", "INACTIVE").size());
            status(400, () -> s.listEmployees(null, "NOPE", null));
        });
        test("leave rules", dir -> {
            EmsService s = service(dir);
            s.createEmployee(employee("a@example.com"));
            equal(3L, s.createLeave(leave(1, "2026-07-01", "2026-07-03")).get("days"));
            status(409, () -> s.createLeave(leave(1, "2026-07-03", "2026-07-05")));
            status(409, () -> s.createLeave(leave(1, "2026-06-30", "2026-07-01")));
            s.createLeave(leave(1, "2026-07-04", "2026-07-04"));
            status(400, () -> s.createLeave(leave(99, "2026-08-01", "2026-08-02")));
            status(400, () -> s.createLeave(leave(1, "2026-08-02", "2026-08-01")));
            status(400, () -> s.createLeave(leave(1, "2026-08-01", "2026-09-30")));
            s.createLeave(leave(1, "2026-08-01", "2026-09-29"));
            status(400, () -> s.decideLeave(1, Map.of("status", "PENDING")));
            status(404, () -> s.decideLeave(99, Map.of("status", "APPROVED")));
            equal("REJECTED", s.decideLeave(1, Map.of("status", "REJECTED")).get("status"));
            status(409, () -> s.decideLeave(1, Map.of("status", "APPROVED")));
            s.createLeave(leave(1, "2026-07-01", "2026-07-02"));
        });
        test("inactive employees cannot request or receive leave", dir -> {
            EmsService s = service(dir);
            s.createEmployee(employee("a@example.com"));
            s.createLeave(leave(1, "2026-06-15", "2026-06-15"));
            Map<String, Object> inactive = employee("a@example.com");
            inactive.put("status", "INACTIVE");
            s.updateEmployee(1, inactive);
            status(400, () -> s.createLeave(leave(1, "2026-07-01", "2026-07-01")));
            status(409, () -> s.decideLeave(1, Map.of("status", "APPROVED")));
            s.decideLeave(1, Map.of("status", "REJECTED"));
        });
        test("dashboard counts and delete removes leave", dir -> {
            EmsService s = service(dir);
            s.createEmployee(employee("a@example.com"));
            s.createLeave(leave(1, "2026-06-14", "2026-06-16"));
            equal(1L, s.dashboard().get("pendingLeaves"));
            equal(0L, s.dashboard().get("onLeaveToday"));
            s.decideLeave(1, Map.of("status", "APPROVED"));
            equal(1L, s.dashboard().get("onLeaveToday"));
            equal(0L, s.dashboard().get("pendingLeaves"));
            s.deleteEmployee(1);
            equal(0, s.listLeaves(null).size());
            equal(0, s.dashboard().get("totalEmployees"));
        });
        test("data survives a restart", dir -> {
            EmsService first = service(dir);
            first.addSampleData();
            first.deleteEmployee(4);
            EmsService second = service(dir);
            equal(first.listEmployees(null, null, null), second.listEmployees(null, null, null));
            equal(first.listLeaves(null), second.listLeaves(null));
            equal(5L, second.createEmployee(employee("new@example.com")).get("id"));
        });
        test("a damaged data file is reported and left untouched", dir -> {
            Path file = dir.resolve("data.json");
            for (String bad : new String[]{"", "not json", "{}", "[]",
                    "{\"employees\":[],\"leaves\":[{\"id\":1,\"employeeId\":9}],\"nextEmployeeId\":1,\"nextLeaveId\":2}"}) {
                Files.writeString(file, bad);
                try {
                    service(dir);
                    throw new AssertionError("loaded: " + bad);
                } catch (IllegalStateException expected) {
                    equal(bad, Files.readString(file));
                }
            }
        });
        test("a failed save changes nothing", dir -> {
            Path blocker = dir.resolve("folder");
            EmsService s = new EmsService(new DataStore(blocker.resolve("data.json")), CLOCK);
            Files.writeString(blocker, "a file where the folder should be");
            try {
                s.createEmployee(employee("a@example.com"));
                throw new AssertionError("save should fail");
            } catch (UncheckedIOException expected) {
                equal(0, s.listEmployees(null, null, null).size());
            }
        });
        test("parallel requests cannot duplicate an email", dir -> {
            EmsService s = service(dir);
            var pool = Executors.newFixedThreadPool(8);
            List<Callable<Boolean>> jobs = new ArrayList<>();
            for (int i = 0; i < 24; i++) {
                jobs.add(() -> {
                    try {
                        s.createEmployee(employee("same@example.com"));
                        return true;
                    } catch (ApiException e) {
                        return false;
                    }
                });
            }
            long wins = 0;
            for (var result : pool.invokeAll(jobs)) {
                wins += result.get() ? 1 : 0;
            }
            pool.shutdown();
            equal(1L, wins);
        });
        test("REST API over HTTP", dir -> {
            WebServer server = new WebServer(service(dir), Path.of("docs"), 0);
            server.start();
            try {
                String base = "http://localhost:" + server.port();
                String person = Json.write(employee("api@example.com"));
                equal(200, call(base, "GET", "/api/dashboard", null).statusCode());
                var created = call(base, "POST", "/api/employees", person);
                equal(201, created.statusCode());
                check(created.body().contains("\"id\":1"), created.body());
                equal(409, call(base, "POST", "/api/employees", person).statusCode());
                var invalid = call(base, "POST", "/api/employees", "{}");
                equal(400, invalid.statusCode());
                check(invalid.body().contains("\"firstName\""), invalid.body());
                equal(400, call(base, "POST", "/api/employees", "{oops").statusCode());
                equal(400, call(base, "POST", "/api/employees", "[]").statusCode());
                equal(413, call(base, "POST", "/api/employees", "\"" + "x".repeat(100_001) + "\"").statusCode());
                equal(200, call(base, "GET", "/api/employees/1", null).statusCode());
                check(call(base, "GET", "/api/employees?q=api%40example&department=ENGINEERING", null)
                        .body().contains("api@example.com"), "search");
                equal(400, call(base, "GET", "/api/employees?status=NOPE", null).statusCode());
                equal(200, call(base, "PUT", "/api/employees/1", person).statusCode());
                var leave = call(base, "POST", "/api/leaves", Json.write(leave(1, "2026-07-01", "2026-07-02")));
                equal(201, leave.statusCode());
                equal(200, call(base, "PATCH", "/api/leaves/1", "{\"status\":\"APPROVED\"}").statusCode());
                equal(409, call(base, "PATCH", "/api/leaves/1", "{\"status\":\"REJECTED\"}").statusCode());
                check(call(base, "GET", "/api/leaves?status=APPROVED", null).body().contains("\"days\":2"), "list");
                equal(204, call(base, "DELETE", "/api/employees/1", null).statusCode());
                equal(404, call(base, "GET", "/api/employees/1", null).statusCode());
                equal(404, call(base, "GET", "/api/unknown", null).statusCode());
                equal(404, call(base, "GET", "/api/employees/abc", null).statusCode());
                equal(405, call(base, "PATCH", "/api/employees", "{}").statusCode());
                equal(405, call(base, "DELETE", "/api/leaves/1", null).statusCode());
                var form = HttpRequest.newBuilder(URI.create(base + "/api/employees"))
                        .header("Content-Type", "text/plain")
                        .POST(HttpRequest.BodyPublishers.ofString(person)).build();
                equal(415, HttpClient.newHttpClient().send(form, HttpResponse.BodyHandlers.ofString()).statusCode());

                check(call(base, "GET", "/", null).body().contains("<title>"), "home page");
                for (String file : new String[]{"/styles.css", "/api.js", "/app.js"}) {
                    equal(200, call(base, "GET", file, null).statusCode());
                }
                equal(404, call(base, "GET", "/../README.md", null).statusCode());
                equal(404, call(base, "GET", "/%2e%2e/README.md", null).statusCode());
                equal(405, call(base, "POST", "/", "{}").statusCode());
                check(raw(server.port(), "evil.example").startsWith("HTTP/1.1 403"), "foreign host blocked");
                check(raw(server.port(), "localhost").startsWith("HTTP/1.1 200"), "local host allowed");
            } finally {
                server.stop();
            }
        });

        System.out.println();
        System.out.println(passed + " passed, " + failures.size() + " failed");
        System.exit(failures.isEmpty() ? 0 : 1);
    }

    private static void test(String name, Test test) throws IOException {
        Path dir = Files.createTempDirectory("ems-test");
        try {
            test.run(dir);
            passed++;
            System.out.println("PASS  " + name);
        } catch (Exception | AssertionError e) {
            failures.add(name);
            System.out.println("FAIL  " + name + ": " + e);
        } finally {
            try (Stream<Path> files = Files.walk(dir)) {
                files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
    }

    private static EmsService service(Path dir) {
        return new EmsService(new DataStore(dir.resolve("data.json")), CLOCK);
    }

    private static Map<String, Object> employee(String email) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("firstName", "Test");
        m.put("lastName", "Person");
        m.put("email", email);
        m.put("department", "ENGINEERING");
        m.put("jobTitle", "Developer");
        m.put("salary", new BigDecimal(500000));
        m.put("joiningDate", "2025-01-10");
        m.put("status", "ACTIVE");
        return m;
    }

    private static Map<String, Object> leave(long employeeId, String start, String end) {
        return new LinkedHashMap<>(Map.of("employeeId", BigDecimal.valueOf(employeeId), "type", "CASUAL",
                "startDate", start, "endDate", end, "reason", "Family function"));
    }

    private static HttpResponse<String> call(String base, String method, String path, String body) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(base + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
        if (body != null) {
            request.header("Content-Type", "application/json");
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    /** Sends a request with a chosen Host header, which HttpClient does not allow. */
    private static String raw(int port, String host) throws IOException {
        try (var socket = new java.net.Socket("127.0.0.1", port)) {
            socket.getOutputStream().write(("GET /api/dashboard HTTP/1.1\r\nHost: " + host
                    + "\r\nConnection: close\r\n\r\n").getBytes());
            socket.setSoTimeout(5000);
            return new java.io.BufferedReader(new java.io.InputStreamReader(socket.getInputStream())).readLine();
        }
    }

    private static void status(int expected, Runnable action) {
        try {
            action.run();
        } catch (ApiException e) {
            equal(expected, e.status());
            return;
        }
        throw new AssertionError("expected status " + expected);
    }

    private static void equal(Object expected, Object actual) {
        check(java.util.Objects.equals(expected, actual), "expected " + expected + " but was " + actual);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
