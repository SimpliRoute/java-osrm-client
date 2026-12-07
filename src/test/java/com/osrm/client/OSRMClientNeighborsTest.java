package com.osrm.client;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class OSRMClientNeighborsTest {

  private static final List<GeoLocation> LOCATIONS = Arrays.asList(
      new GeoLocation(-33.4, -70.6), new GeoLocation(-33.5, -70.7), new GeoLocation(-33.6, -70.8));

  private HttpServer server;
  private String uri;
  private final AtomicReference<String> path = new AtomicReference<>();
  private final AtomicReference<String> body = new AtomicReference<>();
  private final AtomicReference<String> authorization = new AtomicReference<>();
  private final AtomicReference<String> contentType = new AtomicReference<>();
  private volatile int status = 200;
  private volatile String responseBody = "";

  @Before
  public void startServer() throws Exception {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/", exchange -> {
      path.set(exchange.getRequestURI().getPath());
      authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
      contentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
      body.set(readAll(exchange.getRequestBody()));
      byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
      exchange.sendResponseHeaders(status, bytes.length);
      try (OutputStream os = exchange.getResponseBody()) {
        os.write(bytes);
      }
    });
    server.start();
    uri = "http://127.0.0.1:" + server.getAddress().getPort();
  }

  @After
  public void stopServer() {
    server.stop(0);
  }

  @Test
  public void postsJsonBodyWithOptionsMergedAtTopLevel() throws Exception {
    responseBody = "{\"neighbors\":[[1],[0],[]],\"durations\":[[10],[12],[]]}";

    new OSRMClient(uri).getNeighbors(LOCATIONS, 10, 2.0, "CL", "secret", "car",
        "{\"start_time\":\"2026-12-07T08:00:00\",\"regression\":false}");

    assertEquals("/table/neighbors/car", path.get());
    assertEquals("secret", authorization.get());
    assertTrue(contentType.get().startsWith("application/json"));
    JsonObject json = new JsonParser().parse(body.get()).getAsJsonObject();
    assertEquals(3, json.getAsJsonArray("locations").size());
    assertEquals("-33.4,-70.6", json.getAsJsonArray("locations").get(0).getAsString());
    assertEquals(10, json.get("k").getAsInt());
    assertEquals("CL", json.get("country").getAsString());
    assertEquals("2.0", json.get("speedRate").getAsString());
    assertEquals("2026-12-07T08:00:00", json.get("start_time").getAsString());
    assertEquals(false, json.get("regression").getAsBoolean());
  }

  @Test
  public void invalidOrMissingOptionsAreIgnored() throws Exception {
    responseBody = "{\"neighbors\":[],\"durations\":[]}";

    new OSRMClient(uri).getNeighbors(LOCATIONS, 5, 1.0, "PE", "t", "car", "not json");
    JsonObject json = new JsonParser().parse(body.get()).getAsJsonObject();
    assertEquals(4, json.entrySet().size());

    new OSRMClient(uri).getNeighbors(LOCATIONS, 5, 1.0, "PE", "t", "car", null);
    json = new JsonParser().parse(body.get()).getAsJsonObject();
    assertEquals(4, json.entrySet().size());
  }

  @Test
  public void parsesNeighborsDurationsWithNullsRegressionAndStats() throws Exception {
    responseBody = "{\"neighbors\":[[1,2],[0,2],[0,1]],"
        + "\"durations\":[[100,null],[95,40],[null,38.6]],"
        + "\"regression\":\"default\","
        + "\"stats\":{\"locations\":3,\"osrmMs\":12,\"totalMs\":20,\"proxyMs\":8,\"other\":1}}";

    NeighborsResult result = new OSRMClient(uri).getNeighbors(LOCATIONS, 2, 2.0, "CL", "t", "car", "{}");

    assertArrayEquals(new int[]{1, 2}, result.getNeighbors()[0]);
    assertArrayEquals(new int[]{0, 1}, result.getNeighbors()[2]);
    assertEquals(Integer.valueOf(100), result.getDurations()[0][0]);
    assertNull(result.getDurations()[0][1]);
    assertNull(result.getDurations()[2][0]);
    assertEquals(Integer.valueOf(39), result.getDurations()[2][1]);
    assertEquals("default", result.getRegression());
    assertEquals(Integer.valueOf(3), result.getStats().getLocations());
    assertEquals(Long.valueOf(12), result.getStats().getOsrmMs());
    assertEquals(Long.valueOf(20), result.getStats().getTotalMs());
    assertEquals(Long.valueOf(8), result.getStats().getProxyMs());
  }

  @Test
  public void badRequestThrowsResponseExceptionWithTheBody() throws Exception {
    status = 400;
    responseBody = "{\"error\":\"Too many locations\"}";
    try {
      new OSRMClient(uri).getNeighbors(LOCATIONS, 10, 2.0, "CL", "t", "car", "{}");
      fail("expected DistanceMatrixResponseException");
    } catch (DistanceMatrixResponseException e) {
      assertTrue(e.getMessage(), e.getMessage().contains("Too many locations"));
    }
  }

  @Test
  public void gatewayErrorsThrowResponseException() throws Exception {
    for (int code : new int[]{502, 503, 504}) {
      status = code;
      responseBody = "{\"error\":\"neighbors_unavailable\"}";
      try {
        new OSRMClient(uri).getNeighbors(LOCATIONS, 10, 2.0, "CL", "t", "car", "{}");
        fail("expected DistanceMatrixResponseException for " + code);
      } catch (DistanceMatrixResponseException e) {
        assertTrue(e.getMessage(), e.getMessage().startsWith("OSRM Error"));
      }
    }
  }

  @Test(expected = OptimizationDistanceMatrixException.class)
  public void unparseableSuccessThrowsOptimizationException() throws Exception {
    responseBody = "{\"matrix\":[[0]]}";
    new OSRMClient(uri).getNeighbors(LOCATIONS, 10, 2.0, "CL", "t", "car", "{}");
  }

  @Test(expected = OptimizationDistanceMatrixException.class)
  public void unreachableServerThrowsOptimizationException() throws Exception {
    server.stop(0);
    new OSRMClient(uri).getNeighbors(LOCATIONS, 10, 2.0, "CL", "t", "car", "{}");
  }

  private static String readAll(InputStream in) throws java.io.IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buffer = new byte[4096];
    int n;
    while ((n = in.read(buffer)) != -1) {
      out.write(buffer, 0, n);
    }
    return new String(out.toByteArray(), StandardCharsets.UTF_8);
  }
}
