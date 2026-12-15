# Testing PQC interoperability with Java

JCardSim implements ML-KEM and ML-DSA once. With Java Card 3.0.5, the PQC interfaces stay internal, so you can test both algorithms against Java without the Preview API. With Java Card 3.2 Preview, `JavaCardApiProcessor` maps the internal proxies to the Preview API at build time, so applets can use the same implementation.

## Choose a JDK

Check `mvn -version`. For all 12 tests, use one of these LTS releases or a later update in the same release line.

| JDK | Minimum update |
| --- | --- |
| 17 | [17.0.21](https://www.oracle.com/java/technologies/javase/17-0-21-relnotes.html) |
| 21 | [21.0.13](https://www.oracle.com/java/technologies/javase/21-0-13-relnotes.html) |
| 25 | [25.0.4](https://www.oracle.com/java/technologies/javase/25-0-4-relnotes.html) |

The tests use both seed and expanded private key encodings. JUnit skips tests when an algorithm is missing. JDK 24 supports both algorithms, but its private key encoding causes errors in the current suite.

Maven supplies Bouncy Castle as a library. Leave `BC` unregistered as a JCA provider so the tests compare JCardSim with the JDK's own implementation.

## Run the tests

From the repository root, choose one build and replace the example path with your SDK directory. Run `initialize` once per SDK to install its API JAR in your local Maven repository.

**Java Card 3.0.5** requires `lib/api_classic.jar`.

```sh
sdk="/path/to/javacard-3.0.5"
mvn -Denv.JC_CLASSIC_HOME="$sdk" initialize
mvn -Denv.JC_CLASSIC_HOME="$sdk" -Dtest='*JavaInteropTest' clean test
```

**Java Card 3.2 Preview** requires `lib/api_classic-preview.jar` from [Java Card Development Kit Tools 26.1](https://www.oracle.com/java/technologies/javacard-downloads.html).

```sh
sdk="/path/to/java_card_devkit_tools"
mvn -Pjc-preview -Denv.JC_CLASSIC_HOME="$sdk" initialize
mvn -Pjc-preview -Denv.JC_CLASSIC_HOME="$sdk" -Dtest='*JavaInteropTest' clean test
```

The suite checks ML-KEM encapsulation and decapsulation in both directions. It also signs in Java and verifies in JCardSim, then reverses the roles. Look for 3 ML-KEM tests and 9 ML-DSA tests with no skips.

```text
Tests run: 12, Failures: 0, Errors: 0, Skipped: 0
```
