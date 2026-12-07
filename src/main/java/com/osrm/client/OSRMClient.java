package com.osrm.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.OkHttpClient.Builder;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;


public class OSRMClient implements NeighborsService {
  private static class HttpClientHolder {
    static final OkHttpClient INSTANCE = new Builder()
        .readTimeout(900000, TimeUnit.MILLISECONDS)
        .writeTimeout(900000, TimeUnit.MILLISECONDS)
        .build();
  }

  static OkHttpClient httpClient() {
    return HttpClientHolder.INSTANCE;
  }

  private final String uri;

  public OSRMClient(String uri) throws EmptyUrlException {
    if (uri != null || !uri.isEmpty()) {
      this.uri = uri;
    } else {
      throw new EmptyUrlException("OSRMClient Constructor requires a OSRM http url");
    }
  }


  public OSRMDistanceResponse getDistanceMatrix(List<GeoLocation> locations, double speedRate, String country,
                                                String token, String profile,
                                                String options) throws OptimizationDistanceMatrixException {
    MediaType mediaType = MediaType.parse("application/x-www-form-urlencoded");

    List<String> locationsCollection = new ArrayList<>();


    for (GeoLocation geoloc : locations) {
      locationsCollection.add(geoloc.getLatLongString());
    }

    String paramsString = String.join("&loc=", locationsCollection);

    paramsString += "&speedRate=" + speedRate;
    paramsString += "&country=" + country;
    paramsString += encodeJsonToUrlParams(options);

    RequestBody body = RequestBody.create(mediaType, "loc=" + paramsString);

    Request request = new Request.Builder()
        .url(this.uri + "/table/" + profile)
        .post(body)
        .addHeader("Content-Type", "application/x-www-form-urlencoded")
        .addHeader("Authorization", token)
        .build();

    return execute(request, OSRMDistanceResponse::fromJSON);
  }

  /**
   * Calls {@code POST {uri}/table/neighbors/{profile}} with a JSON body
   * {@code {"locations": ["lat,lon", ...], "k": k, "country": ..., "speedRate": ..., <options keys>}}.
   * Errors are mapped like {@link #getDistanceMatrix}: a non-2xx answer throws
   * {@link DistanceMatrixResponseException} and a connection or parsing failure throws
   * {@link OptimizationDistanceMatrixException}.
   */
  @Override
  public NeighborsResult getNeighbors(List<GeoLocation> locations, int k, double speedRate, String country,
                                      String token, String profile, String options) {
    RequestBody body = RequestBody.create(MediaType.parse("application/json"),
        neighborsBody(locations, k, speedRate, country, options));

    Request request = new Request.Builder()
        .url(this.uri + "/table/neighbors/" + profile)
        .post(body)
        .addHeader("Content-Type", "application/json")
        .addHeader("Authorization", token)
        .build();

    return execute(request, NeighborsResult::fromJSON);
  }

  static String neighborsBody(List<GeoLocation> locations, int k, double speedRate, String country,
                              String options) {
    JsonObject json = new JsonObject();
    JsonObject optionsJson = parseOptions(options);
    if (optionsJson != null) {
      for (Map.Entry<String, JsonElement> entry : optionsJson.entrySet()) {
        json.add(entry.getKey(), entry.getValue());
      }
    }
    JsonArray locs = new JsonArray();
    for (GeoLocation geoloc : locations) {
      locs.add(geoloc.getLatLongString());
    }
    json.add("locations", locs);
    json.addProperty("k", k);
    json.addProperty("country", country);
    // Same text the form-urlencoded /table call sends ("2.0"), which the proxy maps to a speed rate.
    json.addProperty("speedRate", String.valueOf(speedRate));
    return new Gson().toJson(json);
  }

  private static JsonObject parseOptions(String options) {
    if (options == null || options.trim().isEmpty()) {
      return null;
    }
    try {
      JsonElement element = new JsonParser().parse(options);
      return element.isJsonObject() ? element.getAsJsonObject() : null;
    } catch (Exception e) {
      System.out.print("Error parsing OSRM options: " + e.getMessage());
      return null;
    }
  }

  private interface BodyParser<T> {
    T parse(String body) throws Exception;
  }

  private <T> T execute(Request request, BodyParser<T> parser) throws OptimizationDistanceMatrixException {
    Response response = null;
    try {
      try {
        response = httpClient().newCall(request).execute();
        if (response.isSuccessful()) {
          return parser.parse(response.body().string());
        }
      } catch (Exception e) {
        System.out.print(e.getMessage());
        throw new OptimizationDistanceMatrixException("Error while connecting to OSRM Server");
      }

      UnsuccessfulResponse unsuccessfulResponse = this.getUnsuccessfulResponse(response);
      if (unsuccessfulResponse != null && unsuccessfulResponse.getMessage() != null) {
        throw new DistanceMatrixResponseException("OSRM Error: " + unsuccessfulResponse.getMessage());
      }

      throw new DistanceMatrixResponseException("OSRM Error: " + response);
    } finally {
      if (response != null) {
        response.close();
      }
    }
  }

  public static String encodeJsonToUrlParams(String options) {
    ObjectMapper objectMapper = new ObjectMapper();
    StringBuilder urlParams = new StringBuilder();
    try {
      Map<String, Object> map = objectMapper.readValue(options, Map.class);

      for (Map.Entry<String, Object> entry : map.entrySet()) {
        String key = URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8.toString());
        String value = URLEncoder.encode(String.valueOf(entry.getValue()), StandardCharsets.UTF_8.toString());
        urlParams.append("&").append(key).append("=").append(value);
      }
    }catch (Exception e) {
      System.out.print("Error getUnsuccessfulResponse.fromJSON: " + e.getMessage());
    }
    return urlParams.toString();
  }

  private UnsuccessfulResponse getUnsuccessfulResponse(Response response){
    try {
      if (response.body() != null) {
                  String bodyResponse = response.body().string();
        UnsuccessfulResponse    unsuccessfulResponse = UnsuccessfulResponse.fromJSON(bodyResponse);
        if(unsuccessfulResponse.getMessage() == null){
          return new UnsuccessfulResponse(bodyResponse,String.valueOf(response.code()),"");
        }
      }
    } catch (Exception e) {
      System.out.print("Error getUnsuccessfulResponse.fromJSON: " + e.getMessage());
                  }
    return null;
  }


}
