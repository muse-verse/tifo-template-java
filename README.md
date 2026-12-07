<!-- SPDX-License-Identifier: MIT-0 -->
# Tifo Java service template

A single-module Spring Boot MVC service for new Java HTTP applications. The template is private. Your GitHub credentials must have access to it and permission to create the destination repository. Tifo manages repository setup and branch protection. Existing Java applications can be onboarded with `--on-existing adopt` from their clone.

## Start a service

```sh
tifo init --owner YOUR_ORG --name orders-api --template java --dir ./orders-api
cd orders-api
make setup
make run
```

Use Eclipse Temurin 25.0.5+8, Git, and GNU Make on Linux, WSL2, or macOS. Maven Wrapper installs its verified Maven distribution on the first run. Use `./mvnw -B verify` directly if Make is unavailable. Use `mvnw.cmd -B verify` on Windows. Docker and network access are required for container checks and scans.

To set your Maven coordinates and Java package, run this once from a clean project checkout:

```sh
java tools/RenameProject.java com.acme orders-api com.acme.orders
./mvnw clean verify
git status --short
```

Review and commit the new files, moved files, and deleted originals together. The command edits existing starter files in the checkout. It performs no GitHub operation. If the command is interrupted, review the Git working tree before running it again.

## Runtime contract

`GET /healthz` returns `200` and `ok\n`. `GET /readyz` returns the same response when ready or `503` and `not ready\n` during startup or shutdown while the server still accepts connections. Both use plain text with `Cache-Control: no-store`. Send SIGTERM to drain active work.

The app reads its runtime settings from the environment. See [the defaults](.env.example). Duration values are positive whole seconds with an `s` suffix. Tomcat connection, upload, and idle limits bound socket waits. They do not impose an absolute request or response deadline. Configure end-to-end deadlines at the HTTP ingress for applications that need them. Keep multipart uploads disabled until the application defines a separate upload policy.

The default JSON stdout logs include the service name, build version, request ID, route, response status, and duration. The starter does not need a database, collector, or cloud account. To extend it, add routes under `src/main/java` and corresponding tests under `src/test/java`.

## Quality and delivery

Run `make help` for all commands. `make check` runs the CI build, formatting check, static analysis, and JUnit tests. JaCoCo writes reports under `target/site/jacoco`. `make test-concurrency` checks concurrent request handling. The JVM has no direct equivalent of Go's race detector.

Build and run `make docker-build docker-test`. The smoke test uses a non-root UID, read-only root filesystem, dedicated temporary filesystem, and a non-default port. Run `make security` for repository and image scans. Dependabot proposes weekly reviewed updates. Update the JDK patch in both workflows and Docker stages together.

A valid `vMAJOR.MINOR.PATCH` tag on the default branch's history triggers a release in a generated repository. It scans the image before publishing the OCI artifact to GHCR with both release and commit tags, SBOM, provenance, and a digest. Publishing requires that repository's Actions token to have permission to write packages. Deployment is separate. The template repository itself does not publish images.
