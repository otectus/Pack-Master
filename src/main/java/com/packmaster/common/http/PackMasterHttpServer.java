package com.packmaster.common.http;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.packmaster.PackMaster;
import com.packmaster.common.analysis.GameDataIndex;
import com.packmaster.common.analysis.SearchEngine;
import com.packmaster.common.config.PackMasterConfig;
import com.packmaster.common.diff.*;
import com.packmaster.common.dump.DatasetRegistry;
import com.packmaster.common.dump.PackIdGenerator;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Lightweight HTTP API using JDK's built-in HttpServer.
 * Localhost-only by default with optional bearer token auth.
 */
public class PackMasterHttpServer {

    private static final int MAX_SEARCH_LIMIT = 500;
    private static final int DEFAULT_SEARCH_LIMIT = 50;

    private static HttpServer server;
    private static ExecutorService executor;
    private static MinecraftServer mcServer;
    private static String authToken;

    public static void start(MinecraftServer minecraft, int port) {
        if (!PackMasterConfig.ALLOW_HTTP_API.get()) return;

        mcServer = minecraft;
        authToken = null;

        // Generate auth token if required. Fail-closed: if generation somehow fails, do not start.
        if (PackMasterConfig.TOKEN_REQUIRED.get()) {
            authToken = UUID.randomUUID().toString().replace("-", "");
            if (authToken == null || authToken.isBlank()) {
                PackMaster.LOGGER.error("Pack Master HTTP API refused to start: token generation failed while TOKEN_REQUIRED=true");
                return;
            }
            PackMaster.LOGGER.info("Pack Master HTTP API auth token: {}", authToken);
            PackMaster.LOGGER.info("Use header: Authorization: Bearer {}", authToken);
        }

        try {
            InetSocketAddress addr = PackMasterConfig.LOCALHOST_ONLY.get()
                    ? new InetSocketAddress("127.0.0.1", port)
                    : new InetSocketAddress(port);
            server = HttpServer.create(addr, 0);
            executor = Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "PackMasterHttp");
                t.setDaemon(true);
                return t;
            });
            server.setExecutor(executor);

            // Register endpoints
            server.createContext("/api/v1/status", PackMasterHttpServer::handleStatus);
            server.createContext("/api/v1/datasets", PackMasterHttpServer::handleDatasets);
            server.createContext("/api/v1/runs", PackMasterHttpServer::handleRuns);
            server.createContext("/api/v1/search", PackMasterHttpServer::handleSearch);

            server.start();
            PackMaster.LOGGER.info("Pack Master HTTP API started on port {}", port);
        } catch (IOException e) {
            PackMaster.LOGGER.error("Failed to start HTTP API on port {}", port, e);
        }
    }

    public static void stop() {
        if (server != null) {
            server.stop(1);
            server = null;
            authToken = null;
            if (executor != null) {
                executor.shutdownNow();
                try {
                    if (!executor.awaitTermination(2, TimeUnit.SECONDS)) {
                        PackMaster.LOGGER.warn("HTTP executor did not terminate within 2s");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                executor = null;
            }
            PackMaster.LOGGER.info("Pack Master HTTP API stopped");
        }
    }

    // --- Handlers ---

    private static void handleStatus(HttpExchange exchange) throws IOException {
        if (!checkAuth(exchange)) return;
        if (!checkMethod(exchange, "GET")) return;

        JsonObject json = new JsonObject();
        json.addProperty("status", "ok");
        json.addProperty("mod_version", PackIdGenerator.getPackMasterVersion());
        json.addProperty("mc_version", PackIdGenerator.getMinecraftVersion());
        json.addProperty("forge_version", PackIdGenerator.getForgeVersion());
        json.addProperty("pack_id", PackIdGenerator.generate());
        json.addProperty("dataset_count", DatasetRegistry.getDatasetIds().size());

        sendJson(exchange, 200, json);
    }

    private static void handleDatasets(HttpExchange exchange) throws IOException {
        if (!checkAuth(exchange)) return;
        if (!checkMethod(exchange, "GET")) return;

        JsonArray datasets = new JsonArray();
        for (var dumper : DatasetRegistry.getAll()) {
            JsonObject ds = new JsonObject();
            ds.addProperty("id", dumper.getDatasetId());
            ds.addProperty("description", dumper.getDescription());
            ds.addProperty("requires_world", dumper.requiresWorldContext());
            JsonArray filters = new JsonArray();
            dumper.getSupportedFilters().forEach(filters::add);
            ds.add("supported_filters", filters);
            datasets.add(ds);
        }

        JsonObject json = new JsonObject();
        json.addProperty("count", datasets.size());
        json.add("datasets", datasets);

        sendJson(exchange, 200, json);
    }

    private static void handleRuns(HttpExchange exchange) throws IOException {
        if (!checkAuth(exchange)) return;
        if (!checkMethod(exchange, "GET")) return;

        Path outputRoot = getOutputRoot();
        String packId = PackIdGenerator.generate();
        List<RunDiscovery.RunInfo> runs = RunDiscovery.findRuns(outputRoot, packId);

        JsonArray runsArr = new JsonArray();
        for (var run : runs) {
            JsonObject r = new JsonObject();
            r.addProperty("run_id", run.runId());
            r.addProperty("timestamp", run.timestamp());
            r.addProperty("dataset_count", run.datasetCount());
            r.addProperty("total_entries", run.totalEntries());
            runsArr.add(r);
        }

        JsonObject json = new JsonObject();
        json.addProperty("pack_id", packId);
        json.addProperty("count", runs.size());
        json.add("runs", runsArr);

        sendJson(exchange, 200, json);
    }

    private static void handleSearch(HttpExchange exchange) throws IOException {
        if (!checkAuth(exchange)) return;
        if (!checkMethod(exchange, "GET")) return;

        Map<String, String> params = parseQueryParams(exchange.getRequestURI());
        String query = params.getOrDefault("q", "");
        if (query.isEmpty()) {
            sendError(exchange, 400, "Missing 'q' parameter");
            return;
        }

        int limit = DEFAULT_SEARCH_LIMIT;
        try {
            limit = Integer.parseInt(params.getOrDefault("limit", String.valueOf(DEFAULT_SEARCH_LIMIT)));
        } catch (Exception ignored) {}
        if (limit < 1) limit = 1;
        if (limit > MAX_SEARCH_LIMIT) limit = MAX_SEARCH_LIMIT;

        GameDataIndex index = GameDataIndex.get(mcServer);
        boolean isRegex = "true".equals(params.get("regex"));
        String dataset = params.get("dataset");
        String namespace = params.get("namespace");

        List<SearchEngine.SearchResult> results = SearchEngine.search(
                index, query, isRegex, dataset, namespace, limit);

        JsonArray arr = new JsonArray();
        for (var r : results) {
            JsonObject obj = new JsonObject();
            obj.addProperty("id", r.id().toString());
            obj.addProperty("display_name", r.displayName());
            obj.addProperty("type", r.datasetType());
            arr.add(obj);
        }

        JsonObject json = new JsonObject();
        json.addProperty("query", query);
        json.addProperty("count", results.size());
        json.add("results", arr);

        sendJson(exchange, 200, json);
    }

    // --- Utilities ---

    private static boolean checkAuth(HttpExchange exchange) throws IOException {
        if (!PackMasterConfig.TOKEN_REQUIRED.get()) return true;

        // Fail-closed: TOKEN_REQUIRED is on but no token was generated — reject all requests.
        if (authToken == null) {
            sendError(exchange, 503, "Server misconfigured: auth token not available");
            return false;
        }

        String authHeader = exchange.getRequestHeaders().getFirst("Authorization");
        if (authHeader == null) {
            sendError(exchange, 401, "Unauthorized. Provide header: Authorization: Bearer <token>");
            return false;
        }
        byte[] expected = ("Bearer " + authToken).getBytes(StandardCharsets.UTF_8);
        byte[] actual = authHeader.getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, actual)) {
            sendError(exchange, 401, "Unauthorized. Provide header: Authorization: Bearer <token>");
            return false;
        }
        return true;
    }

    private static boolean checkMethod(HttpExchange exchange, String expected) throws IOException {
        if (!exchange.getRequestMethod().equalsIgnoreCase(expected)) {
            sendError(exchange, 405, "Method not allowed");
            return false;
        }
        return true;
    }

    private static void sendJson(HttpExchange exchange, int status, JsonObject json) throws IOException {
        byte[] body = json.toString().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        // Only allow CORS from localhost when localhost-only mode is active
        if (PackMasterConfig.LOCALHOST_ONLY.get()) {
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "http://localhost");
        } else {
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        }
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(body);
        }
    }

    private static void sendError(HttpExchange exchange, int status, String message) throws IOException {
        JsonObject error = new JsonObject();
        error.addProperty("error", message);
        sendJson(exchange, status, error);
    }

    private static Map<String, String> parseQueryParams(URI uri) {
        Map<String, String> params = new LinkedHashMap<>();
        String query = uri.getQuery();
        if (query == null) return params;
        for (String pair : query.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2) {
                params.put(kv[0], java.net.URLDecoder.decode(kv[1], StandardCharsets.UTF_8));
            }
        }
        return params;
    }

    private static Path getOutputRoot() {
        return mcServer.getServerDirectory().toPath()
                .resolve(PackMasterConfig.OUTPUT_ROOT.get());
    }
}
