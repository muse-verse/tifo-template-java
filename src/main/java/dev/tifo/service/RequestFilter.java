// SPDX-License-Identifier: MIT-0
package dev.tifo.service;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

final class RequestFilter extends OncePerRequestFilter {
  private static final Logger LOG = LoggerFactory.getLogger(RequestFilter.class);
  private static final Pattern REQUEST_ID = Pattern.compile("[a-zA-Z0-9_.-]{1,128}");
  private final Settings settings;
  private final String version;

  RequestFilter(Settings settings, String version) {
    this.settings = settings;
    this.version = version;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String supplied = request.getHeader("X-Request-ID");
    var match = REQUEST_ID.matcher(supplied == null ? "" : supplied);
    String id = match.matches() ? match.group() : UUID.randomUUID().toString();
    long start = System.nanoTime();
    response.setHeader("X-Request-ID", id);
    response.setHeader("X-Content-Type-Options", "nosniff");
    try {
      if (request.getContentLengthLong() > settings.maxBody()) {
        response.sendError(413);
        return;
      }
      chain.doFilter(new BoundedRequest(request, settings.maxBody()), response);
    } catch (IOException | ServletException | RuntimeException failure) {
      if (response.isCommitted()) {
        throw failure;
      }
      if (bodyTooLarge(failure)) {
        response.sendError(413);
      } else {
        LOG.atError()
            .addKeyValue("request_id", id)
            .addKeyValue("error_type", failure.getClass().getName())
            .log("Request failed");
        response.sendError(500);
      }
    } finally {
      Object route = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
      LOG.atInfo()
          .addKeyValue("service_name", settings.name())
          .addKeyValue("service_version", version)
          .addKeyValue("request_id", id)
          .addKeyValue("route", route == null ? "unmatched" : route.toString())
          .addKeyValue("status", response.getStatus())
          .addKeyValue("duration_ms", (System.nanoTime() - start) / 1_000_000.0)
          .log("Request completed");
    }
  }

  private static boolean bodyTooLarge(Throwable failure) {
    while (failure != null) {
      if (failure instanceof BodyTooLarge) {
        return true;
      }
      failure = failure.getCause();
    }
    return false;
  }

  private static final class BodyTooLarge extends IOException {}

  private static final class BoundedRequest extends HttpServletRequestWrapper {
    private final int limit;
    private ServletInputStream stream;
    private BufferedReader reader;
    private boolean readingStream;

    BoundedRequest(HttpServletRequest request, int limit) {
      super(request);
      this.limit = limit;
    }

    @Override
    public ServletInputStream getInputStream() throws IOException {
      if (reader != null) {
        throw new IllegalStateException("Reader already selected");
      }
      readingStream = true;
      return boundedStream();
    }

    @Override
    public BufferedReader getReader() throws IOException {
      if (readingStream) {
        throw new IllegalStateException("Input stream already selected");
      }
      if (reader == null) {
        String encoding = getCharacterEncoding();
        Charset charset =
            encoding == null ? StandardCharsets.ISO_8859_1 : Charset.forName(encoding);
        reader = new BufferedReader(new InputStreamReader(boundedStream(), charset));
      }
      return reader;
    }

    private ServletInputStream boundedStream() throws IOException {
      if (stream == null) {
        ServletInputStream source = super.getInputStream();
        stream =
            new ServletInputStream() {
              private long remaining = limit;

              @Override
              public int read() throws IOException {
                int result = source.read();
                if (result >= 0) {
                  consume(1);
                }
                return result;
              }

              @Override
              public int read(byte[] buffer, int offset, int length) throws IOException {
                int count = source.read(buffer, offset, (int) Math.min(length, remaining + 1));
                if (count > 0) {
                  consume(count);
                }
                return count;
              }

              private void consume(int count) throws BodyTooLarge {
                if (count > remaining) {
                  throw new BodyTooLarge();
                }
                remaining -= count;
              }

              @Override
              public boolean isFinished() {
                return source.isFinished();
              }

              @Override
              public boolean isReady() {
                return source.isReady();
              }

              @Override
              public void setReadListener(ReadListener listener) {
                source.setReadListener(listener);
              }

              @Override
              public void close() throws IOException {
                source.close();
              }
            };
      }
      return stream;
    }
  }
}
