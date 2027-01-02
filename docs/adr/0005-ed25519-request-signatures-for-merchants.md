# 5. Ed25519 request signatures for merchants

- Status: Accepted
- Date: 2027-01-01

## Context

Merchants call the payment API from their servers. An API key alone is a bearer secret: anyone who
sees it once, in a log, a proxy or a leaked database, can create, capture and refund payments until
the key is revoked. It also proves nothing about whether the request was altered or replayed.

## Decision

Merchant requests carry an API key **and** an Ed25519 signature.

- The merchant generates the key pair. Ironledger stores only the public key.
- The signature covers method, path, query, body hash, timestamp and nonce.
- A request older than five minutes, or with a nonce already seen, is rejected.
- The API key identifies the merchant and is stored only as HMAC-SHA-256 under a server-side key. It
  carries a recognizable prefix (`ilk_test_`, `ilk_live_`) so secret scanners can find leaks.

## Consequences

- A copy of Ironledger's database contains nothing that can forge a merchant request.
- A captured request cannot be replayed or modified.
- Merchants must manage a private key and keep their clocks roughly in sync. We provide signing
  examples and a clear error for clock skew.
- Ed25519 is in the JDK, has no parameters to misconfigure, and its signatures are small and fast to
  verify.

## Alternatives considered

- **API key only.** Simplest for merchants, weakest against leaks and replay.
- **HMAC request signing.** Protects integrity and replay, but the server must hold the shared
  secret in recoverable form, so a server-side leak lets an attacker sign.
- **Mutual TLS.** Strong, but certificate issuance and rotation are a heavy burden on small
  merchants, and it does not sign the individual request.
