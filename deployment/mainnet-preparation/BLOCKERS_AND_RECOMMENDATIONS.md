# JAP ID v2.2 — Mainnet Blockers & Engineering Recommendations

**Current Status:** 🔴 **BLOCKED (AMBER -> RED for Mainnet broadcast)**  
**Reason:** Mainnet deployment requires explicit written authorization from the project owner, Safe 3-of-5 multisig creation, and deployer wallet funding on Chain ID `137`.  

---

## 1. Active Mainnet Blockers (Must Be Cleared Before Broadcast)

| Blocker ID | Severity | Blocker Description | Required Remediation to Clear |
|---|---|---|---|
| **BLK-01** | **CRITICAL** | **Explicit Owner Authorization Gate** | Written sign-off from project owner to broadcast live transactions to Polygon Mainnet (`137`). |
| **BLK-02** | **HIGH** | **Safe 3-of-5 Multisig Deployment** | Deploy official Gnosis Safe on Polygon Mainnet (`137`) with 5 independent hardware wallet signers. Currently pending. |
| **BLK-03** | **HIGH** | **Deployer Wallet Mainnet Funding** | Deployer wallet `0xaD219C62746EFfde793D5571520C5badee5B6eC2` currently holds `0.0 POL` on Mainnet (`137`) despite holding `97.01 POL` on Amoy (`80002`). Must fund with ≥ 3.0 POL. |
| **BLK-04** | **MEDIUM** | **Public Amoy On-Chain Transaction Anchoring** | Amoy deployment addresses were verified in local fork simulations; public Amoy transactions have not yet been broadcast from `0xaD219C62746EFfde793D5571520C5badee5B6eC2` (nonce is `0`). |

---

## 2. Engineering & Operational Recommendations

### Recommendation 1: Two-Phase Deployment
- **Phase A (Amoy Public Broadcast):** First broadcast the deployment pipeline on Polygon Amoy (`80002`) using the 97.01 POL already in `0xaD219C62746EFfde793D5571520C5badee5B6eC2`. Verify live on-chain Explorer indexing and confirm zero RPC latency issues before touching Mainnet.
- **Phase B (Mainnet Broadcast):** Once public Amoy transactions are confirmed, execute on Mainnet with identical bytecode and toolchain parameters.

### Recommendation 2: Strict Gas Price Caps on Mainnet
- Configure EIP-1559 `maxPriorityFeePerGas` to `35 Gwei` and `maxFeePerGas` to `300 Gwei` in Hardhat network configuration to prevent accidental deployment during transient network gas spikes.

### Recommendation 3: Automated Secret Scanning in CI/CD
- Integrate `trufflehog` or `gitleaks` into GitHub Actions to scan every commit and pull request for EVM private keys or explorer API credentials before merging to `main`.

### Recommendation 4: Real-Time Sentry / Event Monitoring
- Set up automated webhook listeners on Polygonscan / Alchemy / QuickNode to monitor contract events (`DomainRegistered`, `DomainTransferred`, `RecoveryInitiated`, `RecoveryExecuted`) and alert the engineering team on Slack/Discord.
