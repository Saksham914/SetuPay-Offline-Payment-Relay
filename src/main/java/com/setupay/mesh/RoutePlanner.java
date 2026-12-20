package com.setupay.mesh;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Finds the cheapest route from a device to the nearest bridge node
 * using Dijkstra's algorithm. Edge cost models link quality: a weak or
 * distant link costs more than a strong nearby one, so the cheapest
 * route is not always the one with the fewest hops.
 */
public class RoutePlanner {

    public record Edge(String to, int cost) {
    }

    public record Route(List<String> path, int totalCost) {
        public int hops() {
            return path.size() - 1;
        }
    }

    private final Map<String, List<Edge>> graph;

    public RoutePlanner(Map<String, List<Edge>> graph) {
        this.graph = graph;
    }

    public Optional<Route> routeToNearestBridge(String startDeviceId, Set<String> bridgeDeviceIds) {
        Map<String, Integer> bestCost = new HashMap<>();
        Map<String, String> cameFrom = new HashMap<>();
        Set<String> visited = new HashSet<>();
        PriorityQueue<Map.Entry<String, Integer>> frontier =
                new PriorityQueue<>(Comparator.comparingInt(Map.Entry::getValue));

        bestCost.put(startDeviceId, 0);
        frontier.add(Map.entry(startDeviceId, 0));

        while (!frontier.isEmpty()) {
            Map.Entry<String, Integer> current = frontier.poll();
            String deviceId = current.getKey();
            int costSoFar = current.getValue();
            if (!visited.add(deviceId)) {
                continue; // Already finalised with a cheaper cost.
            }
            if (bridgeDeviceIds.contains(deviceId)) {
                return Optional.of(new Route(rebuildPath(cameFrom, deviceId), costSoFar));
            }
            for (Edge edge : graph.getOrDefault(deviceId, List.of())) {
                int newCost = costSoFar + edge.cost();
                if (newCost < bestCost.getOrDefault(edge.to(), Integer.MAX_VALUE)) {
                    bestCost.put(edge.to(), newCost);
                    cameFrom.put(edge.to(), deviceId);
                    frontier.add(Map.entry(edge.to(), newCost));
                }
            }
        }
        return Optional.empty(); // No bridge reachable from this device.
    }

    private List<String> rebuildPath(Map<String, String> cameFrom, String endDeviceId) {
        List<String> path = new ArrayList<>();
        String current = endDeviceId;
        while (current != null) {
            path.add(0, current);
            current = cameFrom.get(current);
        }
        return path;
    }
}
