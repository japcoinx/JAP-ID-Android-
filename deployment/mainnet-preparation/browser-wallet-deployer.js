"use strict";

const { ethers } = require("ethers");

const REQUIRED_CHAIN_ID = 137n;
const REQUIRED_OWNER_ADDRESS = "0xaD219C62746EFfde793D5571520C5badee5B6eC2";
const DEFAULT_TREASURY_ADDRESS = "0xaD219C62746EFfde793D5571520C5badee5B6eC2";

class DeploymentError extends Error {
  constructor(message, code, details = null) {
    super(message);
    this.name = "DeploymentError";
    this.code = code;
    this.details = details;
  }
}

class BrowserWalletDeployer {
  /**
   * @param {object} artifacts - Map of contract artifacts containing abi and bytecode
   * @param {object} [options]
   * @param {bigint} [options.requiredChainId=137n]
   * @param {string} [options.requiredOwnerAddress="0xaD219C62746EFfde793D5571520C5badee5B6eC2"]
   * @param {string} [options.treasuryAddress="0xaD219C62746EFfde793D5571520C5badee5B6eC2"]
   */
  constructor(artifacts, options = {}) {
    if (!artifacts) throw new Error("Contract artifacts must be provided");
    this.artifacts = artifacts;
    this.requiredChainId = options.requiredChainId !== undefined ? BigInt(options.requiredChainId) : REQUIRED_CHAIN_ID;
    this.requiredOwnerAddress = (options.requiredOwnerAddress || REQUIRED_OWNER_ADDRESS).toLowerCase();
    this.treasuryAddress = options.treasuryAddress || DEFAULT_TREASURY_ADDRESS;

    // Execution state
    this.reset();
  }

  reset() {
    this.state = {
      currentStep: 0,
      totalSteps: 5,
      isExecuting: false,
      isCompleted: false,
      hasFailed: false,
      lastError: null,
      startingNonce: null,
      deployedAddresses: {
        JAPIdentityRegistry: null,
        JAPGuardianRegistry: null,
        JAPRecoveryManager: null,
        JAPSmartWallet: null
      },
      confirmedReceipts: [],
      history: []
    };
  }

  /**
   * Validates wallet network and address strictly before any preparation.
   * @param {ethers.Signer} signer
   * @returns {Promise<{ address: string, chainId: bigint, nonce: number, balance: bigint }>}
   */
  async validateWallet(signer) {
    if (!signer || !signer.provider) {
      throw new DeploymentError("Signer and provider must be connected", "NO_SIGNER");
    }

    const network = await signer.provider.getNetwork();
    if (network.chainId !== this.requiredChainId) {
      throw new DeploymentError(
        `Connected to Chain ID ${network.chainId}. Polygon Mainnet (${this.requiredChainId}) is strictly required. Switch network in your wallet.`,
        "WRONG_CHAIN",
        { actualChainId: network.chainId, expectedChainId: this.requiredChainId }
      );
    }

    const address = await signer.getAddress();
    if (address.toLowerCase() !== this.requiredOwnerAddress) {
      throw new DeploymentError(
        `Connected wallet ${address} does not match designated owner wallet ${this.requiredOwnerAddress}. Please select the approved owner account in Uniswap Wallet / WalletConnect.`,
        "UNAUTHORIZED_SIGNER",
        { connectedAddress: address, expectedAddress: this.requiredOwnerAddress }
      );
    }

    const nonce = await signer.provider.getTransactionCount(address, "pending");
    const balance = await signer.provider.getBalance(address);

    return {
      address,
      chainId: network.chainId,
      nonce,
      balance
    };
  }

  /**
   * Predicts deterministic CREATE addresses from the given starting nonce.
   */
  predictAddresses(ownerAddress, startingNonce = 0) {
    const owner = ownerAddress || this.requiredOwnerAddress;
    return {
      JAPIdentityRegistry: ethers.getCreateAddress({ from: owner, nonce: startingNonce }),
      JAPGuardianRegistry: ethers.getCreateAddress({ from: owner, nonce: startingNonce + 1 }),
      JAPRecoveryManager: ethers.getCreateAddress({ from: owner, nonce: startingNonce + 2 }),
      JAPSmartWallet: ethers.getCreateAddress({ from: owner, nonce: startingNonce + 4 })
    };
  }

  /**
   * Prepares the transaction preview for a given step index (0-based: 0 to 4).
   * Generates complete preview metadata, gas estimate, destination, and calldata.
   */
  async prepareStepPreview(stepIndex, signer) {
    if (stepIndex < 0 || stepIndex > 4) {
      throw new DeploymentError(`Invalid step index: ${stepIndex}`, "INVALID_STEP");
    }

    const walletInfo = await this.validateWallet(signer);
    const expectedNonce = walletInfo.nonce;

    // Calculate predictions based on current starting nonce if not yet fixed
    if (this.state.startingNonce === null) {
      this.state.startingNonce = expectedNonce;
    }

    const predicted = this.predictAddresses(walletInfo.address, this.state.startingNonce);

    let preview = null;

    switch (stepIndex) {
      case 0: {
        // Step 1: JAPIdentityRegistry
        const factory = new ethers.ContractFactory(
          this.artifacts.JAPIdentityRegistry.abi,
          this.artifacts.JAPIdentityRegistry.bytecode,
          signer
        );
        const deployTx = await factory.getDeployTransaction(this.treasuryAddress);
        deployTx.nonce = expectedNonce;

        preview = {
          step: 1,
          stepIndex: 0,
          contractName: "JAPIdentityRegistry",
          transactionType: "CONTRACT_CREATION",
          expectedNonce,
          predictedAddress: predicted.JAPIdentityRegistry,
          destination: "Contract Creation (0x0)",
          constructorArgs: [this.treasuryAddress],
          calldataSummary: `Deploy JAPIdentityRegistry with Treasury Address = ${this.treasuryAddress}`,
          gasLimit: 3150000n,
          rawTransaction: {
            to: null,
            data: deployTx.data,
            nonce: expectedNonce,
            gasLimit: 3150000n,
            value: 0n,
            chainId: this.requiredChainId
          }
        };
        break;
      }

      case 1: {
        // Step 2: JAPGuardianRegistry
        if (!this.state.deployedAddresses.JAPIdentityRegistry) {
          throw new DeploymentError("Step 1 (JAPIdentityRegistry) must be completed before Step 2", "SEQUENCE_VIOLATION");
        }
        const factory = new ethers.ContractFactory(
          this.artifacts.JAPGuardianRegistry.abi,
          this.artifacts.JAPGuardianRegistry.bytecode,
          signer
        );
        const deployTx = await factory.getDeployTransaction();
        deployTx.nonce = expectedNonce;

        preview = {
          step: 2,
          stepIndex: 1,
          contractName: "JAPGuardianRegistry",
          transactionType: "CONTRACT_CREATION",
          expectedNonce,
          predictedAddress: predicted.JAPGuardianRegistry,
          destination: "Contract Creation (0x0)",
          constructorArgs: [],
          calldataSummary: "Deploy JAPGuardianRegistry with zero constructor parameters",
          gasLimit: 1450000n,
          rawTransaction: {
            to: null,
            data: deployTx.data,
            nonce: expectedNonce,
            gasLimit: 1450000n,
            value: 0n,
            chainId: this.requiredChainId
          }
        };
        break;
      }

      case 2: {
        // Step 3: JAPRecoveryManager
        const regAddr = this.state.deployedAddresses.JAPIdentityRegistry;
        const guardAddr = this.state.deployedAddresses.JAPGuardianRegistry;
        if (!regAddr || !guardAddr) {
          throw new DeploymentError("Steps 1 and 2 must be completed before Step 3", "SEQUENCE_VIOLATION");
        }

        const factory = new ethers.ContractFactory(
          this.artifacts.JAPRecoveryManager.abi,
          this.artifacts.JAPRecoveryManager.bytecode,
          signer
        );
        const deployTx = await factory.getDeployTransaction(guardAddr, regAddr);
        deployTx.nonce = expectedNonce;

        preview = {
          step: 3,
          stepIndex: 2,
          contractName: "JAPRecoveryManager",
          transactionType: "CONTRACT_CREATION",
          expectedNonce,
          predictedAddress: predicted.JAPRecoveryManager,
          destination: "Contract Creation (0x0)",
          constructorArgs: [guardAddr, regAddr],
          calldataSummary: `Deploy JAPRecoveryManager (guardians: ${guardAddr}, identity: ${regAddr})`,
          gasLimit: 1700000n,
          rawTransaction: {
            to: null,
            data: deployTx.data,
            nonce: expectedNonce,
            gasLimit: 1700000n,
            value: 0n,
            chainId: this.requiredChainId
          }
        };
        break;
      }

      case 3: {
        // Step 4: Wire Authorization: JAPIdentityRegistry.setRecoveryManager(recoveryManager)
        const regAddr = this.state.deployedAddresses.JAPIdentityRegistry;
        const recAddr = this.state.deployedAddresses.JAPRecoveryManager;
        if (!regAddr || !recAddr) {
          throw new DeploymentError("Steps 1 and 3 must be completed before wiring", "SEQUENCE_VIOLATION");
        }

        const iface = new ethers.Interface(this.artifacts.JAPIdentityRegistry.abi);
        const calldata = iface.encodeFunctionData("setRecoveryManager", [recAddr]);

        preview = {
          step: 4,
          stepIndex: 3,
          contractName: "JAPIdentityRegistry (Authorization Wiring)",
          transactionType: "CONTRACT_CALL",
          expectedNonce,
          predictedAddress: "N/A (Function Call)",
          destination: regAddr,
          constructorArgs: [],
          calldataSummary: `setRecoveryManager(${recAddr}) on JAPIdentityRegistry`,
          gasLimit: 95000n,
          rawTransaction: {
            to: regAddr,
            data: calldata,
            nonce: expectedNonce,
            gasLimit: 95000n,
            value: 0n,
            chainId: this.requiredChainId
          }
        };
        break;
      }

      case 4: {
        // Step 5: Reference JAPSmartWallet
        if (!this.state.deployedAddresses.JAPIdentityRegistry || !this.state.deployedAddresses.JAPRecoveryManager) {
          throw new DeploymentError("Steps 1-4 must be completed before deploying JAPSmartWallet", "SEQUENCE_VIOLATION");
        }

        const factory = new ethers.ContractFactory(
          this.artifacts.JAPSmartWallet.abi,
          this.artifacts.JAPSmartWallet.bytecode,
          signer
        );
        const deployTx = await factory.getDeployTransaction(walletInfo.address);
        deployTx.nonce = expectedNonce;

        preview = {
          step: 5,
          stepIndex: 4,
          contractName: "JAPSmartWallet",
          transactionType: "CONTRACT_CREATION",
          expectedNonce,
          predictedAddress: predicted.JAPSmartWallet,
          destination: "Contract Creation (0x0)",
          constructorArgs: [walletInfo.address],
          calldataSummary: `Deploy reference JAPSmartWallet with Owner = ${walletInfo.address}`,
          gasLimit: 620000n,
          rawTransaction: {
            to: null,
            data: deployTx.data,
            nonce: expectedNonce,
            gasLimit: 620000n,
            value: 0n,
            chainId: this.requiredChainId
          }
        };
        break;
      }
    }

    return preview;
  }

  /**
   * Executes a single step. Requires explicit approval and user wallet confirmation.
   * Stops immediately on rejection or failure. Never auto-retries.
   * @param {number} stepIndex
   * @param {ethers.Signer} signer
   * @param {object} [callbacks]
   * @param {Function} [callbacks.onAwaitingSignature]
   * @param {Function} [callbacks.onBroadcast]
   * @param {Function} [callbacks.onConfirmed]
   * @returns {Promise<object>}
   */
  async executeStep(stepIndex, signer, callbacks = {}) {
    if (this.state.hasFailed) {
      throw new DeploymentError("Pipeline is in halted/failed state. Reset required to proceed.", "PIPELINE_HALTED");
    }

    if (stepIndex !== this.state.currentStep) {
      throw new DeploymentError(
        `Step index mismatch: requested step ${stepIndex + 1}, but current required step is ${this.state.currentStep + 1}`,
        "SEQUENCE_VIOLATION"
      );
    }

    // 1. Prepare and validate preview
    const preview = await this.prepareStepPreview(stepIndex, signer);

    // 2. Notify awaiting wallet confirmation
    if (callbacks.onAwaitingSignature) {
      callbacks.onAwaitingSignature(preview);
    }

    let txResponse;
    try {
      // 3. Send transaction via connected browser/WalletConnect signer
      txResponse = await signer.sendTransaction(preview.rawTransaction);
    } catch (err) {
      this.state.hasFailed = true;
      this.state.lastError = err;

      // Handle user rejection (EIP-1193 code 4001 or "user rejected")
      const isRejection =
        err.code === 4001 ||
        err.code === "ACTION_REJECTED" ||
        (err.message && err.message.toLowerCase().includes("rejected")) ||
        (err.message && err.message.toLowerCase().includes("denied"));

      if (isRejection) {
        throw new DeploymentError(
          "Transaction rejected by owner in wallet. Deployment stopped immediately.",
          "USER_REJECTED",
          { stepIndex, step: preview.step }
        );
      }

      throw new DeploymentError(`Transaction failed at signing: ${err.message}`, "SIGNING_FAILED", err);
    }

    if (callbacks.onBroadcast) {
      callbacks.onBroadcast({
        step: preview.step,
        txHash: txResponse.hash
      });
    }

    // 4. Wait for receipt (1 confirmation)
    let receipt;
    try {
      receipt = await txResponse.wait(1);
    } catch (err) {
      this.state.hasFailed = true;
      this.state.lastError = err;
      throw new DeploymentError(`Transaction execution reverted on-chain: ${err.message}`, "TX_REVERTED", {
        stepIndex,
        txHash: txResponse.hash
      });
    }

    if (!receipt || receipt.status !== 1) {
      this.state.hasFailed = true;
      throw new DeploymentError("Transaction receipt indicates failure (status 0)", "TX_FAILED", {
        stepIndex,
        receipt
      });
    }

    // 5. Verification checks
    if (preview.transactionType === "CONTRACT_CREATION") {
      const createdAddress = receipt.contractAddress;
      if (!createdAddress) {
        this.state.hasFailed = true;
        throw new DeploymentError("Contract creation did not return contract address in receipt", "NO_CONTRACT_ADDRESS");
      }

      // Check predicted address match
      if (createdAddress.toLowerCase() !== preview.predictedAddress.toLowerCase()) {
        this.state.hasFailed = true;
        throw new DeploymentError(
          `Contract address mismatch! Actual: ${createdAddress}, Predicted: ${preview.predictedAddress}`,
          "ADDRESS_MISMATCH",
          { actual: createdAddress, predicted: preview.predictedAddress }
        );
      }

      // Verify bytecode deployed on-chain
      const code = await signer.provider.getCode(createdAddress);
      if (!code || code === "0x") {
        this.state.hasFailed = true;
        throw new DeploymentError(`Deployed address ${createdAddress} has empty bytecode (0x)`, "EMPTY_BYTECODE");
      }

      // Save deployed address
      this.state.deployedAddresses[preview.contractName] = createdAddress;
    }

    // Record step completion
    const stepResult = {
      step: preview.step,
      contractName: preview.contractName,
      type: preview.transactionType,
      txHash: receipt.hash,
      blockNumber: receipt.blockNumber,
      gasUsed: receipt.gasUsed.toString(),
      address: preview.transactionType === "CONTRACT_CREATION" ? receipt.contractAddress : preview.destination,
      timestamp: new Date().toISOString()
    };

    this.state.confirmedReceipts.push(stepResult);
    this.state.history.push(stepResult);
    this.state.currentStep += 1;

    if (this.state.currentStep === this.state.totalSteps) {
      this.state.isCompleted = true;
    }

    if (callbacks.onConfirmed) {
      callbacks.onConfirmed(stepResult);
    }

    return stepResult;
  }

  /**
   * Generates production deployment manifest from confirmed on-chain receipts.
   */
  generateManifest() {
    if (!this.state.isCompleted) {
      throw new DeploymentError("Cannot generate manifest until all 5 steps are completed", "INCOMPLETE_PIPELINE");
    }

    return {
      network: "polygon-mainnet",
      chainId: Number(this.requiredChainId),
      deployer: this.requiredOwnerAddress,
      treasury: this.treasuryAddress,
      deployedAt: new Date().toISOString(),
      contracts: {
        JAPIdentityRegistry: {
          address: this.state.deployedAddresses.JAPIdentityRegistry,
          txHash: this.state.confirmedReceipts[0].txHash,
          gasUsed: this.state.confirmedReceipts[0].gasUsed
        },
        JAPGuardianRegistry: {
          address: this.state.deployedAddresses.JAPGuardianRegistry,
          txHash: this.state.confirmedReceipts[1].txHash,
          gasUsed: this.state.confirmedReceipts[1].gasUsed
        },
        JAPRecoveryManager: {
          address: this.state.deployedAddresses.JAPRecoveryManager,
          txHash: this.state.confirmedReceipts[2].txHash,
          gasUsed: this.state.confirmedReceipts[2].gasUsed
        },
        JAPSmartWallet: {
          address: this.state.deployedAddresses.JAPSmartWallet,
          txHash: this.state.confirmedReceipts[4].txHash,
          gasUsed: this.state.confirmedReceipts[4].gasUsed
        }
      },
      wiring: {
        function: "setRecoveryManager",
        txHash: this.state.confirmedReceipts[3].txHash,
        target: this.state.deployedAddresses.JAPIdentityRegistry,
        recoveryManager: this.state.deployedAddresses.JAPRecoveryManager,
        gasUsed: this.state.confirmedReceipts[3].gasUsed
      }
    };
  }
}

module.exports = {
  BrowserWalletDeployer,
  DeploymentError,
  REQUIRED_CHAIN_ID,
  REQUIRED_OWNER_ADDRESS,
  DEFAULT_TREASURY_ADDRESS
};
