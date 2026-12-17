# JAP ID v2.2 — Polygon Mainnet Deployment Runbook

**Audience:** Lead Blockchain Engineer / Protocol Deployer  
**Target Network:** Polygon Mainnet (Chain ID: `137`)  
**Prerequisites:** 3.0+ POL funded on deployer address; Safe 3-of-5 Multisig deployed; Owner written authorization received.  

---

## Phase 0: Pre-Deployment Isolation & Preflight (Strictly Read-Only)

1. **Verify Git Branch:**
   ```bash
   git branch --show-current
   # Output must be: mainnet-preparation-rc1
   ```

2. **Run Read-Only Preflight Verification:**
   ```bash
   node deployment/mainnet-preparation/preflight-readonly.js
   ```
   *Verify:*
   - RPC connection established to Polygon Mainnet.
   - Detected Chain ID equals `137`.
   - Deployer wallet balance is ≥ `2.0 POL`.
   - No secret values printed to console.

3. **Confirm Test Suites Pass Cleanly:**
   ```bash
   npx hardhat test
   node --test sdk/js/test/sdk.test.js
   ./gradlew :app:testDebugUnitTest --tests com.example.PolygonEvmIntegrationTests --tests com.example.ResolverAndSdkTests
   ```

---

## Phase 1: Mainnet Deployment Execution (Owner Authorization Required)

*DO NOT EXECUTE WITHOUT EXPLICIT SIGN-OFF.*

1. **Export Protected Environment Variables in Ephemeral Terminal Session:**
   ```bash
   # In secure, isolated terminal session (do not write to disk or commit to Git):
   export POLYGON_MAINNET_RPC_URL="https://polygon-bor-rpc.publicnode.com"
   export TREASURY_ADDRESS="<OFFICIAL_POLYGON_TREASURY_ADDRESS>"
   export SAFE_MULTISIG_ADDRESS="<DEPLOYED_SAFE_3_OF_5_ADDRESS>"
   export DEPLOYER_PRIVATE_KEY="<PROTECTED_DEPLOYER_PRIVATE_KEY>"
   ```

2. **Execute Deployment & Wiring Pipeline:**
   ```bash
   npx hardhat run scripts/deploy.js --network polygon
   ```

3. **Verify Deployment Summary Output:**
   - Confirm all 4 contract addresses and transaction hashes written to `deployment-summary.json`.
   - Ensure `setRecoveryManager` transaction confirmed with status `0x1`.

---

## Phase 2: Governance Transfer to Safe 3-of-5

1. **Transfer `JAPIdentityRegistry` Admin to Safe:**
   ```bash
   node -e '
   const { ethers } = require("hardhat");
   (async () => {
     const [deployer] = await ethers.getSigners();
     const summary = require("./deployment-summary.json");
     const reg = await ethers.getContractAt("JAPIdentityRegistry", summary.contracts.JAPIdentityRegistry.address);
     const safeAddr = process.env.SAFE_MULTISIG_ADDRESS;
     console.log("Transferring admin to Safe:", safeAddr);
     const tx = await reg.setAdmin(safeAddr);
     await tx.wait();
     console.log("Transferred! Admin is now:", await reg.admin());
   })();
   '
   ```

2. **Verify Admin Lock:**
   Confirm that calling `registry.admin()` returns the Safe 3-of-5 multisig address.

---

## Phase 3: Explorer Etherscan / Polygonscan Verification

1. **Submit Source Code to Polygonscan (Etherscan V2 API):**
   ```bash
   npx hardhat verify --network polygon <JAPIdentityRegistry_ADDRESS> <TREASURY_ADDRESS>
   npx hardhat verify --network polygon <JAPGuardianRegistry_ADDRESS>
   npx hardhat verify --network polygon <JAPRecoveryManager_ADDRESS> <JAPGuardianRegistry_ADDRESS> <JAPIdentityRegistry_ADDRESS>
   npx hardhat verify --network polygon <JAPSmartWallet_ADDRESS> <OWNER_ADDRESS>
   ```

---

## Phase 4: Client & SDK Configuration Update

1. **Update `deployment/mainnet-preparation/polygon-mainnet.manifest.json`:**
   Populate all deployed addresses and confirmed block numbers.
2. **Update Android `JapIdPolygon.kt` Constants:**
   Set `DEFAULT_IDENTITY_REGISTRY_ADDRESS` and `DEFAULT_RECOVERY_MANAGER_ADDRESS` to the newly confirmed Mainnet addresses.
3. **Decommission Ephemeral Deployer Session:**
   Close terminal session; clear terminal history; verify zero private keys retained.
