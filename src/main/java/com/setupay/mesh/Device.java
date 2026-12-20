package com.setupay.mesh;

/**
 * One virtual device in the simulated mesh. A bridge device has internet
 * connectivity and can upload packets to the backend; other devices can
 * only pass packets to nearby devices.
 */
public record Device(String id, String label, boolean bridge) {
}
