export declare const POLYGON_CHAIN_ID: number;
export declare const AMOY_CHAIN_ID: number;
export declare const OFFICIAL_AMOY_TEST_WALLET: string;
export declare const ETHERSCAN_V2_BASE_URL: string;

export declare const JapErrorCode: Readonly<{
  INVALID_INPUT: "INVALID_INPUT";
  INVALID_DOMAIN: "INVALID_DOMAIN";
  DOMAIN_NOT_FOUND: "DOMAIN_NOT_FOUND";
  DOMAIN_EXPIRED: "DOMAIN_EXPIRED";
  OWNERSHIP_MISMATCH: "OWNERSHIP_MISMATCH";
  INVALID_SIGNATURE: "INVALID_SIGNATURE";
  RATE_LIMITED: "RATE_LIMITED";
  RPC_UNAVAILABLE: "RPC_UNAVAILABLE";
  ORIGIN_MISMATCH: "ORIGIN_MISMATCH";
  CHALLENGE_EXPIRED: "CHALLENGE_EXPIRED";
  REPLAY_DETECTED: "REPLAY_DETECTED";
  CONSENT_REQUIRED: "CONSENT_REQUIRED";
  SESSION_NOT_FOUND: "SESSION_NOT_FOUND";
  SESSION_EXPIRED: "SESSION_EXPIRED";
  SESSION_REVOKED: "SESSION_REVOKED";
}>;

export type JapErrorCodeType = (typeof JapErrorCode)[keyof typeof JapErrorCode];

export declare class JapSdkError extends Error {
  code: JapErrorCodeType;
  details: Record<string, unknown>;
  constructor(code: JapErrorCodeType, message: string, details?: Record<string, unknown>);
}

export interface PublicJapResolution {
  domain: string;
  stem: string;
  ownerAddress: string;
  chainId: number;
  did: string;
  expiresAt: number;
  active: boolean;
  resolvedAt: number;
  fromCache: boolean;
}

export interface DomainOwnershipVerification {
  domain: string;
  claimedAddress: string;
  authoritativeOwner: string;
  isOwner: boolean;
  expiresAt: number;
  chainId: number;
}

export interface PublicIdentityMetadata {
  domain: string;
  stem: string;
  ownerAddress: string;
  did: string;
  chainId: number;
  expiresAt: number;
  active: boolean;
  explorerAddressUrl: string;
  explorerRegistryUrl: string;
}

export interface UniversalSignInChallenge {
  challengeId: string;
  rpDomain: string;
  originUri: string;
  chainId: number;
  nonce: string;
  statement: string;
  targetHandle: string | null;
  issuedAt: number;
  expiresAt: number;
  message: string;
}

export interface UniversalAuthSession {
  sessionId: string;
  subjectAddress: string;
  subjectDid: string;
  verifiedHandle: string | null;
  rpDomain: string;
  originUri: string;
  chainId: number;
  issuedAt: number;
  expiresAt: number;
  revoked: boolean;
}

export interface EthCallTransport {
  ethCall(rpcUrls: string[], toContract: string, calldataHex: string): Promise<string>;
}

export interface ResolverOptions {
  chainId?: number;
  registryAddress?: string;
  rpcUrls?: string[];
  cacheTtlSeconds?: number;
  rateLimitMaxRequests?: number;
  rateLimitWindowMs?: number;
  transport?: EthCallTransport;
  clockSeconds?: () => number;
  clockMs?: () => number;
}

export declare function normalizeAndValidateStem(rawHandle: string): string;

export declare class JsonRpcEthCallTransport implements EthCallTransport {
  constructor(options?: { fetchImpl?: typeof fetch; timeoutMs?: number });
  ethCall(rpcUrls: string[], toContract: string, calldataHex: string): Promise<string>;
}

export declare class PublicJapResolver {
  readonly chainId: number;
  readonly registryAddress: string;
  constructor(options?: ResolverOptions);
  resolve(rawHandle: string, options?: { callerKey?: string; bypassCache?: boolean }): Promise<PublicJapResolution>;
  invalidate(rawHandle: string): void;
  clearCache(): void;
}

export declare class JapIdSdk {
  readonly resolver: PublicJapResolver;
  readonly chainId: number;
  readonly registryAddress: string;
  constructor(options?: ResolverOptions & { resolver?: PublicJapResolver; fetchImpl?: typeof fetch });
  resolveIdentity(domainOrHandle: string, options?: { callerKey?: string; bypassCache?: boolean }): Promise<PublicJapResolution>;
  verifyDomainOwnership(domainOrHandle: string, claimedAddress: string, options?: { callerKey?: string }): Promise<DomainOwnershipVerification>;
  verifyIdentitySignature(args: { message: string; signature: string; expectedSignerAddress: string }): string;
  verifyHandleSignature(args: { domainOrHandle: string; message: string; signature: string; callerKey?: string }): Promise<PublicJapResolution>;
  readPublicIdentityMetadata(domainOrHandle: string, options?: { callerKey?: string }): Promise<PublicIdentityMetadata>;
  queryEtherscanV2(args: { chainId?: number; module: string; action: string; params?: Record<string, string>; apiKey?: string }): Promise<unknown>;
}

export declare class UniversalSignInProtocol {
  constructor(options?: { chainId?: number; resolver?: PublicJapResolver | null; clockSeconds?: () => number });
  static buildSignInMessage(args: {
    rpDomain: string;
    originUri: string;
    chainId: number;
    challengeId: string;
    nonce: string;
    statement: string;
    targetHandle: string | null;
    issuedAt: number;
    expiresAt: number;
  }): string;
  createChallenge(args: {
    rpDomain: string;
    originUri: string;
    statement?: string;
    targetHandle?: string | null;
    ttlSeconds?: number;
  }): UniversalSignInChallenge;
  verifyAndCreateSession(args: {
    challenge: UniversalSignInChallenge;
    claimedAddress: string;
    signature: string;
    expectedRpDomain: string;
    expectedOriginUri: string;
    userConsented: boolean;
    sessionTtlSeconds?: number;
  }): Promise<UniversalAuthSession>;
  validateSession(sessionId: string): UniversalAuthSession;
  revokeSession(sessionId: string): boolean;
}
