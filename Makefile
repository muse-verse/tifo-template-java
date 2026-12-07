# SPDX-License-Identifier: MIT-0
.DEFAULT_GOAL := help
IMAGE ?= tifo-java:local
MVN := ./mvnw -B -C
.PHONY: help setup run build fmt fmt-check lint test test-concurrency coverage security check docker-build docker-test clean
help: ## List developer commands.
	@awk 'BEGIN {FS=":.*## "}; /^[a-z-]+:.*## / {printf "%-18s %s\n", $$1, $$2}' $(MAKEFILE_LIST)
setup: build ## Verify and download the pinned build tools and dependencies.
run: build ## Start the service on PORT.
	java -jar target/service.jar
build: ## Package the executable JAR.
	$(MVN) -DskipTests package
fmt: ## Apply Java formatting.
	$(MVN) spotless:apply
fmt-check: ## Check Java formatting.
	$(MVN) spotless:check
lint: ## Analyze compiled Java code.
	$(MVN) test-compile spotbugs:check
test: ## Run JUnit tests.
	$(MVN) test
test-concurrency: ## Check concurrent request handling.
	$(MVN) -Dtest='ServiceTest#concurrentRequestIDs' test
coverage: check ## Write the JaCoCo report to target/site/jacoco.
security: ## Scan the repository and the built image.
	./scripts/security repo
	$(MAKE) docker-build
	./scripts/security image "$(IMAGE)"
check: ## Run the Maven verification and coverage gate.
	$(MVN) verify
docker-build: ## Build the runtime image.
	docker build --tag "$(IMAGE)" .
docker-test: ## Verify the built container as non-root and read-only.
	./scripts/container-test "$(IMAGE)"
clean: ## Remove Maven build output.
	$(MVN) clean
