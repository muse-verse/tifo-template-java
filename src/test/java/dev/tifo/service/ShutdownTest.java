// SPDX-License-Identifier: MIT-0
package dev.tifo.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.availability.AvailabilityChangeEvent;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

class ShutdownTest {
  @Test
  void refusesTrafficBeforeInFlightRequestFinishes() throws Exception {
    var app = new SpringApplication(Service.class, Fixture.class);
    try (var context =
        (ServletWebServerApplicationContext)
            app.run("--server.port=0", "--spring.lifecycle.timeout-per-shutdown-phase=12s")) {
      var entered = context.getBean(Fixture.class).entered;
      var release = context.getBean(Fixture.class).release;
      var unready = new CountDownLatch(1);
      context.addApplicationListener(
          event -> {
            if (event instanceof AvailabilityChangeEvent<?> availability
                && availability.getState() == ReadinessState.REFUSING_TRAFFIC) {
              unready.countDown();
            }
          });
      try (var client = HttpClient.newHttpClient()) {
        var uri =
            URI.create("http://127.0.0.1:" + context.getWebServer().getPort() + "/test-drain");
        var response =
            client.sendAsync(
                HttpRequest.newBuilder(uri).build(), HttpResponse.BodyHandlers.ofString());
        CompletableFuture<Void> stopped;
        try {
          assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
          stopped = CompletableFuture.runAsync(context::close);
          assertThat(unready.await(5, TimeUnit.SECONDS)).isTrue();
          assertThat(response).isNotDone();
        } finally {
          release.countDown();
        }
        assertThat(response.get(5, TimeUnit.SECONDS).body()).isEqualTo("finished");
        stopped.get(5, TimeUnit.SECONDS);
      }
    }
  }

  @TestConfiguration(proxyBeanMethods = false)
  static class Fixture {
    final CountDownLatch entered = new CountDownLatch(1);
    final CountDownLatch release = new CountDownLatch(1);

    @Bean
    DrainEndpoint drainEndpoint() {
      return new DrainEndpoint(this);
    }
  }

  @RestController
  static class DrainEndpoint {
    private final Fixture fixture;

    DrainEndpoint(Fixture fixture) {
      this.fixture = fixture;
    }

    @GetMapping("/test-drain")
    String request() throws InterruptedException {
      fixture.entered.countDown();
      if (!fixture.release.await(12, TimeUnit.SECONDS)) {
        throw new IllegalStateException("Test did not release request");
      }
      return "finished";
    }
  }
}
