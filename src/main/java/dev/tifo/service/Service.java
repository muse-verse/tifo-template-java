// SPDX-License-Identifier: MIT-0
package dev.tifo.service;

import java.util.Map;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.info.BuildProperties;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class Service {
  public static void main(String[] args) {
    Settings settings;
    try {
      settings = Settings.read(System.getenv());
    } catch (IllegalArgumentException invalid) {
      System.err.println(invalid.getMessage());
      System.exit(1);
      return;
    }
    start(settings, args);
  }

  private static void start(Settings settings, String[] args) {
    var application = new SpringApplication(Service.class);
    application.setDefaultProperties(
        Map.of(
            "server.port",
            settings.port(),
            "spring.application.name",
            settings.name(),
            "logging.level.root",
            settings.level(),
            "logging.structured.format.console",
            settings.format().equals("json") ? "logstash" : "",
            "spring.main.banner-mode",
            "off",
            "spring.lifecycle.timeout-per-shutdown-phase",
            settings.shutdown() + "s",
            "server.shutdown",
            "graceful",
            "spring.servlet.multipart.enabled",
            "false",
            "server.error.include-message",
            "never"));
    application.run(args);
  }

  @Bean
  WebServerFactoryCustomizer<TomcatServletWebServerFactory> requestLimits(Settings settings) {
    return factory ->
        factory.addConnectorCustomizers(
            connector -> {
              connector.setProperty(
                  "maxHttpRequestHeaderSize", Integer.toString(settings.maxHeader()));
              connector.setMaxPostSize(settings.maxBody());
              connector.setProperty(
                  "connectionTimeout", Integer.toString(settings.headerTimeout() * 1000));
              connector.setProperty("disableUploadTimeout", "false");
              connector.setProperty(
                  "connectionUploadTimeout", Integer.toString(settings.readTimeout() * 1000));
              connector.setProperty(
                  "keepAliveTimeout", Integer.toString(settings.idleTimeout() * 1000));
            });
  }

  @Bean
  Settings settings() {
    return Settings.read(System.getenv());
  }

  @Bean
  RequestFilter requests(Settings settings, BuildProperties build) {
    return new RequestFilter(settings, build.getVersion());
  }
}
