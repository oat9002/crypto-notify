---
name: regenerate-web3j-wrappers
description: Regenerate the web3j Java contract wrappers in src/main/scala/contracts/pancake/ (CakePool, VeCakePool) or add a wrapper for a new BSC contract. Use when a contract ABI changes, web3j has a major upgrade, a new on-chain contract must be read, or someone wants to edit those Java files.
---

# Regenerate web3j contract wrappers

`src/main/scala/contracts/pancake/*.java` are generated. Editing them by hand is blocked by a hook. Regenerate them instead.

1. Get the ABI for the contract. The addresses are in `commons/Constant.scala` (`cakePoolContractAddress`, `veCakePoolContractAddress`). Download the verified ABI from BscScan (the user may need to supply it if the host isn't reachable), into a scratch directory, not the repo.
2. Install the web3j CLI matching the web3j version in `project/Dependencies.scala` (`web3j` value), or use the codegen jar `org.web3j:codegen:<same version>` from Maven Central.
3. Generate:
   ```bash
   web3j generate solidity -a <Contract>.abi -o src/main/scala -p contracts.pancake
   # or: java -cp codegen-<ver>.jar:<deps> org.web3j.codegen.SolidityFunctionWrapperGenerator -a <Contract>.abi -o src/main/scala -p contracts.pancake
   ```
   No `-b` (binary) is needed; the app only reads.
4. Because the hook blocks Claude's Edit/Write tools, the generator (run through Bash) is the only way the files change. Don't "fix" generated code afterwards; change the ABI or generator flags instead.
5. Check `services/crypto/contracts/PancakeService.scala` still compiles against the new method names and return types.
6. `sbt compile`, `sbt "testOnly services.crypto.PancakeServiceSpec"` (it runs against `testutils/FakeBscNode`), then `sbt test`.
