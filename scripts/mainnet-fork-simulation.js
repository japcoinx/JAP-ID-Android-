"use strict";

const hre = require("hardhat");
const { ethers } = hre;
const fs = require("fs");
const path = require("path");

const DEPLOYER_ADDRESS = "0xaD219C62746EFfde793D5571520C5badee5B6eC2";
const POLYGON_MAINNET_RPC = "https://polygon-bor-rpc.publicnode.com";

async function main() {
  console.log("==============================================================");
  console.log("   JAP ID v2.2 — POLYGON MAINNET FORK DEPLOYMENT EXECUTION   ");
  console.log("==============================================================");

  // 1. Connect to live Mainnet to get latest block and state
  const liveProvider = new ethers.JsonRpcProvider(POLYGON_MAINNET_RPC);
  const liveBlock = await liveProvider.getBlockNumber();
  const liveBalance = await liveProvider.getBalance(DEPLOYER_ADDRESS);
  const liveNonce = await liveProvider.getTransactionCount(DEPLOYER_ADDRESS);
  const feeData = await liveProvider.getFeeData();

  console.log(`Live Mainnet Block:    #${liveBlock}`);
  console.log(`Live Deployer Address: ${DEPLOYER_ADDRESS}`);
  console.log(`Live Deployer Balance: ${ethers.formatEther(liveBalance)} POL`);
  console.log(`Live Deployer Nonce:   ${liveNonce}`);
  console.log(`Live Gas Price:        ${ethers.formatUnits(feeData.gasPrice || 275000000000n, "gwei")} Gwei`);

  // 2. Reset Hardhat network to fork live Polygon Mainnet at current block
  console.log(`\nInitializing Hardhat fork from Polygon Mainnet block #${liveBlock}...`);
  await hre.network.provider.request({
    method: "hardhat_reset",
    params: [
      {
        forking: {
          jsonRpcUrl: POLYGON_MAINNET_RPC,
          blockNumber: liveBlock
        }
      }
    ]
  });

  // 3. Impersonate the deployer wallet (preserving its exact 20.00025 POL balance)
  await hre.network.provider.request({
    method: "hardhat_impersonateAccount",
    params: [DEPLOYER_ADDRESS]
  });

  const deployer = await ethers.getSigner(DEPLOYER_ADDRESS);
  const startingBalance = await ethers.provider.getBalance(DEPLOYER_ADDRESS);
  console.log(`Fork Deployer Balance: ${ethers.formatEther(startingBalance)} POL`);

  // 4. Sequential Deployment Pipeline
  console.log("\n--------------------------------------------------------------");
  console.log("EXECUTING PRODUCTION DEPLOYMENT PIPELINE ON MAINNET FORK");
  console.log("--------------------------------------------------------------");

  const results = {
    network: "Polygon Mainnet (Forked)",
    chainId: 137,
    forkBlock: liveBlock,
    deployer: DEPLOYER_ADDRESS,
    initialBalancePOL: ethers.formatEther(startingBalance),
    contracts: {}
  };

  // Step 1: Deploy JAPIdentityRegistry
  console.log("\n[1/5] Deploying JAPIdentityRegistry(treasury)...");
  const RegistryFactory = await ethers.getContractFactory("JAPIdentityRegistry");
  const registry = await RegistryFactory.connect(deployer).deploy(DEPLOYER_ADDRESS);
  await registry.waitForDeployment();
  const regAddr = await registry.getAddress();
  const regTx = registry.deploymentTransaction();
  const regReceipt = await regTx.wait();
  console.log(`  -> Address:  ${regAddr}`);
  console.log(`  -> Tx Hash:  ${regTx.hash}`);
  console.log(`  -> Gas Used: ${regReceipt.gasUsed.toString()}`);
  results.contracts.JAPIdentityRegistry = {
    address: regAddr,
    txHash: regTx.hash,
    gasUsed: regReceipt.gasUsed.toString()
  };

  // Step 2: Deploy JAPGuardianRegistry
  console.log("\n[2/5] Deploying JAPGuardianRegistry()...");
  const GuardianFactory = await ethers.getContractFactory("JAPGuardianRegistry");
  const guardianRegistry = await GuardianFactory.connect(deployer).deploy();
  await guardianRegistry.waitForDeployment();
  const guardAddr = await guardianRegistry.getAddress();
  const guardTx = guardianRegistry.deploymentTransaction();
  const guardReceipt = await guardTx.wait();
  console.log(`  -> Address:  ${guardAddr}`);
  console.log(`  -> Tx Hash:  ${guardTx.hash}`);
  console.log(`  -> Gas Used: ${guardReceipt.gasUsed.toString()}`);
  results.contracts.JAPGuardianRegistry = {
    address: guardAddr,
    txHash: guardTx.hash,
    gasUsed: guardReceipt.gasUsed.toString()
  };

  // Step 3: Deploy JAPRecoveryManager
  console.log("\n[3/5] Deploying JAPRecoveryManager(guardianRegistry, identityRegistry)...");
  const RecoveryFactory = await ethers.getContractFactory("JAPRecoveryManager");
  const recoveryManager = await RecoveryFactory.connect(deployer).deploy(guardAddr, regAddr);
  await recoveryManager.waitForDeployment();
  const recAddr = await recoveryManager.getAddress();
  const recTx = recoveryManager.deploymentTransaction();
  const recReceipt = await recTx.wait();
  console.log(`  -> Address:  ${recAddr}`);
  console.log(`  -> Tx Hash:  ${recTx.hash}`);
  console.log(`  -> Gas Used: ${recReceipt.gasUsed.toString()}`);
  results.contracts.JAPRecoveryManager = {
    address: recAddr,
    txHash: recTx.hash,
    gasUsed: recReceipt.gasUsed.toString()
  };

  // Step 4: Authorize RecoveryManager on IdentityRegistry
  console.log("\n[4/5] Wiring Authorization: JAPIdentityRegistry.setRecoveryManager(recoveryManager)...");
  const wireTx = await registry.connect(deployer).setRecoveryManager(recAddr);
  const wireReceipt = await wireTx.wait();
  console.log(`  -> Tx Hash:  ${wireTx.hash}`);
  console.log(`  -> Gas Used: ${wireReceipt.gasUsed.toString()}`);
  results.wiring = {
    function: "setRecoveryManager",
    target: regAddr,
    txHash: wireTx.hash,
    gasUsed: wireReceipt.gasUsed.toString()
  };

  // Step 5: Deploy JAPSmartWallet Reference
  console.log("\n[5/5] Deploying Reference JAPSmartWallet(owner)...");
  const WalletFactory = await ethers.getContractFactory("JAPSmartWallet");
  const smartWallet = await WalletFactory.connect(deployer).deploy(DEPLOYER_ADDRESS);
  await smartWallet.waitForDeployment();
  const swAddr = await smartWallet.getAddress();
  const swTx = smartWallet.deploymentTransaction();
  const swReceipt = await swTx.wait();
  console.log(`  -> Address:  ${swAddr}`);
  console.log(`  -> Tx Hash:  ${swTx.hash}`);
  console.log(`  -> Gas Used: ${swReceipt.gasUsed.toString()}`);
  results.contracts.JAPSmartWallet = {
    address: swAddr,
    txHash: swTx.hash,
    gasUsed: swReceipt.gasUsed.toString()
  };

  // Check ending balance
  const endingBalance = await ethers.provider.getBalance(DEPLOYER_ADDRESS);
  const totalGasSpent = startingBalance - endingBalance;
  console.log("\n--------------------------------------------------------------");
  console.log("FINANCIAL AUDIT RESULTS (POL EXPENDITURE)");
  console.log("--------------------------------------------------------------");
  console.log(`Starting POL Balance:  ${ethers.formatEther(startingBalance)} POL`);
  console.log(`Ending POL Balance:    ${ethers.formatEther(endingBalance)} POL`);
  console.log(`Total POL Spent (Gas): ${ethers.formatEther(totalGasSpent)} POL`);
  results.finalBalancePOL = ethers.formatEther(endingBalance);
  results.totalGasSpentPOL = ethers.formatEther(totalGasSpent);

  // Verify on-chain state
  console.log("\n--------------------------------------------------------------");
  console.log("POST-DEPLOYMENT ON-CHAIN STATE VERIFICATION");
  console.log("--------------------------------------------------------------");
  const admin = await registry.admin();
  const treasury = await registry.treasury();
  const linkedRecovery = await registry.recoveryManager();
  const isSatoshiAvailable = await registry.isDomainAvailable("satoshi");
  const walletOwner = await smartWallet.owner();

  console.log(`  -> IdentityRegistry.admin():           ${admin} (Matches Deployer: ${admin.toLowerCase() === DEPLOYER_ADDRESS.toLowerCase()})`);
  console.log(`  -> IdentityRegistry.treasury():        ${treasury} (Matches Treasury: ${treasury.toLowerCase() === DEPLOYER_ADDRESS.toLowerCase()})`);
  console.log(`  -> IdentityRegistry.recoveryManager(): ${linkedRecovery} (Matches Deployed: ${linkedRecovery.toLowerCase() === recAddr.toLowerCase()})`);
  console.log(`  -> Domain 'satoshi.jap' Available:     ${isSatoshiAvailable}`);
  console.log(`  -> SmartWallet.owner():                ${walletOwner} (Matches Owner: ${walletOwner.toLowerCase() === DEPLOYER_ADDRESS.toLowerCase()})`);

  // Write deployment manifest
  const manifestPath = path.join(__dirname, "../deployment/mainnet-preparation/polygon-mainnet.execution-result.json");
  fs.writeFileSync(manifestPath, JSON.stringify(results, null, 2), "utf-8");
  console.log(`\nExecution result recorded to: ${manifestPath}`);
  console.log("==============================================================");
}

main().catch((err) => {
  console.error("Execution failed:", err);
  process.exitCode = 1;
});
