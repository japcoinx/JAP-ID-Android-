"use strict";

/**
 * JAP ID v2.2 — Polygon Mainnet Read-Only Preflight Verification Script
 *
 * CRITICAL SAFETY RULES:
 * - Read-only queries only.
 * - ZERO transaction signing or broadcasting methods.
 * - NEVER imports or requests private keys or seed phrases.
 * - NEVER prints secret values to console or logs.
 */

const { ethers } = require("ethers");
const fs = require("fs");
const path = require("path");

const EXPECTED_MAINNET_CHAIN_ID = 137n;
const DEFAULT_MAINNET_RPC = process.env.POLYGON_MAINNET_RPC_URL || "https://polygon-bor-rpc.publicnode.com";

async function runPreflight(options = {}) {
  const rpcUrl = options.rpcUrl || DEFAULT_MAINNET_RPC;
  const targetWallet = options.walletAddress || process.env.DEPLOYER_PUBLIC_ADDRESS || "0xaD219C62746EFfde793D5571520C5badee5B6eC2";
  const manifestPath = options.manifestPath || path.join(__dirname, "polygon-mainnet.template.json");

  console.log("==============================================================");
  console.log("   JAP ID v2.2 — POLYGON MAINNET READ-ONLY PREFLIGHT AUDIT    ");
  console.log("==============================================================");
  console.log(`Timestamp:             ${new Date().toISOString()}`);
  console.log(`Target RPC Endpoint:   ${rpcUrl}`);
  console.log(`Designated Wallet:     ${targetWallet}`);

  // 1. RPC Connectivity & Chain ID Verification
  let provider;
  try {
    provider = new ethers.JsonRpcProvider(rpcUrl);
  } catch (err) {
    console.error("[-] Failed to initialize JsonRpcProvider:", err.message);
    return { success: false, reason: "PROVIDER_INIT_FAILED" };
  }

  let network;
  try {
    network = await provider.getNetwork();
  } catch (err) {
    console.error("[-] Failed to connect to RPC endpoint:", err.message);
    return { success: false, reason: "RPC_CONNECTION_FAILED" };
  }

  console.log(`Detected Chain ID:     ${network.chainId}`);
  if (network.chainId !== EXPECTED_MAINNET_CHAIN_ID) {
    console.error(`[-] CRITICAL ERROR: Expected Polygon Mainnet Chain ID ${EXPECTED_MAINNET_CHAIN_ID}, got ${network.chainId}!`);
    return { success: false, reason: "INVALID_CHAIN_ID" };
  }
  console.log("[+] Verified Network: Polygon Mainnet (Chain ID 137)");

  // 2. Block Number & Network Fee Data
  const blockNumber = await provider.getBlockNumber();
  const feeData = await provider.getFeeData();
  console.log(`Current Block Height:  #${blockNumber}`);
  console.log(`Gas Price:             ${ethers.formatUnits(feeData.gasPrice || 0n, "gwei")} Gwei`);
  if (feeData.maxFeePerGas) {
    console.log(`Max Fee Per Gas:       ${ethers.formatUnits(feeData.maxFeePerGas, "gwei")} Gwei`);
  }
  if (feeData.maxPriorityFeePerGas) {
    console.log(`Max Priority Fee:      ${ethers.formatUnits(feeData.maxPriorityFeePerGas, "gwei")} Gwei`);
  }

  // 3. Deployer Account Status & Balance
  if (!ethers.isAddress(targetWallet)) {
    console.error(`[-] CRITICAL ERROR: Designated target wallet address is invalid: ${targetWallet}`);
    return { success: false, reason: "INVALID_WALLET_ADDRESS" };
  }
  const balanceWei = await provider.getBalance(targetWallet);
  const nonce = await provider.getTransactionCount(targetWallet);
  const balancePol = ethers.formatEther(balanceWei);
  console.log(`Deployer Balance:      ${balancePol} POL`);
  console.log(`Deployer Account Nonce:${nonce}`);

  const MIN_RECOMMENDED_POL = 2.0;
  if (parseFloat(balancePol) < MIN_RECOMMENDED_POL) {
    console.warn(`[!] WARNING: Balance (${balancePol} POL) is below recommended deployment reserve (${MIN_RECOMMENDED_POL} POL).`);
  } else {
    console.log(`[+] Deployer wallet is sufficiently funded for estimated deployment.`);
  }

  // 4. Manifest Consistency Check
  console.log("\n--- Deployment Manifest Consistency Check ---");
  if (!fs.existsSync(manifestPath)) {
    console.warn(`[!] Deployment template manifest not found at: ${manifestPath}`);
  } else {
    try {
      const manifest = JSON.parse(fs.readFileSync(manifestPath, "utf-8"));
      console.log(`[+] Template Manifest loaded: ${manifestPath}`);
      console.log(`    Target Network in Manifest: ${manifest.network} (Chain ID: ${manifest.chainId})`);
      if (manifest.contracts) {
        for (const [name, contractData] of Object.entries(manifest.contracts)) {
          const addr = contractData.address;
          if (addr && ethers.isAddress(addr) && addr !== ethers.ZeroAddress) {
            const code = await provider.getCode(addr);
            console.log(`    - ${name} (${addr}): hasBytecode=${code !== "0x"}`);
          } else {
            console.log(`    - ${name}: Address unassigned in manifest (ready for deployment)`);
          }
        }
      }
    } catch (err) {
      console.error("[-] Manifest parsing error:", err.message);
    }
  }

  // 5. Environment Variables Check (Without leaking secret values)
  console.log("\n--- Environment Variable Audit (Presence Only) ---");
  const envVarsToCheck = [
    { name: "POLYGON_MAINNET_RPC_URL", required: false },
    { name: "TREASURY_ADDRESS", required: false },
    { name: "SAFE_MULTISIG_ADDRESS", required: false },
    { name: "ETHERSCAN_API_KEY", required: false },
    { name: "DEPLOYER_PRIVATE_KEY", required: false }
  ];

  for (const item of envVarsToCheck) {
    const isSet = Boolean(process.env[item.name] && process.env[item.name].trim().length > 0);
    console.log(`  ${item.name.padEnd(28)}: ${isSet ? "PRESENT (PROTECTED)" : "NOT SET"}`);
  }

  console.log("\n==============================================================");
  console.log("   PREFLIGHT CHECK COMPLETE — STRICTLY READ-ONLY VERIFIED     ");
  console.log("   NO TRANSACTIONS WERE SIGNED OR BROADCAST                   ");
  console.log("==============================================================");

  return {
    success: true,
    chainId: Number(network.chainId),
    blockNumber,
    deployerBalancePol: balancePol,
    deployerNonce: nonce
  };
}

if (require.main === module) {
  runPreflight()
    .then((res) => {
      process.exitCode = res.success ? 0 : 1;
    })
    .catch((err) => {
      console.error("Unhandled preflight error:", err);
      process.exitCode = 1;
    });
}

module.exports = { runPreflight };
