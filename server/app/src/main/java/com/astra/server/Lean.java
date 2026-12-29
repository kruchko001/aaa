package com.astra.server;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

/**
 * No byte too many. An answer goes out with its length: the short ones, which are most, then need neither packing nor parts, and the headers that would say so.
 * And whoever asks again for something to look at, as open windows do, names in {@link #HEADER} the sum of what they have. If it is still the same, the answer
 * is 304 and empty. An app that knows the usual texts gets the rest packed with them, and may send its own like that: see {@link Wire}.
 */
@Component
class Lean extends OncePerRequestFilter {
    static final String HEADER = "Has";

    /** The game data are long, never change and are fetched once at most. */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !path.startsWith("/v1/") || path.equals(Lines.PATH) || path.startsWith("/v1/content/") || path.startsWith("/v1/words/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        ContentCachingResponseWrapper answer = new ContentCachingResponseWrapper(response);
        if (Wire.TYPE.equals(request.getContentType())) {
            byte[] text = request.getInputStream().readNBytes(Web.MAX_BODY);
            text = Wire.packed(text) ? Wire.unpack(text, Web.MAX_BODY) : text;
            if (text == null) {
                response.setStatus(HttpStatus.BAD_REQUEST.value());
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.getOutputStream().write("{\"code\":\"BAD_REQUEST\"}".getBytes(StandardCharsets.US_ASCII));
                return;
            }
            request = new Unpacked(request, text);
        }
        chain.doFilter(request, answer);
        String has = request.getMethod().equals("GET") ? request.getHeader(HEADER) : null;
        if (has != null && answer.getStatus() == HttpStatus.OK.value() && has.equals(Slim.sum(answer.getContentAsByteArray()))) {
            answer.resetBuffer();
            answer.setStatus(HttpStatus.NOT_MODIFIED.value());
        }
        if (answer.getContentSize() > 0 && Wire.SPEAKS.equals(request.getHeader(HttpHeaders.USER_AGENT))) {
            byte[] text = answer.getContentAsByteArray();
            byte[] packed = Wire.pack(text);
            answer.resetBuffer();
            answer.getOutputStream().write(packed);
            response.setContentType(null); // the app sees it from the first byte, and nothing on the way packs it once more
        }
        answer.copyBodyToResponse();
    }

    /** The request as if it had come as JSON. */
    private static final class Unpacked extends HttpServletRequestWrapper {
        private final byte[] text;

        Unpacked(HttpServletRequest request, byte[] text) {
            super(request);
            this.text = text;
        }

        @Override
        public String getContentType() {
            return MediaType.APPLICATION_JSON_VALUE;
        }

        @Override
        public int getContentLength() {
            return text.length;
        }

        @Override
        public long getContentLengthLong() {
            return text.length;
        }

        private String other(String name) {
            return name.equalsIgnoreCase(HttpHeaders.CONTENT_TYPE) ? getContentType() : name.equalsIgnoreCase(HttpHeaders.CONTENT_LENGTH) ? "" + text.length : null;
        }

        @Override
        public String getHeader(String name) {
            String other = other(name);
            return other != null ? other : super.getHeader(name);
        }

        @Override
        public Enumeration<String> getHeaders(String name) {
            String other = other(name);
            return other != null ? Collections.enumeration(List.of(other)) : super.getHeaders(name);
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(new ByteArrayInputStream(text), StandardCharsets.UTF_8));
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream in = new ByteArrayInputStream(text);
            return new ServletInputStream() {
                @Override
                public int read() {
                    return in.read();
                }

                @Override
                public int read(byte[] to, int from, int most) {
                    return in.read(to, from, most);
                }

                @Override
                public boolean isFinished() {
                    return in.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    throw new UnsupportedOperationException();
                }
            };
        }
    }
}
