JCardSim (Official repo of the [JCardSim](http://jcardsim.org) project)
========

### Congratulations! JCardSim has won [Duke's Choice 2013 Award](https://www.java.net/dukeschoice/2013)!

![alt text](https://licelus.com/wp-content/uploads/DCA2013_Badge_Winner.jpg "JCardSim is a winner of Duke's Choice 2013")

**Please note** that we moved our code repository from Google Code to GitHub.

JCardSim is an open source simulator for Java Card, v3.0.5:

* `javacard.framework.*`
* `javacard.framework.security.*`
* `javacardx.crypto.*`

Key Features:

* Rapid application prototyping
* Simplifies unit testing (5 lines of code)

```java
// 1. create simulator
CardSimulator simulator = new CardSimulator();

// 2. install applet
AID appletAID = AIDUtil.create("F000000001");
simulator.installApplet(appletAID, HelloWorldApplet.class);

// 3. select applet
simulator.selectApplet(appletAID);

// 4. send APDU
CommandAPDU commandAPDU = new CommandAPDU(0x00, 0x01, 0x00, 0x00);
ResponseAPDU response = simulator.transmitCommand(commandAPDU);

// 5. check response
assertEquals(0x9000, response.getSW());
```

* Emulation of Java Card Terminal, ability to use `javax.smartcardio`
* APDU scripting (scripts are compatible with `apdutool` from Java Card Development Kit)
* Simplifies verification tests creation (Common Criteria)

*JavaDoc*: https://github.com/licel/jcardsim/tree/master/javadoc

  (Javadoc rendered: https://jcardsim.org/jcardsim/)

*Latest release 3.0.5*: https://github.com/licel/jcardsim/packages/1650016


### Why we built JCardSim

We built JCardSim so you can **embed a Java Card runtime in your own applications and tools**. Give each test a fresh card with `new CardSimulator()`, or reuse the same card to follow an applet through installation, personalisation and everyday use.

#### Visibility into both sides of an APDU exchange

Your host application and applet run in the same JVM. You can inspect the command the host sends, follow the applet’s `process()` method and check the response the host receives. Load compiled classes directly, without CAP conversion or a physical card.

Try it with the [JUnit example above](src/test/java/com/licel/jcardsim/DocumentationCodeSamplesTest.java). Set a breakpoint in [`HelloWorldApplet.sayHello()`](src/main/java/com/licel/jcardsim/samples/HelloWorldApplet.java) and send `00 01 00 00`. You’ll see the test and the applet on the same call stack. Back in the test, inspect the response data (`Hello world !`) and status word (`90 00`).

#### Build your own test tools

Use [`CardTerminalSimulator`](sitedocs/quick_start_guide_simulator_api.md) to simulate a card reader for a `javax.smartcardio` application. Automate card insertion and removal, replay APDU sequences and run regression tests on every build.

#### Automate functional and acceptance tests

Check response data and status words against your applet specification. For example, increment the counter in [`PersistentApplet`](src/main/java/com/licel/jcardsim/samples/PersistentApplet.java), reset the simulated card and reselect the applet. The counter should retain its new value.

#### Test cryptographic interoperability

With the [post-quantum cryptography (PQC) Preview](PQC-INTEROP.md), sign a message with ML-DSA in your applet and verify it in Java, or do the reverse. You can also use ML-KEM to establish a shared secret between the two.

### How to help JCardSim?

* Join the team of JCardSim developers.
* Try out [DexProtector](https://licelus.com/products/dexprotector). The product is designed for strong and robust protection of Android applications against reverse engineering and modification.
* Licel has one more product you may be interested in - [Stringer Java Obfuscator](https://licelus.com/products/stringer). This tool provides all the features you need to comprehensively protect your Java applications.

**License**: [Apache License 2.0](http://www.apache.org/licenses/LICENSE-2.0)

**Third-party libraries**: [Legion of the Bouncy Castle Java](http://www.bouncycastle.org/java.html)

**Trademarks**: Oracle, Java and Java Card are trademarks of Oracle Corporation.
