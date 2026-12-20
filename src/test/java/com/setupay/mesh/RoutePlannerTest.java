package com.setupay.mesh;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoutePlannerTest {

    @Test
    void dijkstraPicksCheapestRouteNotFewestHops() {
        // Direct link A -> bridge costs 10. Going A -> B -> bridge costs 1 + 1 = 2,
        // so the two-hop route must win over the one-hop route.
        Map<String, List<RoutePlanner.Edge>> graph = Map.of(
                "A", List.of(new RoutePlanner.Edge("bridge", 10),
                        new RoutePlanner.Edge("B", 1)),
                "B", List.of(new RoutePlanner.Edge("A", 1),
                        new RoutePlanner.Edge("bridge", 1)),
                "bridge", List.of(new RoutePlanner.Edge("A", 10),
                        new RoutePlanner.Edge("B", 1)));
        RoutePlanner planner = new RoutePlanner(graph);

        Optional<RoutePlanner.Route> route = planner.routeToNearestBridge("A", Set.of("bridge"));

        assertTrue(route.isPresent());
        assertEquals(List.of("A", "B", "bridge"), route.get().path());
        assertEquals(2, route.get().totalCost());
        assertEquals(2, route.get().hops());
    }

    @Test
    void dijkstraChoosesNearestOfSeveralBridges() {
        Map<String, List<RoutePlanner.Edge>> graph = Map.of(
                "A", List.of(new RoutePlanner.Edge("B", 1),
                        new RoutePlanner.Edge("C", 5)),
                "B", List.of(new RoutePlanner.Edge("A", 1),
                        new RoutePlanner.Edge("bridge-far", 8)),
                "C", List.of(new RoutePlanner.Edge("A", 5),
                        new RoutePlanner.Edge("bridge-near", 1)),
                "bridge-far", List.of(new RoutePlanner.Edge("B", 8)),
                "bridge-near", List.of(new RoutePlanner.Edge("C", 1)));
        RoutePlanner planner = new RoutePlanner(graph);

        Optional<RoutePlanner.Route> route =
                planner.routeToNearestBridge("A", Set.of("bridge-far", "bridge-near"));

        assertTrue(route.isPresent());
        assertEquals(List.of("A", "C", "bridge-near"), route.get().path());
        assertEquals(6, route.get().totalCost());
    }

    @Test
    void unreachableBridgeReturnsEmpty() {
        Map<String, List<RoutePlanner.Edge>> graph = Map.of(
                "A", List.of(new RoutePlanner.Edge("B", 1)),
                "B", List.of(new RoutePlanner.Edge("A", 1)));
        RoutePlanner planner = new RoutePlanner(graph);

        assertTrue(planner.routeToNearestBridge("A", Set.of("bridge")).isEmpty());
    }
}
