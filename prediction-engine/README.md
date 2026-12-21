# Prediction engine verification

Run functional tests (the same required suite used by pull-request CI):

```sh
./gradlew :prediction-engine:test
```

Run the strict wall-clock latency benchmarks separately, on a quiet, controlled
JDK 21 host:

```sh
./gradlew :prediction-engine:performanceTest --no-daemon --max-workers=1 --console=plain
```

Only the four existing wall-clock tests are marked with the
`PredictionPerformanceBenchmark` JUnit category. All functional, routing,
privacy, Unicode, lexicon, candidate quality and regression tests remain in
`:test`. The benchmark task runs fresh measurements, warms up the measured
prediction paths, prints p50/p95/p99 and fails if an existing limit is exceeded.
The Hindi and English quality-gate prefix p99 < 5 ms and next-word p99 < 2 ms
budgets are unchanged, as are the other benchmark limits.

Pull-request CI runs the strict benchmark task after the required functional
tests, in a separate Gradle invocation with one worker. It remains a required
check; failures show the measured percentiles and full assertion details.
Shared CI hosts can have variable CPU scheduling, so a failure alone is not
proof of a production regression. Investigate failures on a controlled host
before changing any budget. Android device latency still requires
device-specific measurement.

Reports: `build/reports/tests/test/index.html` (functional) and
`build/reports/tests/performanceTest/index.html` (benchmark), relative to
`prediction-engine/`.
