// SPDX-License-Identifier: MIT
pragma solidity ^0.8.24;

import "./JAPGuardianRegistry.sol";
import "./JAPIdentityRegistry.sol";

/**
 * @title JAPRecoveryManager
 * @notice Enforces 48-hour cooling-off social recovery sessions, authenticated guardian approvals,
 *         session-isolated nonce tracking (preventing cross-session approval replay),
 *         and authoritative identity re-assignment in JAPIdentityRegistry.
 *         Supports multi-batch recovery for accounts with > 25 domains while preserving MAX_BATCH_RECOVERY.
 */
contract JAPRecoveryManager {
    struct RecoveryRequest {
        uint256 sessionId;
        address account;
        address newSigner;
        uint256 approvalCount;
        uint256 executeAfter;
        bool executed;
        bool cancelled;
    }

    JAPGuardianRegistry public immutable guardianRegistry;
    JAPIdentityRegistry public immutable identityRegistry;

    uint256 public constant COOLING_OFF_PERIOD = 48 hours;
    uint256 public constant SESSION_VALIDITY = 7 days;

    mapping(address => RecoveryRequest) public activeRecoveries;
    mapping(address => uint256) public accountSessionNonce;
    // account => sessionId => guardian => approved
    mapping(address => mapping(uint256 => mapping(address => bool))) private _sessionApprovals;

    event RecoveryInitiated(address indexed account, address indexed newSigner, uint256 executeAfter, uint256 indexed sessionId);
    event GuardianApproved(address indexed account, address indexed guardian, uint256 indexed sessionId);
    event RecoveryExecuted(address indexed account, address indexed newSigner, uint256 indexed sessionId);
    event RecoveryCancelled(address indexed account, uint256 indexed sessionId);

    constructor(address _guardianRegistry, address _identityRegistry) {
        require(_guardianRegistry != address(0), "Invalid guardian registry");
        require(_identityRegistry != address(0), "Invalid identity registry");
        guardianRegistry = JAPGuardianRegistry(_guardianRegistry);
        identityRegistry = JAPIdentityRegistry(_identityRegistry);
    }

    /**
     * @notice Initiates a new isolated social recovery session.
     *         Active non-cancelled/non-executed/unexpired sessions cannot be silently overwritten.
     */
    function initiateRecovery(address account, address newSigner) external {
        require(account != address(0), "Invalid account");
        require(newSigner != address(0), "Invalid new signer");
        require(newSigner != account, "New signer must differ from account");

        bool isGuardian = guardianRegistry.isGuardian(account, msg.sender);
        require(msg.sender == account || msg.sender == newSigner || isGuardian, "Unauthorized initiator");

        RecoveryRequest storage req = activeRecoveries[account];
        bool hasExistingOpenSession = req.account != address(0) &&
            !req.executed &&
            !req.cancelled &&
            block.timestamp < req.executeAfter + SESSION_VALIDITY;
        require(!hasExistingOpenSession, "Active recovery session exists");

        uint256 newSessionId = ++accountSessionNonce[account];

        req.sessionId = newSessionId;
        req.account = account;
        req.newSigner = newSigner;
        req.approvalCount = 0;
        req.executeAfter = block.timestamp + COOLING_OFF_PERIOD;
        req.executed = false;
        req.cancelled = false;

        emit RecoveryInitiated(account, newSigner, req.executeAfter, newSessionId);
    }

    /**
     * @notice Authenticated guardian approval bound strictly to current sessionId.
     *         msg.sender MUST be an active registered guardian.
     */
    function approveRecovery(address account) external {
        address guardian = msg.sender;
        RecoveryRequest storage req = activeRecoveries[account];

        require(req.account == account && req.newSigner != address(0), "No active recovery session");
        require(!req.executed && !req.cancelled, "Recovery session closed");
        require(block.timestamp < req.executeAfter + SESSION_VALIDITY, "Recovery session expired");
        require(!_sessionApprovals[account][req.sessionId][guardian], "Guardian already approved");

        require(guardianRegistry.isGuardian(account, guardian), "Caller is not an active guardian");

        _sessionApprovals[account][req.sessionId][guardian] = true;
        req.approvalCount += 1;

        emit GuardianApproved(account, guardian, req.sessionId);
    }

    /**
     * @notice Finalizes recovery after the 48-hour cooling-off period has passed,
     *         validating active guardian quorum and updating ownership in batches of up to 25.
     */
    function executeRecovery(address account) external {
        RecoveryRequest storage req = activeRecoveries[account];
        require(req.account == account && req.newSigner != address(0), "No recovery request");
        require(!req.executed && !req.cancelled, "Recovery closed or already executed");
        require(block.timestamp >= req.executeAfter, "Cooling-off period active (48h required)");
        require(block.timestamp < req.executeAfter + SESSION_VALIDITY, "Recovery session expired");

        _validateQuorum(account, req);

        // Capture signer & session before state transitions
        address targetSigner = req.newSigner;
        uint256 sid = req.sessionId;

        // Authoritatively update identity ownership in JAPIdentityRegistry (up to MAX_BATCH_RECOVERY=25 per batch)
        identityRegistry.recoverAccount(account, targetSigner);

        // Close session only once all indexed domains for account are processed
        if (identityRegistry.getOwnerDomainCount(account) == 0) {
            req.executed = true;
        }

        emit RecoveryExecuted(account, targetSigner, sid);
    }

    /**
     * @notice Recovers a specific individual domain strictly owned by `account` during an active approved session.
     *         Enforces full guardian quorum, 48h cooling-off period, session validity, and expected owner binding.
     */
    function recoverSpecificDomain(address account, string memory stem) external {
        RecoveryRequest storage req = activeRecoveries[account];
        require(req.account == account && req.newSigner != address(0), "No recovery request");
        require(!req.executed && !req.cancelled, "Recovery closed or already executed");
        require(block.timestamp >= req.executeAfter, "Cooling-off period active (48h required)");
        require(block.timestamp < req.executeAfter + SESSION_VALIDITY, "Recovery session expired");

        _validateQuorum(account, req);

        address targetSigner = req.newSigner;
        uint256 sid = req.sessionId;

        identityRegistry.recoverDomain(account, stem, targetSigner);

        if (identityRegistry.getOwnerDomainCount(account) == 0) {
            req.executed = true;
        }

        emit RecoveryExecuted(account, targetSigner, sid);
    }

    function _validateQuorum(address account, RecoveryRequest storage req) internal view {
        uint256 threshold = guardianRegistry.accountThresholds(account);
        if (threshold == 0) threshold = 3;

        JAPGuardianRegistry.Guardian[] memory currentGuardians = guardianRegistry.getGuardians(account);
        uint256 validApprovals = 0;
        for (uint256 i = 0; i < currentGuardians.length; i++) {
            address g = currentGuardians[i].guardianAddress;
            if (currentGuardians[i].active && _sessionApprovals[account][req.sessionId][g]) {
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
        emit RecoveryCancelled(account, req.sessionId);
    }

    function hasGuardianApproved(address account, address guardian) external view returns (bool) {
        uint256 sid = activeRecoveries[account].sessionId;
        if (sid == 0) return false;
        return _sessionApprovals[account][sid][guardian];
    }
}
