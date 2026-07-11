# TeaVM build

The browser engine is built with the checked-in Gradle 8.14.3 wrapper and
TeaVM 0.15.0. Use a Java 17 or newer JDK (`JAVA_HOME` or the `java` on
`PATH`); the repository does not select a machine-specific JDK.

Build the production WasmGC module and native parity-oracle JAR from this directory:

```powershell
.\gradlew.bat clean nativeOracleJar buildWasmGC
```

Production is the default: TeaVM obfuscation is enabled and debug metadata is
disabled. For a local diagnostic build only, use:

```powershell
.\gradlew.bat clean buildWasmGC -PdemonTeaVmDebug=true
```

Dependency versions are recorded in `gradle.lockfile`, and dependency
checksums are recorded in `gradle/verification-metadata.xml`. Intentional
dependency changes must update and review those files explicitly with
Gradle's `--write-locks` and `--write-verification-metadata sha256` options.
The wrapper distribution checksum remains pinned in
`gradle/wrapper/gradle-wrapper.properties`.
