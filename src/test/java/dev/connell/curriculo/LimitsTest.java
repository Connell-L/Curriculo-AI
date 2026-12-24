package dev.connell.curriculo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

class LimitsTest {

    @SpringBootTest(properties = {"limits.visitor-cvs-per-day=3", "limits.client-ip-header=CF-Connecting-IP"})
    @AutoConfigureMockMvc
    @DirtiesContext
    @Nested
    class Api {

        @Autowired
        private MockMvc mvc;

        @Test
        void allowsThreeCvsThenReturns429WhateverXForwardedForSays() throws Exception {
            // Rejected input doesn't count, and nor does a body that is too large.
            assertThat(status("203.0.113.1", "1", "")).isEqualTo(400);
            for (int i = 0; i < 4; i++) {
                assertThat(status("203.0.113.1", "1", "a".repeat(BodyLimitFilter.MAX_BYTES))).isEqualTo(413);
            }
            for (int i = 0; i < 3; i++) {
                assertThat(status("203.0.113.1", "198.51.100." + i, "Java developer")).isEqualTo(200);
            }
            assertThat(status("203.0.113.1", "198.51.100.9", "Java developer")).isEqualTo(429);
            assertThat(status("203.0.113.2", "198.51.100.9", "Java developer")).isEqualTo(200);
        }

        private int status(String ip, String forwardedFor, String advert) throws Exception {
            return mvc.perform(post("/api/tailor")
                            .header("CF-Connecting-IP", ip)
                            .header("X-Forwarded-For", forwardedFor)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"cv\": \"Wrote unit tests\", \"advert\": \"" + advert + "\"}"))
                    .andReturn().getResponse().getStatus();
        }
    }

    @Test
    void countsOneIpv6NetworkAsOneVisitor() {
        var limits = limits(1, 80, "");

        limits.admit(from("2001:db8:1:2::1"));

        assertRefused(limits, from("2001:db8:1:2:ffff::9"), HttpStatus.TOO_MANY_REQUESTS);
        limits.admit(from("2001:db8:1:3::1"));
    }

    @Test
    void ignoresHeadersUnlessOneIsConfigured() {
        var limits = limits(1, 80, "");
        var request = from("192.0.2.1");
        limits.admit(request);

        request.addHeader("CF-Connecting-IP", "203.0.113.5");
        request.addHeader("X-Forwarded-For", "203.0.113.6");

        assertRefused(limits, request, HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    void stopsEveryoneOnceTheDaysMoneyIsSpentUntilMidnightUtc() {
        var limits = limits(3, 80, "");
        at(limits, "2026-12-24T23:59:00Z");
        limits.spend(new BigDecimal("0.24"));
        limits.spend(null);
        limits.admit(from("192.0.2.1"));
        limits.spend(new BigDecimal("0.01"));

        assertRefused(limits, from("192.0.2.2"), HttpStatus.SERVICE_UNAVAILABLE);

        at(limits, "2026-12-25T00:00:00Z");
        limits.admit(from("192.0.2.2"));
    }

    @Test
    void stopsEveryoneAfterTheDaysCvsEvenIfNoCostWasReported() {
        var limits = limits(3, 2, "");
        limits.admit(from("192.0.2.1"));
        limits.admit(from("192.0.2.2"));

        assertRefused(limits, from("192.0.2.3"), HttpStatus.SERVICE_UNAVAILABLE);
    }

    private static Limits limits(int visitorCvs, int dailyCvs, String header) {
        return new Limits(visitorCvs, dailyCvs, new BigDecimal("0.25"), header);
    }

    private static void at(Limits limits, String instant) {
        limits.clock = Clock.fixed(Instant.parse(instant), ZoneOffset.UTC);
    }

    private static MockHttpServletRequest from(String address) {
        var request = new MockHttpServletRequest();
        request.setRemoteAddr(address);
        return request;
    }

    private static void assertRefused(Limits limits, MockHttpServletRequest request, HttpStatus status) {
        assertThatThrownBy(() -> limits.admit(request))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(status));
    }
}
