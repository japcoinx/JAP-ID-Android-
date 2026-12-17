# JAP ID v2.2 — Safe 3-of-5 Multisig Administration Architecture

**Network:** Polygon Mainnet (Chain ID: `137`)  
**Multisig Protocol:** Safe (formerly Gnosis Safe)  
**Quorum Structure:** 3-of-5 Threshold (3 required signatures out of 5 distinct signers)  
**Policy Status:** DESIGNED & PENDING DEPLOYMENT (No placeholder treated as deployed)  

---

## 1. Signer Allocation & Hardware Isolation Requirements

To eliminate single points of failure, the 5 signers must be controlled by separate trusted entities or isolated hardware signers across distinct physical environments:

| Signer Slot | Role Description | Required Key Custody Type | Operational Separation |
|---|---|---|---|
| **Signer 1** | Primary Protocol Lead | Hardware Wallet (Ledger / Trezor) | Cold storage; independent workstation |
| **Signer 2** | Lead Blockchain Engineer | Hardware Wallet (Ledger / Trezor) | Cold storage; separate geographical location |
| **Signer 3** | Security Auditor / Guardian Lead | Hardware Wallet (ColdCard / GridPlus) | Independent institutional custody |
| **Signer 4** | Operations / Compliance Lead | Hardware Wallet (Ledger / Trezor) | Air-gapped key generation |
| **Signer 5** | Disaster Recovery Backup Key | Hardware Wallet in Bank Safe Deposit | Offline seed backup; emergency use only |

---

## 2. Privileged Function Matrix & Control Mapping

Every privileged function across the protocol is mapped to its authorized controller:

| Contract | Privileged Function | Caller Restriction | Safe Multisig Control Responsibility |
|---|---|---|---|
| **`JAPIdentityRegistry`** | `setAdmin(address newAdmin)` | `onlyAdmin` | Safe holds `admin`; transfers require 3-of-5 sign-off. |
| **`JAPIdentityRegistry`** | `setTreasury(address newTreasury)`| `onlyAdmin` | Controls protocol fee destination; requires 3-of-5 sign-off. |
| **`JAPIdentityRegistry`** | `setRecoveryManager(address mgr)` | `onlyAdmin` | Authorized recovery router address; requires 3-of-5 sign-off. |
| **`JAPIdentityRegistry`** | `setRegistrationFee(uint256 fee)` | `onlyAdmin` | Modifies domain registration/renewal fees. |
| **`JAPIdentityRegistry`** | `recoverDomain(...)` | `onlyRecoveryManager` | **CANNOT** be called by Admin or deployer; callable **only** by `JAPRecoveryManager`. |
| **`JAPIdentityRegistry`** | `recoverAccount(...)` | `onlyRecoveryManager` | **CANNOT** be called by Admin or deployer; callable **only** by `JAPRecoveryManager`. |
| **`JAPGuardianRegistry`** | `addGuardian`, `removeGuardian` | `msg.sender` | **Self-custodial** by end-user; Safe has zero unilateral access to user guardians. |
| **`JAPRecoveryManager`** | `initiateRecovery`, `approveRecovery`| User / Guardian | Gated by 48-hour cooling-off + 3-of-5 user guardian quorum; zero protocol backdoors. |
| **`JAPSmartWallet`** | `executeTransaction`, `rotateSigner` | `onlyOwner` | Account owner only; zero protocol admin access. |

---

## 3. Safe Creation & Verification Procedure (Step-by-Step)

1. **Deploy Safe on Polygon Mainnet:**
   - Navigate to [Safe Global Web Interface](https://app.safe.global/) or use the Safe CLI on network `Polygon` (Chain ID `137`).
   - Connect deployer wallet; select "Create Safe".
   - Name: `JAP ID Protocol Governance Safe`.
   - Enter the 5 verified hardware wallet addresses.
   - Configure threshold: **`3`**.
   - Review creation transaction parameters and broadcast on Polygon Mainnet.

2. **Verify Safe Bytecode & Proxy:**
   - Verify that the deployed Safe contract resolves to the official Safe Proxy Factory v1.4.1+ deployment on Polygon.
   - Execute a read-only query on the deployed Safe:
     - `safe.getThreshold()` must return `3`.
     - `safe.getOwners()` must return exactly the 5 designated addresses.

3. **Protocol Ownership Transfer Transaction:**
   - Deploy contracts using `scripts/deploy.js` via designated deployer key.
   - Once all 4 contracts and initial wiring are confirmed, the deployer submits:
     ```solidity
     identityRegistry.setAdmin(deployedSafeAddress);
     ```
   - Verify on-chain via read-only call:
     ```solidity
     assert(identityRegistry.admin() == deployedSafeAddress);
     ```

4. **Verify Revocation of Deployer Key:**
   - Confirm that the temporary deployer address no longer possesses any admin access on `JAPIdentityRegistry`.
   - The deployer private key can now be decommissioned or archived.

---

## 4. Emergency & Pause Protocol

- **Zero Arbitrary Freezes:** `JAPIdentityRegistry` does not include an arbitrary balance-seizing pause mechanism. This guarantees self-sovereignty for `.jap` domain holders.
- **Circuit Breaker for Fees:** In the event of an economic anomaly or currency de-pegging, the 3-of-5 Safe multisig can call `setRegistrationFee(0)` or adjust the fee in Wei.
- **Treasury Isolation:** In the event of an issue with the operational treasury wallet, the Safe can redirect incoming protocol fees to an isolated cold storage vault by invoking `setTreasury(newVaultAddress)`.
