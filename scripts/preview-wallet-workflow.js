"use strict";

const fs = require("fs");
const path = require("path");
const { ethers } = require("ethers");
const { BrowserWalletDeployer, REQUIRED_OWNER_ADDRESS } = require("../deployment/mainnet-preparation/browser-wallet-deployer");

async function main() {
  console.log("================================================================================");
  console.log("   JAP ID v2.2 — UNISWAP WALLET / WALLETCONNECT DEPLOYMENT PREVIEW DEMO         ");
  console.log("================================================================================");
  console.log("Target Network:         Polygon PoS Mainnet (EVM Chain ID: 137)");
  console.log("Approved Owner Address: 0xaD219C62746EFfde793D5571520C5badee5B6eC2");
  console.log("Mode:                   NON-CUSTODIAL PREVIEW (ZERO BROADCAST)");
  console.log("================================================================================\n");

  const artifactPath = path.join(__dirname, "../deployment/mainnet-preparation/browser-deployment/artifacts.json");
  const artifacts = JSON.parse(fs.readFileSync(artifactPath, "utf-8"));

  const deployer = new BrowserWalletDeployer(artifacts, {
    requiredChainId: 137n,
    requiredOwnerAddress: REQUIRED_OWNER_ADDRESS
  });

  const predicted = deployer.predictAddresses(REQUIRED_OWNER_ADDRESS, 0);

  console.log("--------------------------------------------------------------------------------");
  console.log("PREDICTED DETERMINISTIC CREATE ADDRESSES (Starting at Account Nonce 0):");
  console.log("--------------------------------------------------------------------------------");
  console.log(` - Step 1: JAPIdentityRegistry: ${predicted.JAPIdentityRegistry}`);
  console.log(` - Step 2: JAPGuardianRegistry: ${predicted.JAPGuardianRegistry}`);
  console.log(` - Step 3: JAPRecoveryManager:  ${predicted.JAPRecoveryManager}`);
  console.log(` - Step 5: JAPSmartWallet:      ${predicted.JAPSmartWallet}`);
  console.log("--------------------------------------------------------------------------------\n");

  // Create a mock EIP-1193 signer to simulate the preview generation
  const mockSigner = {
    provider: {
      getNetwork: async () => ({ chainId: 137n, name: "polygon" }),
      getBalance: async () => ethers.parseEther("20.00025"),
      getTransactionCount: async () => 0,
      getCode: async () => "0x"
    },
    getAddress: async () => REQUIRED_OWNER_ADDRESS
  };

  const stepsMeta = [
    { name: "JAPIdentityRegistry", type: "CONTRACT_CREATION" },
    { name: "JAPGuardianRegistry", type: "CONTRACT_CREATION" },
    { name: "JAPRecoveryManager", type: "CONTRACT_CREATION" },
    { name: "setRecoveryManager", type: "CONTRACT_CALL" },
    { name: "JAPSmartWallet", type: "CONTRACT_CREATION" }
  ];

  // Populate mock state sequentially to generate all 5 previews
  deployer.state.deployedAddresses.JAPIdentityRegistry = predicted.JAPIdentityRegistry;
  deployer.state.deployedAddresses.JAPGuardianRegistry = predicted.JAPGuardianRegistry;
  deployer.state.deployedAddresses.JAPRecoveryManager = predicted.JAPRecoveryManager;

  for (let i = 0; i < 5; i++) {
    // Set mock nonce matching step
    mockSigner.provider.getTransactionCount = async () => i;

    const preview = await deployer.prepareStepPreview(i, mockSigner);

    console.log(`================================================================================`);
    console.log(`TRANSACTION PREVIEW ${preview.step} OF 5: ${preview.contractName.toUpperCase()}`);
    console.log(`================================================================================`);
    console.log(` • Operation Type:       ${preview.transactionType}`);
    console.log(` • Required Nonce:       ${preview.expectedNonce}`);
    console.log(` • Destination / Target: ${preview.destination}`);
    console.log(` • Predicted Address:    ${preview.predictedAddress}`);
    console.log(` • Gas Limit:            ${preview.gasLimit.toString()} units`);
    console.log(` • Value:                ${preview.rawTransaction.value.toString()} POL`);
    console.log(` • Calldata Summary:     ${preview.calldataSummary}`);
    if (preview.constructorArgs && preview.constructorArgs.length > 0) {
      console.log(` • Constructor Args:     ${JSON.stringify(preview.constructorArgs)}`);
    }
    console.log(` • Raw Calldata Size:    ${(preview.rawTransaction.data.length - 2) / 2} bytes`);
    console.log(` • Raw Calldata Prefix:  ${preview.rawTransaction.data.slice(0, 42)}...`);
    console.log(` • Required Confirmation:User must tap 'Approve' inside Uniswap Wallet`);
    console.log(`--------------------------------------------------------------------------------\n`);
  }

  console.log("================================================================================");
  console.log("SAFETY GATES & ERROR CONTROL SUMMARY:");
  console.log("================================================================================");
  console.log(" [✓] GATE 1: Zero Private Key Exposure — Fully handled via EIP-1193 / BrowserProvider");
  console.log(" [✓] GATE 2: Strict Owner Check       — Rejects any wallet except 0xaD219C62746EFfde793D5571520C5badee5B6eC2");
  console.log(" [✓] GATE 3: Strict Network Check     — Requires Chain ID 137 (Polygon Mainnet)");
  console.log(" [✓] GATE 4: User Rejection Handling  — Immediate halt on wallet cancellation (code 4001)");
  console.log(" [✓] GATE 5: Zero Auto-Retries        — Never sends duplicate transactions on failure");
  console.log(" [✓] GATE 6: On-Chain Address Check   — Compares receipt contractAddress with predicted CREATE");
  console.log(" [✓] GATE 7: Bytecode Verification    — Confirms deployed bytecode is non-empty (eth_getCode)");
  console.log("================================================================================");
}

main().catch(console.error);
