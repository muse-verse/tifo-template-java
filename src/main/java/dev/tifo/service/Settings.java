// SPDX-License-Identifier: MIT-0
package dev.tifo.service;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

record Settings(
    int port,
    String level,
    String format,
    String name,
    int shutdown,
    int headerTimeout,
    int readTimeout,
    int idleTimeout,
    int maxHeader,
    int maxBody) {

  static Settings read(Map<String, String> env) {
    return new Settings(
        number(env, "PORT", 8080, 65535),
        choice(env, "LOG_LEVEL", "info", Set.of("debug", "info", "warn", "error")),
        choice(env, "LOG_FORMAT", "json", Set.of("json", "text")),
        value(env, "SERVICE_NAME", "service"),
        seconds(env, "SHUTDOWN_TIMEOUT", 10),
        seconds(env, "HTTP_READ_HEADER_TIMEOUT", 5),
        seconds(env, "HTTP_READ_TIMEOUT", 15),
        seconds(env, "HTTP_IDLE_TIMEOUT", 60),
        number(env, "HTTP_MAX_HEADER_BYTES", 16384, Integer.MAX_VALUE),
        number(env, "HTTP_MAX_BODY_BYTES", 1048576, Integer.MAX_VALUE));
  }

  private static String value(Map<String, String> env, String key, String fallback) {
    String value = env.get(key);
    return value == null || value.isEmpty() ? fallback : value;
  }

  private static String choice(
      Map<String, String> env, String key, String fallback, Set<String> choices) {
    String value = value(env, key, fallback).toLowerCase(Locale.ROOT);
    if (choices.contains(value)) {
      return value;
    }
    throw new IllegalArgumentException(key + " has an unsupported value");
  }

  private static int seconds(Map<String, String> env, String key, int fallback) {
    return positive(value(env, key, fallback + "s"), key, "s", Integer.MAX_VALUE / 1000);
  }

  private static int number(Map<String, String> env, String key, int fallback, int max) {
    return positive(value(env, key, Integer.toString(fallback)), key, "", max);
  }

  private static int positive(String value, String key, String suffix, int max) {
    if (value.endsWith(suffix)) {
      try {
        int number = Integer.parseInt(value.substring(0, value.length() - suffix.length()));
        if (number > 0 && number <= max) {
          return number;
        }
      } catch (NumberFormatException ignored) {
        // Report the variable name without printing its value.
      }
    }
    throw new IllegalArgumentException(
        key
            + " must be a positive integer"
            + (suffix.isEmpty() ? "" : " followed by " + suffix)
            + " (maximum "
            + max
            + ")");
  }
}
