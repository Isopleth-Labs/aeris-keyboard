# Offline storage verification

## 27 December 2026

[Build & Verify Core Engines](https://github.com/Isopleth-Labs/aeris-keyboard/actions/runs/52089019760) passed on [b3a1842](https://github.com/Isopleth-Labs/aeris-keyboard/commit/b3a1842762ce7caf181a7a66af6d0522f7e3b264). The following checks support DEC-030.

The training compiler reads and writes local Parquet files. The two host modules previously included Hadoop HTTP server and YARN WebSocket dependencies. Both classpath tests failed before exclusion. They passed after removing the optional web services. The local storage tests still wrote and read SNAPPY data and exercised Arrow conversion. No distributed Hadoop service was tested.

Reproduce with JDK 21 and the checked-in Gradle wrapper.

```sh
./gradlew :language-pack-tools:test --tests '*storage*' \
          :training-tools:test --tests '*WheelExtractionTest' --tests '*AndroidDependencyFirewallTest'
./gradlew :language-pack-tools:dependencies --configuration runtimeClasspath
./gradlew :training-tools:dependencies --configuration runtimeClasspath
```

Both runtime graphs retained the Jetty utility module and BOM. Neither resolved jetty-http, jetty-server or jetty-security. The local verification covered four storage tests and five training checks, including wheel extraction and Android dependency isolation. Android keyboard behavior and model quality require separate verification.
