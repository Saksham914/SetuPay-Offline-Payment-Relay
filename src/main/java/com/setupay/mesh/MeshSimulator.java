package com.setupay.mesh;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The simulated device mesh: five offline phones and two bridge nodes
 * with internet. Links are undirected and weighted by link cost.
 *
 * This is an in-memory simulation of device-to-device relaying; there is
 * no real Bluetooth or Wi-Fi Direct involved.
 */
@Component
public class MeshSimulator {

    /** One undirected link, exposed for the dashboard. */
    public record Link(String fromDeviceId, String toDeviceId, int cost) {
    }

    private final List<Device> devices;
    private final List<Link> links;
    private final RoutePlanner routePlanner;

    public MeshSimulator() {
        this.devices = List.of(
                new Device("phone-alice", "Alice's phone (offline)", false),
                new Device("phone-bob", "Bob's phone (offline)", false),
                new Device("phone-carol", "Carol's phone (offline)", false),
                new Device("phone-dave", "Dave's phone (offline)", false),
                new Device("phone-erin", "Erin's phone (offline)", false),
                new Device("bridge-north", "North bridge (online)", true),
                new Device("bridge-south", "South bridge (online)", true));

        this.links = List.of(
                new Link("phone-alice", "phone-bob", 1),
                new Link("phone-bob", "phone-carol", 1),
                new Link("phone-carol", "bridge-north", 2),
                new Link("phone-alice", "bridge-north", 9),
                new Link("phone-alice", "phone-dave", 4),
                new Link("phone-bob", "phone-dave", 2),
                new Link("phone-dave", "phone-erin", 1),
                new Link("phone-carol", "phone-erin", 3),
                new Link("phone-erin", "bridge-south", 1),
                new Link("phone-dave", "bridge-south", 5));

        Map<String, List<RoutePlanner.Edge>> graph = new HashMap<>();
        for (Link link : links) {
            graph.computeIfAbsent(link.fromDeviceId(), k -> new ArrayList<>())
                    .add(new RoutePlanner.Edge(link.toDeviceId(), link.cost()));
            graph.computeIfAbsent(link.toDeviceId(), k -> new ArrayList<>())
                    .add(new RoutePlanner.Edge(link.fromDeviceId(), link.cost()));
        }
        this.routePlanner = new RoutePlanner(graph);
    }

    public List<Device> devices() {
        return devices;
    }

    public List<Link> links() {
        return links;
    }

    public Device device(String deviceId) {
        return devices.stream()
                .filter(d -> d.id().equals(deviceId))
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("No device with id " + deviceId));
    }

    public Set<String> bridgeDeviceIds() {
        return devices.stream().filter(Device::bridge).map(Device::id).collect(Collectors.toSet());
    }

    public Optional<RoutePlanner.Route> routeToNearestBridge(String startDeviceId) {
        device(startDeviceId); // Fail fast on an unknown device id.
        return routePlanner.routeToNearestBridge(startDeviceId, bridgeDeviceIds());
    }
}
