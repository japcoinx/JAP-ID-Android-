# JAP ID v2.2 — Polygon Mainnet Deployment Plan

**Network:** Polygon Mainnet  
**EVM Chain ID:** `137`  
**Native Currency:** POL  
**Compiler:** Solidity `0.8.24` (EVM: `paris`, Optimizer: `200 runs`)  
**Deployment Toolchain:** Hardhat / Ethers.js v6  
**Execution Status:** HELD / AWAITING OWNER AUTHORIZATION (No Mainnet transactions broadcast)  

---

## 1. Sequential Deployment Pipeline

The four contracts must be deployed in strict order due to immutable cross-contract dependency addresses:

```
[Deployer Wallet: Nonce N] ──> Step 1: Deploy JAPIdentityRegistry(treasuryAddress)
                                        │ (Yields Address A)
[Deployer Wallet: Nonce N+1] ─> Step 2: Deploy JAPGuardianRegistry()
                                        │ (Yields Address B)
[Deployer Wallet: Nonce N+2] ─> Step 3: Deploy JAPRecoveryManager(Address B, Address A)
                                        │ (Yields Address C)
[Deployer Wallet: Nonce N+3] ─> Step 4: Call Address A.setRecoveryManager(Address C)
                                        │ (Wiring Transaction)
[Deployer Wallet: Nonce N+4] ─> Step 5: Deploy JAPSmartWallet(initialOwnerAddress)
                                        │ (Yields Address D)
[Deployer Wallet: Nonce N+5] ─> Step 6: Call Address A.setAdmin(safe3of5Address)
                                          (Governance Handoff)
```

---

## 2. Step-by-Step Execution & Constructor Parameters

### Step 1: Deploy `JAPIdentityRegistry`
- **Calldata / Constructor Parameter:** `address initialTreasury`
- **Value:** `TREASURY_ADDRESS` (designated multisig cold storage or project treasury; must not be `address(0)`).
- **Estimated Gas:** `2,443,979`
- **Output:** `registryAddress` (Address A).

### Step 2: Deploy `JAPGuardianRegistry`
- **Calldata / Constructor Parameter:** None.
- **Estimated Gas:** `1,119,959`
- **Output:** `guardianRegistryAddress` (Address B).

### Step 3: Deploy `JAPRecoveryManager`
- **Calldata / Constructor Parameters:**
  - `address _guardianRegistry`: `guardianRegistryAddress` (Address B from Step 2).
  - `address _identityRegistry`: `registryAddress` (Address A from Step 1).
- **Estimated Gas:** `1,331,978`
- **Output:** `recoveryManagerAddress` (Address C).

### Step 4: Wire Authorization (`setRecoveryManager`)
- **Target Contract:** `JAPIdentityRegistry` (Address A).
- **Function:** `setRecoveryManager(address _recoveryManager)`
- **Argument:** `recoveryManagerAddress` (Address C from Step 3).
- **Caller:** Deployer account (`onlyAdmin`).
- **Estimated Gas:** `47,659`
- **Verification:** Execute read-only call `identityRegistry.recoveryManager() == Address C`.

### Step 5: Deploy Reference `JAPSmartWallet`
- **Calldata / Constructor Parameter:** `address initialOwner`
- **Value:** Deployer address or designated wallet owner.
- **Estimated Gas:** `466,889`
- **Output:** `smartWalletAddress` (Address D).

### Step 6: Hand Off Administration to 3-of-5 Safe
- **Target Contract:** `JAPIdentityRegistry` (Address A).
- **Function:** `setAdmin(address newAdmin)`
- **Argument:** `SAFE_3_OF_5_MULTISIG_ADDRESS`
- **Caller:** Deployer account (`onlyAdmin`).
- **Estimated Gas:** `29,480`
- **Verification:** Execute read-only call `identityRegistry.admin() == SAFE_3_OF_5_MULTISIG_ADDRESS`.

---

## 3. Post-Deployment Verification & Explorer Publishing

Immediately following transaction confirmation:
1. **Source Code Verification on Polygonscan:**
   ```bash
   npx hardhat verify --network polygon <JAPIdentityRegistry_ADDRESS> <TREASURY_ADDRESS>
   npx hardhat verify --network polygon <JAPGuardianRegistry_ADDRESS>
   npx hardhat verify --network polygon <JAPRecoveryManager_ADDRESS> <JAPGuardianRegistry_ADDRESS> <JAPIdentityRegistry_ADDRESS>
   npx hardhat verify --network polygon <JAPSmartWallet_ADDRESS> <OWNER_ADDRESS>
   ```
2. **On-Chain Getter Audit (Read-Only via Preflight Script):**
   - Query `registry.admin()` -> Confirms Safe multisig address.
   - Query `registry.treasury()` -> Confirms designated protocol treasury.
   - Query `registry.recoveryManager()` -> Confirms deployed recovery manager.
   - Query `recoveryManager.guardianRegistry()` -> Confirms deployed guardian registry.
   - Query `recoveryManager.identityRegistry()` -> Confirms deployed identity registry.
   - Query `registry.isDomainAvailable("satoshi")` -> Returns `true`.
   - Query `smartWallet.owner()` -> Confirms designated owner.

---

## 4. Rollback & Emergency Contingency Procedures

- **Pre-Step 4 Failure (Interrupted Deployment):** If any deployment transaction in Steps 1–3 reverts or experiences gas exhaustion, the pipeline stops immediately. Because contracts are immutable, contracts already deployed remain inert until `setRecoveryManager` is wired. Re-run after adjusting gas price parameters.
- **Failed Authorization Wiring (Step 4 Revert):** If `setRecoveryManager` fails, the deployer re-submits with higher priority fee. `JAPIdentityRegistry` cannot process any recovery requests until this transaction succeeds.
- **Compromised Deployer Key Contingency:** If the deployer private key is suspected of compromise before Step 6 completes, immediately broadcast Step 6 (`setAdmin(safe3of5Address)`) to lock administrative control into the hardware multisig.
