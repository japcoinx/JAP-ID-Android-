// SPDX-License-Identifier: MIT
pragma solidity ^0.8.24;

/**
 * @title JAPGuardianRegistry
 * @notice Manages trusted guardians and 3-of-5 threshold recovery rules for JAP ID accounts.
 */
contract JAPGuardianRegistry {
    struct Guardian {
        address guardianAddress;
        string label;
        bool active;
    }

    // Mapping from account => list of Guardians
    mapping(address => Guardian[]) public accountGuardians;
    // Mapping from account => required recovery threshold quorum
    mapping(address => uint256) public accountThresholds;
    // Tracks if user explicitly set custom threshold
    mapping(address => bool) public hasCustomThreshold;

    event GuardianAdded(address indexed account, address indexed guardian, string label);
    event GuardianRemoved(address indexed account, address indexed guardian);
    event ThresholdUpdated(address indexed account, uint256 newThreshold);

    function addGuardian(address guardian, string memory label) external {
        require(guardian != address(0), "Invalid guardian address");
        require(guardian != msg.sender, "Account cannot be own guardian");

        Guardian[] storage guardians = accountGuardians[msg.sender];
        require(guardians.length < 5, "Max 5 guardians permitted");

        for (uint256 i = 0; i < guardians.length; i++) {
            require(guardians[i].guardianAddress != guardian, "Guardian already registered");
        }

        guardians.push(Guardian({
            guardianAddress: guardian,
            label: label,
            active: true
        }));

        if (!hasCustomThreshold[msg.sender]) {
            accountThresholds[msg.sender] = guardians.length >= 3 ? 3 : guardians.length;
        }

        emit GuardianAdded(msg.sender, guardian, label);
    }

    function removeGuardian(address guardian) external {
        Guardian[] storage guardians = accountGuardians[msg.sender];
        uint256 length = guardians.length;
        bool found = false;

        for (uint256 i = 0; i < length; i++) {
            if (guardians[i].guardianAddress == guardian) {
                guardians[i] = guardians[length - 1];
                guardians.pop();
                found = true;
                break;
            }
        }
        require(found, "Guardian not found");

        uint256 newTotal = guardians.length;
        if (!hasCustomThreshold[msg.sender]) {
            accountThresholds[msg.sender] = newTotal >= 3 ? 3 : (newTotal > 0 ? newTotal : 1);
            emit ThresholdUpdated(msg.sender, accountThresholds[msg.sender]);
        } else if (accountThresholds[msg.sender] > newTotal) {
            accountThresholds[msg.sender] = newTotal > 0 ? newTotal : 1;
            emit ThresholdUpdated(msg.sender, accountThresholds[msg.sender]);
        }

        emit GuardianRemoved(msg.sender, guardian);
    }

    function setThreshold(uint256 threshold) external {
        uint256 total = accountGuardians[msg.sender].length;
        require(total > 0, "No guardians registered");
        require(threshold > 0 && threshold <= total, "Threshold must be between 1 and guardian count");
        hasCustomThreshold[msg.sender] = true;
        accountThresholds[msg.sender] = threshold;
        emit ThresholdUpdated(msg.sender, threshold);
    }

    function getGuardians(address account) external view returns (Guardian[] memory) {
        return accountGuardians[account];
    }

    function isGuardian(address account, address guardian) external view returns (bool) {
        Guardian[] memory list = accountGuardians[account];
        for (uint256 i = 0; i < list.length; i++) {
            if (list[i].guardianAddress == guardian && list[i].active) {
                return true;
            }
        }
        return false;
    }

    function getActiveGuardianCount(address account) external view returns (uint256) {
        Guardian[] memory list = accountGuardians[account];
        uint256 count = 0;
        for (uint256 i = 0; i < list.length; i++) {
            if (list[i].active) count++;
        }
        return count;
    }
}
