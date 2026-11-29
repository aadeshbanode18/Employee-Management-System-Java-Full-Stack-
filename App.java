package com.aadesh.ems;

import com.aadesh.ems.service.EmsService;
import com.aadesh.ems.store.DataStore;
import com.aadesh.ems.web.WebServer;

import java.io.IOException;
import java.net.BindException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;

/** Entry point. Usage: App [port] [data-file] [web-folder] */
public final class App {
    private App() {
    }

    public static void main(String[] args) throws IOException {
        int port = parsePort(args.length > 0 ? args[0] : "8080");
        Path dataFile = Path.of(args.length > 1 ? args[1] : "data/ems-data.json");
        Path webRoot = Path.of(args.length > 2 ? args[2] : "docs");
        if (!Files.isRegularFile(webRoot.resolve("index.html"))) {
            fail("Web folder not found: " + webRoot.toAbsolutePath() + ". Run this from the project folder.");
        }
        try {
            boolean firstRun = Files.notExists(dataFile);
            EmsService service = new EmsService(new DataStore(dataFile), Clock.systemDefaultZone());
            if (firstRun) {
                service.addSampleData();
            }
            WebServer server = new WebServer(service, webRoot, port);
            server.start();
            Runtime.getRuntime().addShutdownHook(new Thread(server::stop));
            System.out.println("Employee Management System is running.");
            System.out.println("Open http://localhost:" + server.port() + " in your browser.");
            System.out.println("Data file: " + dataFile.toAbsolutePath());
            System.out.println("Press Ctrl+C to stop.");
        } catch (BindException e) {
            fail("Port " + port + " is already in use. Try another one, for example: java Build.java run 9090");
        } catch (IllegalStateException e) {
            fail(e.getMessage());
        }
    }

    private static int parsePort(String text) {
        try {
            int port = Integer.parseInt(text);
            if (port >= 1 && port <= 65535) {
                return port;
            }
        } catch (NumberFormatException ignored) {
            // reported below
        }
        fail("Port must be a number from 1 to 65535, but was: " + text);
        return 0;
    }

    private static void fail(String message) {
        System.err.println(message);
        System.exit(1);
    }
}
