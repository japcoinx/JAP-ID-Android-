const hre = require("hardhat");
const fs = require("fs");
const path = require("path");

async function main() {
  const [deployer] = await hre.ethers.getSigners();
  const network = await hre.ethers.provider.getNetwork();

  console.log("=================================================");
  console.log("   JAP ID PROTOCOL POLYGON DEPLOYMENT SCRIPT     ");
  console.log("=================================================");
  console.log(`Network Name:  ${network.name}`);
  console.log(`Chain ID:      ${network.chainId}`);
  console.log(`Deployer:      ${deployer.address}`);

  const balance = await hre.ethers.provider.getBalance(deployer.address);
  console.log(`Deployer Bal:  ${hre.ethers.formatEther(balance)} POL`);

  const treasuryAddress = process.env.TREASURY_ADDRESS || "0xaD219C62746EFfde793D5571520C5badee5B6eC2";
  console.log(`Treasury:      ${treasuryAddress}`);
  console.log("-------------------------------------------------");

  // 1. Deploy JAPIdentityRegistry
  console.log("1/4 Deploying JAPIdentityRegistry...");
  const JAPIdentityRegistry = await hre.ethers.getContractFactory("JAPIdentityRegistry");
  const registry = await JAPIdentityRegistry.deploy(treasuryAddress);
  await registry.waitForDeployment();
  const registryAddress = await registry.getAddress();
  const registryTx = registry.deploymentTransaction();
  console.log(` -> JAPIdentityRegistry deployed at: ${registryAddress}`);
  console.log(` -> Tx Hash: ${registryTx ? registryTx.hash : "confirmed"}`);

  // 2. Deploy JAPGuardianRegistry
  console.log("2/4 Deploying JAPGuardianRegistry...");
  const JAPGuardianRegistry = await hre.ethers.getContractFactory("JAPGuardianRegistry");
  const guardianRegistry = await JAPGuardianRegistry.deploy();
  await guardianRegistry.waitForDeployment();
  const guardianRegistryAddress = await guardianRegistry.getAddress();
  const guardianTx = guardianRegistry.deploymentTransaction();
  console.log(` -> JAPGuardianRegistry deployed at: ${guardianRegistryAddress}`);
  console.log(` -> Tx Hash: ${guardianTx ? guardianTx.hash : "confirmed"}`);

  // 3. Deploy JAPRecoveryManager
  console.log("3/4 Deploying JAPRecoveryManager...");
  const JAPRecoveryManager = await hre.ethers.getContractFactory("JAPRecoveryManager");
  const recoveryManager = await JAPRecoveryManager.deploy(guardianRegistryAddress, registryAddress);
  await recoveryManager.waitForDeployment();
  const recoveryManagerAddress = await recoveryManager.getAddress();
  const recoveryTx = recoveryManager.deploymentTransaction();
  console.log(` -> JAPRecoveryManager deployed at: ${recoveryManagerAddress}`);
  console.log(` -> Tx Hash: ${recoveryTx ? recoveryTx.hash : "confirmed"}`);

  // 4. Wire Authorization: setRecoveryManager on Identity Registry
  console.log(" -> Authorizing RecoveryManager on IdentityRegistry...");
  const wireTx = await registry.setRecoveryManager(recoveryManagerAddress);
  await wireTx.wait();
  console.log(` -> Authorization wired! Tx: ${wireTx.hash}`);

  // 5. Deploy JAPSmartWallet reference proxy
  console.log("4/4 Deploying reference JAPSmartWallet...");
  const JAPSmartWallet = await hre.ethers.getContractFactory("JAPSmartWallet");
  const smartWallet = await JAPSmartWallet.deploy(deployer.address);
  await smartWallet.waitForDeployment();
  const smartWalletAddress = await smartWallet.getAddress();
  const walletTx = smartWallet.deploymentTransaction();
  console.log(` -> JAPSmartWallet deployed at: ${smartWalletAddress}`);

  console.log("=================================================");
  console.log("   ALL CONTRACTS SUCCESSFULLY DEPLOYED & WIRED!  ");
  console.log("=================================================");

  const registryAdmin = await registry.admin();
  const registryTreasury = await registry.treasury();
  const linkedRecoveryManager = await registry.recoveryManager();
  const linkedGuardianReg = await recoveryManager.guardianRegistry();
  const linkedIdentityReg = await recoveryManager.identityRegistry();
  const smartWalletOwner = await smartWallet.owner();
  console.log("-------------------------------------------------");
  console.log("Verified On-Chain Contract Control & Wiring:");
  console.log(` -> JAPIdentityRegistry.admin():           ${registryAdmin}`);
  console.log(` -> JAPIdentityRegistry.treasury():        ${registryTreasury}`);
  console.log(` -> JAPIdentityRegistry.recoveryManager(): ${linkedRecoveryManager}`);
  console.log(` -> JAPRecoveryManager.guardianRegistry(): ${linkedGuardianReg}`);
  console.log(` -> JAPRecoveryManager.identityRegistry(): ${linkedIdentityReg}`);
  console.log(` -> JAPSmartWallet.owner():                ${smartWalletOwner}`);

  const summary = {
    network: network.name,
    chainId: Number(network.chainId),
    deployedAt: new Date().toISOString(),
    deployer: deployer.address,
    treasury: registryTreasury,
    contracts: {
      JAPIdentityRegistry: {
        address: registryAddress,
        admin: registryAdmin,
        treasury: registryTreasury,
        recoveryManager: linkedRecoveryManager,
        txHash: registryTx ? registryTx.hash : null
      },
      JAPGuardianRegistry: {
        address: guardianRegistryAddress,
        model: "per-account-self-custodial",
        txHash: guardianTx ? guardianTx.hash : null
      },
      JAPRecoveryManager: {
        address: recoveryManagerAddress,
        guardianRegistry: linkedGuardianReg,
        identityRegistry: linkedIdentityReg,
        txHash: recoveryTx ? recoveryTx.hash : null
      },
      JAPSmartWallet: {
        address: smartWalletAddress,
        owner: smartWalletOwner,
        txHash: walletTx ? walletTx.hash : null
      }
    }
  };

  const outputPath = path.join(__dirname, "../deployment-summary.json");
  fs.writeFileSync(outputPath, JSON.stringify(summary, null, 2), "utf-8");
  console.log(`Deployment manifest written to: ${outputPath}`);
}

main().catch((error) => {
  console.error("Deployment failed:", error);
  process.exitCode = 1;
});
