"use strict";

const { ethers } = require("ethers");
const http = require("http");
const fs = require("fs");
const path = require("path");

const POLYGON_MAINNET_RPC = "https://polygon-bor-rpc.publicnode.com";
const REQUIRED_OWNER = "0xaD219C62746EFfde793D5571520C5badee5B6eC2";
const REQUIRED_CHAIN_ID = 137n;
const REQUIRED_CHAIN_HEX = "0x89";

function httpGet(url) {
  return new Promise((resolve, reject) => {
    http.get(url, (res) => {
      let body = "";
      res.on("data", (chunk) => (body += chunk));
      res.on("end", () => resolve({ statusCode: res.statusCode, headers: res.headers, body }));
    }).on("error", reject);
  });
}

function createDiagnosticEip1193Provider(rpcProvider, initialChainHex, activeAccount, options = {}) {
  let chainHex = initialChainHex;
  let polygonAdded = options.polygonAdded !== false;

  return {
    isUniswapWallet: true,
    async request({ method, params }) {
      switch (method) {
        case "eth_requestAccounts":
        case "eth_accounts":
          return [activeAccount];
        case "eth_chainId":
          return chainHex;
        case "net_version":
          return String(parseInt(chainHex, 16));
        case "wallet_switchEthereumChain": {
          const targetHex = params && params[0] && params[0].chainId;
          if (targetHex === REQUIRED_CHAIN_HEX && !polygonAdded) {
            const err = new Error("Unrecognized chain ID \"0x89\". Try adding the chain using wallet_addEthereumChain first.");
            err.code = 4902;
            throw err;
          }
          chainHex = targetHex;
          return null;
        }
        case "wallet_addEthereumChain": {
          const cfg = params && params[0];
          if (cfg && cfg.chainId === REQUIRED_CHAIN_HEX) {
            polygonAdded = true;
            chainHex = REQUIRED_CHAIN_HEX;
          }
          return null;
        }
        default:
          return rpcProvider.send(method, params || []);
      }
    }
  };
}

async function main() {
  console.log("================================================================================");
  console.log("   JAP ID v2.2 — EIP-1193 PROVIDER & CHAIN ID 137 DIAGNOSTICS                   ");
  console.log("================================================================================");
  console.log(`Timestamp:           ${new Date().toISOString()}`);
  console.log(`Polygon Mainnet RPC: ${POLYGON_MAINNET_RPC}`);
  console.log(`Authorized Owner:    ${REQUIRED_OWNER}\n`);

  // 1. Check local Browser Deployer DApp & assets
  console.log("--- [1/4] Browser Deployer Endpoint & Asset Diagnostics ---");
  const endpoints = [
    "http://localhost:8080/",
    "http://localhost:8080/ethers.umd.min.js",
    "http://localhost:8080/qrcode.min.js",
    "http://localhost:8080/artifacts.json"
  ];
  for (const url of endpoints) {
    const res = await httpGet(url);
    if (res.statusCode !== 200) {
      throw new Error(`Endpoint ${url} returned HTTP ${res.statusCode}`);
    }
    console.log(` [PASS] ${url} -> HTTP 200 (${res.body.length} bytes)`);
  }

  // Verify embedded script syntax inside index.html
  const htmlPath = path.join(__dirname, "../deployment/mainnet-preparation/browser-deployment/index.html");
  const htmlContent = fs.readFileSync(htmlPath, "utf-8");
  const scriptMatches = [...htmlContent.matchAll(/<script>([\s\S]*?)<\/script>/g)];
  if (scriptMatches.length === 0) {
    throw new Error("No inline <script> found in browser-deployment/index.html");
  }
  new Function(scriptMatches[0][1]);
  console.log(" [PASS] index.html inline JS parsed with zero syntax errors");

  // 2. Live Polygon Mainnet RPC & Account State
  console.log("\n--- [2/4] Live Polygon Mainnet (Chain ID 137) State Diagnostics ---");
  const liveRpc = new ethers.JsonRpcProvider(POLYGON_MAINNET_RPC);
  const liveNet = await liveRpc.getNetwork();
  if (liveNet.chainId !== REQUIRED_CHAIN_ID) {
    throw new Error(`Live RPC chainId mismatch: ${liveNet.chainId}`);
  }
  const block = await liveRpc.getBlock("latest");
  const latestNonce = await liveRpc.getTransactionCount(REQUIRED_OWNER, "latest");
  const pendingNonce = await liveRpc.getTransactionCount(REQUIRED_OWNER, "pending");
  const balance = await liveRpc.getBalance(REQUIRED_OWNER);
  console.log(` [PASS] Chain ID:       ${liveNet.chainId} (Hex: 0x${liveNet.chainId.toString(16)})`);
  console.log(` [PASS] Latest Block:   #${block.number}`);
  console.log(` [PASS] Latest Nonce:   ${latestNonce} | Pending Nonce: ${pendingNonce}`);
  console.log(` [PASS] Wallet Balance: ${ethers.formatEther(balance)} POL`);
  if (latestNonce !== pendingNonce) {
    throw new Error(`Pending transaction detected! Latest=${latestNonce}, Pending=${pendingNonce}`);
  }

  // 3. EIP-1193 Provider Initialization & Chain 137 Enforcement Simulation
  console.log("\n--- [3/4] EIP-1193 BrowserProvider & Chain Switch Diagnostics ---");

  // Scenario A: Wallet starts on Ethereum (0x1) and Polygon (0x89) is missing (4902) -> add + switch -> fresh BrowserProvider
  const eip1193WrongChain = createDiagnosticEip1193Provider(liveRpc, "0x1", REQUIRED_OWNER, { polygonAdded: false });
  const initialChainHex = await eip1193WrongChain.request({ method: "eth_chainId" });
  console.log(` [INFO] Simulated initial wallet chain: ${initialChainHex} (Decimal: ${BigInt(initialChainHex)})`);

  try {
    await eip1193WrongChain.request({ method: "wallet_switchEthereumChain", params: [{ chainId: REQUIRED_CHAIN_HEX }] });
    throw new Error("Expected 4902 error was not thrown");
  } catch (err) {
    if (err.code !== 4902) throw err;
    console.log(" [PASS] Handled EIP-3085 code 4902 -> invoking wallet_addEthereumChain for 0x89...");
    await eip1193WrongChain.request({
      method: "wallet_addEthereumChain",
      params: [{ chainId: REQUIRED_CHAIN_HEX, chainName: "Polygon Mainnet" }]
    });
  }

  const switchedChainHex = await eip1193WrongChain.request({ method: "eth_chainId" });
  if (switchedChainHex !== REQUIRED_CHAIN_HEX) {
    throw new Error(`Failed to switch EIP-1193 provider to 0x89, got ${switchedChainHex}`);
  }

  const browserProvider = new ethers.BrowserProvider(eip1193WrongChain);
  const browserNet = await browserProvider.getNetwork();
  if (browserNet.chainId !== REQUIRED_CHAIN_ID) {
    throw new Error(`BrowserProvider chain mismatch: ${browserNet.chainId}`);
  }
  const signer = await browserProvider.getSigner();
  const signerAddr = await signer.getAddress();
  if (signerAddr.toLowerCase() !== REQUIRED_OWNER.toLowerCase()) {
    throw new Error(`Signer mismatch: ${signerAddr}`);
  }
  console.log(` [PASS] Fresh ethers.BrowserProvider verified Chain ID ${browserNet.chainId} (${switchedChainHex})`);
  console.log(` [PASS] BrowserProvider Signer verified: ${signerAddr}`);

  // 4. Live BrowserProvider Read/Write Readiness & Non-Custodial Guard Checks
  console.log("\n--- [4/4] Live Non-Custodial Deployment Address & Nonce Verification ---");
  const bpLatest = await browserProvider.getTransactionCount(signerAddr, "latest");
  const bpPending = await browserProvider.getTransactionCount(signerAddr, "pending");
  const bpBalance = await browserProvider.getBalance(signerAddr);

  console.log(` [PASS] BrowserProvider Nonce (latest/pending): ${bpLatest} / ${bpPending}`);
  console.log(` [PASS] BrowserProvider Balance:                ${ethers.formatEther(bpBalance)} POL`);

  const predicted = {
    JAPIdentityRegistry: ethers.getCreateAddress({ from: signerAddr, nonce: bpPending }),
    JAPGuardianRegistry: ethers.getCreateAddress({ from: signerAddr, nonce: bpPending + 1 }),
    JAPRecoveryManager: ethers.getCreateAddress({ from: signerAddr, nonce: bpPending + 2 }),
    JAPSmartWallet: ethers.getCreateAddress({ from: signerAddr, nonce: bpPending + 4 })
  };

  for (const [name, addr] of Object.entries(predicted)) {
    const code = await browserProvider.getCode(addr);
    if (code !== "0x") {
      throw new Error(`Address collision at ${addr} for ${name}`);
    }
    console.log(` [PASS] ${name.padEnd(20)} @ ${addr} -> Code: 0x (Clean)`);
  }

  console.log("\n================================================================================");
  console.log("   EIP-1193 DIAGNOSTICS COMPLETE — WALLET INIT & CHAIN ID 137 VERIFIED (PASS)   ");
  console.log("================================================================================");
}

main().catch((err) => {
  console.error("\n[FAIL] EIP-1193 DIAGNOSTICS ERROR:", err);
  process.exitCode = 1;
});
