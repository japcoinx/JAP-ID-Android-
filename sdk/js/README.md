# JAP ID Third-Party Developer SDK (`@japid/sdk`)

Authoritative, read-only `.jap` identity resolution, ownership & signature verification, and Universal Sign-In for any third-party application or website. Completely independent of any specific merchant or ecosystem partner.

## Security Model & Limitations

- **Zero Private Key Access:** Neither the resolver, the SDK, nor Universal Sign-In ever request, transmit, or store private keys, seed phrases, or vault secrets. Signing always happens inside the user's wallet.
- **Authoritative On-Chain Source of Truth:** Resolutions query `JAPIdentityRegistry.resolveDomain(string)` on Polygon (`eth_call`), never local app caches or off-chain JSON files.
- **Cache Expiry Safety:** Cached `.jap` resolutions expire at `min(now + cacheTtlSeconds, domain.expiresAt)` so expired names cannot remain valid in cache.
- **Origin & Replay Protection:** Universal Sign-In binds every challenge to `rpDomain`, `originUri`, `chainId`, single-use CSPRNG nonce, and explicit expiration. Nonces cannot be replayed after use.
- **Network Dependence:** If all configured RPC endpoints are unreachable, calls fail closed with `JapSdkError(code = "RPC_UNAVAILABLE")`.

## Quick Start (JavaScript / TypeScript)

```js
const {
  PublicJapResolver,
  JapIdSdk,
  UniversalSignInProtocol,
  AMOY_CHAIN_ID
} = require("@japid/sdk");

const resolver = new PublicJapResolver({
  chainId: AMOY_CHAIN_ID,
  registryAddress: "0x...",
  rpcUrls: ["https://rpc-amoy.polygon.technology"]
});

const sdk = new JapIdSdk({ resolver });

// 1. Resolve .jap domain directly from Polygon
const identity = await sdk.resolveIdentity("alice.jap");
// { domain: "alice.jap", ownerAddress: "0x...", did: "did:pkh:eip155:80002:0x...", active: true, ... }

// 2. Verify domain ownership
await sdk.verifyDomainOwnership("alice.jap", identity.ownerAddress);

// 3. Universal Sign-In flow
const auth = new UniversalSignInProtocol({ chainId: AMOY_CHAIN_ID, resolver });
const challenge = auth.createChallenge({
  rpDomain: "app.example.org",
  originUri: "https://app.example.org/login",
  targetHandle: "alice.jap"
});

// User explicitly reviews challenge.message in their wallet and signs with personal_sign
const session = await auth.verifyAndCreateSession({
  challenge,
  claimedAddress: identity.ownerAddress,
  signature: walletSignature,
  expectedRpDomain: "app.example.org",
  expectedOriginUri: "https://app.example.org/login",
  userConsented: true
});
```

## Quick Start (Android / Kotlin)

Use `com.example.network.PublicJapResolver`, `com.example.sdk.JapIdSdk`, and `com.example.sdk.UniversalSignInProtocol`:

```kotlin
val resolver = PublicJapResolver(
    chainId = JapIdPolygon.AMOY_CHAIN_ID,
    registryAddress = deployedRegistryAddress
)
val sdk = JapIdSdk(resolver = resolver)
val resolution = sdk.resolveIdentity("alice.jap").getOrThrow()
```

## Running SDK Tests

```bash
node --test test/sdk.test.js
```
