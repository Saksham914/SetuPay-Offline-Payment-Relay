"use strict";

const $ = (id) => document.getElementById(id);
let lastPacketId = null;

async function api(path, options) {
  const response = await fetch(path, {
    headers: { "Content-Type": "application/json" },
    ...options,
  });
  const data = await response.json().catch(() => ({}));
  if (!response.ok) {
    throw new Error(data.error || ("Request failed: " + response.status));
  }
  return data;
}

function escapeHtml(text) {
  return String(text).replace(/[&<>"']/g, (c) => ({
    "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;",
  }[c]));
}

async function loadAccounts() {
  const accounts = await api("/api/accounts");
  $("accountsBody").innerHTML = accounts.map((a) =>
    `<tr><td>${escapeHtml(a.vpa)}</td><td>${escapeHtml(a.holderName)}</td>` +
    `<td>${Number(a.balance).toFixed(2)}</td></tr>`).join("");
  const options = accounts.map((a) =>
    `<option value="${escapeHtml(a.vpa)}">${escapeHtml(a.vpa)}</option>`).join("");
  const sender = $("senderVpa").value;
  const receiver = $("receiverVpa").value;
  $("senderVpa").innerHTML = options;
  $("receiverVpa").innerHTML = options;
  if (sender) $("senderVpa").value = sender;
  if (receiver) $("receiverVpa").value = receiver;
  if (!$("receiverVpa").value || $("receiverVpa").value === $("senderVpa").value) {
    const other = accounts.find((a) => a.vpa !== $("senderVpa").value);
    if (other) $("receiverVpa").value = other.vpa;
  }
}

async function loadMesh() {
  const mesh = await api("/api/mesh");
  $("devicesList").innerHTML = mesh.devices.map((d) =>
    `<li>${escapeHtml(d.label)}<span class="badge${d.bridge ? " bridge" : ""}">` +
    `${d.bridge ? "BRIDGE · ONLINE" : "OFFLINE"}</span></li>`).join("");
  $("linksList").innerHTML = mesh.links.map((l) =>
    `<li>${escapeHtml(l.fromDeviceId)} ↔ ${escapeHtml(l.toDeviceId)} · cost ${l.cost}</li>`).join("");
  const phones = mesh.devices.filter((d) => !d.bridge);
  $("senderDeviceId").innerHTML = phones.map((d) =>
    `<option value="${escapeHtml(d.id)}">${escapeHtml(d.label)}</option>`).join("");
}

async function loadLedger() {
  const transactions = await api("/api/transactions");
  $("ledgerEmpty").style.display = transactions.length ? "none" : "block";
  $("ledgerBody").innerHTML = transactions.map((tx) =>
    `<tr><td>${tx.id}</td><td>${escapeHtml(tx.senderVpa)}</td>` +
    `<td>${escapeHtml(tx.receiverVpa)}</td><td>${Number(tx.amount).toFixed(2)}</td>` +
    `<td class="status-${tx.status.toLowerCase()}">${tx.status}` +
    `${tx.failureReason ? " (" + escapeHtml(tx.failureReason) + ")" : ""}</td>` +
    `<td>${tx.hopCount}</td><td class="route">${escapeHtml(tx.route || "-")}</td>` +
    `<td>${new Date(tx.createdAt).toLocaleTimeString()}</td></tr>`).join("");
}

async function loadAnalytics() {
  const a = await api("/api/analytics");
  const failures = Object.entries(a.failureReasons || {})
    .map(([reason, count]) => `${reason}: ${count}`).join(", ") || "none";
  const cards = [
    [a.settledCount, "Payments settled"],
    [a.duplicatesPrevented, "Duplicate uploads prevented"],
    [a.averageHops, "Average hops per settlement"],
    [a.failedCount, "Failed settlements"],
    [a.totalPackets, "Packets created"],
    [failures, "Failure reasons"],
  ];
  $("analyticsCards").innerHTML = cards.map(([value, label]) =>
    `<div class="card"><div class="value">${escapeHtml(value)}</div>` +
    `<div class="label">${escapeHtml(label)}</div></div>`).join("");
}

async function refresh() {
  await Promise.all([loadAccounts(), loadMesh(), loadLedger(), loadAnalytics()]);
}

function renderPacket(packet) {
  lastPacketId = packet.packetId;
  const statusClass = "status-" + packet.status.toLowerCase();
  $("packetResult").innerHTML =
    `<p>Packet <span class="route">${escapeHtml(packet.packetId)}</span> — ` +
    `<span class="${statusClass}">${escapeHtml(packet.status)}</span>` +
    `${packet.failureReason ? " (" + escapeHtml(packet.failureReason) + ")" : ""}` +
    ` · hops: ${packet.hopCount} · duplicate uploads ignored: ${packet.duplicateUploads}</p>` +
    `<p class="route">Route: ${escapeHtml(packet.route.join(" → ") || "-")}</p>` +
    `<p class="route">Encrypted payload (what relay phones see): ` +
    `${escapeHtml(packet.encryptedPayload.slice(0, 48))}…</p>` +
    `<ol class="journey">${packet.journey.map((step) =>
      `<li>${escapeHtml(step)}</li>`).join("")}</ol>` +
    `<button type="button" class="secondary" id="duplicateButton">` +
    `Simulate duplicate bridge upload</button>`;
  $("duplicateButton").addEventListener("click", async () => {
    try {
      const updated = await api(
        `/api/payments/packets/${lastPacketId}/bridge-upload`,
        { method: "POST", body: JSON.stringify({ bridgeDeviceId: "bridge-south" }) });
      renderPacket(updated);
      await refresh();
    } catch (e) {
      $("formError").textContent = e.message;
    }
  });
}

$("paymentForm").addEventListener("submit", async (event) => {
  event.preventDefault();
  $("formError").textContent = "";
  $("relayButton").disabled = true;
  try {
    const packet = await api("/api/payments/packets", {
      method: "POST",
      body: JSON.stringify({
        senderVpa: $("senderVpa").value,
        receiverVpa: $("receiverVpa").value,
        amount: Number($("amount").value),
        ttl: Number($("ttl").value),
        senderDeviceId: $("senderDeviceId").value,
      }),
    });
    const relayed = await api(`/api/payments/packets/${packet.packetId}/relay`,
      { method: "POST" });
    renderPacket(relayed);
    await refresh();
  } catch (e) {
    $("formError").textContent = e.message;
  } finally {
    $("relayButton").disabled = false;
  }
});

refresh().catch((e) => { $("formError").textContent = e.message; });
