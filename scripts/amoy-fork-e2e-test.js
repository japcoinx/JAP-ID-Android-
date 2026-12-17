"use strict";

const hre = require("hardhat");
const { ethers } = hre;

const OFFICIAL_AMOY_WALLET = "0xaD219C62746EFfde793D5571520C5badee5B6eC2";
const AMOY_RPC_URL = process.env.POLYGON_AMOY_RPC_URL || "https://polygon-amoy-bor-rpc.publicnode.com";
const AMOY_FALLBACK_RPC_URL = "https://polygon-amoy.drpc.org";

async function main() {
  console.log("==============================================================");
  console.log("   JAP ID POLYGON AMOY (80002) LIVE-STATE & FORK TEST SUITE   ");
  console.log("==============================================================");

  // Step 1: Read-only live Polygon Amoy RPC checks
  let liveProvider = new ethers.JsonRpcProvider(AMOY_RPC_URL);
  let activeRpc = AMOY_RPC_URL;
  try {
    await liveProvider.getBlockNumber();
  } catch (_) {
    liveProvider = new ethers.JsonRpcProvider(AMOY_FALLBACK_RPC_URL);
    activeRpc = AMOY_FALLBACK_RPC_URL;
  }

  const network = await liveProvider.getNetwork();
  const blockNumber = await liveProvider.getBlockNumber();
  const feeData = await liveProvider.getFeeData();
  const liveBalWei = await liveProvider.getBalance(OFFICIAL_AMOY_WALLET);
  const liveNonce = await liveProvider.getTransactionCount(OFFICIAL_AMOY_WALLET);

  if (Number(network.chainId) !== 80002) {
    throw new Error(`Expected Polygon Amoy chainId 80002, got ${network.chainId}`);
  }

  console.log(`Live RPC:            ${activeRpc}`);
  console.log(`Live Chain ID:       ${network.chainId}`);
  console.log(`Live Block Height:   ${blockNumber}`);
  console.log(`Live Gas Price:      ${ethers.formatUnits(feeData.gasPrice || 0n, "gwei")} Gwei`);
  console.log(`Test Wallet:         ${OFFICIAL_AMOY_WALLET}`);
  console.log(`Live POL Balance:    ${ethers.formatEther(liveBalWei)} POL`);
  console.log(`Live Account Nonce:  ${liveNonce}`);

  if (liveBalWei < ethers.parseEther("1")) {
    throw new Error("Official Amoy wallet has insufficient POL (< 1 POL) for deployment testing.");
  }

  // Deterministic CREATE addresses if deployed from OFFICIAL_AMOY_WALLET starting at current live nonce
  const predicted = {
    JAPIdentityRegistry: ethers.getCreateAddress({ from: OFFICIAL_AMOY_WALLET, nonce: liveNonce }),
    JAPGuardianRegistry: ethers.getCreateAddress({ from: OFFICIAL_AMOY_WALLET, nonce: liveNonce + 1 }),
    JAPRecoveryManager: ethers.getCreateAddress({ from: OFFICIAL_AMOY_WALLET, nonce: liveNonce + 2 }),
    // nonce + 3 = registry.setRecoveryManager(...)
    JAPSmartWallet: ethers.getCreateAddress({ from: OFFICIAL_AMOY_WALLET, nonce: liveNonce + 4 })
  };

  console.log("\nDeterministic Amoy CREATE Addresses (from live nonce):");
  console.log(` - JAPIdentityRegistry: ${predicted.JAPIdentityRegistry}`);
  console.log(` - JAPGuardianRegistry: ${predicted.JAPGuardianRegistry}`);
  console.log(` - JAPRecoveryManager:  ${predicted.JAPRecoveryManager}`);
  console.log(` - JAPSmartWallet:      ${predicted.JAPSmartWallet}`);

  // Step 2: Fork live Amoy block locally via Hardhat without touching any private keys
  console.log("\nForking live Polygon Amoy state at block #" + blockNumber + "...");
  await hre.network.provider.request({
    method: "hardhat_reset",
    params: [
      {
        forking: {
          jsonRpcUrl: activeRpc,
          blockNumber
        }
      }
    ]
  });

  await hre.network.provider.request({
    method: "hardhat_impersonateAccount",
    params: [OFFICIAL_AMOY_WALLET]
  });

  const ownerSigner = await ethers.getSigner(OFFICIAL_AMOY_WALLET);
  const startForkBal = await ethers.provider.getBalance(OFFICIAL_AMOY_WALLET);
  console.log(`Forked Wallet Bal:   ${ethers.formatEther(startForkBal)} POL`);

  // Step 3: Execute full deployment order as OFFICIAL_AMOY_WALLET on Amoy fork
  const RegistryFactory = (await ethers.getContractFactory("JAPIdentityRegistry")).connect(ownerSigner);
  const registry = await RegistryFactory.deploy(OFFICIAL_AMOY_WALLET);
  await registry.waitForDeployment();
  const registryAddr = await registry.getAddress();

  const GuardianFactory = (await ethers.getContractFactory("JAPGuardianRegistry")).connect(ownerSigner);
  const guardianRegistry = await GuardianFactory.deploy();
  await guardianRegistry.waitForDeployment();
  const guardianAddr = await guardianRegistry.getAddress();

  const RecoveryFactory = (await ethers.getContractFactory("JAPRecoveryManager")).connect(ownerSigner);
  const recoveryManager = await RecoveryFactory.deploy(guardianAddr, registryAddr);
  await recoveryManager.waitForDeployment();
  const recoveryAddr = await recoveryManager.getAddress();

  const wireTx = await registry.setRecoveryManager(recoveryAddr);
  await wireTx.wait();

  const WalletFactory = (await ethers.getContractFactory("JAPSmartWallet")).connect(ownerSigner);
  const smartWallet = await WalletFactory.deploy(OFFICIAL_AMOY_WALLET);
  await smartWallet.waitForDeployment();
  const walletAddr = await smartWallet.getAddress();

  // Verify predicted addresses match actual fork deployment addresses
  if (
    registryAddr.toLowerCase() !== predicted.JAPIdentityRegistry.toLowerCase() ||
    guardianAddr.toLowerCase() !== predicted.JAPGuardianRegistry.toLowerCase() ||
    recoveryAddr.toLowerCase() !== predicted.JAPRecoveryManager.toLowerCase() ||
    walletAddr.toLowerCase() !== predicted.JAPSmartWallet.toLowerCase()
  ) {
    throw new Error("Deployed addresses deviated from deterministic CREATE predictions!");
  }

  // Step 4: Verify live on-chain admin()/treasury()/recoveryManager()/owner() state
  const regAdmin = await registry.admin();
  const linkedGuardian = await recoveryManager.guardianRegistry();
  const linkedIdentity = await recoveryManager.identityRegistry();
  const swOwner = await smartWallet.owner();
  const treasury = await registry.treasury();
  const linkedRecovery = await registry.recoveryManager();

  if (
    regAdmin.toLowerCase() !== OFFICIAL_AMOY_WALLET.toLowerCase() ||
    swOwner.toLowerCase() !== OFFICIAL_AMOY_WALLET.toLowerCase() ||
    treasury.toLowerCase() !== OFFICIAL_AMOY_WALLET.toLowerCase() ||
    linkedRecovery.toLowerCase() !== recoveryAddr.toLowerCase() ||
    linkedGuardian.toLowerCase() !== guardianAddr.toLowerCase() ||
    linkedIdentity.toLowerCase() !== registryAddr.toLowerCase()
  ) {
    throw new Error("Ownership or wiring verification failed on Amoy fork!");
  }

  // Step 5: Execute core .jap lifecycle E2E test on Amoy fork
  const [, user1, user2] = await ethers.getSigners();
  const regAsUser1 = registry.connect(user1);
  const fee = await registry.registrationFee();
  await (await regAsUser1.registerDomain("amoytest", { value: fee })).wait();

  const resolved = await registry.resolveDomain("amoytest");
  if (resolved[0].toLowerCase() !== user1.address.toLowerCase() || !resolved[2]) {
    throw new Error("Domain resolution mismatch on Amoy fork!");
  }

  await (await regAsUser1.renewDomain("amoytest", { value: fee })).wait();
  await (await regAsUser1.transferDomain("amoytest", user2.address)).wait();
  const resolvedAfterTransfer = await registry.resolveDomain("amoytest");
  if (resolvedAfterTransfer[0].toLowerCase() !== user2.address.toLowerCase()) {
    throw new Error("Domain transfer mismatch on Amoy fork!");
  }

  const endForkBal = await ethers.provider.getBalance(OFFICIAL_AMOY_WALLET);
  const gasSpentPol = ethers.formatEther(startForkBal - endForkBal);

  await hre.network.provider.request({
    method: "hardhat_stopImpersonatingAccount",
    params: [OFFICIAL_AMOY_WALLET]
  });

  console.log("\n==============================================================");
  console.log("  AMOY FORK E2E VERIFICATION PASSED");
  console.log(`  Contracts deployed & wired on fork: 4 / 4`);
  console.log(`  Owner/Admin verified:               ${OFFICIAL_AMOY_WALLET}`);
  console.log(`  Total Gas Cost on Amoy Fork:        ${gasSpentPol} POL`);
  console.log(`  Remaining Wallet POL on Fork:       ${ethers.formatEther(endForkBal)} POL`);
  console.log("  Domain Lifecycle Tested:            register -> resolve -> renew -> transfer");
  console.log("==============================================================");
}

main().catch((err) => {
  console.error("Amoy E2E test failed:", err);
  process.exitCode = 1;
});
