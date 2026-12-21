# JCardSim

[JCardSim](https://jcardsim.org/) is an open-source Java Card runtime simulator created by [Licel](https://licelus.com/). Embed it in a Java application or test suite and run your applets directly from compiled classes. You can prototype and debug without a physical card, a reader or CAP conversion.

JCardSim targets **Java Card 3.0.5 Classic Edition**. To try post-quantum cryptography (PQC) in your applets, [build from source with `jc-preview`](#java-card-32-pqc-preview). This enables selected Java Card 3.2 Preview APIs for ML-DSA signatures and ML-KEM key establishment.

[Documentation](https://jcardsim.org/docs) · [Javadoc](https://jcardsim.org/docs/jcardsim-javadoc) · [3.0.5 snapshot on GitHub Packages](https://github.com/licel/jcardsim/packages/1650016) · [Build from source](#build-from-source) · [Support](https://jcardsim.org/support)

| Feature | Classic build | PQC Preview build |
| --- | --- | --- |
| Java Card API | 3.0.5 Classic Edition | 3.2 with selected Preview APIs |
| ML-DSA | Internal testing only | Available to applets |
| ML-KEM | Internal testing only | Available to applets |
| Java interoperability tests | Yes | Yes |
| Maven profile | Default | `jc-preview` |
| CAP conversion required | No | No |

## Visibility into both sides of an APDU exchange

Your host application and applet could run in the same JVM. You can inspect the command the host sends, follow the applet’s `process()` method and check the response the host receives.

The following JUnit test installs [`HelloWorldApplet`](src/main/java/com/licel/jcardsim/samples/HelloWorldApplet.java), selects it and checks its reply. Save it as `HelloWorldAppletTest.java` and add JCardSim and JUnit 4 to the classpath.

```java
import com.licel.jcardsim.samples.HelloWorldApplet;
import com.licel.jcardsim.smartcardio.CardSimulator;
import com.licel.jcardsim.utils.AIDUtil;
import javacard.framework.AID;
import junit.framework.TestCase;

import java.nio.charset.StandardCharsets;
import javax.smartcardio.CommandAPDU;
import javax.smartcardio.ResponseAPDU;

public class HelloWorldAppletTest extends TestCase {
    public void testSayHello() {
        CardSimulator simulator = new CardSimulator();
        AID appletAID = AIDUtil.create("F000000001");
        simulator.installApplet(appletAID, HelloWorldApplet.class);
        assertTrue(simulator.selectApplet(appletAID));

        CommandAPDU command = new CommandAPDU(0x00, 0x01, 0x00, 0x00);
        ResponseAPDU response = simulator.transmitCommand(command);

        assertEquals(0x9000, response.getSW());
        assertEquals("Hello world !", new String(response.getData(), StandardCharsets.US_ASCII));
    }
}
```

Set a breakpoint in `HelloWorldApplet.sayHello()` and run the test in your IDE’s debugger. When the host sends `00 01 00 00`, you’ll see the test and the applet on the same call stack. Step back into the test to inspect the response data (`Hello world !`) and status word (`90 00`).

### Build your own test tools

Use [`CardTerminalSimulator`](sitedocs/quick_start_guide_simulator_api.md) to simulate a card reader for a `javax.smartcardio` application. Automate card insertion and removal, replay APDU sequences and run regression tests on every build. You can also run APDU scripts from the command line with [`APDUScriptTool`](src/main/java/com/licel/jcardsim/utils/APDUScriptTool.java).

### Automate functional and acceptance tests

Check response data and status words against your applet specification. For example, increment the counter in [`PersistentApplet`](src/main/java/com/licel/jcardsim/samples/PersistentApplet.java), reset the simulated card and reselect the applet. The counter should retain its new value. You can use the same approach to prepare verification tests for a Common Criteria evaluation.

Explore the [JUnit examples](src/test/java/com/licel/jcardsim/DocumentationCodeSamplesTest.java) and [sample applets](src/main/java/com/licel/jcardsim/samples). Validate your applet on its intended card, secure element or production runtime before deployment.

## Java Card support

| Package | Functionality |
| --- | --- |
| `javacard.framework` | Applet lifecycle, APDU processing, PIN handling, memory management, utilities and sensitive arrays |
| `javacard.security` | Keys, key generation, signatures, digests, key agreement, checksums and random data. The Preview build adds ML-DSA signatures with optional context. |
| `javacardx.crypto` | Symmetric, asymmetric and authenticated encryption |
| `javacardx.apdu` | Extended-length APDUs through the `ExtendedLength` interface |
| `javacardx.security.pqc` (Preview) | ML-DSA and ML-KEM key creation, generation, encoding and seed expansion |
| `javacardx.crypto.kem` (Preview) | ML-KEM encapsulation and decapsulation |

### JCardSim GP

[JCardSim GP](https://jcardsim.org/jcardsim-gp) is an optional commercial module for testing applets that use GlobalPlatform APIs and the GlobalPlatform registry. It supports the **SCP02**, **SCP03** and **SCP11a** secure channel protocols.

An active GP licence includes [Base Support](https://jcardsim.org/jcardsim-gp#support-and-maintenance). Licel aims to provide an initial technical response within **eight business hours** for requests that include enough information to begin an assessment.

### Test cryptographic interoperability

The [PQC Preview](https://jcardsim.org/blogs/post-quantum-cryptography-in-jcardsim) supports all six ML-DSA and ML-KEM parameter sets.

- [Sign a message in your applet](src/test/preview/applets/MLDSASignatureApplet.java) and verify it in Java, or reverse the roles. Choose **ML-DSA-44**, **ML-DSA-65** or **ML-DSA-87**.
- [Establish a shared secret](src/test/preview/applets/MLKEMApplet.java) between your applet and a Java application using **ML-KEM-512**, **ML-KEM-768** or **ML-KEM-1024**.

Both builds use the same PQC implementation and can run the NIST test vectors and Java interoperability tests. The Classic build keeps the PQC interfaces internal. The `jc-preview` Maven profile exposes the Preview APIs to applets and adds the [Preview applet tests](src/test/preview/java/com/licel/jcardsim/crypto).

## Build from source

Check which JDK Maven uses with `mvn -version`. To run all 12 Java interoperability tests, use JDK 21.0.13 or a later Java 21 update. The [PQC interoperability guide](PQC-INTEROP.md) lists other compatible JDK versions and explains how to run individual tests.

```sh
git clone https://github.com/licel/jcardsim.git
cd jcardsim
```

Choose a build below and replace the example SDK path with your own. Run `initialize` once per SDK to install its API JAR in your local Maven repository. For subsequent builds, run only the `clean package` command.

### Java Card 3.0.5 Classic Edition

Set `sdk` to the Java Card 3.0.5 development kit directory containing `lib/api_classic.jar`.

```sh
sdk="/path/to/javacard-3.0.5"
mvn -Denv.JC_CLASSIC_HOME="$sdk" initialize
mvn -Denv.JC_CLASSIC_HOME="$sdk" clean package
```

### Java Card 3.2 PQC Preview

Download and extract [Java Card Development Kit Tools 26.1](https://www.oracle.com/java/technologies/javacard-downloads.html). Set `sdk` to the directory containing `lib/api_classic-preview.jar`.

```sh
sdk="/path/to/java_card_devkit_tools"
mvn -Pjc-preview -Denv.JC_CLASSIC_HOME="$sdk" initialize
mvn -Pjc-preview -Denv.JC_CLASSIC_HOME="$sdk" clean package
```

Both builds run the tests and produce `target/jcardsim-3.0.5-SNAPSHOT.jar`. Switching profiles replaces that file. The [PQC guide](PQC-INTEROP.md#build-jcardsim-with-the-java-card-32-preview-api) shows how to check which API the JAR contains.

## Contributing

We welcome bug reports, regression tests, sample applets and implementation improvements. Read the [contributing guide](https://jcardsim.org/docs/contributing-to-jcardsim) and check the [open issues](https://github.com/licel/jcardsim/issues). For suspected vulnerabilities, follow the [private reporting instructions](https://jcardsim.org/docs/contributing-to-jcardsim#security-reports).

## Licence and acknowledgements

JCardSim is distributed under the [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0). See [NOTICE](NOTICE) for the Bouncy Castle licence and [About JCardSim](https://jcardsim.org/about) for project history and acknowledgements.

JCardSim received a [Duke’s Choice Award in 2013](https://jcardsim.org/blogs/the-open-source-java-card-simulator-that-won-a-duke-s-choice-award).

Oracle, Java and Java Card are trademarks of Oracle Corporation. GlobalPlatform is a trademark of GlobalPlatform, Inc.
