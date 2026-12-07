package com.osrm.client;

import java.util.List;

/**
 * Travel times from each location to its k nearest neighbors, via the osrm-proxy
 * {@code POST /table/neighbors/{profile}} endpoint. Kept apart from {@link DistanceService} so
 * existing implementations of that interface do not break.
 */
public interface NeighborsService {
    /**
     * @param locations locations to query, in the order the result rows follow
     * @param k number of neighbors per location
     * @param options JSON object whose keys are merged at the top level of the request body
     *                (for example {@code start_time}); null or invalid JSON is ignored
     */
    NeighborsResult getNeighbors(List<GeoLocation> locations, int k, double speedRate, String country,
                                 String token, String profile, String options);
}
