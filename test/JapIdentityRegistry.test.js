const { expect } = require("chai");
const { ethers } = require("hardhat");

describe("JAP ID Security Remediation & Integration Test Suite", function () {
  let registry, guardianRegistry, recoveryManager, smartWallet;
  let owner, user2, guardian1, guardian2, guardian3, attacker, treasury;
  let mockRevertingTreasury;

  beforeEach(async function () {
    [owner, user2, guardian1, guardian2, guardian3, attacker, treasury] = await ethers.getSigners();

    // 1. Deploy JAPIdentityRegistry
    const JAPIdentityRegistry = await ethers.getContractFactory("JAPIdentityRegistry");
    registry = await JAPIdentityRegistry.deploy(treasury.address);

    // 2. Deploy JAPGuardianRegistry
    const JAPGuardianRegistry = await ethers.getContractFactory("JAPGuardianRegistry");
    guardianRegistry = await JAPGuardianRegistry.deploy();

    // 3. Deploy JAPRecoveryManager (wired to JAPGuardianRegistry & JAPIdentityRegistry)
    const JAPRecoveryManager = await ethers.getContractFactory("JAPRecoveryManager");
    recoveryManager = await JAPRecoveryManager.deploy(
      await guardianRegistry.getAddress(),
      await registry.getAddress()
    );

    // 4. Wire JAPIdentityRegistry to JAPRecoveryManager
    await registry.connect(owner).setRecoveryManager(await recoveryManager.getAddress());

    // 5. Deploy JAPSmartWallet
    const JAPSmartWallet = await ethers.getContractFactory("JAPSmartWallet");
    smartWallet = await JAPSmartWallet.deploy(owner.address);

    // 6. Deploy MockRevertingReceiver for treasury failure tests
    const MockRevertingReceiver = await ethers.getContractFactory("MockRevertingReceiver");
    mockRevertingTreasury = await MockRevertingReceiver.deploy();
  });

  describe("JAPIdentityRegistry Stem Normalization & Validation", function () {
    it("Should register a valid lowercase alphanumeric stem", async function () {
      await registry.connect(owner).registerDomain("satoshi-99");
      const [resolvedOwner, expiresAt, active] = await registry.resolveDomain("satoshi-99");
      expect(resolvedOwner).to.equal(owner.address);
      expect(active).to.equal(true);
      expect(expiresAt).to.be.above(0);

      const ownerDomains = await registry.getOwnerDomains(owner.address);
      expect(ownerDomains).to.deep.equal(["satoshi-99"]);
    });

    it("Should reject uppercase and mixed-case stems", async function () {
      await expect(
        registry.connect(owner).registerDomain("Satoshi")
      ).to.be.revertedWith("Invalid stem: use 2-32 lowercase a-z, 0-9, hyphen");
    });

    it("Should reject stems with special characters, symbols, or spaces", async function () {
      await expect(registry.connect(owner).registerDomain("sat oshi")).to.be.reverted;
      await expect(registry.connect(owner).registerDomain("sat@jap")).to.be.reverted;
      await expect(registry.connect(owner).registerDomain("sat_oshi")).to.be.reverted;
    });

    it("Should reject stems with leading or trailing hyphens", async function () {
      await expect(registry.connect(owner).registerDomain("-satoshi")).to.be.reverted;
      await expect(registry.connect(owner).registerDomain("satoshi-")).to.be.reverted;
    });

    it("Should reject stems shorter than 2 or longer than 32 characters", async function () {
      await expect(registry.connect(owner).registerDomain("a")).to.be.reverted;
      const longStem = "a".repeat(33);
      await expect(registry.connect(owner).registerDomain(longStem)).to.be.reverted;
    });

    it("Should reject reserved protocol stems", async function () {
      await expect(registry.connect(owner).registerDomain("admin")).to.be.revertedWith("Stem is reserved by protocol");
      await expect(registry.connect(owner).registerDomain("jap")).to.be.revertedWith("Stem is reserved by protocol");
      await expect(registry.connect(owner).registerDomain("treasury")).to.be.revertedWith("Stem is reserved by protocol");
      await expect(registry.connect(owner).registerDomain("root")).to.be.revertedWith("Stem is reserved by protocol");
    });

    it("Should reject duplicate registration of an active domain", async function () {
      await registry.connect(owner).registerDomain("alex");
      await expect(
        registry.connect(user2).registerDomain("alex")
      ).to.be.revertedWith("Domain already registered and active");
    });

    it("Should allow renewal by owner and extend expiresAt", async function () {
      await registry.connect(owner).registerDomain("core");
      const [, expiresBefore] = await registry.resolveDomain("core");
      await registry.connect(owner).renewDomain("core");
      const [, expiresAfter] = await registry.resolveDomain("core");
      expect(expiresAfter - expiresBefore).to.equal(BigInt(365 * 86400));
    });

    it("Should reject renewal by non-owner", async function () {
      await registry.connect(owner).registerDomain("core");
      await expect(
        registry.connect(user2).renewDomain("core")
      ).to.be.revertedWith("Caller is not domain owner");
    });

    it("Should allow transfer to new owner and cleanly update enumerable indexes", async function () {
      await registry.connect(owner).registerDomain("transfer-test");
      await registry.connect(owner).transferDomain("transfer-test", user2.address);

      const [newResolvedOwner] = await registry.resolveDomain("transfer-test");
      expect(newResolvedOwner).to.equal(user2.address);

      const oldOwnerList = await registry.getOwnerDomains(owner.address);
      const newOwnerList = await registry.getOwnerDomains(user2.address);
      expect(oldOwnerList).to.not.include("transfer-test");
      expect(newOwnerList).to.include("transfer-test");
    });

    it("Should reject transfer to address(0) or self", async function () {
      await registry.connect(owner).registerDomain("safe-test");
      await expect(
        registry.connect(owner).transferDomain("safe-test", ethers.ZeroAddress)
      ).to.be.revertedWith("Invalid recipient address");
      await expect(
        registry.connect(owner).transferDomain("safe-test", owner.address)
      ).to.be.revertedWith("Cannot transfer to self");
    });
  });

  describe("Registration & Treasury Payment Security", function () {
    it("Should forward exact registration fee to treasury", async function () {
      await registry.connect(owner).setRegistrationFee(ethers.parseEther("0.1"));
      const treasuryBefore = await ethers.provider.getBalance(treasury.address);
      await registry.connect(user2).registerDomain("fee-test", { value: ethers.parseEther("0.1") });
      const treasuryAfter = await ethers.provider.getBalance(treasury.address);
      expect(treasuryAfter - treasuryBefore).to.equal(ethers.parseEther("0.1"));
    });

    it("Should reject registration if insufficient fee is sent", async function () {
      await registry.connect(owner).setRegistrationFee(ethers.parseEther("0.2"));
      await expect(
        registry.connect(user2).registerDomain("underpaid", { value: ethers.parseEther("0.1") })
      ).to.be.revertedWith("Insufficient registration fee");
    });

    it("Should automatically refund excess payment to msg.sender", async function () {
      await registry.connect(owner).setRegistrationFee(ethers.parseEther("0.1"));
      const userBalanceBefore = await ethers.provider.getBalance(user2.address);

      // User sends 0.25 ETH (0.15 ETH excess)
      const tx = await registry.connect(user2).registerDomain("excess-test", {
        value: ethers.parseEther("0.25"),
        gasPrice: ethers.parseUnits("10", "gwei")
      });
      const receipt = await tx.wait();
      const gasSpent = receipt.gasUsed * receipt.gasPrice;

      const userBalanceAfter = await ethers.provider.getBalance(user2.address);
      // Net reduction in user balance should only be 0.1 ETH fee + gasSpent
      const expectedReduction = ethers.parseEther("0.1") + gasSpent;
      expect(userBalanceBefore - userBalanceAfter).to.equal(expectedReduction);
    });

    it("Should revert registration if treasury transfer fails", async function () {
      await registry.connect(owner).setTreasury(await mockRevertingTreasury.getAddress());
      await registry.connect(owner).setRegistrationFee(ethers.parseEther("0.05"));

      await expect(
        registry.connect(user2).registerDomain("revert-test", { value: ethers.parseEther("0.05") })
      ).to.be.revertedWith("Treasury transfer failed");
    });

    it("Should reject direct plain ETH deposits without calldata", async function () {
      await expect(
        owner.sendTransaction({
          to: await registry.getAddress(),
          value: ethers.parseEther("0.01")
        })
      ).to.be.reverted;
    });
  });

  describe("JAPGuardianRegistry Security", function () {
    it("Should register guardians and default threshold to 3", async function () {
      await guardianRegistry.connect(owner).addGuardian(guardian1.address, "Guardian 1");
      await guardianRegistry.connect(owner).addGuardian(guardian2.address, "Guardian 2");
      await guardianRegistry.connect(owner).addGuardian(guardian3.address, "Guardian 3");

      const guardians = await guardianRegistry.getGuardians(owner.address);
      expect(guardians.length).to.equal(3);
      expect(await guardianRegistry.accountThresholds(owner.address)).to.equal(3);
    });

    it("Should reject adding self as guardian (SEC-07)", async function () {
      await expect(
        guardianRegistry.connect(owner).addGuardian(owner.address, "Self")
      ).to.be.revertedWith("Account cannot be own guardian");
    });

    it("Should reject duplicate guardians", async function () {
      await guardianRegistry.connect(owner).addGuardian(guardian1.address, "Guardian 1");
      await expect(
        guardianRegistry.connect(owner).addGuardian(guardian1.address, "Duplicate")
      ).to.be.revertedWith("Guardian already registered");
    });

    it("Should reject adding more than 5 guardians", async function () {
      const signers = await ethers.getSigners();
      for (let i = 1; i <= 5; i++) {
        await guardianRegistry.connect(owner).addGuardian(signers[i].address, `G${i}`);
      }
      await expect(
        guardianRegistry.connect(owner).addGuardian(signers[6].address, "G6")
      ).to.be.revertedWith("Max 5 guardians permitted");
    });

    it("Should auto-adjust threshold upon guardian removal if threshold exceeds count", async function () {
      await guardianRegistry.connect(owner).addGuardian(guardian1.address, "G1");
      await guardianRegistry.connect(owner).addGuardian(guardian2.address, "G2");
      await guardianRegistry.connect(owner).setThreshold(2);
      expect(await guardianRegistry.accountThresholds(owner.address)).to.equal(2);

      await guardianRegistry.connect(owner).removeGuardian(guardian2.address);
      expect(await guardianRegistry.accountThresholds(owner.address)).to.equal(1);
    });
  });

  describe("JAPRecoveryManager Security & Ownership Consistency", function () {
    beforeEach(async function () {
      // Register 3 guardians for owner
      await guardianRegistry.connect(owner).addGuardian(guardian1.address, "G1");
      await guardianRegistry.connect(owner).addGuardian(guardian2.address, "G2");
      await guardianRegistry.connect(owner).addGuardian(guardian3.address, "G3");

      // Claim multiple domains for owner
      await registry.connect(owner).registerDomain("alpha");
      await registry.connect(owner).registerDomain("beta");
      await registry.connect(owner).registerDomain("gamma");
    });

    it("SEC-01 FIX: Attacker CANNOT approve recovery on behalf of another guardian", async function () {
      await recoveryManager.connect(owner).initiateRecovery(owner.address, user2.address);
      await expect(
        recoveryManager.connect(attacker).approveRecovery(owner.address)
      ).to.be.revertedWith("Caller is not an active guardian");
    });

    it("Should allow owner to cancel recovery session and prevent execution", async function () {
      await recoveryManager.connect(owner).initiateRecovery(owner.address, user2.address);
      await recoveryManager.connect(guardian1).approveRecovery(owner.address);

      // Owner cancels recovery
      await recoveryManager.connect(owner).cancelRecovery(owner.address);

      // Further approvals or executions revert
      await expect(
        recoveryManager.connect(guardian2).approveRecovery(owner.address)
      ).to.be.revertedWith("Recovery session closed");

      await ethers.provider.send("evm_increaseTime", [48 * 3600 + 1]);
      await ethers.provider.send("evm_mine");

      await expect(
        recoveryManager.executeRecovery(owner.address)
      ).to.be.revertedWith("Recovery closed or already executed");
    });

    it("Should reject initiateRecovery with invalid new signer (address(0) or self)", async function () {
      await expect(
        recoveryManager.connect(owner).initiateRecovery(owner.address, ethers.ZeroAddress)
      ).to.be.revertedWith("Invalid new signer");

      await expect(
        recoveryManager.connect(owner).initiateRecovery(owner.address, owner.address)
      ).to.be.revertedWith("New signer must differ from account");
    });

    it("Should prevent recovery replay attack", async function () {
      await recoveryManager.connect(owner).initiateRecovery(owner.address, user2.address);
      await recoveryManager.connect(guardian1).approveRecovery(owner.address);
      await recoveryManager.connect(guardian2).approveRecovery(owner.address);
      await recoveryManager.connect(guardian3).approveRecovery(owner.address);

      await ethers.provider.send("evm_increaseTime", [48 * 3600 + 1]);
      await ethers.provider.send("evm_mine");

      await recoveryManager.executeRecovery(owner.address);

      // Replay attempt fails
      await expect(
        recoveryManager.executeRecovery(owner.address)
      ).to.be.revertedWith("Recovery closed or already executed");
    });

    it("Should recover multiple active domains in batch without duplicates or gas exhaustion", async function () {
      expect(await registry.getOwnerDomainCount(owner.address)).to.equal(3);

      await recoveryManager.connect(owner).initiateRecovery(owner.address, user2.address);
      await recoveryManager.connect(guardian1).approveRecovery(owner.address);
      await recoveryManager.connect(guardian2).approveRecovery(owner.address);
      await recoveryManager.connect(guardian3).approveRecovery(owner.address);

      await ethers.provider.send("evm_increaseTime", [48 * 3600 + 1]);
      await ethers.provider.send("evm_mine");

      await recoveryManager.executeRecovery(owner.address);

      // All 3 domains must be authoritatively owned by user2
      const [ownerA] = await registry.resolveDomain("alpha");
      const [ownerB] = await registry.resolveDomain("beta");
      const [ownerC] = await registry.resolveDomain("gamma");
      expect(ownerA).to.equal(user2.address);
      expect(ownerB).to.equal(user2.address);
      expect(ownerC).to.equal(user2.address);

      // Enumerable index check
      const user2Domains = await registry.getOwnerDomains(user2.address);
      expect(Array.from(user2Domains)).to.have.members(["alpha", "beta", "gamma"]);
      expect(user2Domains.length).to.equal(3);

      const oldOwnerDomains = await registry.getOwnerDomains(owner.address);
      expect(oldOwnerDomains.length).to.equal(0);
    });

    it("Should safely process accounts with > 25 domains across multi-batch executions", async function () {
      // Register 25 additional domains for owner (total = 28 domains)
      for (let i = 1; i <= 25; i++) {
        await registry.connect(owner).registerDomain(`batch-${i}`);
      }
      expect(await registry.getOwnerDomainCount(owner.address)).to.equal(28);

      await recoveryManager.connect(owner).initiateRecovery(owner.address, user2.address);
      await recoveryManager.connect(guardian1).approveRecovery(owner.address);
      await recoveryManager.connect(guardian2).approveRecovery(owner.address);
      await recoveryManager.connect(guardian3).approveRecovery(owner.address);

      await ethers.provider.send("evm_increaseTime", [48 * 3600 + 1]);
      await ethers.provider.send("evm_mine");

      // Batch 1: recovers 25 domains (3 remain)
      await recoveryManager.executeRecovery(owner.address);
      expect(await registry.getOwnerDomainCount(user2.address)).to.equal(25);
      expect(await registry.getOwnerDomainCount(owner.address)).to.equal(3);

      // Session remains active for next batch
      const req = await recoveryManager.activeRecoveries(owner.address);
      expect(req.executed).to.equal(false);

      // Batch 2: recovers remaining 3 domains (0 remain)
      await recoveryManager.executeRecovery(owner.address);
      expect(await registry.getOwnerDomainCount(user2.address)).to.equal(28);
      expect(await registry.getOwnerDomainCount(owner.address)).to.equal(0);

      // Session finalized
      const reqFinal = await recoveryManager.activeRecoveries(owner.address);
      expect(reqFinal.executed).to.equal(true);

      // Replay fails
      await expect(
        recoveryManager.executeRecovery(owner.address)
      ).to.be.revertedWith("Recovery closed or already executed");
    });

    it("Should allow recoverSpecificDomain for high-priority single domain recovery", async function () {
      await recoveryManager.connect(owner).initiateRecovery(owner.address, user2.address);
      await recoveryManager.connect(guardian1).approveRecovery(owner.address);
      await recoveryManager.connect(guardian2).approveRecovery(owner.address);
      await recoveryManager.connect(guardian3).approveRecovery(owner.address);

      await ethers.provider.send("evm_increaseTime", [48 * 3600 + 1]);
      await ethers.provider.send("evm_mine");

      await recoveryManager.recoverSpecificDomain(owner.address, "alpha");
      const [resolved] = await registry.resolveDomain("alpha");
      expect(resolved).to.equal(user2.address);
    });

    it("SEC-3.5: recoverSpecificDomain CANNOT steal a domain owned by another user", async function () {
      // Attacker sets up their own account with 3 colluding guardians (owner, guardian1, guardian2 are used as attacker's guardians here via unused signers or user2)
      await registry.connect(user2).registerDomain("victim-handle");
      await guardianRegistry.connect(attacker).addGuardian(guardian1.address, "AG1");
      await guardianRegistry.connect(attacker).addGuardian(guardian2.address, "AG2");
      await guardianRegistry.connect(attacker).addGuardian(guardian3.address, "AG3");

      await recoveryManager.connect(attacker).initiateRecovery(attacker.address, treasury.address);
      await recoveryManager.connect(guardian1).approveRecovery(attacker.address);
      await recoveryManager.connect(guardian2).approveRecovery(attacker.address);
      await recoveryManager.connect(guardian3).approveRecovery(attacker.address);

      await ethers.provider.send("evm_increaseTime", [48 * 3600 + 1]);
      await ethers.provider.send("evm_mine");

      // Attacker tries to recover victim's domain using attacker's own approved session
      await expect(
        recoveryManager.connect(attacker).recoverSpecificDomain(attacker.address, "victim-handle")
      ).to.be.revertedWith("Domain not owned by recovery account");

      const [victimOwner] = await registry.resolveDomain("victim-handle");
      expect(victimOwner).to.equal(user2.address);
    });

    it("SEC-3.5: recoverSpecificDomain enforces cooling-off period and guardian quorum", async function () {
      await recoveryManager.connect(owner).initiateRecovery(owner.address, user2.address);
      await recoveryManager.connect(guardian1).approveRecovery(owner.address);
      await recoveryManager.connect(guardian2).approveRecovery(owner.address);

      // Missing 3rd approval + cooling-off
      await expect(
        recoveryManager.recoverSpecificDomain(owner.address, "alpha")
      ).to.be.revertedWith("Cooling-off period active (48h required)");

      await ethers.provider.send("evm_increaseTime", [48 * 3600 + 1]);
      await ethers.provider.send("evm_mine");

      // Still missing 3rd approval
      await expect(
        recoveryManager.recoverSpecificDomain(owner.address, "alpha")
      ).to.be.revertedWith("Insufficient active guardian approvals");
    });

    it("SEC-3.5: Cross-session approval replay prevention (cancelled Session 1 approvals do not carry into Session 2)", async function () {
      // Session 1: 3 guardians approve, then owner cancels
      await recoveryManager.connect(owner).initiateRecovery(owner.address, user2.address);
      await recoveryManager.connect(guardian1).approveRecovery(owner.address);
      await recoveryManager.connect(guardian2).approveRecovery(owner.address);
      await recoveryManager.connect(guardian3).approveRecovery(owner.address);
      await recoveryManager.connect(owner).cancelRecovery(owner.address);

      // Session 2: new recovery initiated to attacker
      await recoveryManager.connect(owner).initiateRecovery(owner.address, attacker.address);
      await ethers.provider.send("evm_increaseTime", [48 * 3600 + 1]);
      await ethers.provider.send("evm_mine");

      // Session 1 approvals MUST NOT count in Session 2
      expect(await recoveryManager.hasGuardianApproved(owner.address, guardian1.address)).to.equal(false);
      await expect(
        recoveryManager.executeRecovery(owner.address)
      ).to.be.revertedWith("Insufficient active guardian approvals");
    });

    it("SEC-3.5: Active open recovery session cannot be overwritten without cancellation", async function () {
      await recoveryManager.connect(owner).initiateRecovery(owner.address, user2.address);
      await expect(
        recoveryManager.connect(guardian1).initiateRecovery(owner.address, attacker.address)
      ).to.be.revertedWith("Active recovery session exists");
    });

    it("Stress test: 26 domains recover cleanly in 2 batches (25 + 1)", async function () {
      // beforeEach claimed 3 domains; add 23 more = 26
      for (let i = 1; i <= 23; i++) {
        await registry.connect(owner).registerDomain(`d26-${i}`);
      }
      expect(await registry.getOwnerDomainCount(owner.address)).to.equal(26);

      await recoveryManager.connect(owner).initiateRecovery(owner.address, user2.address);
      await recoveryManager.connect(guardian1).approveRecovery(owner.address);
      await recoveryManager.connect(guardian2).approveRecovery(owner.address);
      await recoveryManager.connect(guardian3).approveRecovery(owner.address);

      await ethers.provider.send("evm_increaseTime", [48 * 3600 + 1]);
      await ethers.provider.send("evm_mine");

      await recoveryManager.executeRecovery(owner.address);
      expect(await registry.getOwnerDomainCount(user2.address)).to.equal(25);
      expect(await registry.getOwnerDomainCount(owner.address)).to.equal(1);

      await recoveryManager.executeRecovery(owner.address);
      expect(await registry.getOwnerDomainCount(user2.address)).to.equal(26);
      expect(await registry.getOwnerDomainCount(owner.address)).to.equal(0);
      expect((await recoveryManager.activeRecoveries(owner.address)).executed).to.equal(true);
    });

    it("Stress test: 50 domains recover cleanly across 2 batches (25 + 25) with zero duplicates", async function () {
      for (let i = 1; i <= 47; i++) {
        await registry.connect(owner).registerDomain(`d50-${i}`);
      }
      expect(await registry.getOwnerDomainCount(owner.address)).to.equal(50);

      await recoveryManager.connect(owner).initiateRecovery(owner.address, user2.address);
      await recoveryManager.connect(guardian1).approveRecovery(owner.address);
      await recoveryManager.connect(guardian2).approveRecovery(owner.address);
      await recoveryManager.connect(guardian3).approveRecovery(owner.address);

      await ethers.provider.send("evm_increaseTime", [48 * 3600 + 1]);
      await ethers.provider.send("evm_mine");

      await recoveryManager.executeRecovery(owner.address);
      expect(await registry.getOwnerDomainCount(user2.address)).to.equal(25);
      expect(await registry.getOwnerDomainCount(owner.address)).to.equal(25);

      await recoveryManager.executeRecovery(owner.address);
      expect(await registry.getOwnerDomainCount(user2.address)).to.equal(50);
      expect(await registry.getOwnerDomainCount(owner.address)).to.equal(0);

      const uniqueCheck = new Set(await registry.getOwnerDomains(user2.address));
      expect(uniqueCheck.size).to.equal(50);
    });

    it("Stress test: 100 domains recover cleanly across 4 batches (25 x 4) within gas limits", async function () {
      for (let i = 1; i <= 97; i++) {
        await registry.connect(owner).registerDomain(`d100-${i}`);
      }
      expect(await registry.getOwnerDomainCount(owner.address)).to.equal(100);

      await recoveryManager.connect(owner).initiateRecovery(owner.address, user2.address);
      await recoveryManager.connect(guardian1).approveRecovery(owner.address);
      await recoveryManager.connect(guardian2).approveRecovery(owner.address);
      await recoveryManager.connect(guardian3).approveRecovery(owner.address);

      await ethers.provider.send("evm_increaseTime", [48 * 3600 + 1]);
      await ethers.provider.send("evm_mine");

      for (let batch = 1; batch <= 4; batch++) {
        await recoveryManager.executeRecovery(owner.address);
        expect(await registry.getOwnerDomainCount(user2.address)).to.equal(batch * 25);
        expect(await registry.getOwnerDomainCount(owner.address)).to.equal(100 - batch * 25);
      }

      expect((await recoveryManager.activeRecoveries(owner.address)).executed).to.equal(true);
      const uniqueCheck = new Set(await registry.getOwnerDomains(user2.address));
      expect(uniqueCheck.size).to.equal(100);
    });

    it("Should block remaining batches on cancellation, guardian removal, or session expiry between batches", async function () {
      for (let i = 1; i <= 25; i++) {
        await registry.connect(owner).registerDomain(`mid-${i}`);
      }

      // Case A: Cancellation between batches
      await recoveryManager.connect(owner).initiateRecovery(owner.address, user2.address);
      await recoveryManager.connect(guardian1).approveRecovery(owner.address);
      await recoveryManager.connect(guardian2).approveRecovery(owner.address);
      await recoveryManager.connect(guardian3).approveRecovery(owner.address);
      await ethers.provider.send("evm_increaseTime", [48 * 3600 + 1]);
      await ethers.provider.send("evm_mine");

      await recoveryManager.executeRecovery(owner.address); // 25 recovered, 3 remain
      await recoveryManager.connect(owner).cancelRecovery(owner.address);
      await expect(
        recoveryManager.executeRecovery(owner.address)
      ).to.be.revertedWith("Recovery closed or already executed");

      // Case B: Guardian removal between batches drops active approvals below custom threshold
      await guardianRegistry.connect(owner).setThreshold(2);
      await recoveryManager.connect(owner).initiateRecovery(owner.address, user2.address);
      await recoveryManager.connect(guardian1).approveRecovery(owner.address);
      await recoveryManager.connect(guardian2).approveRecovery(owner.address);
      await ethers.provider.send("evm_increaseTime", [48 * 3600 + 1]);
      await ethers.provider.send("evm_mine");

      // Remove guardian2 before execution -> threshold stays 2 (of 2 remaining [G1, G3]), valid approvals drops to 1
      await guardianRegistry.connect(owner).removeGuardian(guardian2.address);
      await expect(
        recoveryManager.executeRecovery(owner.address)
      ).to.be.revertedWith("Insufficient active guardian approvals");

      // Case C: Session expiry
      await guardianRegistry.connect(owner).addGuardian(guardian2.address, "G2");
      await guardianRegistry.connect(owner).setThreshold(2);
      await recoveryManager.connect(guardian3).approveRecovery(owner.address);
      await ethers.provider.send("evm_increaseTime", [8 * 24 * 3600]);
      await ethers.provider.send("evm_mine");
      await expect(
        recoveryManager.executeRecovery(owner.address)
      ).to.be.revertedWith("Recovery session expired");
    });

    it("Should skip and clean up expired domains during batch recovery", async function () {
      // Advance 366 days so alpha, beta, gamma expire; register one fresh domain
      await ethers.provider.send("evm_increaseTime", [366 * 86400]);
      await ethers.provider.send("evm_mine");
      await registry.connect(owner).registerDomain("fresh-one");

      await recoveryManager.connect(owner).initiateRecovery(owner.address, user2.address);
      await recoveryManager.connect(guardian1).approveRecovery(owner.address);
      await recoveryManager.connect(guardian2).approveRecovery(owner.address);
      await recoveryManager.connect(guardian3).approveRecovery(owner.address);
      await ethers.provider.send("evm_increaseTime", [48 * 3600 + 1]);
      await ethers.provider.send("evm_mine");

      await recoveryManager.executeRecovery(owner.address);
      expect(await registry.getOwnerDomainCount(owner.address)).to.equal(0);
      expect(await registry.getOwnerDomainCount(user2.address)).to.equal(1);
      expect(Array.from(await registry.getOwnerDomains(user2.address))).to.deep.equal(["fresh-one"]);
      await expect(registry.resolveDomain("alpha")).to.be.revertedWith("Domain expired or inactive");
    });

    it("Should reject unauthorized recovery-manager invocation on registry", async function () {
      await expect(
        registry.connect(attacker).recoverDomain(owner.address, "alpha", attacker.address)
      ).to.be.revertedWith("Caller is not recovery manager");

      await expect(
        registry.connect(attacker).recoverAccount(owner.address, attacker.address)
      ).to.be.revertedWith("Caller is not recovery manager");
    });
  });

  describe("JAPSmartWallet Security", function () {
    it("Should allow signer rotation only by owner", async function () {
      await smartWallet.connect(owner).rotateSigner(user2.address);
      expect(await smartWallet.owner()).to.equal(user2.address);

      await expect(
        smartWallet.connect(owner).rotateSigner(attacker.address)
      ).to.be.revertedWith("Caller is not wallet owner");
    });

    it("Should reject signer rotation to address(0) or self", async function () {
      await expect(
        smartWallet.connect(owner).rotateSigner(ethers.ZeroAddress)
      ).to.be.revertedWith("Invalid new owner");
      await expect(
        smartWallet.connect(owner).rotateSigner(owner.address)
      ).to.be.revertedWith("Signer is already current owner");
    });

    it("Should execute external transaction and update nonce", async function () {
      await owner.sendTransaction({
        to: await smartWallet.getAddress(),
        value: ethers.parseEther("1.0")
      });

      const recipientBefore = await ethers.provider.getBalance(user2.address);
      await smartWallet.connect(owner).executeTransaction(
        user2.address,
        ethers.parseEther("0.5"),
        "0x"
      );
      const recipientAfter = await ethers.provider.getBalance(user2.address);
      expect(recipientAfter - recipientBefore).to.equal(ethers.parseEther("0.5"));
      expect(await smartWallet.nonce()).to.equal(1);
    });

    it("Should preserve smart wallet assets and revert on failed call", async function () {
      await owner.sendTransaction({
        to: await smartWallet.getAddress(),
        value: ethers.parseEther("1.0")
      });

      const balanceBefore = await ethers.provider.getBalance(await smartWallet.getAddress());

      // Attempt transaction to reverting receiver
      await expect(
        smartWallet.connect(owner).executeTransaction(
          await mockRevertingTreasury.getAddress(),
          ethers.parseEther("0.5"),
          "0x"
        )
      ).to.be.revertedWith("Transaction execution reverted");

      const balanceAfter = await ethers.provider.getBalance(await smartWallet.getAddress());
      expect(balanceAfter).to.equal(balanceBefore);
      expect(await smartWallet.nonce()).to.equal(0); // Nonce preserved on revert
    });

    it("Should reject executeTransaction by non-owner attacker", async function () {
      await expect(
        smartWallet.connect(attacker).executeTransaction(
          attacker.address,
          0,
          "0x"
        )
      ).to.be.revertedWith("Caller is not wallet owner");
    });
  });
});
