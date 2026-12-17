"use strict";

const { describe, it } = require("node:test");
const assert = require("node:assert/strict");
const { ethers } = require("ethers");
const {
  AMOY_CHAIN_ID,
  JapErrorCode,
  JapSdkError,
  PublicJapResolver,
  JapIdSdk,
  UniversalSignInProtocol
} = require("../src/index");

const REGISTRY_IFACE = new ethers.Interface([
  "function resolveDomain(string stem) view returns (address owner, uint256 expiresAt, bool active)"
]);

function encodeResolveResult(owner, expiresAt, active) {
  return REGISTRY_IFACE.encodeFunctionResult("resolveDomain", [owner, BigInt(expiresAt), active]);
}

describe("PublicJapResolver", () => {
  it("resolves active domain via eth_call, caches within TTL, and invalidates on domain expiry", async () => {
    let clockSec = 1000;
    let callCount = 0;
    const owner = ethers.Wallet.createRandom().address;

    const transport = {
      async ethCall() {
        callCount += 1;
        return encodeResolveResult(owner, 1020, true);
      }
    };

    const resolver = new PublicJapResolver({
      chainId: AMOY_CHAIN_ID,
      registryAddress: "0x7a2c3f94b5e89a69cd3068e6580ff8b8245d0819",
      cacheTtlSeconds: 60,
      transport,
      clockSeconds: () => clockSec,
      clockMs: () => clockSec * 1000
    });

    const first = await resolver.resolve("alice.jap", { callerKey: "app1" });
    assert.equal(first.domain, "alice.jap");
    assert.equal(first.ownerAddress, owner);
    assert.equal(first.fromCache, false);
    assert.equal(callCount, 1);

    clockSec = 1010;
    const second = await resolver.resolve("alice", { callerKey: "app1" });
    assert.equal(second.fromCache, true);
    assert.equal(callCount, 1);

    // Advance past domain expiration (1020): cache entry must not outlive domain expiry!
    clockSec = 1025;
    await assert.rejects(
      () => resolver.resolve("alice.jap", { callerKey: "app1" }),
      (err) => err instanceof JapSdkError && err.code === JapErrorCode.DOMAIN_EXPIRED
    );
    assert.equal(callCount, 2);
  });

  it("supports explicit cache invalidation and sliding-window rate limiting", async () => {
    let nowMs = 50000;
    const owner = ethers.Wallet.createRandom().address;
    let callCount = 0;

    const resolver = new PublicJapResolver({
      cacheTtlSeconds: 60,
      rateLimitMaxRequests: 2,
      rateLimitWindowMs: 10000,
      transport: {
        async ethCall() {
          callCount += 1;
          return encodeResolveResult(owner, 9999999, true);
        }
      },
      clockSeconds: () => Math.floor(nowMs / 1000),
      clockMs: () => nowMs
    });

    await resolver.resolve("bob.jap", { callerKey: "client-a" });
    resolver.invalidate("bob.jap");
    await resolver.resolve("bob.jap", { callerKey: "client-a" });
    assert.equal(callCount, 2);

    resolver.invalidate("bob.jap");
    await assert.rejects(
      () => resolver.resolve("bob.jap", { callerKey: "client-a" }),
      (err) => err instanceof JapSdkError && err.code === JapErrorCode.RATE_LIMITED
    );

    // Different caller is independent
    await resolver.resolve("bob.jap", { callerKey: "client-b", bypassCache: true });
    assert.equal(callCount, 3);
  });

  it("rejects invalid domain formats and unregistered/revoked domains", async () => {
    const resolver = new PublicJapResolver({
      transport: {
        async ethCall() {
          return encodeResolveResult(ethers.ZeroAddress, 0, false);
        }
      }
    });

    await assert.rejects(
      () => resolver.resolve("-bad-.jap"),
      (err) => err instanceof JapSdkError && err.code === JapErrorCode.INVALID_DOMAIN
    );
    await assert.rejects(
      () => resolver.resolve("missing.jap"),
      (err) => err instanceof JapSdkError && err.code === JapErrorCode.DOMAIN_NOT_FOUND
    );
  });
});

describe("JapIdSdk & UniversalSignInProtocol", () => {
  it("verifies domain ownership, signatures, and metadata cleanly", async () => {
    const wallet = ethers.Wallet.createRandom();
    const other = ethers.Wallet.createRandom();
    const resolver = new PublicJapResolver({
      transport: {
        async ethCall() {
          return encodeResolveResult(wallet.address, Math.floor(Date.now() / 1000) + 86400, true);
        }
      }
    });
    const sdk = new JapIdSdk({ resolver });

    const ownership = await sdk.verifyDomainOwnership("creator.jap", wallet.address);
    assert.equal(ownership.isOwner, true);
    assert.equal(ownership.authoritativeOwner, wallet.address);

    await assert.rejects(
      () => sdk.verifyDomainOwnership("creator.jap", other.address),
      (err) => err instanceof JapSdkError && err.code === JapErrorCode.OWNERSHIP_MISMATCH
    );

    const sig = await wallet.signMessage("Verify identity");
    assert.equal(
      sdk.verifyIdentitySignature({
        message: "Verify identity",
        signature: sig,
        expectedSignerAddress: wallet.address
      }),
      wallet.address
    );

    const meta = await sdk.readPublicIdentityMetadata("creator.jap");
    assert.equal(meta.did, `did:pkh:eip155:${AMOY_CHAIN_ID}:${wallet.address.toLowerCase()}`);
    assert.ok(meta.explorerAddressUrl.startsWith("https://amoy.polygonscan.com/address/"));
  });

  it("enforces consent, origin binding, handle ownership, replay protection, expiry, and revocation", async () => {
    let clockSec = 10000;
    const userWallet = ethers.Wallet.createRandom();
    const attackerWallet = ethers.Wallet.createRandom();

    const resolver = new PublicJapResolver({
      clockSeconds: () => clockSec,
      clockMs: () => clockSec * 1000,
      transport: {
        async ethCall() {
          return encodeResolveResult(userWallet.address, 50000, true);
        }
      }
    });

    const auth = new UniversalSignInProtocol({
      chainId: AMOY_CHAIN_ID,
      resolver,
      clockSeconds: () => clockSec
    });

    const challenge = auth.createChallenge({
      rpDomain: "forum.independent.org",
      originUri: "https://forum.independent.org/auth",
      targetHandle: "member.jap",
      ttlSeconds: 120
    });

    const signature = await userWallet.signMessage(challenge.message);

    // 1. User consent must be explicit
    await assert.rejects(
      () =>
        auth.verifyAndCreateSession({
          challenge,
          claimedAddress: userWallet.address,
          signature,
          expectedRpDomain: "forum.independent.org",
          expectedOriginUri: "https://forum.independent.org/auth",
          userConsented: false
        }),
      (err) => err instanceof JapSdkError && err.code === JapErrorCode.CONSENT_REQUIRED
    );

    // 2. Origin mismatch must fail
    await assert.rejects(
      () =>
        auth.verifyAndCreateSession({
          challenge,
          claimedAddress: userWallet.address,
          signature,
          expectedRpDomain: "evil-phish.com",
          expectedOriginUri: "https://evil-phish.com/auth",
          userConsented: true
        }),
      (err) => err instanceof JapSdkError && err.code === JapErrorCode.ORIGIN_MISMATCH
    );

    // 3. Attacker signature claiming victim's handle must fail
    const attackerSig = await attackerWallet.signMessage(challenge.message);
    await assert.rejects(
      () =>
        auth.verifyAndCreateSession({
          challenge,
          claimedAddress: attackerWallet.address,
          signature: attackerSig,
          expectedRpDomain: "forum.independent.org",
          expectedOriginUri: "https://forum.independent.org/auth",
          userConsented: true
        }),
      (err) => err instanceof JapSdkError && err.code === JapErrorCode.OWNERSHIP_MISMATCH
    );

    // 4. Valid user consent + signature + origin succeeds
    const session = await auth.verifyAndCreateSession({
      challenge,
      claimedAddress: userWallet.address,
      signature,
      expectedRpDomain: "forum.independent.org",
      expectedOriginUri: "https://forum.independent.org/auth",
      userConsented: true,
      sessionTtlSeconds: 600
    });
    assert.equal(session.verifiedHandle, "member.jap");
    assert.equal(session.subjectAddress, userWallet.address);
    assert.equal(auth.validateSession(session.sessionId).sessionId, session.sessionId);

    // 5. Replaying same signed challenge must be rejected
    await assert.rejects(
      () =>
        auth.verifyAndCreateSession({
          challenge,
          claimedAddress: userWallet.address,
          signature,
          expectedRpDomain: "forum.independent.org",
          expectedOriginUri: "https://forum.independent.org/auth",
          userConsented: true
        }),
      (err) => err instanceof JapSdkError && err.code === JapErrorCode.REPLAY_DETECTED
    );

    // 6. Revocation closes session immediately
    assert.equal(auth.revokeSession(session.sessionId), true);
    assert.throws(
      () => auth.validateSession(session.sessionId),
      (err) => err instanceof JapSdkError && err.code === JapErrorCode.SESSION_REVOKED
    );

    // 7. Challenge expiration rejection
    const c2 = auth.createChallenge({
      rpDomain: "forum.independent.org",
      originUri: "https://forum.independent.org/auth",
      ttlSeconds: 60
    });
    const sig2 = await userWallet.signMessage(c2.message);
    clockSec += 120;
    await assert.rejects(
      () =>
        auth.verifyAndCreateSession({
          challenge: c2,
          claimedAddress: userWallet.address,
          signature: sig2,
          expectedRpDomain: "forum.independent.org",
          expectedOriginUri: "https://forum.independent.org/auth",
          userConsented: true
        }),
      (err) => err instanceof JapSdkError && err.code === JapErrorCode.CHALLENGE_EXPIRED
    );
  });
});
