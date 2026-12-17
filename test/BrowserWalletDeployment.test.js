"use strict";

const { expect } = require("chai");
const hre = require("hardhat");
const { ethers } = hre;
const fs = require("fs");
const path = require("path");

const {
  BrowserWalletDeployer,
  REQUIRED_CHAIN_ID,
  REQUIRED_OWNER_ADDRESS
} = require("../deployment/mainnet-preparation/browser-wallet-deployer");

describe("JAP ID v2.2 — Browser Wallet & EIP-1193 Non-Custodial Deployment Suite", function () {
  let artifactsBundle;
  let deployerSigner;
  let unauthorizedSigner;

  before(async function () {
    const artifactPath = path.join(__dirname, "../deployment/mainnet-preparation/browser-deployment/artifacts.json");
    artifactsBundle = JSON.parse(fs.readFileSync(artifactPath, "utf-8"));

    // Set up signers
    const signers = await ethers.getSigners();
    unauthorizedSigner = signers[1];

    // Impersonate the official owner wallet on local network
    await hre.network.provider.request({
      method: "hardhat_impersonateAccount",
      params: [REQUIRED_OWNER_ADDRESS]
    });
    await hre.network.provider.send("hardhat_setBalance", [
      REQUIRED_OWNER_ADDRESS,
      "0x1158e460913d00000" // 20 POL
    ]);

    deployerSigner = await ethers.getSigner(REQUIRED_OWNER_ADDRESS);
  });

  after(async function () {
    await hre.network.provider.request({
      method: "hardhat_stopImpersonatingAccount",
      params: [REQUIRED_OWNER_ADDRESS]
    });
  });

  describe("Requirement 1, 3, 4, 5: Wallet and Network Connection Validation", function () {
    it("Should reject connection when wallet address does not match designated owner", async function () {
      const deployer = new BrowserWalletDeployer(artifactsBundle, {
        requiredChainId: 31337n // Local hardhat chain for test
      });

      try {
        await deployer.validateWallet(unauthorizedSigner);
        expect.fail("Should have thrown UNAUTHORIZED_SIGNER");
      } catch (err) {
        expect(err.code).to.equal("UNAUTHORIZED_SIGNER");
        expect(err.message).to.include("does not match designated owner wallet");
      }
    });

    it("Should reject connection when chain ID does not match required network", async function () {
      const deployer = new BrowserWalletDeployer(artifactsBundle, {
        requiredChainId: 137n // Require Polygon Mainnet while connected to 31337
      });

      try {
        await deployer.validateWallet(deployerSigner);
        expect.fail("Should have thrown WRONG_CHAIN");
      } catch (err) {
        expect(err.code).to.equal("WRONG_CHAIN");
        expect(err.message).to.include("Polygon Mainnet");
      }
    });

    it("Should successfully validate authorized owner on matching chain", async function () {
      const currentNetwork = await deployerSigner.provider.getNetwork();
      const deployer = new BrowserWalletDeployer(artifactsBundle, {
        requiredChainId: currentNetwork.chainId
      });

      const info = await deployer.validateWallet(deployerSigner);
      expect(info.address.toLowerCase()).to.equal(REQUIRED_OWNER_ADDRESS.toLowerCase());
      expect(info.chainId).to.equal(currentNetwork.chainId);
      expect(info.nonce).to.be.a("number");
    });
  });

  describe("Requirement 8, 11, 13: Deterministic Addresses & Transaction Previews", function () {
    it("Should calculate exact deterministic CREATE addresses from nonce 0", function () {
      const deployer = new BrowserWalletDeployer(artifactsBundle);
      const predicted = deployer.predictAddresses(REQUIRED_OWNER_ADDRESS, 0);

      expect(predicted.JAPIdentityRegistry).to.equal("0xb9E5278990d3e15f54076615740628D9E2389c54");
      expect(predicted.JAPGuardianRegistry).to.equal("0x8c503fa86D2333DbBE8a3eF9Eb8EAC3A56d4D429");
      expect(predicted.JAPRecoveryManager).to.equal("0x3238f1eFEbb0CEfC046107fE857bfA84f46b84CD");
      expect(predicted.JAPSmartWallet).to.equal("0x9FC168E9fdd8165876C81192Bea1B07b9A2C1de9");
    });

    it("Should generate complete Step 1 preview without signing or broadcasting", async function () {
      const currentNetwork = await deployerSigner.provider.getNetwork();
      const deployer = new BrowserWalletDeployer(artifactsBundle, {
        requiredChainId: currentNetwork.chainId
      });

      const preview = await deployer.prepareStepPreview(0, deployerSigner);
      expect(preview.step).to.equal(1);
      expect(preview.contractName).to.equal("JAPIdentityRegistry");
      expect(preview.transactionType).to.equal("CONTRACT_CREATION");
      expect(preview.expectedNonce).to.equal(0);
      expect(preview.predictedAddress).to.equal("0xb9E5278990d3e15f54076615740628D9E2389c54");
      expect(preview.constructorArgs[0]).to.equal(REQUIRED_OWNER_ADDRESS);
      expect(preview.gasLimit).to.equal(3150000n);
      expect(preview.rawTransaction.to).to.be.null;
      expect(preview.rawTransaction.data).to.be.a("string");
    });

    it("Should reject preparing Step 2 before Step 1 is executed", async function () {
      const currentNetwork = await deployerSigner.provider.getNetwork();
      const deployer = new BrowserWalletDeployer(artifactsBundle, {
        requiredChainId: currentNetwork.chainId
      });

      try {
        await deployer.prepareStepPreview(1, deployerSigner);
        expect.fail("Should have rejected out-of-order Step 2");
      } catch (err) {
        expect(err.code).to.equal("SEQUENCE_VIOLATION");
      }
    });
  });

  describe("Requirement 9, 10, 12, 14, 15: Execution Safety & Rejection Handling", function () {
    it("Should halt immediately when user rejects transaction in wallet and never auto-retry", async function () {
      const currentNetwork = await deployerSigner.provider.getNetwork();
      const deployer = new BrowserWalletDeployer(artifactsBundle, {
        requiredChainId: currentNetwork.chainId
      });

      // Mock signer that rejects with EIP-1193 4001 error
      const rejectingSigner = {
        provider: deployerSigner.provider,
        getAddress: async () => REQUIRED_OWNER_ADDRESS,
        sendTransaction: async () => {
          const err = new Error("User rejected the transaction");
          err.code = 4001;
          throw err;
        }
      };

      try {
        await deployer.executeStep(0, rejectingSigner);
        expect.fail("Should have thrown USER_REJECTED");
      } catch (err) {
        expect(err.code).to.equal("USER_REJECTED");
        expect(deployer.state.hasFailed).to.be.true;
      }

      // Ensure subsequent calls are blocked because pipeline is halted
      try {
        await deployer.executeStep(0, deployerSigner);
        expect.fail("Should have blocked execution on halted pipeline");
      } catch (err) {
        expect(err.code).to.equal("PIPELINE_HALTED");
      }
    });

    it("Should execute complete 5-step non-custodial pipeline, verifying bytecode and addresses at each step", async function () {
      const currentNetwork = await deployerSigner.provider.getNetwork();
      const deployer = new BrowserWalletDeployer(artifactsBundle, {
        requiredChainId: currentNetwork.chainId
      });

      const confirmedSteps = [];

      // Step 1: JAPIdentityRegistry
      const res1 = await deployer.executeStep(0, deployerSigner, {
        onConfirmed: (res) => confirmedSteps.push(res)
      });
      expect(res1.contractName).to.equal("JAPIdentityRegistry");
      expect(res1.address).to.equal("0xb9E5278990d3e15f54076615740628D9E2389c54");

      // Verify on-chain bytecode
      const code1 = await deployerSigner.provider.getCode(res1.address);
      expect(code1).to.not.equal("0x");

      // Step 2: JAPGuardianRegistry
      const res2 = await deployer.executeStep(1, deployerSigner, {
        onConfirmed: (res) => confirmedSteps.push(res)
      });
      expect(res2.contractName).to.equal("JAPGuardianRegistry");
      expect(res2.address).to.equal("0x8c503fa86D2333DbBE8a3eF9Eb8EAC3A56d4D429");

      // Step 3: JAPRecoveryManager
      const res3 = await deployer.executeStep(2, deployerSigner, {
        onConfirmed: (res) => confirmedSteps.push(res)
      });
      expect(res3.contractName).to.equal("JAPRecoveryManager");
      expect(res3.address).to.equal("0x3238f1eFEbb0CEfC046107fE857bfA84f46b84CD");

      // Step 4: Wire Authorization
      const res4 = await deployer.executeStep(3, deployerSigner, {
        onConfirmed: (res) => confirmedSteps.push(res)
      });
      expect(res4.contractName).to.include("Authorization Wiring");

      // Verify wiring on-chain
      const regContract = new ethers.Contract(res1.address, artifactsBundle.JAPIdentityRegistry.abi, deployerSigner);
      expect(await regContract.recoveryManager()).to.equal(res3.address);

      // Step 5: JAPSmartWallet
      const res5 = await deployer.executeStep(4, deployerSigner, {
        onConfirmed: (res) => confirmedSteps.push(res)
      });
      expect(res5.contractName).to.equal("JAPSmartWallet");
      expect(res5.address).to.equal("0x9FC168E9fdd8165876C81192Bea1B07b9A2C1de9");

      expect(confirmedSteps.length).to.equal(5);
      expect(deployer.state.isCompleted).to.be.true;

      // Requirement 16: Update deployment manifest only with confirmed on-chain results
      const manifest = deployer.generateManifest();
      expect(manifest.contracts.JAPIdentityRegistry.address).to.equal("0xb9E5278990d3e15f54076615740628D9E2389c54");
      expect(manifest.contracts.JAPRecoveryManager.address).to.equal("0x3238f1eFEbb0CEfC046107fE857bfA84f46b84CD");
      expect(manifest.wiring.function).to.equal("setRecoveryManager");
    });
  });
});
