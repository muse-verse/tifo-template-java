// SPDX-License-Identifier: MIT-0
package dev.tifo.service;

import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class Probes {
  private final ApplicationAvailability availability;

  Probes(ApplicationAvailability availability) {
    this.availability = availability;
  }

  @GetMapping("/healthz")
  ResponseEntity<String> live() {
    return status(true);
  }

  @GetMapping("/readyz")
  ResponseEntity<String> ready() {
    return status(availability.getReadinessState() == ReadinessState.ACCEPTING_TRAFFIC);
  }

  private static ResponseEntity<String> status(boolean ready) {
    return ResponseEntity.status(ready ? 200 : 503)
        .contentType(MediaType.parseMediaType("text/plain; charset=utf-8"))
        .cacheControl(CacheControl.noStore())
        .body(ready ? "ok\n" : "not ready\n");
  }
}
