// SPDX-License-Identifier: MIT-0
package dev.tifo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.availability.AvailabilityChangeEvent;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "logging.structured.format.console=logstash")
@Import(ServiceTest.BodyEndpoint.class)
@ExtendWith(OutputCaptureExtension.class)
class ServiceTest {
  @LocalServerPort int port;
  @Autowired ApplicationContext context;

  @Test
  void configDefaultsOverridesAndRedactedErrors() {
    assertThat(Settings.read(Map.of()).port()).isEqualTo(8080);
    assertThat(Settings.read(Map.of("PORT", "9090")).port()).isEqualTo(9090);
    assertThatThrownBy(() -> Settings.read(Map.of("PORT", "credential")))
        .hasMessageContaining("PORT")
        .hasMessageNotContaining("credential");
  }

  @Test
  void healthReadinessAndRouting() throws Exception {
    try (var client = HttpClient.newHttpClient()) {
      assertThat(
              client
                  .send(request("/healthz").GET().build(), HttpResponse.BodyHandlers.ofString())
                  .body())
          .isEqualTo("ok\n");
      assertThat(
              client
                  .send(request("/readyz").GET().build(), HttpResponse.BodyHandlers.ofString())
                  .statusCode())
          .isEqualTo(200);
      AvailabilityChangeEvent.publish(context, ReadinessState.REFUSING_TRAFFIC);
      try {
        var response =
            client.send(request("/readyz").GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(503);
        assertThat(response.body()).isEqualTo("not ready\n");
        assertThat(
                client
                    .send(request("/healthz").GET().build(), HttpResponse.BodyHandlers.discarding())
                    .statusCode())
            .isEqualTo(200);
      } finally {
        AvailabilityChangeEvent.publish(context, ReadinessState.ACCEPTING_TRAFFIC);
      }
      assertThat(
              client
                  .send(request("/missing").GET().build(), HttpResponse.BodyHandlers.discarding())
                  .statusCode())
          .isEqualTo(404);
      assertThat(
              client
                  .send(
                      request("/healthz").POST(HttpRequest.BodyPublishers.noBody()).build(),
                      HttpResponse.BodyHandlers.discarding())
                  .statusCode())
          .isEqualTo(405);
      assertThat(
              client
                  .send(
                      request("/healthz")
                          .POST(HttpRequest.BodyPublishers.ofByteArray(new byte[1048577]))
                          .build(),
                      HttpResponse.BodyHandlers.discarding())
                  .statusCode())
          .isEqualTo(413);
    }
  }

  @Test
  void concurrentRequestIDs() {
    try (var client = HttpClient.newHttpClient()) {
      var ids = List.of("request-first", "request-second", "invalid request");
      var requests =
          ids.stream()
              .map(
                  id ->
                      client.sendAsync(
                          request("/healthz").header("X-Request-ID", id).build(),
                          HttpResponse.BodyHandlers.discarding()))
              .toList();
      var result =
          requests.stream()
              .map(CompletableFuture::join)
              .map(response -> response.headers().firstValue("X-Request-ID").orElseThrow())
              .toList();
      assertThat(result.subList(0, 2)).containsExactlyElementsOf(ids.subList(0, 2));
      assertThat(result.get(2)).matches("[0-9a-f-]{36}");
    }
  }

  @Test
  void streamedBodyLimit() throws Exception {
    try (var client = HttpClient.newHttpClient()) {
      byte[] content = new byte[1048577];
      var request =
          request("/test-body")
              .POST(
                  HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(content)))
              .build();
      assertThat(client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode())
          .isEqualTo(413);
    }
  }

  @Test
  void logsExcludeSensitiveRequestData(CapturedOutput output) throws Exception {
    try (var client = HttpClient.newHttpClient()) {
      client.send(
          request("/healthz?private-query=hidden")
              .header("Authorization", "Bearer hidden-value")
              .header("X-Request-ID", "log-test")
              .GET()
              .build(),
          HttpResponse.BodyHandlers.discarding());
      await()
          .atMost(Duration.ofSeconds(5))
          .untilAsserted(
              () -> {
                String logs = output.getOut();
                assertThat(
                        logs.lines()
                            .filter(line -> line.contains("\"request_id\":\"log-test\""))
                            .toList())
                    .singleElement()
                    .asString()
                    .contains("service_version", "duration_ms");
                assertThat(logs).doesNotContain("private-query", "hidden-value");
              });
    }
  }

  @RestController
  static class BodyEndpoint {
    @PostMapping("/test-body")
    long bytes(HttpServletRequest request) throws IOException {
      return request.getInputStream().transferTo(java.io.OutputStream.nullOutputStream());
    }
  }

  private HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
  }
}
