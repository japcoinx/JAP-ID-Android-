# JAP ID v2.2 — Definitive Smart Contract Inventory

**Project:** JAP ID Protocol  
**Target Platform:** Polygon Mainnet (EVM Chain ID: 137)  
**Reference Testnet:** Polygon Amoy (EVM Chain ID: 80002)  
**Solidity Compiler Version:** `0.8.24` (EVM target: `paris`)  
**Optimizer Configuration:** Enabled (`runs: 200`)  
**Repository Branch:** `mainnet-preparation-rc1`  

---

## 1. Architectural Reconciliation & Legacy Inquiries

### Reconciliation: `JAPDomainRegistry` vs `JAPIdentityRegistry`
- **Finding:** In earlier JAP ID specifications, domain management and identity binding were described under separate names (`JAPDomainRegistry`). In the authoritative v2.2 architecture, all domain operations—unique stem validation, `.jap` registration, resolution, renewal, transfer, and enumerable ownership indexing—are **fully unified into `JAPIdentityRegistry.sol`**.
- **Reasoning:** Unifying the domain registry and identity registry prevents cross-contract authorization latency, eliminates duplicate address-to-handle mappings, and ensures that account recovery automatically re-assigns domain ownership without requiring external inter-contract callbacks.

### Reconciliation: `JAPCredentialRegistry` vs Off-Chain W3C Verifiable Credentials
- **Finding:** There is no separate on-chain `JAPCredentialRegistry.sol` deployed in v2.2.
- **Architectural Analysis:** In compliance with decentralized identity standards (W3C DID Core and `did:pkh:eip155:137`), **sensitive credential attributes and PII are strictly kept off-chain**. Verifiable Credentials (VCs) are issued and signed via EIP-191 personal signs by authorized trusted issuers (`TrustedIssuer` registry in Android / client SDK).
- **On-Chain Footprint:** On-chain storage is reserved for authoritative identifier ownership (`.jap` domains and EVM address controllers), while selective disclosure presentations (VP) are cryptographically verified off-chain. This guarantees user privacy and GDPR/CCPA compliance by preventing immutable on-chain leakage of identity claims.

---

## 2. Core Protocol Contract Catalog

### Contract 1: `JAPIdentityRegistry`
- **Solidity Source Path:** `contracts/JAPIdentityRegistry.sol`
- **Compiler Version:** `0.8.24` (Optimizer: `runs: 200`)
- **Constructor Parameters:**
  - `address initialTreasury`: Initial recipient of domain registration and renewal protocol fees. Must not be `address(0)`.
- **Access-Control Model:** Single-admin role (`onlyAdmin`), initialized to `msg.sender` (deployer) upon construction. Intended to be transferred to a 3-of-5 Safe multisig prior to production activation.
- **Owner / Admin State:** Stored in `address public admin`.
- **Treasury Configuration:** Stored in `address public treasury`. Configurable by admin via `setTreasury(address)`.
- **Contract Dependencies:** Interacts with `JAPRecoveryManager` via `setRecoveryManager(address)`.
- **Required Deployment Order:** **1st** in sequence.
- **Required Post-Deployment Configuration:** Must call `setRecoveryManager(recoveryManagerAddress)` once `JAPRecoveryManager` is deployed.
- **Key External Functions:**
  - `registerDomain(string calldata stem)` (payable): Registers a 2–32 char lowercase alphanumeric `.jap` domain for 1 year.
  - `resolveDomain(string calldata stem)`: Public view returning `(address owner, uint256 expiresAt, bool active)`.
  - `renewDomain(string calldata stem)` (payable): Extends domain expiration by 1 year.
  - `transferDomain(string calldata stem, address newOwner)`: Transfers domain ownership.
  - `recoverDomain(address expectedOldOwner, string calldata stem, address newOwner)`: Restricted to authorized `recoveryManager`.
  - `recoverAccount(address oldOwner, address newOwner, uint256 maxCount)`: Batch recovery of up to 25 domains.
  - `setRegistrationFee(uint256 newFee)`: Admin fee configuration (default `0` on testnet).
- **Security Considerations:**
  - Strict regex-equivalent stem validation (lowercase alphanumeric only, no leading/trailing hyphens, 2–32 chars, reserved name blacklist).
  - Reentrancy protection and pull-over-push patterns on treasury forwarding and fee refunds.
  - Enumerable ownership array cleanup with swap-and-pop to prevent unbounded gas loops.
  - Batch recovery capped at `MAX_BATCH_RECOVERY = 25`.

---

### Contract 2: `JAPGuardianRegistry`
- **Solidity Source Path:** `contracts/JAPGuardianRegistry.sol`
- **Compiler Version:** `0.8.24` (Optimizer: `runs: 200`)
- **Constructor Parameters:** None.
- **Access-Control Model:** Completely self-custodial and decentralized. Each user controls their own guardian configuration (`msg.sender` is account authority).
- **Owner / Admin State:** No administrative backdoor or protocol admin.
- **Treasury Configuration:** None.
- **Contract Dependencies:** None (standalone registry).
- **Required Deployment Order:** **2nd** in sequence.
- **Required Post-Deployment Configuration:** None.
- **Key External Functions:**
  - `addGuardian(address guardian, string calldata label)`: Adds a trusted guardian (max 5). Auto-adjusts threshold to 3 when count ≥ 3.
  - `removeGuardian(address guardian)`: Removes a guardian and bounds threshold if necessary.
  - `setThreshold(uint256 newThreshold)`: User sets custom quorum (1 to guardian count).
  - `isGuardian(address account, address guardian)`: Public view query.
  - `getGuardians(address account)`: Returns array of active guardians.
- **Security Considerations:**
  - Account cannot register self as guardian (`SEC-07`).
  - Zero-address checks and duplicate guardian prevention.
  - Automatic threshold reduction if removing a guardian leaves threshold greater than guardian count.

---

### Contract 3: `JAPRecoveryManager`
- **Solidity Source Path:** `contracts/JAPRecoveryManager.sol`
- **Compiler Version:** `0.8.24` (Optimizer: `runs: 200`)
- **Constructor Parameters:**
  - `address _guardianRegistry`: Address of deployed `JAPGuardianRegistry`.
  - `address _identityRegistry`: Address of deployed `JAPIdentityRegistry`.
- **Access-Control Model:** Role-gated by registered guardians and account owners. No protocol admin backdoor.
- **Owner / Admin State:** Immutable references to registries (`guardianRegistry`, `identityRegistry`).
- **Treasury Configuration:** None.
- **Contract Dependencies:** Requires both `JAPGuardianRegistry` and `JAPIdentityRegistry`.
- **Required Deployment Order:** **3rd** in sequence.
- **Required Post-Deployment Configuration:** Must be authorized on `JAPIdentityRegistry` via `registry.setRecoveryManager(recoveryManagerAddress)`.
- **Key External Functions:**
  - `initiateRecovery(address account, address newSigner)`: Initiates a recovery session, starting 48-hour cooling-off.
  - `approveRecovery(address account)`: Authenticated guardian approval (`msg.sender` must be active guardian).
  - `executeRecovery(address account)`: Executes recovery after cooling-off period and threshold approval.
  - `recoverSpecificDomain(address account, string calldata stem)`: High-priority domain recovery under active verified session.
  - `cancelRecovery(address account)`: Account owner can cancel any active recovery session.
- **Security Considerations:**
  - `COOLING_OFF_PERIOD = 48 hours` strictly enforced on-chain.
  - `SESSION_VALIDITY = 7 days` prevents stale session execution.
  - Monotonically increasing `accountSessionNonce` ensures approvals cannot be replayed across sessions.
  - Active sessions cannot be overwritten without explicit cancellation or expiry.
  - `recoverSpecificDomain` enforces `domain.owner == expectedOldOwner` to prevent cross-account domain theft (`SEC-3.5`).

---

### Contract 4: `JAPSmartWallet`
- **Solidity Source Path:** `contracts/JAPSmartWallet.sol`
- **Compiler Version:** `0.8.24` (Optimizer: `runs: 200`)
- **Constructor Parameters:**
  - `address _owner`: Initial owner of the smart wallet account.
- **Access-Control Model:** Owner-restricted (`onlyOwner`).
- **Owner / Admin State:** Stored in `address public owner`.
- **Treasury Configuration:** None.
- **Contract Dependencies:** None.
- **Required Deployment Order:** **4th** in sequence (deployed as reference instance / factory template).
- **Required Post-Deployment Configuration:** None.
- **Key External Functions:**
  - `executeTransaction(address target, uint256 value, bytes calldata data)`: Arbitrary EVM execution gated by owner.
  - `rotateSigner(address newOwner)`: Rotates smart wallet controller key.
- **Security Considerations:**
  - Reentrancy and revert handling on external call execution.
  - Zero-address and self-rotation checks.

---

## 3. Deployment & Dependency Matrix

```
[1. JAPIdentityRegistry] ──(wires setRecoveryManager)──> [3. JAPRecoveryManager]
                                                                  │
[2. JAPGuardianRegistry] ─────────────────────────────────────────┘

[4. JAPSmartWallet] (Standalone Reference Instance)
```

| Step | Contract | Constructor Args | Depends On | Post-Config Action |
|---|---|---|---|---|
| **1** | `JAPIdentityRegistry` | `(initialTreasury)` | None | None |
| **2** | `JAPGuardianRegistry` | `()` | None | None |
| **3** | `JAPRecoveryManager` | `(guardianRegistry, identityRegistry)` | Step 1, Step 2 | Call `registry.setRecoveryManager(recoveryManager)` |
| **4** | `JAPSmartWallet` | `(initialOwner)` | None | None |
| **5** | Admin Transfer | N/A | Steps 1–4 | Call `registry.setAdmin(safe3of5Address)` |
