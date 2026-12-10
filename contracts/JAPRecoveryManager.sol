// SPDX-License-Identifier: MIT
pragma solidity ^0.8.24;

import "./JAPGuardianRegistry.sol";
import "./JAPIdentityRegistry.sol";

/**
 * @title JAPRecoveryManager
 * @notice Enforces 48-hour cooling-off social recovery sessions, authenticated guardian approvals,
 *         and authoritative identity re-assignment in JAPIdentityRegistry.
 *         Supports multi-batch recovery for accounts with > 25 domains while preserving gas limits.
 */
contract JAPRecoveryManager {
    struct RecoveryRequest {
        address account;
        address newSigner;
        uint256 approvalCount;
        uint256 executeAfter;
        bool executed;
        bool cancelled;
        mapping(address => bool) hasApproved;
    }

    JAPGuardianRegistry public immutable guardianRegistry;
    JAPIdentityRegistry public immutable identityRegistry;

    uint256 public constant COOLING_OFF_PERIOD = 48 hours;
    uint256 public constant SESSION_VALIDITY = 7 days;

    mapping(address => RecoveryRequest) public activeRecoveries;

    event RecoveryInitiated(address indexed account, address indexed newSigner, uint256 executeAfter);
    event GuardianApproved(address indexed account, address indexed guardian);
    event RecoveryExecuted(address indexed account, address indexed newSigner);
    event RecoveryCancelled(address indexed account);

    constructor(address _guardianRegistry, address _identityRegistry) {
        require(_guardianRegistry != address(0), "Invalid guardian registry");
        require(_identityRegistry != address(0), "Invalid identity registry");
        guardianRegistry = JAPGuardianRegistry(_guardianRegistry);
        identityRegistry = JAPIdentityRegistry(_identityRegistry);
    }

    /**
     * @notice Initiates a social recovery request. Can be initiated by account owner, intended new signer, or guardian.
     */
    function initiateRecovery(address account, address newSigner) external {
        require(account != address(0), "Invalid account");
        require(newSigner != address(0), "Invalid new signer");
        require(newSigner != account, "New signer must differ from account");
        
        bool isGuardian = guardianRegistry.isGuardian(account, msg.sender);
        require(msg.sender == account || msg.sender == newSigner || isGuardian, "Unauthorized initiator");

        RecoveryRequest storage req = activeRecoveries[account];
        require(!req.executed || block.timestamp > req.executeAfter + SESSION_VALIDITY, "Active recovery exists");

        req.account = account;
        req.newSigner = newSigner;
        req.approvalCount = 0;
        req.executeAfter = block.timestamp + COOLING_OFF_PERIOD;
        req.executed = false;
        req.cancelled = false;

        emit RecoveryInitiated(account, newSigner, req.executeAfter);
    }

    /**
     * @notice Authenticated guardian approval. msg.sender MUST be an active registered guardian.
     *         Callers CANNOT approve on behalf of other guardians.
     */
    function approveRecovery(address account) external {
        address guardian = msg.sender;
        RecoveryRequest storage req = activeRecoveries[account];

        require(req.account == account && req.newSigner != address(0), "No active recovery session");
        require(!req.executed && !req.cancelled, "Recovery session closed");
        require(block.timestamp < req.executeAfter + SESSION_VALIDITY, "Recovery session expired");
        require(!req.hasApproved[guardian], "Guardian already approved");

        require(guardianRegistry.isGuardian(account, guardian), "Caller is not an active guardian");

        req.hasApproved[guardian] = true;
        req.approvalCount += 1;

        emit GuardianApproved(account, guardian);
    }

    /**
     * @notice Finalizes recovery after the 48-hour cooling-off period has passed,
     *         validating that active registered guardians reach the required threshold,
     *         and updating domain/identity ownership in JAPIdentityRegistry in batches of up to 25.
     */
    function executeRecovery(address account) external {
        RecoveryRequest storage req = activeRecoveries[account];
        require(req.account == account && req.newSigner != address(0), "No recovery request");
        require(!req.executed && !req.cancelled, "Recovery closed or already executed");
        require(block.timestamp >= req.executeAfter, "Cooling-off period active (48h required)");
        require(block.timestamp < req.executeAfter + SESSION_VALIDITY, "Recovery session expired");

        _validateQuorum(account, req);

        // Authoritatively update identity ownership in JAPIdentityRegistry (up to 25 per batch)
        identityRegistry.recoverAccount(account, req.newSigner);

        // If all active domains have been recovered, close session
        if (identityRegistry.getOwnerDomainCount(account) == 0) {
            req.executed = true;
        }

        emit RecoveryExecuted(account, req.newSigner);
    }

    /**
     * @notice Recovers a specific individual domain during an active approved recovery session.
     */
    function recoverSpecificDomain(address account, string memory stem) external {
        RecoveryRequest storage req = activeRecoveries[account];
        require(req.account == account && req.newSigner != address(0), "No recovery request");
        require(!req.executed && !req.cancelled, "Recovery closed or already executed");
        require(block.timestamp >= req.executeAfter, "Cooling-off period active (48h required)");
        require(block.timestamp < req.executeAfter + SESSION_VALIDITY, "Recovery session expired");

        _validateQuorum(account, req);

        identityRegistry.recoverDomain(stem, req.newSigner);

        if (identityRegistry.getOwnerDomainCount(account) == 0) {
            req.executed = true;
        }

        emit RecoveryExecuted(account, req.newSigner);
    }

    function _validateQuorum(address account, RecoveryRequest storage req) internal view {
        uint256 threshold = guardianRegistry.accountThresholds(account);
        if (threshold == 0) threshold = 3;

        JAPGuardianRegistry.Guardian[] memory currentGuardians = guardianRegistry.getGuardians(account);
        uint256 validApprovals = 0;
        for (uint256 i = 0; i < currentGuardians.length; i++) {
            if (currentGuardians[i].active && req.hasApproved[currentGuardians[i].guardianAddress]) {
                validApprovals++;
            }
        }
        require(validApprovals >= threshold, "Insufficient active guardian approvals");
    }

    /**
     * @notice Cancels an active recovery session. Only callable by the account owner.
     */
    function cancelRecovery(address account) external {
        require(msg.sender == account, "Only account owner can cancel recovery");
        RecoveryRequest storage req = activeRecoveries[account];
        require(!req.executed, "Cannot cancel executed recovery");
        req.cancelled = true;
        emit RecoveryCancelled(account);
    }

    function hasGuardianApproved(address account, address guardian) external view returns (bool) {
        return activeRecoveries[account].hasApproved[guardian];
    }
}
