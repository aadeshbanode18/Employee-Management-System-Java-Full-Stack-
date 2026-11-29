package com.aadesh.ems.web;

import com.aadesh.ems.service.EmsService;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** HTTP server that listens on this computer only. */
public class WebServer {
    private final HttpServer server;
    private final ExecutorService executor = Executors.newFixedThreadPool(8);

    /** @param port the port to use, or 0 to pick any free port */
    public WebServer(EmsService service, Path webRoot, int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 0);
        server.createContext("/api/", new ApiHandler(service));
        server.createContext("/", new StaticHandler(webRoot));
        server.setExecutor(executor);
    }

    public void start() {
        server.start();
    }

    public int port() {
        return server.getAddress().getPort();
    }

    public void stop() {
        server.stop(0);
        executor.shutdown();
    }
}
