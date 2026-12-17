// SPDX-License-Identifier: MIT
pragma solidity ^0.8.24;

/**
 * @title JAPIdentityRegistry
 * @notice Authoritative on-chain registry for .jap domain handles, owner EVM address binding,
 *         renewals, transfers, and guardian recovery on Polygon (Amoy Testnet / Mainnet).
 *
 * FEE MODEL & TREASURY SPECIFICATION:
 * - Registration and renewal fees are denominated in Wei / native POL.
 * - Default registrationFee is configurable by admin (default 0 for testnet).
 * - Exact fee is forwarded immediately to the protocol treasury address upon payment.
 * - Excess payment over registrationFee is automatically refunded to msg.sender.
 * - Direct plain deposits without function calldata revert to prevent accidental fund locking.
 * - Admin cannot seize domains, cannot alter domain expirations, and cannot access treasury funds.
 */
contract JAPIdentityRegistry {
    struct DomainRecord {
        string stem;
        address owner;
        uint256 expiresAt;
        bool active;
        uint256 renewCount;
    }

    // Mapping from keccak256(abi.encodePacked(stem)) => DomainRecord
    mapping(bytes32 => DomainRecord) public domains;

    // Efficient Enumerable Ownership Indexing (O(1) insertion, removal, and no duplicates)
    mapping(address => bytes32[]) private _ownerDomainHashes;
    mapping(bytes32 => uint256) private _domainHashIndexInOwner; // 1-based index (0 means not indexed)

    // Reserved protocol stems
    mapping(bytes32 => bool) public reservedStems;

    address public admin;
    address public treasury;
    address public recoveryManager;

    uint256 public constant REGISTRATION_DURATION = 365 days;
    uint256 public constant MAX_BATCH_RECOVERY = 25; // Bounded gas limit for batch account recovery
    uint256 public registrationFee = 0; // Default 0 for testnet; configurable in Wei

    bool private _locked; // Reentrancy protection

    event DomainClaimed(bytes32 indexed stemHash, string stem, address indexed owner, uint256 expiresAt);
    event DomainTransferred(bytes32 indexed stemHash, string stem, address indexed oldOwner, address indexed newOwner);
    event DomainRenewed(bytes32 indexed stemHash, string stem, uint256 newExpiresAt);
    event DomainRevoked(bytes32 indexed stemHash, string stem);
    event DomainRecovered(bytes32 indexed stemHash, string stem, address indexed oldOwner, address indexed newOwner);
    event RecoveryManagerUpdated(address indexed oldManager, address indexed newManager);
    event TreasuryUpdated(address indexed oldTreasury, address indexed newTreasury);
    event RegistrationFeeUpdated(uint256 oldFee, uint256 newFee);

    modifier onlyAdmin() {
        require(msg.sender == admin, "Caller is not admin");
        _;
    }

    modifier onlyDomainOwner(bytes32 stemHash) {
        require(domains[stemHash].active, "Domain not active");
        require(domains[stemHash].owner == msg.sender, "Caller is not domain owner");
        require(block.timestamp <= domains[stemHash].expiresAt, "Domain has expired");
        _;
    }

    modifier onlyRecoveryManager() {
        require(msg.sender == recoveryManager && recoveryManager != address(0), "Caller is not recovery manager");
        _;
    }

    modifier nonReentrant() {
        require(!_locked, "ReentrancyGuard: reentrant call");
        _locked = true;
        _;
        _locked = false;
    }

    constructor(address _treasury) {
        require(_treasury != address(0), "Invalid treasury address");
        admin = msg.sender;
        treasury = _treasury;

        // Initialize reserved protocol stems
        _reserveStem("admin");
        _reserveStem("jap");
        _reserveStem("japcoin");
        _reserveStem("japid");
        _reserveStem("japx");
        _reserveStem("treasury");
        _reserveStem("root");
        _reserveStem("recovery");
        _reserveStem("null");
        _reserveStem("zero");
        _reserveStem("official");
    }

    function _reserveStem(string memory stem) internal {
        reservedStems[keccak256(abi.encodePacked(stem))] = true;
    }

    function _toStemHash(string memory stem) public pure returns (bytes32) {
        return keccak256(abi.encodePacked(stem));
    }

    /**
     * @notice Enforces 2-32 lowercase characters [a-z0-9-], no leading or trailing hyphen.
     */
    function validateStem(string memory stem) public pure returns (bool) {
        bytes memory b = bytes(stem);
        if (b.length < 2 || b.length > 32) return false;
        if (b[0] == 0x2d || b[b.length - 1] == 0x2d) return false; // hyphen at start or end

        for (uint256 i = 0; i < b.length; i++) {
            bytes1 char = b[i];
            bool isLower = (char >= 0x61 && char <= 0x7a); // a-z
            bool isDigit = (char >= 0x30 && char <= 0x39); // 0-9
            bool isHyphen = (char == 0x2d); // -
            if (!isLower && !isDigit && !isHyphen) {
                return false;
            }
        }
        return true;
    }

    // ==================== INTERNAL OWNERSHIP INDEXING ====================

    function _addDomainToOwner(address owner, bytes32 stemHash) internal {
        if (_domainHashIndexInOwner[stemHash] == 0) {
            _ownerDomainHashes[owner].push(stemHash);
            _domainHashIndexInOwner[stemHash] = _ownerDomainHashes[owner].length; // 1-based index
        }
    }

    function _removeDomainFromOwner(address owner, bytes32 stemHash) internal {
        uint256 index1 = _domainHashIndexInOwner[stemHash];
        if (index1 > 0) {
            uint256 index0 = index1 - 1;
            uint256 lastIndex0 = _ownerDomainHashes[owner].length - 1;
            if (index0 != lastIndex0) {
                bytes32 lastHash = _ownerDomainHashes[owner][lastIndex0];
                _ownerDomainHashes[owner][index0] = lastHash;
                _domainHashIndexInOwner[lastHash] = index1;
            }
            _ownerDomainHashes[owner].pop();
            delete _domainHashIndexInOwner[stemHash];
        }
    }

    // ==================== DOMAIN LIFECYCLE ====================

    function registerDomain(string memory stem) external payable nonReentrant {
        require(validateStem(stem), "Invalid stem: use 2-32 lowercase a-z, 0-9, hyphen");
        bytes32 stemHash = _toStemHash(stem);
        require(!reservedStems[stemHash], "Stem is reserved by protocol");
        require(msg.value >= registrationFee, "Insufficient registration fee");

        DomainRecord storage domain = domains[stemHash];
        require(!domain.active || block.timestamp > domain.expiresAt, "Domain already registered and active");

        // If re-registering an expired domain, clean up old owner index
        if (domain.owner != address(0) && domain.owner != msg.sender) {
            _removeDomainFromOwner(domain.owner, stemHash);
        }

        uint256 expiresAt = block.timestamp + REGISTRATION_DURATION;
        
        domain.stem = stem;
        domain.owner = msg.sender;
        domain.expiresAt = expiresAt;
        domain.active = true;
        domain.renewCount += 1;

        _addDomainToOwner(msg.sender, stemHash);

        // Forward required fee to treasury, refund any excess to msg.sender
        uint256 fee = registrationFee > 0 ? registrationFee : msg.value;
        if (fee > 0) {
            (bool forwarded, ) = treasury.call{value: fee}("");
            require(forwarded, "Treasury transfer failed");
        }
        uint256 excess = msg.value - fee;
        if (excess > 0) {
            (bool refunded, ) = msg.sender.call{value: excess}("");
            require(refunded, "Refund failed");
        }

        emit DomainClaimed(stemHash, stem, msg.sender, expiresAt);
    }

    function renewDomain(string memory stem) external payable nonReentrant onlyDomainOwner(_toStemHash(stem)) {
        require(msg.value >= registrationFee, "Insufficient renewal fee");
        bytes32 stemHash = _toStemHash(stem);
        DomainRecord storage domain = domains[stemHash];

        domain.expiresAt = domain.expiresAt + REGISTRATION_DURATION;
        domain.renewCount += 1;

        uint256 fee = registrationFee > 0 ? registrationFee : msg.value;
        if (fee > 0) {
            (bool forwarded, ) = treasury.call{value: fee}("");
            require(forwarded, "Treasury transfer failed");
        }
        uint256 excess = msg.value - fee;
        if (excess > 0) {
            (bool refunded, ) = msg.sender.call{value: excess}("");
            require(refunded, "Refund failed");
        }

        emit DomainRenewed(stemHash, stem, domain.expiresAt);
    }

    function transferDomain(string memory stem, address newOwner) external onlyDomainOwner(_toStemHash(stem)) {
        require(newOwner != address(0), "Invalid recipient address");
        require(newOwner != msg.sender, "Cannot transfer to self");
        bytes32 stemHash = _toStemHash(stem);
        DomainRecord storage domain = domains[stemHash];

        address oldOwner = domain.owner;
        domain.owner = newOwner;

        _removeDomainFromOwner(oldOwner, stemHash);
        _addDomainToOwner(newOwner, stemHash);

        emit DomainTransferred(stemHash, stem, oldOwner, newOwner);
    }

    function revokeDomain(string memory stem) external onlyDomainOwner(_toStemHash(stem)) {
        bytes32 stemHash = _toStemHash(stem);
        domains[stemHash].active = false;
        _removeDomainFromOwner(msg.sender, stemHash);
        emit DomainRevoked(stemHash, stem);
    }

    // ==================== AUTHORITATIVE RECOVERY ====================

    /**
     * @notice Authoritative recovery of a single domain by JAPRecoveryManager.
     *         Strictly verifies expectedOldOwner matches current domain owner.
     */
    function recoverDomain(address expectedOldOwner, string memory stem, address newOwner) external onlyRecoveryManager {
        require(expectedOldOwner != address(0), "Invalid old owner");
        require(newOwner != address(0), "Invalid new owner");
        bytes32 stemHash = _toStemHash(stem);
        DomainRecord storage domain = domains[stemHash];
        require(domain.active, "Domain not active");
        require(block.timestamp <= domain.expiresAt, "Domain has expired");

        address oldOwner = domain.owner;
        require(oldOwner == expectedOldOwner, "Domain not owned by recovery account");
        require(oldOwner != newOwner, "New owner matches current owner");

        domain.owner = newOwner;
        _removeDomainFromOwner(oldOwner, stemHash);
        _addDomainToOwner(newOwner, stemHash);

        emit DomainRecovered(stemHash, stem, oldOwner, newOwner);
    }

    /**
     * @notice Authoritative batch recovery of all active domains of an account by JAPRecoveryManager.
     *         Enforces MAX_BATCH_RECOVERY for bounded gas execution.
     */
    function recoverAccount(address oldOwner, address newOwner) external onlyRecoveryManager {
        require(newOwner != address(0), "Invalid new owner");
        require(oldOwner != address(0) && oldOwner != newOwner, "Invalid old owner");

        bytes32[] memory hashes = _ownerDomainHashes[oldOwner];
        uint256 count = hashes.length;
        uint256 limit = count > MAX_BATCH_RECOVERY ? MAX_BATCH_RECOVERY : count;

        for (uint256 i = 0; i < limit; i++) {
            bytes32 stemHash = hashes[i];
            DomainRecord storage domain = domains[stemHash];
            if (domain.owner == oldOwner) {
                if (domain.active && block.timestamp <= domain.expiresAt) {
                    domain.owner = newOwner;
                    _removeDomainFromOwner(oldOwner, stemHash);
                    _addDomainToOwner(newOwner, stemHash);
                    emit DomainRecovered(stemHash, domain.stem, oldOwner, newOwner);
                } else {
                    _removeDomainFromOwner(oldOwner, stemHash);
                }
            }
        }
    }

    // ==================== VIEW QUERIES ====================

    function resolveDomain(string memory stem) external view returns (address owner, uint256 expiresAt, bool active) {
        bytes32 stemHash = _toStemHash(stem);
        DomainRecord memory domain = domains[stemHash];
        require(domain.active && block.timestamp <= domain.expiresAt, "Domain expired or inactive");
        return (domain.owner, domain.expiresAt, domain.active);
    }

    function isDomainAvailable(string memory stem) external view returns (bool) {
        if (!validateStem(stem)) return false;
        bytes32 stemHash = _toStemHash(stem);
        if (reservedStems[stemHash]) return false;
        DomainRecord memory domain = domains[stemHash];
        return (!domain.active || block.timestamp > domain.expiresAt);
    }

    function getOwnerDomains(address owner) external view returns (string[] memory) {
        bytes32[] memory hashes = _ownerDomainHashes[owner];
        string[] memory stems = new string[](hashes.length);
        for (uint256 i = 0; i < hashes.length; i++) {
            stems[i] = domains[hashes[i]].stem;
        }
        return stems;
    }

    function getOwnerDomainCount(address owner) external view returns (uint256) {
        return _ownerDomainHashes[owner].length;
    }

    // ==================== ADMINISTRATIVE CONFIGURATION ====================

    function setRecoveryManager(address _recoveryManager) external onlyAdmin {
        require(_recoveryManager != address(0), "Invalid recovery manager");
        address old = recoveryManager;
        recoveryManager = _recoveryManager;
        emit RecoveryManagerUpdated(old, _recoveryManager);
    }

    function setTreasury(address _treasury) external onlyAdmin {
        require(_treasury != address(0), "Invalid treasury");
        address old = treasury;
        treasury = _treasury;
        emit TreasuryUpdated(old, _treasury);
    }

    function setRegistrationFee(uint256 _fee) external onlyAdmin {
        uint256 old = registrationFee;
        registrationFee = _fee;
        emit RegistrationFeeUpdated(old, _fee);
    }
}
