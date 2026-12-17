"use strict";

const hre = require("hardhat");
const { ethers } = hre;
const fs = require("fs");
const path = require("path");

const DEPLOYER_ADDRESS = "0xaD219C62746EFfde793D5571520C5badee5B6eC2";
const TREASURY_ADDRESS = "0xaD219C62746EFfde793D5571520C5badee5B6eC2";

async function main() {
  console.log("Generating exact raw transaction calldata and parameters for Polygon Mainnet (Chain ID 137)...");

  // Step 1: JAPIdentityRegistry
  const RegistryFactory = await ethers.getContractFactory("JAPIdentityRegistry");
  const registryDeployTx = await RegistryFactory.getDeployTransaction(TREASURY_ADDRESS);
  const regPredicted = ethers.getCreateAddress({ from: DEPLOYER_ADDRESS, nonce: 0 });

  // Step 2: JAPGuardianRegistry
  const GuardianFactory = await ethers.getContractFactory("JAPGuardianRegistry");
  const guardianDeployTx = await GuardianFactory.getDeployTransaction();
  const guardPredicted = ethers.getCreateAddress({ from: DEPLOYER_ADDRESS, nonce: 1 });

  // Step 3: JAPRecoveryManager
  const RecoveryFactory = await ethers.getContractFactory("JAPRecoveryManager");
  const recoveryDeployTx = await RecoveryFactory.getDeployTransaction(guardPredicted, regPredicted);
  const recPredicted = ethers.getCreateAddress({ from: DEPLOYER_ADDRESS, nonce: 2 });

  // Step 4: setRecoveryManager
  const registryInterface = RegistryFactory.interface;
  const wireCalldata = registryInterface.encodeFunctionData("setRecoveryManager", [recPredicted]);

  // Step 5: JAPSmartWallet
  const WalletFactory = await ethers.getContractFactory("JAPSmartWallet");
  const walletDeployTx = await WalletFactory.getDeployTransaction(DEPLOYER_ADDRESS);
  const walletPredicted = ethers.getCreateAddress({ from: DEPLOYER_ADDRESS, nonce: 4 });

  const rawPlan = {
    network: "Polygon PoS Mainnet",
    chainId: 137,
    deployer: DEPLOYER_ADDRESS,
    treasury: TREASURY_ADDRESS,
    transactions: [
      {
        step: 1,
        nonce: 0,
        type: "CONTRACT_CREATION",
        contract: "JAPIdentityRegistry",
        predictedAddress: regPredicted,
        gasLimit: 2500000,
        value: "0",
        dataByteLength: (registryDeployTx.data.length - 2) / 2,
        constructorArgs: [TREASURY_ADDRESS]
      },
      {
        step: 2,
        nonce: 1,
        type: "CONTRACT_CREATION",
        contract: "JAPGuardianRegistry",
        predictedAddress: guardPredicted,
        gasLimit: 1200000,
        value: "0",
        dataByteLength: (guardianDeployTx.data.length - 2) / 2,
        constructorArgs: []
      },
      {
        step: 3,
        nonce: 2,
        type: "CONTRACT_CREATION",
        contract: "JAPRecoveryManager",
        predictedAddress: recPredicted,
        gasLimit: 1400000,
        value: "0",
        dataByteLength: (recoveryDeployTx.data.length - 2) / 2,
        constructorArgs: [guardPredicted, regPredicted]
      },
      {
        step: 4,
        nonce: 3,
        type: "CONTRACT_CALL",
        target: regPredicted,
        function: "setRecoveryManager(address)",
        argument: recPredicted,
        gasLimit: 75000,
        value: "0",
        calldata: wireCalldata
      },
      {
        step: 5,
        nonce: 4,
        type: "CONTRACT_CREATION",
        contract: "JAPSmartWallet",
        predictedAddress: walletPredicted,
        gasLimit: 500000,
        value: "0",
        dataByteLength: (walletDeployTx.data.length - 2) / 2,
        constructorArgs: [DEPLOYER_ADDRESS]
      }
    ]
  };

  const outputPath = path.join(__dirname, "../deployment/mainnet-preparation/polygon-mainnet.raw-transactions.json");
  fs.writeFileSync(outputPath, JSON.stringify(rawPlan, null, 2), "utf-8");
  console.log("Raw transaction plan successfully generated and saved to:", outputPath);
}

main().catch(console.error);
