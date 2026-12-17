"use strict";

const crypto = require("crypto");
const { ethers } = require("ethers");

const POLYGON_CHAIN_ID = 137;
const AMOY_CHAIN_ID = 80002;
const OFFICIAL_AMOY_TEST_WALLET = "0xaD219C62746EFfde793D5571520C5badee5B6eC2";
const ETHERSCAN_V2_BASE_URL = "https://api.etherscan.io/v2/api";

const VALID_STEM_REGEX = /^[a-z0-9](?:[a-z0-9-]{0,30}[a-z0-9])?$/;
const RESOLVE_DOMAIN_ABI = [
  "function resolveDomain(string stem) view returns (address owner, uint256 expiresAt, bool active)"
];
const REGISTRY_INTERFACE = new ethers.Interface(RESOLVE_DOMAIN_ABI);

const JapErrorCode = Object.freeze({
  INVALID_INPUT: "INVALID_INPUT",
  INVALID_DOMAIN: "INVALID_DOMAIN",
  DOMAIN_NOT_FOUND: "DOMAIN_NOT_FOUND",
  DOMAIN_EXPIRED: "DOMAIN_EXPIRED",
  OWNERSHIP_MISMATCH: "OWNERSHIP_MISMATCH",
  INVALID_SIGNATURE: "INVALID_SIGNATURE",
  RATE_LIMITED: "RATE_LIMITED",
  RPC_UNAVAILABLE: "RPC_UNAVAILABLE",
  ORIGIN_MISMATCH: "ORIGIN_MISMATCH",
  CHALLENGE_EXPIRED: "CHALLENGE_EXPIRED",
  REPLAY_DETECTED: "REPLAY_DETECTED",
  CONSENT_REQUIRED: "CONSENT_REQUIRED",
  SESSION_NOT_FOUND: "SESSION_NOT_FOUND",
  SESSION_EXPIRED: "SESSION_EXPIRED",
  SESSION_REVOKED: "SESSION_REVOKED"
});

class JapSdkError extends Error {
  constructor(code, message, details = {}) {
    super(message);
    this.name = "JapSdkError";
    this.code = code;
    this.details = details;
  }
}

function normalizeAndValidateStem(rawHandle) {
  if (typeof rawHandle !== "string") {
    throw new JapSdkError(JapErrorCode.INVALID_DOMAIN, "Domain handle must be a string.");
  }
  const stem = rawHandle.trim().toLowerCase().replace(/\.jap$/, "");
  if (stem.length < 2 || stem.length > 32 || !VALID_STEM_REGEX.test(stem)) {
    throw new JapSdkError(
      JapErrorCode.INVALID_DOMAIN,
      `Invalid .jap handle '${rawHandle}'. Must be 2-32 lowercase [a-z0-9-] with no leading/trailing hyphen.`
    );
  }
  return stem;
}

class JsonRpcEthCallTransport {
  constructor({ fetchImpl = globalThis.fetch, timeoutMs = 8000 } = {}) {
    this.fetchImpl = fetchImpl;
    this.timeoutMs = timeoutMs;
  }

  async ethCall(rpcUrls, toContract, calldataHex) {
    if (typeof this.fetchImpl !== "function") {
      throw new JapSdkError(JapErrorCode.RPC_UNAVAILABLE, "No fetch implementation available for RPC transport.");
    }
    const payload = JSON.stringify({
      jsonrpc: "2.0",
      id: 1,
      method: "eth_call",
      params: [{ to: toContract, data: calldataHex }, "latest"]
    });

    let lastError = "No RPC endpoints configured";
    for (const url of rpcUrls) {
      const controller = typeof AbortController !== "undefined" ? new AbortController() : null;
      const timer = controller ? setTimeout(() => controller.abort(), this.timeoutMs) : null;
      try {
        const res = await this.fetchImpl(url, {
          method: "POST",
          headers: { "content-type": "application/json" },
          body: payload,
          signal: controller ? controller.signal : undefined
        });
        if (!res.ok) {
          lastError = `HTTP ${res.status}`;
          continue;
        }
        const json = await res.json();
        if (json.error) {
          throw new JapSdkError(
            JapErrorCode.DOMAIN_NOT_FOUND,
            json.error.message || "EVM call reverted for domain resolution."
          );
        }
        return json.result;
      } catch (err) {
        if (err instanceof JapSdkError) throw err;
        lastError = err && err.message ? err.message : "Network error";
      } finally {
        if (timer) clearTimeout(timer);
      }
    }
    throw new JapSdkError(
      JapErrorCode.RPC_UNAVAILABLE,
      `All configured Polygon RPC endpoints failed (${lastError}).`
    );
  }
}

/**
 * Authoritative, read-only public .jap resolver querying Polygon eth_call directly.
 * Independent of any third-party brand or local device persistence.
 */
class PublicJapResolver {
  constructor(options = {}) {
    this.chainId = options.chainId ?? AMOY_CHAIN_ID;
    this.registryAddress = ethers.getAddress(
      options.registryAddress || "0x7a2c3f94b5e89a69cd3068e6580ff8b8245d0819"
    );
    this.rpcUrls =
      Array.isArray(options.rpcUrls) && options.rpcUrls.length > 0
        ? options.rpcUrls
        : this.chainId === AMOY_CHAIN_ID
          ? ["https://polygon-amoy-bor-rpc.publicnode.com", "https://polygon-amoy.drpc.org"]
          : ["https://polygon-bor-rpc.publicnode.com", "https://polygon-rpc.com"];
    this.cacheTtlSeconds = options.cacheTtlSeconds ?? 60;
    this.rateLimitMaxRequests = options.rateLimitMaxRequests ?? 30;
    this.rateLimitWindowMs = options.rateLimitWindowMs ?? 10000;
    this.transport = options.transport || new JsonRpcEthCallTransport();
    this.clockSeconds = options.clockSeconds || (() => Math.floor(Date.now() / 1000));
    this.clockMs = options.clockMs || (() => Date.now());
    this._cache = new Map();
    this._rateWindows = new Map();
  }

  async resolve(rawHandle, { callerKey = "global", bypassCache = false } = {}) {
    const stem = normalizeAndValidateStem(rawHandle);
    const nowSec = this.clockSeconds();

    if (!bypassCache && this._cache.has(stem)) {
      const entry = this._cache.get(stem);
      const effectiveExpiry = Math.min(entry.cacheExpiresAt, entry.resolution.expiresAt);
      if (nowSec < effectiveExpiry && entry.resolution.active) {
        return { ...entry.resolution, fromCache: true };
      }
      this._cache.delete(stem);
    }

    const retryAfter = this._checkAndRecordRateLimit(callerKey, this.clockMs());
    if (retryAfter > 0) {
      throw new JapSdkError(
        JapErrorCode.RATE_LIMITED,
        `Resolver rate limit exceeded. Retry in ${retryAfter}s.`,
        { retryAfterSeconds: retryAfter }
      );
    }

    const calldata = REGISTRY_INTERFACE.encodeFunctionData("resolveDomain", [stem]);
    const resultHex = await this.transport.ethCall(this.rpcUrls, this.registryAddress, calldata);

    if (!resultHex || resultHex === "0x") {
      throw new JapSdkError(
        JapErrorCode.DOMAIN_NOT_FOUND,
        `Domain '${stem}.jap' is not registered on chain ${this.chainId}.`
      );
    }

    let decoded;
    try {
      decoded = REGISTRY_INTERFACE.decodeFunctionResult("resolveDomain", resultHex);
    } catch (err) {
      throw new JapSdkError(
        JapErrorCode.RPC_UNAVAILABLE,
        `Failed to decode resolveDomain response for '${stem}.jap': ${err.message}`
      );
    }

    const owner = ethers.getAddress(decoded[0]);
    const expiresAt = Number(decoded[1]);
    const active = Boolean(decoded[2]);

    if (!active || owner === ethers.ZeroAddress) {
      throw new JapSdkError(
        JapErrorCode.DOMAIN_NOT_FOUND,
        `Domain '${stem}.jap' is inactive or revoked.`
      );
    }
    if (nowSec > expiresAt) {
      throw new JapSdkError(
        JapErrorCode.DOMAIN_EXPIRED,
        `Domain '${stem}.jap' expired at epoch ${expiresAt}.`,
        { expiresAt }
      );
    }

    const resolution = {
      domain: `${stem}.jap`,
      stem,
      ownerAddress: owner,
      chainId: this.chainId,
      did: `did:pkh:eip155:${this.chainId}:${owner.toLowerCase()}`,
      expiresAt,
      active,
      resolvedAt: nowSec,
      fromCache: false
    };

    const cacheExpiresAt = Math.min(nowSec + this.cacheTtlSeconds, expiresAt);
    if (cacheExpiresAt > nowSec) {
      this._cache.set(stem, { resolution, cacheExpiresAt });
    }
    return resolution;
  }

  invalidate(rawHandle) {
    const stem = String(rawHandle || "").trim().toLowerCase().replace(/\.jap$/, "");
    this._cache.delete(stem);
  }

  clearCache() {
    this._cache.clear();
  }

  _checkAndRecordRateLimit(callerKey, nowMs) {
    const windowStart = nowMs - this.rateLimitWindowMs;
    const queue = this._rateWindows.get(callerKey) || [];
    while (queue.length > 0 && queue[0] <= windowStart) {
      queue.shift();
    }
    if (queue.length >= this.rateLimitMaxRequests) {
      const waitMs = queue[0] + this.rateLimitWindowMs - nowMs;
      this._rateWindows.set(callerKey, queue);
      return Math.max(1, Math.ceil(waitMs / 1000));
    }
    queue.push(nowMs);
    this._rateWindows.set(callerKey, queue);
    return 0;
  }
}

/**
 * Third-party JAP ID Developer SDK.
 * Never handles or requests user private keys or mnemonic seed phrases.
 */
class JapIdSdk {
  constructor(options = {}) {
    this.resolver = options.resolver || new PublicJapResolver(options);
    this.chainId = this.resolver.chainId;
    this.registryAddress = this.resolver.registryAddress;
    this.fetchImpl = options.fetchImpl || globalThis.fetch;
  }

  async resolveIdentity(domainOrHandle, options = {}) {
    return this.resolver.resolve(domainOrHandle, options);
  }

  async verifyDomainOwnership(domainOrHandle, claimedAddress, { callerKey = "sdk" } = {}) {
    if (!ethers.isAddress(claimedAddress)) {
      throw new JapSdkError(JapErrorCode.INVALID_INPUT, `Invalid EVM address: ${claimedAddress}`);
    }
    const normalizedClaimed = ethers.getAddress(claimedAddress);
    const resolved = await this.resolver.resolve(domainOrHandle, { callerKey, bypassCache: true });
    if (resolved.ownerAddress.toLowerCase() !== normalizedClaimed.toLowerCase()) {
      throw new JapSdkError(
        JapErrorCode.OWNERSHIP_MISMATCH,
        `${resolved.domain} is owned by ${resolved.ownerAddress}, not ${normalizedClaimed}.`,
        { expectedOwner: normalizedClaimed, actualOwner: resolved.ownerAddress }
      );
    }
    return {
      domain: resolved.domain,
      claimedAddress: normalizedClaimed,
      authoritativeOwner: resolved.ownerAddress,
      isOwner: true,
      expiresAt: resolved.expiresAt,
      chainId: resolved.chainId
    };
  }

  verifyIdentitySignature({ message, signature, expectedSignerAddress }) {
    if (typeof message !== "string" || message.length === 0) {
      throw new JapSdkError(JapErrorCode.INVALID_INPUT, "Signed message cannot be empty.");
    }
    if (!ethers.isAddress(expectedSignerAddress)) {
      throw new JapSdkError(JapErrorCode.INVALID_INPUT, "Invalid expected signer address.");
    }
    let recovered;
    try {
      recovered = ethers.verifyMessage(message, signature);
    } catch (err) {
      throw new JapSdkError(JapErrorCode.INVALID_SIGNATURE, `Invalid secp256k1 signature: ${err.message}`);
    }
    const normalizedExpected = ethers.getAddress(expectedSignerAddress);
    if (recovered.toLowerCase() !== normalizedExpected.toLowerCase()) {
      throw new JapSdkError(
        JapErrorCode.INVALID_SIGNATURE,
        `Signature recovered ${recovered}, expected ${normalizedExpected}.`
      );
    }
    return ethers.getAddress(recovered);
  }

  async verifyHandleSignature({ domainOrHandle, message, signature, callerKey = "sdk" }) {
    const resolved = await this.resolver.resolve(domainOrHandle, { callerKey, bypassCache: false });
    this.verifyIdentitySignature({
      message,
      signature,
      expectedSignerAddress: resolved.ownerAddress
    });
    return resolved;
  }

  async readPublicIdentityMetadata(domainOrHandle, { callerKey = "sdk" } = {}) {
    const resolved = await this.resolver.resolve(domainOrHandle, { callerKey });
    const explorerBase =
      this.chainId === AMOY_CHAIN_ID ? "https://amoy.polygonscan.com/" : "https://polygonscan.com/";
    return {
      domain: resolved.domain,
      stem: resolved.stem,
      ownerAddress: resolved.ownerAddress,
      did: resolved.did,
      chainId: resolved.chainId,
      expiresAt: resolved.expiresAt,
      active: resolved.active,
      explorerAddressUrl: `${explorerBase}address/${resolved.ownerAddress}`,
      explorerRegistryUrl: `${explorerBase}address/${this.registryAddress}`
    };
  }

  async queryEtherscanV2({ chainId = this.chainId, module, action, params = {}, apiKey }) {
    const resolvedKey = (apiKey || process.env.ETHERSCAN_API_KEY || "").trim();
    if (!resolvedKey || resolvedKey === "MY_ETHERSCAN_API_KEY") {
      throw new JapSdkError(
        JapErrorCode.INVALID_INPUT,
        "ETHERSCAN_API_KEY is required for Etherscan V2 explorer queries."
      );
    }
    if (typeof this.fetchImpl !== "function") {
      throw new JapSdkError(JapErrorCode.RPC_UNAVAILABLE, "No fetch implementation available.");
    }
    const qs = new URLSearchParams({
      chainid: String(chainId),
      module,
      action,
      ...params,
      apikey: resolvedKey
    });
    const res = await this.fetchImpl(`${ETHERSCAN_V2_BASE_URL}?${qs.toString()}`);
    if (!res.ok) {
      throw new JapSdkError(JapErrorCode.RPC_UNAVAILABLE, `Etherscan V2 HTTP ${res.status}`);
    }
    return res.json();
  }
}

/**
 * Universal JAP ID Sign-In Protocol (Challenge-Response, Origin-Bound, Consent-Gated).
 */
class UniversalSignInProtocol {
  constructor(options = {}) {
    this.chainId = options.chainId ?? AMOY_CHAIN_ID;
    this.resolver = options.resolver || null;
    this.clockSeconds = options.clockSeconds || (() => Math.floor(Date.now() / 1000));
    this._consumedNonces = new Map();
    this._sessions = new Map();
  }

  static buildSignInMessage({
    rpDomain,
    originUri,
    chainId,
    challengeId,
    nonce,
    statement,
    targetHandle,
    issuedAt,
    expiresAt
  }) {
    const lines = [
      `${rpDomain} wants you to sign in with your JAP ID:`,
      "",
      statement,
      "",
      `URI: ${originUri}`,
      `Domain: ${rpDomain}`,
      `Chain ID: ${chainId}`
    ];
    if (targetHandle) {
      lines.push(`Handle: ${targetHandle}`);
    }
    lines.push(
      `Challenge ID: ${challengeId}`,
      `Nonce: ${nonce}`,
      `Issued At: ${issuedAt}`,
      `Expiration Time: ${expiresAt}`
    );
    return lines.join("\n");
  }

  createChallenge({
    rpDomain,
    originUri,
    statement = "Sign in securely using your JAP ID without exposing private keys.",
    targetHandle = null,
    ttlSeconds = 300
  }) {
    const cleanRp = String(rpDomain || "").trim().toLowerCase();
    const cleanOrigin = String(originUri || "").trim();
    if (!cleanRp || (!cleanOrigin.startsWith("https://") && !cleanOrigin.startsWith("app://"))) {
      throw new JapSdkError(
        JapErrorCode.INVALID_INPUT,
        "Relying party domain and valid https:// or app:// origin URI are required."
      );
    }
    if (ttlSeconds < 30 || ttlSeconds > 900) {
      throw new JapSdkError(JapErrorCode.INVALID_INPUT, "Challenge TTL must be between 30 and 900 seconds.");
    }

    const cleanHandle = targetHandle
      ? `${normalizeAndValidateStem(targetHandle)}.jap`
      : null;

    const now = this.clockSeconds();
    const expiresAt = now + ttlSeconds;
    const challengeId = `japsi_${crypto.randomBytes(8).toString("hex")}`;
    const nonce = crypto.randomBytes(16).toString("hex");
    const cleanStatement = String(statement || "").trim();

    const message = UniversalSignInProtocol.buildSignInMessage({
      rpDomain: cleanRp,
      originUri: cleanOrigin,
      chainId: this.chainId,
      challengeId,
      nonce,
      statement: cleanStatement,
      targetHandle: cleanHandle,
      issuedAt: now,
      expiresAt
    });

    return {
      challengeId,
      rpDomain: cleanRp,
      originUri: cleanOrigin,
      chainId: this.chainId,
      nonce,
      statement: cleanStatement,
      targetHandle: cleanHandle,
      issuedAt: now,
      expiresAt,
      message
    };
  }

  async verifyAndCreateSession({
    challenge,
    claimedAddress,
    signature,
    expectedRpDomain,
    expectedOriginUri,
    userConsented,
    sessionTtlSeconds = 3600
  }) {
    if (userConsented !== true) {
      throw new JapSdkError(
        JapErrorCode.CONSENT_REQUIRED,
        `User consent is required before signing in to ${challenge?.rpDomain || "application"}.`
      );
    }
    if (!ethers.isAddress(claimedAddress)) {
      throw new JapSdkError(JapErrorCode.INVALID_INPUT, "Invalid claimed wallet address.");
    }
    if (
      String(challenge.rpDomain).toLowerCase() !== String(expectedRpDomain || "").trim().toLowerCase() ||
      challenge.originUri !== String(expectedOriginUri || "").trim()
    ) {
      throw new JapSdkError(
        JapErrorCode.ORIGIN_MISMATCH,
        `Challenge origin mismatch: expected ${expectedRpDomain} @ ${expectedOriginUri}.`
      );
    }

    const now = this.clockSeconds();
    if (challenge.issuedAt > now + 30) {
      throw new JapSdkError(JapErrorCode.CHALLENGE_EXPIRED, "Challenge issuedAt timestamp is in the future.");
    }
    if (now > challenge.expiresAt) {
      throw new JapSdkError(JapErrorCode.CHALLENGE_EXPIRED, `Challenge expired at ${challenge.expiresAt}.`);
    }

    const expectedMsg = UniversalSignInProtocol.buildSignInMessage(challenge);
    if (challenge.message !== expectedMsg) {
      throw new JapSdkError(JapErrorCode.INVALID_INPUT, "Challenge message failed canonical verification.");
    }

    const replayKey = `${challenge.challengeId}:${challenge.nonce}`;
    if (this._consumedNonces.has(replayKey)) {
      throw new JapSdkError(JapErrorCode.REPLAY_DETECTED, "Challenge nonce has already been used.");
    }

    let recovered;
    try {
      recovered = ethers.verifyMessage(challenge.message, signature);
    } catch (err) {
      throw new JapSdkError(JapErrorCode.INVALID_SIGNATURE, `Signature recovery failed: ${err.message}`);
    }

    const checksumClaimed = ethers.getAddress(claimedAddress);
    if (recovered.toLowerCase() !== checksumClaimed.toLowerCase()) {
      throw new JapSdkError(
        JapErrorCode.INVALID_SIGNATURE,
        `Recovered signer ${recovered} does not match claimed address ${checksumClaimed}.`
      );
    }

    let verifiedHandle = null;
    if (challenge.targetHandle) {
      if (!this.resolver) {
        throw new JapSdkError(
          JapErrorCode.INVALID_INPUT,
          "PublicJapResolver is required to verify asserted .jap handle ownership."
        );
      }
      const resolved = await this.resolver.resolve(challenge.targetHandle, {
        callerKey: challenge.rpDomain,
        bypassCache: true
      });
      if (resolved.ownerAddress.toLowerCase() !== checksumClaimed.toLowerCase()) {
        throw new JapSdkError(
          JapErrorCode.OWNERSHIP_MISMATCH,
          `${resolved.domain} is owned on-chain by ${resolved.ownerAddress}, not ${checksumClaimed}.`
        );
      }
      verifiedHandle = resolved.domain;
    }

    // Consume single-use nonce after validation passes
    this._consumedNonces.set(replayKey, now);

    const boundedTtl = Math.min(Math.max(Number(sessionTtlSeconds) || 3600, 60), 86400);
    const session = {
      sessionId: `japsess_${crypto.randomBytes(12).toString("hex")}`,
      subjectAddress: checksumClaimed,
      subjectDid: `did:pkh:eip155:${challenge.chainId}:${checksumClaimed.toLowerCase()}`,
      verifiedHandle,
      rpDomain: challenge.rpDomain,
      originUri: challenge.originUri,
      chainId: challenge.chainId,
      issuedAt: now,
      expiresAt: now + boundedTtl,
      revoked: false
    };
    this._sessions.set(session.sessionId, session);
    return session;
  }

  validateSession(sessionId) {
    const sess = this._sessions.get(sessionId);
    if (!sess) {
      throw new JapSdkError(JapErrorCode.SESSION_NOT_FOUND, "Session not found.");
    }
    if (sess.revoked) {
      throw new JapSdkError(JapErrorCode.SESSION_REVOKED, "Session has been revoked.");
    }
    if (this.clockSeconds() > sess.expiresAt) {
      throw new JapSdkError(JapErrorCode.SESSION_EXPIRED, `Session expired at ${sess.expiresAt}.`);
    }
    return sess;
  }

  revokeSession(sessionId) {
    const sess = this._sessions.get(sessionId);
    if (!sess) return false;
    this._sessions.set(sessionId, { ...sess, revoked: true });
    return true;
  }
}

module.exports = {
  POLYGON_CHAIN_ID,
  AMOY_CHAIN_ID,
  OFFICIAL_AMOY_TEST_WALLET,
  ETHERSCAN_V2_BASE_URL,
  JapErrorCode,
  JapSdkError,
  normalizeAndValidateStem,
  JsonRpcEthCallTransport,
  PublicJapResolver,
  JapIdSdk,
  UniversalSignInProtocol
};
