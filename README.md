# SetuPay — Offline Payment Relay Simulator

> What if a payment could travel phone-to-phone, without internet, until
> someone with connectivity submits it to the bank?

**Live demo:** https://setupay-9w4g.onrender.com (free tier — first load may take ~1 minute to wake; demo data resets on restart)

SetuPay is a backend simulation of an offline-first payment system. The
sender creates a hybrid-encrypted payment packet on an offline device.
The packet hops from device to device through a simulated mesh, following
the cheapest route (Dijkstra) to a bridge node that has internet. The
bridge uploads the packet, the backend decrypts it, checks expiry and the
packet hash, and settles the payment **exactly once** — even if several
bridge nodes upload the same packet.

This is an original project built to explore offline-first payments,
applied cryptography, and idempotent settlement. The mesh is simulated
in-memory; there is no real Bluetooth, Wi-Fi Direct, UPI, or money.

## Features

- **Accounts & ledger** — accounts identified by VPA (e.g. `alice@setupay`),
  `BigDecimal` balances, optimistic locking (`@Version`), and a persistent
  transaction ledger.
- **Hybrid-encrypted payment packets** — the payment payload (sender,
  receiver, amount, random nonce, creation time, expiry, TTL) is encrypted
  with a fresh AES-256-GCM key per packet, and that AES key is wrapped with
  the server's RSA-2048 public key using RSA-OAEP (SHA-256). The packet
  travelling through the mesh contains only ciphertext, the wrapped key,
  and the IV — no plaintext sender, receiver, or amount. A SHA-256 hash of
  the outer packet fields identifies the packet.
- **Why hybrid encryption?** AES is fast and encrypts data of any size,
  but both sides would need the same secret key. RSA solves key delivery —
  anyone can encrypt with the server's public key — but RSA alone is slow
  and can only encrypt small inputs. So AES encrypts the data, and RSA
  protects just the small AES key.
- **Tamper & replay protection** — AES-GCM is authenticated encryption, so
  a tampered ciphertext or IV fails decryption; a tampered wrapped key
  fails RSA-OAEP unwrapping; expired packets are rejected at upload time.
- **Mesh relay simulation** — five offline phones and two online bridge
  nodes with weighted links. Routing uses Dijkstra's algorithm, so the
  cheapest route wins over the fewest-hop route when link quality differs.
- **Exactly-once settlement** — the packet hash is the idempotency key and a
  unique database column. Duplicate bridge uploads return the original
  transaction instead of moving money again.
- **Analytics dashboard** — settled count, duplicates prevented, average
  hops, failure reasons, accounts, mesh devices/links, packet journey, and
  the transaction ledger. Plain HTML/CSS/JS served by Spring Boot.

## Tech stack

| Layer | Technology |
| --- | --- |
| Language | Java 21 |
| Backend | Spring Boot 3.5 (Web, Data JPA, Validation) |
| Database | H2 in-memory for local dev; PostgreSQL via the `postgres` profile |
| Cryptography | Hybrid encryption — AES-256-GCM + RSA-OAEP (SHA-256), SHA-256 hashing (Java JCA) |
| Frontend | Static HTML/CSS/JavaScript (no framework) |
| Build | Maven |

## How it works

1. **Create** — the sender's device builds the payment payload (sender,
   receiver, amount, nonce, expiry, TTL), encrypts it with a fresh random
   AES-256 key using AES-GCM, and wraps that AES key with the server's RSA
   public key (RSA-OAEP).
2. **Relay** — the encrypted packet hops device-to-device along the cheapest
   route to the nearest bridge node. Relay devices see only ciphertext:
   they cannot read the payment, and tampering makes decryption fail. If
   the route needs more hops than the TTL, the packet is dropped.
3. **Upload** — a bridge node with internet submits the packet to the backend.
4. **Decrypt & verify** — the backend checks expiry and the packet hash,
   unwraps the AES key with its RSA private key, decrypts the payload, and
   validates the decrypted payment (amount > 0, sender ≠ receiver, expiry).
5. **Settle** — inside one database transaction, the sender is debited, the
   receiver is credited, and a ledger row is written. If the same packet is
   uploaded again, the idempotency key matches the existing row and no
   money moves.

## Run locally

Prerequisites: JDK 21 and Maven 3.9+.

```bash
# from the project root
mvn spring-boot:run
```

Then open <http://localhost:8080>. Demo accounts (Alice, Bob, Carol, Dave)
and the mesh are seeded automatically. Local data lives in an in-memory H2
database and resets on restart.

Run the tests:

```bash
mvn test
```

Build a runnable jar:

```bash
mvn clean package
java -jar target/setupay-0.1.0.jar
```

## API overview

| Method | Endpoint | Purpose |
| --- | --- | --- |
| `POST` | `/api/accounts` | Create an account |
| `GET` | `/api/accounts` | List accounts |
| `GET` | `/api/accounts/{vpa}` | Get one account |
| `POST` | `/api/payments/packets` | Create a hybrid-encrypted payment packet |
| `POST` | `/api/payments/packets/{id}/relay` | Relay through the mesh and settle |
| `POST` | `/api/payments/packets/{id}/bridge-upload` | Simulate a bridge upload (safe to repeat) |
| `GET` | `/api/payments/packets` | List packets |
| `GET` | `/api/transactions` | Transaction ledger |
| `GET` | `/api/mesh` | Devices and links |
| `GET` | `/api/analytics` | Dashboard analytics |

## Configuration

Environment variables (names only — never commit real values):

| Variable | Purpose |
| --- | --- |
| `PORT` | HTTP port (defaults to 8080) |
| `SPRING_PROFILES_ACTIVE` | Set to `postgres` to use PostgreSQL |
| `SPRING_DATASOURCE_URL` | JDBC URL, e.g. `jdbc:postgresql://host:5432/setupay` |
| `SPRING_DATASOURCE_USERNAME` | Database username |
| `SPRING_DATASOURCE_PASSWORD` | Database password |

A `Dockerfile` and `render.yaml` are included for container-based deploys.
For a hosted PostgreSQL database, convert the provider's connection string
to JDBC form (`jdbc:postgresql://...`) for `SPRING_DATASOURCE_URL`.

## Limitations & future work

- **Simulation only** — the mesh is in-memory. A real implementation would
  relay over Bluetooth/Wi-Fi Direct (e.g. Android Nearby Connections).
- **Demo server key** — the RSA-2048 keypair is generated at startup and
  held in memory, so packets cannot be decrypted after a restart. A
  production system would use managed keys, ideally in an HSM.
- **No sender authenticity yet** — hybrid encryption gives confidentiality
  and tamper detection, but anyone with the server's public key can create
  a packet claiming to be any sender. Future work: add digital signatures
  (e.g. Ed25519) so the backend can verify the sender really authorized
  the payment, plus PIN verification like real UPI.
- **No real payment rails** — balances are demo numbers; there is no UPI,
  bank, PIN, or KYC integration.
- **Packet state is in-memory** — packet journeys reset on restart; only the
  settlement ledger is persisted.
- Future ideas: persistent packet store, per-device packet queues with
  gossip rounds, and a mobile client that encrypts on-device.
