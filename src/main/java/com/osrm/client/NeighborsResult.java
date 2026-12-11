package com.osrm.client;

import com.google.gson.Gson;

/**
 * Response of {@code POST /table/neighbors/{profile}}.
 *
 * <p>{@code neighbors[i]} holds the indexes (into the request locations) of the neighbors of
 * location {@code i}, and {@code durations[i][n]} the travel time in deciseconds from {@code i} to
 * {@code neighbors[i][n]}, already corrected by the proxy regression. A null duration means there
 * is no route.
 */
public class NeighborsResult {
    private final int[][] neighbors;
    private final Integer[][] durations;
    private final String regression;
    private final Stats stats;

    public NeighborsResult(int[][] neighbors, Integer[][] durations, String regression, Stats stats) {
        this.neighbors = neighbors;
        this.durations = durations;
        this.regression = regression;
        this.stats = stats;
    }

    public int[][] getNeighbors() {
        return neighbors;
    }

    public Integer[][] getDurations() {
        return durations;
    }

    public String getRegression() {
        return regression;
    }

    public Stats getStats() {
        return stats;
    }

    public static class Stats {
        private Integer locations;
        private Long osrmMs;
        private Long totalMs;
        private Long proxyMs;

        public Stats(Integer locations, Long osrmMs, Long totalMs, Long proxyMs) {
            this.locations = locations;
            this.osrmMs = osrmMs;
            this.totalMs = totalMs;
            this.proxyMs = proxyMs;
        }

        public Integer getLocations() {
            return locations;
        }

        public Long getOsrmMs() {
            return osrmMs;
        }

        public Long getTotalMs() {
            return totalMs;
        }

        public Long getProxyMs() {
            return proxyMs;
        }
    }

    /** Wire shape: durations are read as numbers and rounded, so a fractional value still parses. */
    private static class Json {
        int[][] neighbors;
        Double[][] durations;
        String regression;
        Stats stats;
    }

    public static NeighborsResult fromJSON(String json) {
        Json raw = new Gson().fromJson(json, Json.class);
        if (raw == null || raw.neighbors == null || raw.durations == null) {
            throw new IllegalArgumentException("Neighbors response without neighbors or durations");
        }
        if (raw.neighbors.length != raw.durations.length) {
            throw new IllegalArgumentException("Neighbors response with " + raw.neighbors.length
                + " neighbor rows but " + raw.durations.length + " duration rows");
        }
        Integer[][] durations = new Integer[raw.durations.length][];
        for (int i = 0; i < raw.durations.length; i++) {
            if (raw.neighbors[i] == null) {
                raw.neighbors[i] = new int[0];
            }
            Double[] row = raw.durations[i];
            if (row == null) {
                durations[i] = new Integer[0];
                continue;
            }
            durations[i] = new Integer[row.length];
            for (int j = 0; j < row.length; j++) {
                durations[i][j] = row[j] == null ? null : (int) Math.round(row[j]);
            }
        }
        return new NeighborsResult(raw.neighbors, durations, raw.regression, raw.stats);
    }
}
