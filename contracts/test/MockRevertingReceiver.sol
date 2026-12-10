// SPDX-License-Identifier: MIT
pragma solidity ^0.8.24;

contract MockRevertingReceiver {
    receive() external payable {
        revert("Treasury reject");
    }
}
