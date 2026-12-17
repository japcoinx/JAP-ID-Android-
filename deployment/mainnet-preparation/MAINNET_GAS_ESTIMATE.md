# JAP ID v2.2 — Polygon Mainnet Gas & Funding Estimates

**Target Network:** Polygon Mainnet (Chain ID: `137`)  
**Native Currency:** POL  
**Compiler:** Solidity `0.8.24` (`runs: 200`, EVM target: `paris`)  
**Measurement Method:** Exact EVM simulation using Hardhat artifact bytecode and constructor ABI calldata against latest Polygon Mainnet EIP-1559 parameters.

---

## 1. Measured Deployment Gas by Contract

| Operation / Contract | Measured Gas | Cumulative Gas | Notes |
|---|---|---|---|
| **Deploy `JAPIdentityRegistry`** | `2,443,979` | `2,443,979` | Constructor accepts `initialTreasury` address. Bytecode size: 10,469 bytes. |
| **Deploy `JAPGuardianRegistry`** | `1,119,959` | `3,563,938` | Zero constructor arguments. Bytecode size: 4,972 bytes. |
| **Deploy `JAPRecoveryManager`** | `1,331,978` | `4,895,916` | Constructor accepts two contract addresses. Bytecode size: 6,338 bytes. |
| **Configuration: `setRecoveryManager`** | `47,659` | `4,943,575` | Authorizes `JAPRecoveryManager` on `JAPIdentityRegistry`. |
| **Deploy `JAPSmartWallet`** | `466,889` | `5,410,464` | Reference implementation deployment. Bytecode size: 2,018 bytes. |
| **Optional: `setAdmin` to 3-of-5 Safe** | `29,480` | `5,440,044` | Final handoff of registry administration to Gnosis Safe. |

**Total Deployment & Configuration Gas:** `5,440,044` gas units.

---

## 2. POL Funding Scenarios Across Network Gas Conditions

Polygon Mainnet gas prices fluctuate based on block congestion and validator tips. Below are the exact estimated costs across standard, moderate, elevated, and extreme network states:

| Gas Condition | Base Fee + Priority Fee | Estimated Deployment Cost (POL) | USD Equivalent (POL ≈ $0.25) |
|---|---|---|---|
| **Low / Baseline** | `30 Gwei` | `0.1632 POL` | ~$0.04 USD |
| **Moderate** | `60 Gwei` | `0.3264 POL` | ~$0.08 USD |
| **Elevated** | `120 Gwei` | `0.6528 POL` | ~$0.16 USD |
| **High Congestion** | `250 Gwei` | `1.3600 POL` | ~$0.34 USD |
| **Extreme Spike (Worst Case)**| `400 Gwei` | `2.1760 POL` | ~$0.54 USD |

---

## 3. Required Funding & Contingency Allowance

1. **Calculated Deployment Requirement:** `0.65 POL` (sufficient for conditions up to 120 Gwei).
2. **Recommended Deployer Wallet Balance:** **`3.00 POL`**
3. **Recommended High-Safety Reserve:** **`5.00 POL`**

*Reasoning: A minimum funding level of 3.00 to 5.00 POL provides a ~400% safety buffer over estimated gas, guaranteeing that rapid gas price surges or re-priced replacement transactions will not stall the sequential deployment pipeline.*
