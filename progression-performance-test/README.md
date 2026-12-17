# progression-performance-test

A JMeter load test on progression's event listener, run by the Azure DevOps `context-performance-test` pipeline
(`cpp-azure-devops-templates`, `pipelines/context-performance-tests.yaml`). The pipeline deploys progression to a
validation namespace and runs:

    mvn -f progression-performance-test/pom.xml -B -C -U -P progression-performance-test verify \
        -Djmeter.progression.numberOfThreads=10 -Djmeter.progression.loopCount=10 -Djmeter.progression.rampUpPeriod=30 \
        -Djmeter.progression.metricsIntervalInMs=1000 -Djmeter.progression.pollerTimeout=10000 \
        -Djmeter.progression.pollInterval=100 -Djmeter.progression.resultDir=<module>/target/jmeter/results

It publishes `target/jmeter/results/errors.csv`, `target/jmeter/results/custom-metrics.csv` and `target/testresults`.

## What it does

- **setUp**: resets WireMock, stubs every outbound call the flows make (`src/test/data/wiremock-stubs.json`, with
  response bodies in `src/test/data/stubs` taken from `progression-integration-test`), and starts `custom-metrics.csv`.
- **CaseWithAddedAndUpdatedDefendantsAndHearingUpdates**: each iteration initiates court proceedings for a new case,
  then adds a defendant, updates the first defendant, adds defence counsel to the case's hearing and records a plea on it.
- **CaseWithCourtDocuments**: each iteration initiates court proceedings for a new case, then adds
  `courtDocumentsPerCase` court documents for its defendant.
- After every command the thread polls the viewstore over JDBC until the listener has written the result, and records
  how long after the command was sent it appeared (command to viewstore lag).
- **Metrics Collection**: every `metricsIntervalInMs` appends a row to `custom-metrics.csv`: event log counts, stream
  positions, errored streams, and the number, timeouts, average and maximum lag of the polls that finished in the interval.
- **tearDown**: writes the lag per step for the whole run (median, p95, max) to `viewstore-lag.csv` and `errors.csv`, then
  waits for the listener to catch up and counts stuck streams (written to `errors.csv`).

## Properties

| Property | Default |
|---|---|
| `jmeter.progression.numberOfThreads` / `loopCount` / `rampUpPeriod` | 1 / 1 / 1 |
| `jmeter.progression.protocol` / `hostName` / `port` | http / localhost / 8080 |
| `jmeter.progression.userId` | 7a04cabb-102a-4737-9ae1-a703dcf62cff |
| `jmeter.progression.dbHost` / `dbPort` / `dbUserName` / `dbPassword` | localhost / 5432 / postgres / postgres |
| `jmeter.progression.metricsIntervalInMs` | 10000 |
| `jmeter.progression.pollerTimeout` / `pollInterval` | 10000 / 100 |
| `jmeter.progression.resultDir` | target/jmeter/results |
| `jmeter.progression.stuckStreamSettleMs` / `stuckStreamConfirmMs` | 600000 / 120000 |
| `jmeter.progression.courtDocumentsPerCase` (JMX only) | 3 |

The pipeline does not pass the host or database settings. Its job reaches the validation namespace through an Istio
sidecar that binds the namespace's gateway (WildFly and WireMock) to 127.0.0.1:8080 and its postgres to
127.0.0.1:5432, so the localhost defaults are right there, and against a local `cpp-developers-docker` environment.

## Running locally

Against a local environment with progression deployed:

    mvn -f progression-performance-test/pom.xml -P progression-performance-test verify -Djmeter.progression.numberOfThreads=2
