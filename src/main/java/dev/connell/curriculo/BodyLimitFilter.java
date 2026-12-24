package dev.connell.curriculo;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerExceptionResolver;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Refuses a request body over {@link #MAX_BYTES} with a 413, so that a huge one can't use up the
 * server's memory. It is a filter so that it runs before anything reads the body, and straight after
 * the CORS filter, so that the site's page can read the 413.
 */
@Component
// Tests and the harness also start the app without a web server, which has no error handling to use.
@ConditionalOnWebApplication
@Order(BodyLimitFilter.ORDER)
class BodyLimitFilter extends OncePerRequestFilter {

    static final int ORDER = Ordered.HIGHEST_PRECEDENCE + 2;
    // The longest CV and advert stay under this even if a client writes every character as a
    // six-byte JSON escape.
    static final int MAX_BYTES = 200_000;

    private final HandlerExceptionResolver errors;

    BodyLimitFilter(@Qualifier("handlerExceptionResolver") HandlerExceptionResolver errors) {
        this.errors = errors;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // The server never gives the app more than the stated length, so a stated length can be trusted.
        long stated = request.getContentLengthLong();
        if (stated > MAX_BYTES) {
            refuse(request, response, HttpStatus.CONTENT_TOO_LARGE, "The request is too large");
            return;
        }
        if (stated >= 0) {
            chain.doFilter(request, response);
            return;
        }
        // No stated length, so count the bytes as they arrive. They are all read here, because an error
        // thrown while Spring is parsing them would be reported as bad JSON instead.
        byte[] body;
        try {
            body = request.getInputStream().readNBytes(MAX_BYTES + 1);
        } catch (IOException e) {
            // Not passed on: the server would log its message.
            refuse(request, response, HttpStatus.BAD_REQUEST, "The request couldn't be read");
            return;
        }
        if (body.length > MAX_BYTES) {
            refuse(request, response, HttpStatus.CONTENT_TOO_LARGE, "The request is too large");
            return;
        }
        chain.doFilter(new ReadBody(request, body), response);
    }

    // Through Spring's own error handling, so that it is in the same format as the other errors.
    private void refuse(HttpServletRequest request, HttpServletResponse response, HttpStatus status, String detail) {
        errors.resolveException(request, response, null, new ResponseStatusException(status, detail));
    }

    /** A request whose body has already been read, so that it can be read again. */
    private static final class ReadBody extends HttpServletRequestWrapper {

        private final ByteArrayInputStream bytes;
        private final ServletInputStream stream;

        ReadBody(HttpServletRequest request, byte[] body) {
            super(request);
            bytes = new ByteArrayInputStream(body);
            stream = new ServletInputStream() {
                @Override
                public int read() {
                    return bytes.read();
                }

                @Override
                public int read(byte[] buffer, int offset, int length) {
                    return bytes.read(buffer, offset, length);
                }

                @Override
                public int available() {
                    return bytes.available();
                }

                @Override
                public boolean isFinished() {
                    return bytes.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    throw new IllegalStateException("The body has already been read");
                }
            };
        }

        @Override
        public ServletInputStream getInputStream() {
            return stream;
        }

        @Override
        public BufferedReader getReader() {
            var encoding = getCharacterEncoding();
            var charset = encoding == null ? StandardCharsets.ISO_8859_1 : Charset.forName(encoding);
            return new BufferedReader(new InputStreamReader(stream, charset));
        }
    }
}
