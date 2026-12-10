// SPDX-License-Identifier: MIT
pragma solidity ^0.8.24;

/**
 * @title JAPSmartWallet
 * @notice Secure signer rotation, proxy execution, and reentrancy protection for JAP ID users.
 */
contract JAPSmartWallet {
    address public owner;
    uint256 public nonce;
    bool private _locked;

    event SignerRotated(address indexed oldOwner, address indexed newOwner);
    event TransactionExecuted(address indexed to, uint256 value, bytes data, bytes32 txHash);

    modifier onlyOwner() {
        require(msg.sender == owner, "Caller is not wallet owner");
        _;
    }

    modifier nonReentrant() {
        require(!_locked, "ReentrancyGuard: reentrant call");
        _locked = true;
        _;
        _locked = false;
    }

    constructor(address _owner) {
        require(_owner != address(0), "Invalid owner");
        owner = _owner;
    }

    function rotateSigner(address newOwner) external onlyOwner {
        require(newOwner != address(0), "Invalid new owner");
        require(newOwner != owner, "Signer is already current owner");
        address old = owner;
        owner = newOwner;
        emit SignerRotated(old, newOwner);
    }

    function executeTransaction(
        address to,
        uint256 value,
        bytes calldata data
    ) external onlyOwner nonReentrant returns (bytes memory) {
        require(to != address(0), "Invalid destination");
        require(address(this).balance >= value, "Insufficient balance");

        bytes32 txHash = keccak256(abi.encodePacked(to, value, data, nonce, block.chainid));
        nonce += 1;

        (bool success, bytes memory result) = to.call{value: value}(data);
        require(success, "Transaction execution reverted");

        emit TransactionExecuted(to, value, data, txHash);
        return result;
    }

    receive() external payable {}
}
